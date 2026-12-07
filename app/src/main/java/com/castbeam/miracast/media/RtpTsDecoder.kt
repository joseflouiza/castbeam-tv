package com.castbeam.miracast.media

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.castbeam.miracast.BuildConfig
import java.net.DatagramPacket
import java.net.DatagramSocket

class RtpTsDecoder(private val scope: CoroutineScope) {

    private var socket: DatagramSocket? = null
    private var decoder: MediaCodec? = null
    private var decodeJob: Job? = null

    fun start(surface: Surface, rtpPort: Int = BuildConfig.WFD_RTP_PORT) {
        stop()
        decodeJob = scope.launch(Dispatchers.IO) {
            runCatching {
                val format = MediaFormat.createVideoFormat(
                    MediaFormat.MIMETYPE_VIDEO_AVC,
                    BuildConfig.WFD_WIDTH,
                    BuildConfig.WFD_HEIGHT
                ).apply {
                    setInteger(MediaFormat.KEY_FRAME_RATE, BuildConfig.WFD_FPS)
                    setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                }

                val codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
                codec.configure(format, surface, null, 0)
                codec.start()
                decoder = codec

                val udp = DatagramSocket(rtpPort)
                udp.receiveBufferSize = 1024 * 1024
                socket = udp

                val packetBuffer = ByteArray(2048)
                val packet = DatagramPacket(packetBuffer, packetBuffer.size)
                val bufferInfo = MediaCodec.BufferInfo()

                while (isActive) {
                    udp.receive(packet)
                    if (packet.length <= 12) continue

                    // Strip 12-byte RTP header; forward MPEG-TS H.264 payload to MediaCodec
                    val payloadOffset = 12
                    val payloadLength = packet.length - payloadOffset
                    val inputIndex = codec.dequeueInputBuffer(10_000)
                    if (inputIndex >= 0) {
                        val inputBuffer = codec.getInputBuffer(inputIndex)
                        inputBuffer?.clear()
                        inputBuffer?.put(packet.data, payloadOffset, payloadLength)
                        codec.queueInputBuffer(
                            inputIndex,
                            0,
                            payloadLength,
                            System.nanoTime() / 1000L,
                            0
                        )
                    }

                    var outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                    while (outputIndex >= 0) {
                        codec.releaseOutputBuffer(outputIndex, true)
                        outputIndex = codec.dequeueOutputBuffer(bufferInfo, 0)
                    }
                }
            }
        }
    }

    fun stop() {
        decodeJob?.cancel()
        runCatching { socket?.close() }
        runCatching {
            decoder?.stop()
            decoder?.release()
        }
        socket = null
        decoder = null
    }
}
