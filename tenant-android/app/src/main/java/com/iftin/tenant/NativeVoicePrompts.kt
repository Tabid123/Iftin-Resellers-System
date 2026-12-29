package com.iftin.tenant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.util.Base64
import android.util.Log
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

// Play the original bundled voice recordings. Reading the RIFF PCM stream works
// even when an APK/AAB stores the asset compressed (AssetManager.openFd cannot).
internal object NativeVoicePrompts {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var pending: Job? = null
    private var track: AudioTrack? = null
    private var fallback: MediaPlayer? = null
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()


    // Al-Islaam voice prompts copied for the Kotlin native template only.
    // Assets are base64 text (voices/*.mp3.b64) decoded to cache at runtime,
    // because binary assets cannot be pushed through the GitHub connector.
    private val b64Kinds = setOf("provider-selection","categories","packages",
        "packages-hormuud","payment-method","payer-number","confirmation",
        "receiver-5g","receiver-adsl","receiver-adsl-arday","receiver-amtel","receiver-dsl",
        "receiver-hormuud-internet","receiver-hormuud-voice","receiver-somlink",
        "receiver-somnet-internet","receiver-somnet-voice","receiver-somtel-internet",
        "receiver-somtel-voice")
    private var lastKind: String? = null
    private var lastSequence: List<String> = emptyList()

    fun isMuted(context: Context): Boolean =
        context.getSharedPreferences("native-voices", Context.MODE_PRIVATE).getBoolean("muted", false)

    fun setMuted(context: Context, muted: Boolean) {
        context.getSharedPreferences("native-voices", Context.MODE_PRIVATE)
            .edit().putBoolean("muted", muted).apply()
        if (muted) stop()
    }

    fun replay(context: Context) {
        if (lastSequence.isNotEmpty()) playSequence(context, lastSequence, force = true)
        else lastKind?.let { play(context, it, force = true) }
    }

    fun receiverKind(providerName: String, categoryName: String, packageName: String, connection: String): String {
        val all = "$providerName $categoryName $packageName $connection".lowercase()
        val voice = listOf("ku hadal","kuhadal","voice","hadal").any { it in all }
        // Provider name wins over package/category words: a Somnet
        // "Qanciye Plus" bundle whose text mentions 5G must play the
        // Somnet prompt, not the 5G prompt.
        val provider = providerName.lowercase()
        return when {
            "somnet" in provider -> if (voice) "receiver-somnet-voice" else "receiver-somnet-internet"
            "somtel" in provider -> if (voice) "receiver-somtel-voice" else "receiver-somtel-internet"
            "amtel" in provider -> "receiver-amtel"
            "somlink" in provider -> "receiver-somlink"
            Regex("ard[ae]y|student").containsMatchIn(all) -> "receiver-adsl-arday"
            "adsl" in all -> "receiver-adsl"
            "dsl" in all -> "receiver-dsl"
            "5g" in all -> "receiver-5g"
            "hormuud" in all -> if (voice) "receiver-hormuud-voice" else "receiver-hormuud-internet"
            "somnet" in all -> if (voice) "receiver-somnet-voice" else "receiver-somnet-internet"
            "somtel" in all -> if (voice) "receiver-somtel-voice" else "receiver-somtel-internet"
            "amtel" in all -> "receiver-amtel"
            "somlink" in all -> "receiver-somlink"
            else -> "payer-number"
        }
    }

    fun playSequence(context: Context, kinds: List<String>, force: Boolean = false) {
        if (!force && isMuted(context)) return
        stop()
        lastSequence = kinds; lastKind = kinds.lastOrNull()
        val app = context.applicationContext
        pending = scope.launch {
            for (kind in kinds) {
                val done = kotlinx.coroutines.CompletableDeferred<Unit>()
                if (!startB64(app, kind) { done.complete(Unit) }) break
                done.await()
            }
        }
    }

    private fun startB64(context: Context, kind: String, onDone: () -> Unit): Boolean {
        if (kind !in b64Kinds) { onDone(); return false }
        return try {
            val text = context.assets.open("voices/$kind.mp3.b64").bufferedReader().use { it.readText() }
            val file = File(context.cacheDir, "voice-$kind.mp3")
            if (!file.exists() || file.length() == 0L)
                file.writeBytes(Base64.decode(text, Base64.DEFAULT))
            val player = MediaPlayer(); fallback = player
            player.setDataSource(file.absolutePath)
            player.setAudioAttributes(attributes); player.setVolume(1f, 1f)
            player.setOnPreparedListener { if (fallback === it) it.start() }
            player.setOnCompletionListener { if (fallback === it) release(); onDone() }
            player.setOnErrorListener { mp, _, _ -> if (fallback === mp) release(); onDone(); true }
            player.prepareAsync(); true
        } catch (e: Exception) {
            Log.w("NativeVoicePrompts", "B64 playback failed for $kind", e); onDone(); false
        }
    }

