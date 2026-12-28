package com.saturnstudio.tinykey

import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Audio -> how high the waveform stands (0...1). It is there to show "I hear you", so it exaggerates: it measures
 * against the loudest this voice has been, which makes a quiet speaker fill the button as much as a loud one.
 * The same numbers as Shared/Shared.swift, for pieces of about 20 ms.
 */
class Loudness {
    var level = 0.0
        private set
    private var top = -34.0                  // the loudest so far, dBFS; ordinary speech at arm's length to begin with

    /** A new piece of audio. Jumps up at once and sinks slowly, so that every syllable shows. */
    fun hear(pcm: FloatArray) {
        val db = decibels(pcm)
        top = maxOf(-34.0, db, top - 0.02)
        val now = ((db - top + RANGE) / RANGE).coerceIn(0.0, 1.0).pow(0.75)
        level = if (now > level) level * 0.15 + now * 0.85 else level * 0.8 + now * 0.2
    }

    companion object {
        private const val RANGE = 24.0       // from there down to nothing: pauses between words fall flat

        fun decibels(pcm: FloatArray): Double {
            if (pcm.isEmpty()) return -120.0
            var sum = 0.0
            for (x in pcm) sum += x * x
            return 20 * log10(maxOf(sqrt(sum / pcm.size), 1e-6))
        }
    }
}
