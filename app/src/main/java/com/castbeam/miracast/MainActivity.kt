package com.castbeam.miracast

import android.Manifest
import android.app.UiModeManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.Surface
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.castbeam.miracast.media.RtpTsDecoder
import com.castbeam.miracast.rtsp.WfdRtspServer
import com.castbeam.miracast.wfd.WifiDirectManager
import com.castbeam.miracast.ui.TvReceiverScreen
import com.castbeam.miracast.ui.PhoneSenderScreen

class MainActivity : ComponentActivity() {

    private lateinit var wifiDirectManager: WifiDirectManager
    private lateinit var rtspServer: WfdRtspServer
    private lateinit var rtpDecoder: RtpTsDecoder
    private var activeSurface: Surface? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        wifiDirectManager.start()
        wifiDirectManager.startSinkGroup()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (BuildConfig.KEEP_SCREEN_AWAKE) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        wifiDirectManager = WifiDirectManager(this)
        rtpDecoder = RtpTsDecoder(lifecycleScope)
        rtspServer = WfdRtspServer(
            scope = lifecycleScope,
            onStartMediaPipeline = { rtpPort ->
                activeSurface?.let { surface -> rtpDecoder.start(surface, rtpPort) }
            },
            onStopMediaPipeline = {
                rtpDecoder.stop()
            }
        )

        requestWifiDirectPermissions()
        rtspServer.start()

        val uiModeManager = getSystemService(UI_MODE_SERVICE) as UiModeManager
        val isAndroidTv = uiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        setContent {
            val p2pState by wifiDirectManager.state.collectAsState()
            val rtspState by rtspServer.state.collectAsState()
            var forceSinkMode by remember { mutableStateOf(isAndroidTv) }

            if (forceSinkMode) {
                TvReceiverScreen(
                    p2pState = p2pState,
                    rtspState = rtspState,
                    onSurfaceReady = { surface -> activeSurface = surface },
                    onSurfaceDestroyed = {
                        activeSurface = null
                        rtpDecoder.stop()
                    },
                    onRestartDiscovery = { wifiDirectManager.startSinkGroup() }
                )
            } else {
                PhoneSenderScreen(
                    p2pState = p2pState,
                    onScanPeers = { wifiDirectManager.discoverPeers() },
                    onConnectPeer = { device -> wifiDirectManager.connectToPeer(device) },
                    onSwitchToSinkPreview = { forceSinkMode = true }
                )
            }
        }
    }

    private fun requestWifiDirectPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        permissionLauncher.launch(perms)
    }

    override fun onDestroy() {
        super.onDestroy()
        rtspServer.stop()
        wifiDirectManager.stop()
    }
}
