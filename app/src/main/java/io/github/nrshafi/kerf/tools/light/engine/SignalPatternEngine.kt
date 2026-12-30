package io.github.nrshafi.kerf.tools.light.engine

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.roundToLong

data class StrobeTiming(
    val periodMs: Long,
    val onMs: Long,
    val offMs: Long,
    val frequencyHz: Float,
    val requiresPhotosensitiveWarning: Boolean,
)

data class MorseStep(
    val on: Boolean,
    val durationMs: Long,
    val symbolIndex: Int,
)

data class EncodedMorse(
    val normalizedText: String,
    val timeline: String,
    val steps: List<MorseStep>,
)

/**
 * Pure-Kotlin signal timing engine for Strobe (BPM/Hz + duty cycle), ITU Morse code,
 * SOS, and Soft Beacon pulses with deterministic injectable delay for JVM tests.
 */
object SignalPatternEngine {
    const val MIN_BPM = 10
    const val MAX_BPM = 600
    const val MIN_HZ = 0.5f
    const val MAX_HZ = 20.0f
    const val MIN_DUTY_PERCENT = 10
    const val MAX_DUTY_PERCENT = 90
    const val MIN_WPM = 5
    const val MAX_WPM = 25
    const val PHOTOSENSITIVE_WARNING_HZ = 3.0f

    private val ITU_TABLE: Map<Char, String> = mapOf(
        'A' to ".-", 'B' to "-...", 'C' to "-.-.", 'D' to "-..", 'E' to ".",
        'F' to "..-.", 'G' to "--.", 'H' to "....", 'I' to "..", 'J' to ".---",
        'K' to "-.-", 'L' to ".-..", 'M' to "--", 'N' to "-.", 'O' to "---",
        'P' to ".--.", 'Q' to "--.-", 'R' to ".-.", 'S' to "...", 'T' to "-",
        'U' to "..-", 'V' to "...-", 'W' to ".--", 'X' to "-..-", 'Y' to "-.--",
        'Z' to "--..",
        '0' to "-----", '1' to ".----", '2' to "..---", '3' to "...--", '4' to "....-",
        '5' to ".....", '6' to "-....", '7' to "--...", '8' to "---..", '9' to "----.",
        '.' to ".-.-.-", ',' to "--..--", '?' to "..--..", '!' to "-.-.--",
        '-' to "-....-", '/' to "-..-.", '@' to ".--.-.", '=' to "-...-",
    )

    fun bpmToHz(bpm: Int): Float = (bpm.coerceIn(MIN_BPM, MAX_BPM) / 60f)

    fun hzToBpm(hz: Float): Int = (hz.coerceIn(MIN_HZ, MAX_HZ) * 60f).toInt().coerceIn(MIN_BPM, MAX_BPM)

    fun bpmToPeriodMs(bpm: Int): Long {
        val safeBpm = bpm.coerceIn(MIN_BPM, MAX_BPM)
        return (60_000.0 / safeBpm.toDouble()).roundToLong().coerceAtLeast(100L)
    }

    fun hzToPeriodMs(hz: Float): Long {
        val safeHz = hz.coerceIn(MIN_HZ, MAX_HZ)
        return (1_000.0 / safeHz.toDouble()).roundToLong().coerceAtLeast(50L)
    }

    fun computeStrobeTiming(periodMs: Long, dutyCyclePercent: Int): StrobeTiming {
        val safePeriod = periodMs.coerceAtLeast(50L)
        val safeDuty = dutyCyclePercent.coerceIn(MIN_DUTY_PERCENT, MAX_DUTY_PERCENT)
        val onMs = ((safePeriod * safeDuty) / 100.0).roundToLong().coerceIn(10L, safePeriod - 10L)
        val offMs = (safePeriod - onMs).coerceAtLeast(10L)
        val hz = (1_000.0 / safePeriod.toDouble()).toFloat()
        return StrobeTiming(
            periodMs = safePeriod,
            onMs = onMs,
            offMs = offMs,
            frequencyHz = hz,
            requiresPhotosensitiveWarning = hz > PHOTOSENSITIVE_WARNING_HZ,
        )
    }

