package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.content.Context
import android.media.MediaRecorder
import java.io.File

class VoiceRecorder(private val context: Context, private val outputFile: File) {
    private var recorder: MediaRecorder? = null

    fun start() {
        recorder = MediaRecorder(context).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.DEFAULT)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            // 정하지 않으면 8kHz로 녹음하는 기기가 있어 음색이 뭉개진다.
            setAudioChannels(1)
            setAudioSamplingRate(44100)
            setAudioEncodingBitRate(128_000)
            setOutputFile(outputFile.absolutePath)
            prepare()
            start()
        }
    }

    /** @return 녹음 파일이 정상으로 저장되면 true. 너무 짧게 녹음하면 stop()이 예외를 던진다. */
    fun stop(): Boolean {
        val current = recorder ?: return false
        recorder = null
        return try {
            current.stop()
            true
        } catch (_: RuntimeException) {
            outputFile.delete()
            false
        } finally {
            current.release()
        }
    }
}