    fun stop() {
        pending?.cancel()
        pending = null
        release()
    }

    private fun release() {
        track?.let { runCatching { it.stop() }; runCatching { it.release() } }
        track = null
        fallback?.let { runCatching { it.release() } }
        fallback = null
    }

    fun play(context: Context, kind: String, force: Boolean = false) {
        if (!force && isMuted(context)) return
        lastKind = kind; lastSequence = emptyList()
        if (kind in b64Kinds) { playSequence(context, listOf(kind), force); return }
        if (kind !in setOf("phone", "otp", "offline")) return
        stop()
        val app = context.applicationContext
        pending = scope.launch {
            val pcm = withContext(Dispatchers.IO) {
                runCatching { app.assets.open("audio/$kind.wav").use { parseWave(it.readBytes()) } }
                    .onFailure { Log.w("NativeVoicePrompts", "Cannot read bundled $kind", it) }.getOrNull()
            }
            if (pcm != null) {
                val started = runCatching {
                    val output = AudioTrack.Builder()
                        .setAudioAttributes(attributes)
                        .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(pcm.sampleRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                        .setBufferSizeInBytes(pcm.samples.size)
                        .setTransferMode(AudioTrack.MODE_STATIC).build()
                    track = output
                    check(output.write(pcm.samples, 0, pcm.samples.size, AudioTrack.WRITE_BLOCKING) == pcm.samples.size)
                    check(output.state == AudioTrack.STATE_INITIALIZED)
                    output.setVolume(1f)
                    output.play()
                }.onFailure { Log.w("NativeVoicePrompts", "PCM playback failed for $kind", it); release() }.isSuccess
                if (started) {
                    // Let the final sample drain, then free native audio resources.
                    delay(pcm.samples.size * 1000L / (pcm.sampleRate * 2L) + 600L)
                    release()
                    return@launch
                }
            }
            // Alternate Android player for devices that reject the PCM track.
            startMediaPlayer(app, kind)
        }
    }

    private fun startMediaPlayer(context: Context, kind: String) {
        val player = MediaPlayer()
        fallback = player
        try {
            // WAV assets are explicitly uncompressed in the Android build.
            context.assets.openFd("audio/$kind.wav").use { fd ->
                player.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            player.setAudioAttributes(attributes)
            player.setVolume(1f, 1f)
            player.setOnPreparedListener { if (fallback === it) it.start() }
            player.setOnCompletionListener { if (fallback === it) release() }
            player.setOnErrorListener { mp, what, extra ->
                Log.w("NativeVoicePrompts", "MediaPlayer error $what/$extra")
                if (fallback === mp) release()
                true
            }
            player.prepareAsync()
        } catch (error: Exception) {
            Log.w("NativeVoicePrompts", "Fallback playback failed for $kind", error)
            if (fallback === player) release()
        }
    }

    private data class Pcm(val sampleRate: Int, val samples: ByteArray)

    private fun parseWave(bytes: ByteArray): Pcm {
        require(bytes.size in 44..(2 * 1024 * 1024))
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(offset: Int) = String(bytes, offset, 4, Charsets.US_ASCII)
        require(tag(0) == "RIFF" && tag(8) == "WAVE")
        var offset = 12
        var rate = 0
        var samples: ByteArray? = null
        while (offset <= bytes.size - 8) {
            val length = buffer.getInt(offset + 4)
            val start = offset + 8
            require(length >= 0 && length <= bytes.size - start)
            when (tag(offset)) {
                "fmt " -> {
                    require(length >= 16)
                    require(buffer.getShort(start).toInt() == 1 &&
                        buffer.getShort(start + 2).toInt() == 1 &&
                        buffer.getShort(start + 14).toInt() == 16)
                    rate = buffer.getInt(start + 4)
                    require(rate in 8000..48000)
                }
                "data" -> { require(length > 0 && length % 2 == 0); samples = bytes.copyOfRange(start, start + length) }
            }
            offset = start + length + (length and 1)
        }
        require(rate > 0)
        return Pcm(rate, requireNotNull(samples))
    }
}
