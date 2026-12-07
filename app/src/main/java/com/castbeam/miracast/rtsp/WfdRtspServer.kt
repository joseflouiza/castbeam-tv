package com.castbeam.miracast.rtsp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.castbeam.miracast.BuildConfig
import com.castbeam.miracast.wfd.WfdCapabilities
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket

data class RtspSessionState(
    val listening: Boolean = false,
    val peerIp: String? = null,
    val currentStage: String = "Waiting for RTSP M1",
    val streaming: Boolean = false,
    val clientRtpPort: Int = BuildConfig.WFD_RTP_PORT,
    val logs: List<String> = emptyList()
)

class WfdRtspServer(
    private val scope: CoroutineScope,
    private val onStartMediaPipeline: (rtpPort: Int) -> Unit,
    private val onStopMediaPipeline: () -> Unit
) {
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _state = MutableStateFlow(RtspSessionState())
    val state: StateFlow<RtspSessionState> = _state.asStateFlow()

    fun start() {
        if (acceptJob?.isActive == true) return
        acceptJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val server = ServerSocket(BuildConfig.WFD_RTSP_PORT)
                serverSocket = server
                _state.value = _state.value.copy(
                    listening = true,
                    currentStage = "RTSP listening on TCP :7236"
                )
                while (isActive) {
                    val client = server.accept()
                    launch { handleClient(client) }
                }
            }.onFailure { err ->
                appendLog("RTSP server stopped: ${err.message}")
            }
        }
    }

    fun stop() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        onStopMediaPipeline()
        _state.value = RtspSessionState()
    }

    private fun handleClient(socket: Socket) {
        val peer = socket.inetAddress.hostAddress ?: "unknown"
        _state.value = _state.value.copy(peerIp = peer, currentStage = "M1/M2 Options")
        appendLog("Peer connected from $peer")

        socket.use { sock ->
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val writer = PrintWriter(sock.getOutputStream(), false)
            var negotiatedPort = BuildConfig.WFD_RTP_PORT

            while (true) {
                val requestLine = reader.readLine() ?: break
                if (requestLine.isBlank()) continue

                val headers = mutableMapOf<String, String>()
                var contentLength = 0
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isBlank()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        val key = line.substring(0, idx).trim()
                        val value = line.substring(idx + 1).trim()
                        headers[key] = value
                        if (key.equals("Content-Length", ignoreCase = true)) {
                            contentLength = value.toIntOrNull() ?: 0
                        }
                    }
                }

                val body = if (contentLength > 0) {
                    val buf = CharArray(contentLength)
                    reader.read(buf, 0, contentLength)
                    String(buf)
                } else ""

                val cseq = headers["CSeq"] ?: "1"
                val parts = requestLine.split(" ")
                val method = parts.firstOrNull().orEmpty()
                appendLog("-> $method (CSeq=$cseq)")

                when (method) {
                    "OPTIONS" -> {
                        sendResponse(
                            writer,
                            cseq,
                            extraHeaders = listOf(
                                "Public: org.wfa.wfd1.0, GET_PARAMETER, SET_PARAMETER, SETUP, PLAY, TEARDOWN"
                            )
                        )
                        _state.value = _state.value.copy(currentStage = "M2 Capability Exchange")
                    }

                    "GET_PARAMETER" -> {
                        val payload = buildString {
                            append("wfd_video_formats: ${WfdCapabilities.buildWfdVideoFormatsHeader()}\r\n")
                            append("wfd_audio_codecs: ${WfdCapabilities.buildWfdAudioCodecsHeader()}\r\n")
                            append("wfd_client_rtp_ports: RTP/AVP/UDP;unicast ${BuildConfig.WFD_RTP_PORT} 0 mode=play\r\n")
                        }
                        sendResponse(writer, cseq, body = payload, contentType = "text/parameters")
                        _state.value = _state.value.copy(currentStage = "M3 Parameter Reply")
                    }

                    "SET_PARAMETER" -> {
                        val portMatch = Regex("client_rtp_ports=.*?(\d{4,5})").find(body)
                        portMatch?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                            negotiatedPort = it
                        }
                        sendResponse(writer, cseq)
                        _state.value = _state.value.copy(
                            currentStage = "M4 Format Configured",
                            clientRtpPort = negotiatedPort
                        )
                    }

                    "SETUP" -> {
                        sendResponse(
                            writer,
                            cseq,
                            extraHeaders = listOf(
                                "Session: CASTBEAM01;timeout=60",
                                "Transport: RTP/AVP/UDP;unicast;client_port=$negotiatedPort;server_port=$negotiatedPort"
                            )
                        )
                        _state.value = _state.value.copy(currentStage = "M6 RTP Transport Ready")
                    }

                    "PLAY" -> {
                        sendResponse(writer, cseq, extraHeaders = listOf("Session: CASTBEAM01"))
                        _state.value = _state.value.copy(
                            currentStage = "M7 Streaming Active",
                            streaming = true
                        )
                        onStartMediaPipeline(negotiatedPort)
                    }

                    "TEARDOWN" -> {
                        sendResponse(writer, cseq, extraHeaders = listOf("Session: CASTBEAM01"))
                        _state.value = _state.value.copy(
                            currentStage = "Session Ended",
                            streaming = false
                        )
                        onStopMediaPipeline()
                        break
                    }

                    else -> sendResponse(writer, cseq)
                }
            }
        }
    }

    private fun sendResponse(
        writer: PrintWriter,
        cseq: String,
        extraHeaders: List<String> = emptyList(),
        body: String = "",
        contentType: String? = null
    ) {
        writer.print("RTSP/1.0 200 OK\r\n")
        writer.print("CSeq: $cseq\r\n")
        extraHeaders.forEach { writer.print("$it\r\n") }
        if (body.isNotEmpty()) {
            contentType?.let { writer.print("Content-Type: $it\r\n") }
            writer.print("Content-Length: ${body.toByteArray().size}\r\n")
        }
        writer.print("\r\n")
        if (body.isNotEmpty()) writer.print(body)
        writer.flush()
    }

    private fun appendLog(entry: String) {
        val current = _state.value.logs
        _state.value = _state.value.copy(logs = (current + entry).takeLast(12))
    }
}
