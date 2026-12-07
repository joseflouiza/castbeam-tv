package com.castbeam.miracast.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.wifi.p2p.WifiP2pDevice
import com.castbeam.miracast.wfd.P2pState

@Composable
fun PhoneSenderScreen(
    p2pState: P2pState,
    onScanPeers: () -> Unit,
    onConnectPeer: (WifiP2pDevice) -> Unit,
    onSwitchToSinkPreview: (() -> Unit)? = null
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF8FAFC))
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "CastBeam TV",
            color = Color(0xFF0F172A),
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = p2pState.statusMessage,
            color = Color(0xFF475569),
            fontSize = 14.sp
        )

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val castIntent = Intent(Settings.ACTION_CAST_SETTINGS)
                    runCatching { context.startActivity(castIntent) }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB))
            ) {
                Text("Open System Cast")
            }

            OutlinedButton(onClick = onScanPeers) {
                Text("Scan Wi-Fi Direct")
            }

            if (onSwitchToSinkPreview != null) {
                OutlinedButton(onClick = onSwitchToSinkPreview) {
                    Text("TV Receiver Mode")
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Discovered Wi-Fi Direct & Miracast Displays (${p2pState.peers.size})",
            color = Color(0xFF0F172A),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )

        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(p2pState.peers) { device ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color(0xFFE2E8F0), RoundedCornerShape(10.dp))
                        .background(Color.White, RoundedCornerShape(10.dp))
                        .clickable { onConnectPeer(device) }
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = device.deviceName.ifBlank { "Unnamed Miracast Display" },
                            color = Color(0xFF0F172A),
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = device.deviceAddress,
                            color = Color(0xFF64748B),
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Text(
                        text = "Pair",
                        color = Color(0xFF2563EB),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}
