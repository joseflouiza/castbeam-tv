package com.castbeam.miracast.wfd

import android.net.wifi.p2p.WifiP2pWfdInfo
import com.castbeam.miracast.BuildConfig

object WfdCapabilities {

    fun createWfdInfo(): WifiP2pWfdInfo {
        return WifiP2pWfdInfo().apply {
            isEnabled = true
            deviceType = WifiP2pWfdInfo.DEVICE_TYPE_SOURCE_OR_PRIMARY_SINK
            isSessionAvailable = true
            controlPort = BuildConfig.WFD_RTSP_PORT
            maxThroughput = 14
        }
    }

    fun buildWfdVideoFormatsHeader(): String {
        // WFD 1.0 H.264 High Profile CEA resolution mask for 1920x1080@60
        return "00 00 02 10 0x00000100 00000000 00000000 00 0000 0000 00 none none"
    }

    fun buildWfdAudioCodecsHeader(): String {
        return "AAC 00000001 00"
    }
}
