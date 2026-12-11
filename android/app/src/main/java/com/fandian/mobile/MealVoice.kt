package com.fandian.mobile

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.Closeable
import java.io.File
import java.util.zip.ZipInputStream

internal interface MealAudioInput : Closeable {
    /** Returns sample count, zero while waiting, or -1 at end of input. */
    fun read(samples: ShortArray): Int
}

internal object MealVoice {
    private const val RATE = 16000
    @Synchronized private fun modelPath(context: Context): File {
        val directory = File(context.noBackupFilesDir,"speech/vosk-model-small-cn-0.22")
        val marker = File(directory,"complete")
        if (marker.isFile) return directory
        val root = directory.canonicalPath + File.separator
        ZipInputStream(context.assets.open("speech/vosk-model-small-cn-0.22.zip").buffered()).use { archive ->
            while (true) {
                val entry = archive.nextEntry ?: break
                require(entry.name.startsWith("vosk-model-small-cn-0.22/"))
                if (!entry.isDirectory) {
                    val output = File(directory,entry.name.substringAfter('/'))
                    require(output.canonicalPath.startsWith(root))
                    check(output.parentFile!!.let { it.isDirectory || it.mkdirs() })
                    output.outputStream().buffered().use { archive.copyTo(it) }
                }
                archive.closeEntry()
            }
        }
        check(File(directory,"am/final.mdl").length()>0)
        check(marker.createNewFile())
        return directory
    }

    @SuppressLint("MissingPermission")
    fun microphone(): MealAudioInput {
        val channel = AudioFormat.CHANNEL_IN_MONO
        val format = AudioFormat.ENCODING_PCM_16BIT
        val minimum = AudioRecord.getMinBufferSize(RATE,channel,format)
        check(minimum>0)
        val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,RATE,channel,format,maxOf(minimum,8192))
        try {
            check(recorder.state==AudioRecord.STATE_INITIALIZED)
            recorder.startRecording()
            check(recorder.recordingState==AudioRecord.RECORDSTATE_RECORDING)
        } catch (e: Exception) { recorder.release(); throw e }
        return object : MealAudioInput {
            override fun read(samples: ShortArray): Int {
                val count = recorder.read(samples,0,samples.size,AudioRecord.READ_NON_BLOCKING)
                check(count>=0)
                return count
            }
            override fun close() { try { recorder.stop() } finally { recorder.release() } }
        }
    }

    suspend fun transcribe(context: Context, input: () -> MealAudioInput, finished: () -> Boolean,
                           ready: suspend () -> Unit): String = withContext(Dispatchers.IO) {
        val buffer = ShortArray(1600)
        val text = StringBuilder()
        fun collect(json: String) {
            text.append(JSONObject(json).optString("text").replace(" ",""))
        }
        Model(modelPath(context).absolutePath).use { model ->
            Recognizer(model,RATE.toFloat()).use { decoder ->
                currentCoroutineContext().ensureActive()
                input().use { source ->
                    ready()
                    val deadline = SystemClock.elapsedRealtime()+15000
                    while (!finished() && SystemClock.elapsedRealtime()<deadline) {
                        currentCoroutineContext().ensureActive()
                        val read=source.read(buffer)
                        if (read<0) break
                        if (read==0) delay(20)
                        else if (decoder.acceptWaveForm(buffer,read)) collect(decoder.result)
                    }
                }
                collect(decoder.finalResult)
            }
        }
        text.toString()
    }
}
