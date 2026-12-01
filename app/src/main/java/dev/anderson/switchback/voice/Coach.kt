package dev.anderson.switchback.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import java.util.Locale

/**
 * Speaks the workout. Uses the bundled studio voice (assets/voice, built by the
 * "Generate voice" GitHub workflow) when every line of an utterance has a clip,
 * otherwise the phone's own text-to-speech voice. Music ducks while it talks.
 */
class Coach(context: Context) : TextToSpeech.OnInitListener {
    private val ctx = context.applicationContext
    private val audio = ctx.getSystemService(AudioManager::class.java)
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attrs)
        .build()

    private val clips: Set<String> = runCatching { ctx.assets.list("voice")?.toSet() ?: emptySet() }.getOrDefault(emptySet())
    private val queue = ArrayDeque<String>()
    private var player: MediaPlayer? = null

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingTts: String? = null

    /** True when the studio voice pack is bundled. */
    val hasPack: Boolean get() = clips.any { it.endsWith(".mp3") }

    private fun hasClip(text: String) = "${VoiceLines.key(text)}.mp3" in clips

    fun say(vararg lines: String, interrupt: Boolean = true) {
        val list = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (list.isEmpty()) return
        if (interrupt) stop()
        if (list.all(::hasClip)) {
            queue.addAll(list)
            if (player == null) playNext()
        } else {
            speakTts(list.joinToString(" "), interrupt)
        }
    }

    private fun playNext() {
        val text = queue.removeFirstOrNull()
        if (text == null) {
            audio?.abandonAudioFocusRequest(focus)
            return
        }
        audio?.requestAudioFocus(focus)
        runCatching {
            val afd = ctx.assets.openFd("voice/${VoiceLines.key(text)}.mp3")
            val mp = MediaPlayer()
            mp.setAudioAttributes(attrs)
            mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            afd.close()
            mp.setOnCompletionListener {
                it.release()
                if (player === it) player = null
                playNext()
            }
            mp.setOnErrorListener { p, _, _ ->
                p.release()
                if (player === p) player = null
                playNext()
                true
            }
            mp.prepare()
            player = mp
            mp.start()
        }.onFailure {
            player = null
            playNext()
        }
    }

    private fun speakTts(text: String, interrupt: Boolean) {
        val engine = tts ?: TextToSpeech(ctx, this).also { tts = it }
        if (!ttsReady) {
            pendingTts = text
            return
        }
        audio?.requestAudioFocus(focus)
        engine.speak(text, if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "c${System.nanoTime()}")
    }

    override fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) return
        engine.setAudioAttributes(attrs)
        engine.language = Locale.US
        // The most natural installed English voice; on-device beats network so it works offline.
        engine.voices
            ?.filter { it.locale.language == "en" && !it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            ?.maxByOrNull { v: Voice -> v.quality - (if (v.isNetworkConnectionRequired) 150 else 0) + (if (v.locale.country == "US") 20 else 0) }
            ?.let { engine.voice = it }
        engine.setSpeechRate(1.05f)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (!engine.isSpeaking) audio?.abandonAudioFocusRequest(focus)
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                audio?.abandonAudioFocusRequest(focus)
            }
        })
        ttsReady = true
        pendingTts?.let { speakTts(it, true) }
        pendingTts = null
    }

    /** Warm up the phone voice so the first line isn't late. */
    fun prepare() {
        if (!hasPack && tts == null) tts = TextToSpeech(ctx, this)
    }

    fun stop() {
        queue.clear()
        player?.let { runCatching { it.stop() }; it.release() }
        player = null
        tts?.stop()
        audio?.abandonAudioFocusRequest(focus)
    }

    fun release() {
        stop()
        tts?.shutdown()
        tts = null
    }
}
