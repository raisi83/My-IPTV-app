package com.example.model

/**
 * In-app video brightness / screen dimmer configuration.
 * Only dims video content surfaces inside the app and never modifies system/TV brightness.
 */
data class BrightnessSettings(
    val brightnessPercent: Int = DEFAULT_APP_BRIGHTNESS,
    val nightModeEnabled: Boolean = false,
) {
    /** Clamped raw brightness slider value (40..100). */
    val clampedBrightnessPercent: Int
        get() = brightnessPercent.coerceIn(MIN_APP_BRIGHTNESS, MAX_APP_BRIGHTNESS)

    /**
     * Effective video brightness percentage after applying Night Mode cap.
     * Always within [MIN_APP_BRIGHTNESS]..[MAX_APP_BRIGHTNESS].
     */
    val effectiveBrightnessPercent: Int
        get() = if (nightModeEnabled) {
            clampedBrightnessPercent.coerceAtMost(NIGHT_MODE_BRIGHTNESS)
        } else {
            clampedBrightnessPercent
        }

    /**
     * Alpha of the semi-transparent black overlay placed over video content.
     * Strictly `0f` at 100% so no dimmer layer is composed or drawn.
     */
    val dimAlpha: Float
        get() = ((MAX_APP_BRIGHTNESS - effectiveBrightnessPercent) / 100f)
            .coerceIn(0f, MAX_DIM_ALPHA)

    /** True when any dimmer overlay is active (< 100%). */
    val isDimmed: Boolean
        get() = effectiveBrightnessPercent < MAX_APP_BRIGHTNESS

    fun withBrightness(percent: Int): BrightnessSettings {
        val clamped = percent.coerceIn(MIN_APP_BRIGHTNESS, MAX_APP_BRIGHTNESS)
        val keepNightMode = nightModeEnabled && clamped <= NIGHT_MODE_BRIGHTNESS
        return BrightnessSettings(
            brightnessPercent = clamped,
            nightModeEnabled = keepNightMode,
        )
    }

    fun stepBy(deltaPercent: Int): BrightnessSettings =
        withBrightness(effectiveBrightnessPercent + deltaPercent)

    fun toggleNightMode(): BrightnessSettings =
        copy(nightModeEnabled = !nightModeEnabled)

    companion object {
        const val MIN_APP_BRIGHTNESS = 40
        const val MAX_APP_BRIGHTNESS = 100
        const val DEFAULT_APP_BRIGHTNESS = 100
        const val NIGHT_MODE_BRIGHTNESS = 60
        const val STEP_APP_BRIGHTNESS = 5
        const val MAX_DIM_ALPHA = 0.60f
        const val SLIDER_STEPS = ((MAX_APP_BRIGHTNESS - MIN_APP_BRIGHTNESS) / STEP_APP_BRIGHTNESS) - 1

        val DEFAULT = BrightnessSettings(
            brightnessPercent = DEFAULT_APP_BRIGHTNESS,
            nightModeEnabled = false,
        )
    }
}
