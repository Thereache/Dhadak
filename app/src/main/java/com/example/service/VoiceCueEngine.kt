package com.example.service

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceCueEngine(context: Context) : TextToSpeech.OnInitListener {
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        runCatching {
            tts = TextToSpeech(context.applicationContext, this)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
            ready = true
        }
    }

    /**
     * Queues spoken cues sequentially by default so back-to-back split and turn alerts
     * do not cut each other off. Pass [urgent] = true to interrupt immediately.
     */
    fun speak(message: String, urgent: Boolean = false) {
        if (ready && message.isNotBlank()) {
            val mode = if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts?.speak(message, mode, null, "dhadak_cue_${System.currentTimeMillis()}")
        }
    }

    fun shutdown() {
        ready = false
        runCatching {
            tts?.stop()
            tts?.shutdown()
        }
        tts = null
    }
}
