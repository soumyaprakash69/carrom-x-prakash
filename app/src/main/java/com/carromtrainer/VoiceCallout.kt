package com.carromtrainer

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceCallout(context: Context) {

    private var tts: TextToSpeech? = null
    private var ready = false
    var enabled = false

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                tts?.setSpeechRate(1.1f)
                tts?.setPitch(0.9f)
                ready = true
            }
        }
    }

    fun announceShot(recommendation: ShotRecommender.Recommendation) {
        if (!enabled || !ready) return

        val shot = recommendation.shot
        val pocket = shot.pocketName
        val angle = shot.angleDeg.toInt()
        val force = shot.force.toInt()
        val difficulty = shot.difficulty.label
        val risk = recommendation.riskLevel.label

        val text = buildString {
            append("$pocket pocket. ")
            append("$angle degrees. ")
            append("$force percent force. ")
            append("$difficulty shot. ")
            if (shot.bankCount > 0) append("Bank shot. ")
            append("$risk risk.")
        }

        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "shot_callout")
    }

    fun announceRecommendation(recommendations: List<ShotRecommender.Recommendation>) {
        if (!enabled || !ready || recommendations.isEmpty()) return

        val best = recommendations.first()
        val text = "Best shot: ${best.reason}"
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "recommendation")
    }

    fun announceBoardState(state: ScreenAnalyzer.BoardState) {
        if (!enabled || !ready) return

        val coinCount = state.coins.size
        val hasStriker = state.strikerPos != null
        val confidence = (state.confidence * 100).toInt()

        val text = buildString {
            append("Board detected. $confidence percent confidence. ")
            append("$coinCount coins found. ")
            if (hasStriker) append("Striker located. ") else append("Striker not found. ")
        }

        tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "board_state")
    }

    fun speak(message: String) {
        if (!enabled || !ready) return
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "custom")
    }

    fun stop() {
        tts?.stop()
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