    fun dotDurationMs(wpm: Int): Long {
        val safeWpm = wpm.coerceIn(MIN_WPM, MAX_WPM)
        return (1_200L / safeWpm.toLong()).coerceAtLeast(48L)
    }

    fun encodeSos(wpm: Int = 12): EncodedMorse = encodeMorse("SOS", wpm)

    /**
     * Encodes text to standard ITU Morse timing:
     * dot = 1u, dash = 3u, intra-symbol gap = 1u, letter gap = 3u, word gap = 7u.
     */
    fun encodeMorse(text: String, wpm: Int = 12): EncodedMorse {
        val unit = dotDurationMs(wpm)
        val words = text.uppercase()
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        val timeline = StringBuilder()
        val steps = mutableListOf<MorseStep>()
        val normalizedWords = mutableListOf<String>()

        words.forEachIndexed { wordIndex, word ->
            val supportedChars = word.filter { it in ITU_TABLE }
            if (supportedChars.isEmpty()) return@forEachIndexed
            if (normalizedWords.isNotEmpty()) {
                timeline.append(" / ")
                steps.add(MorseStep(on = false, durationMs = unit * 7L, symbolIndex = timeline.length - 2))
            }
            normalizedWords.add(supportedChars)
            supportedChars.forEachIndexed { charIndex, ch ->
                if (charIndex > 0) {
                    timeline.append(' ')
                    steps.add(MorseStep(on = false, durationMs = unit * 3L, symbolIndex = timeline.lastIndex))
                }
                val code = ITU_TABLE[ch].orEmpty()
                code.forEachIndexed { symIndex, sym ->
                    if (symIndex > 0) {
                        val lastIdx = (timeline.length - 1).coerceAtLeast(0)
                        steps.add(MorseStep(on = false, durationMs = unit, symbolIndex = lastIdx))
                    }
                    timeline.append(sym)
                    val activeIdx = timeline.lastIndex
                    val onMs = if (sym == '-') unit * 3L else unit
                    steps.add(MorseStep(on = true, durationMs = onMs, symbolIndex = activeIdx))
                }
            }
            check(wordIndex >= 0)
        }

        return EncodedMorse(
            normalizedText = normalizedWords.joinToString(" "),
            timeline = timeline.toString(),
            steps = steps,
        )
    }

    fun softBeaconSteps(): List<MorseStep> = listOf(
        MorseStep(on = true, durationMs = 110L, symbolIndex = 0),
        MorseStep(on = false, durationMs = 120L, symbolIndex = 0),
        MorseStep(on = true, durationMs = 110L, symbolIndex = 1),
        MorseStep(on = false, durationMs = 1_160L, symbolIndex = 1),
    )

    suspend fun runStrobeLoop(
        timing: StrobeTiming,
        onState: suspend (Boolean) -> Unit,
        delayFn: suspend (Long) -> Unit,
    ) {
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                onState(true)
                delayFn(timing.onMs)
                currentCoroutineContext().ensureActive()
                onState(false)
                delayFn(timing.offMs)
            }
        } finally {
            onState(false)
        }
    }

    suspend fun runMorseSequence(
        encoded: EncodedMorse,
        loop: Boolean,
        interLoopGapMs: Long,
        onState: suspend (active: Boolean, symbolIndex: Int) -> Unit,
        delayFn: suspend (Long) -> Unit,
    ) {
        if (encoded.steps.isEmpty()) return
        try {
            do {
                for (step in encoded.steps) {
                    currentCoroutineContext().ensureActive()
                    onState(step.on, step.symbolIndex)
                    delayFn(step.durationMs)
                }
                if (loop) {
                    currentCoroutineContext().ensureActive()
                    onState(false, -1)
                    delayFn(interLoopGapMs)
                }
            } while (loop)
        } finally {
            onState(false, -1)
        }
    }

    suspend fun runBeaconLoop(
        onState: suspend (Boolean) -> Unit,
        delayFn: suspend (Long) -> Unit,
    ) {
        val steps = softBeaconSteps()
        try {
            while (true) {
                for (step in steps) {
                    currentCoroutineContext().ensureActive()
                    onState(step.on)
                    delayFn(step.durationMs)
                }
            }
        } finally {
            onState(false)
        }
    }
}
