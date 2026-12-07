package com.castbeam.miracast.wfd

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.WpsInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.castbeam.miracast.BuildConfig

data class P2pState(
    val p2pEnabled: Boolean = false,
    val wfdAdvertised: Boolean = false,
    val isGroupFormed: Boolean = false,
    val isGroupOwner: Boolean = false,
    val groupOwnerAddress: String? = null,
    val peers: List<WifiP2pDevice> = emptyList(),
    val statusMessage: String = "Idle"
)

class WifiDirectManager(private val context: Context) {

    private val manager: WifiP2pManager? =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null

    private val _state = MutableStateFlow(P2pState())
    val state: StateFlow<P2pState> = _state.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val stateInt = intent.getIntExtra(
                        WifiP2pManager.EXTRA_WIFI_STATE,
                        WifiP2pManager.WIFI_P2P_STATE_DISABLED
                    )
                    val enabled = stateInt == WifiP2pManager.WIFI_P2P_STATE_ENABLED
                    _state.value = _state.value.copy(
                        p2pEnabled = enabled,
                        statusMessage = if (enabled) "Wi-Fi Direct ready" else "Enable Wi-Fi on device"
                    )
                    if (enabled) advertiseWfdCapabilities()
                }

                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    manager?.requestPeers(ch) { peerList ->
                        val devices = peerList.deviceList.toList()
                        _state.value = _state.value.copy(peers = devices)
                    }
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    @Suppress("DEPRECATION")
                    val netInfo = intent.getParcelableExtra<NetworkInfo>(WifiP2pManager.EXTRA_NETWORK_INFO)
                    if (netInfo?.isConnected == true) {
                        manager?.requestConnectionInfo(ch) { info: WifiP2pInfo ->
                            _state.value = _state.value.copy(
                                isGroupFormed = info.groupFormed,
                                isGroupOwner = info.isGroupOwner,
                                groupOwnerAddress = info.groupOwnerAddress?.hostAddress,
                                statusMessage = if (info.isGroupOwner) {
                                    "P2P Group Owner active (${info.groupOwnerAddress?.hostAddress ?: "192.168.49.1"})"
                                } else {
                                    "Connected to Group Owner ${info.groupOwnerAddress?.hostAddress}"
                                }
                            )
                        }
                    } else {
                        _state.value = _state.value.copy(
                            isGroupFormed = false,
                            isGroupOwner = false,
                            groupOwnerAddress = null,
                            statusMessage = "Waiting for Miracast peer"
                        )
                    }
                }
            }
        }
    }

    fun start() {
        val mgr = manager ?: run {
            _state.value = _state.value.copy(statusMessage = "Wi-Fi Direct unsupported on hardware")
            return
        }
        channel = mgr.initialize(context, context.mainLooper, null)
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        advertiseWfdCapabilities()
    }

    fun stop() {
        runCatching { context.unregisterReceiver(receiver) }
        val ch = channel ?: return
        manager?.removeGroup(ch, null)
    }

    @SuppressLint("MissingPermission")
    fun advertiseWfdCapabilities() {
        val ch = channel ?: return
        val wfdInfo = WfdCapabilities.createWfdInfo()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager?.setWfdInfo(ch, wfdInfo, object : WifiP2pManager.ActionListener {
                override fun onSuccess() {
                    _state.value = _state.value.copy(
                        wfdAdvertised = true,
                        statusMessage = "Broadcasting Miracast WFD sink on port ${BuildConfig.WFD_RTSP_PORT}"
                    )
                }

                override fun onFailure(reason: Int) {
                    _state.value = _state.value.copy(
                        wfdAdvertised = false,
                        statusMessage = "WFD info registration code $reason (standard P2P active)"
                    )
                }
            })
        } else {
            _state.value = _state.value.copy(
                wfdAdvertised = true,
                statusMessage = "P2P discovery active for Miracast peers"
            )
        }
    }

    @SuppressLint("MissingPermission")
    fun startSinkGroup() {
        val ch = channel ?: return
        manager?.createGroup(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = _state.value.copy(statusMessage = "Created Wi-Fi Direct TV Sink Group")
            }

            override fun onFailure(reason: Int) {
                _state.value = _state.value.copy(statusMessage = "Group creation notice (code $reason) — discovering peers")
                discoverPeers()
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun discoverPeers() {
        val ch = channel ?: return
        manager?.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = _state.value.copy(statusMessage = "Scanning nearby Miracast devices...")
            }

            override fun onFailure(reason: Int) {
                _state.value = _state.value.copy(statusMessage = "Peer discovery failed (code $reason)")
            }
        })
    }

    @SuppressLint("MissingPermission")
    fun connectToPeer(device: WifiP2pDevice) {
        val ch = channel ?: return
        val cfg = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WpsInfo.PBC
            groupOwnerIntent = 0
        }
        manager?.connect(ch, cfg, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _state.value = _state.value.copy(statusMessage = "Pairing with ${device.deviceName}...")
            }

            override fun onFailure(reason: Int) {
                _state.value = _state.value.copy(statusMessage = "Connection failed (code $reason)")
            }
        })
    }
}
