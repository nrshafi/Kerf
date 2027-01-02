package io.github.nrshafi.kerf.tools.autoclicker.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ClickMode(val label: String) {
    SINGLE_TARGET("Single target"),
    MULTI_SEQUENCE("Multi sequence"),
}

@Serializable
enum class ClickBackend(val label: String) {
    SHIZUKU("Shizuku shell"),
}

@Serializable
enum class GlobalNavAction(val label: String) {
    BACK("Back"),
    HOME("Home"),
    RECENTS("Recents"),
}

@Serializable
enum class ScreenOrientationTag {
    PORTRAIT,
    LANDSCAPE,
}

@Serializable
data class NormalizedPoint(
    val xNorm: Float,
    val yNorm: Float,
)

@Serializable
sealed interface ClickAction {
    @Serializable
    data class Tap(
        val xNorm: Float,
        val yNorm: Float,
        val pressDurationMs: Long = 35L,
    ) : ClickAction

    @Serializable
    data class Hold(
        val xNorm: Float,
        val yNorm: Float,
        val holdDurationMs: Long = 600L,
    ) : ClickAction

    @Serializable
    data class Swipe(
        val startXNorm: Float,
        val startYNorm: Float,
        val endXNorm: Float,
        val endYNorm: Float,
        val swipeDurationMs: Long = 280L,
    ) : ClickAction

    @Serializable
    data class MultiTap(
        val points: List<NormalizedPoint>,
        val pressDurationMs: Long = 40L,
    ) : ClickAction

    @Serializable
    data class GlobalAction(
        @SerialName("navAction")
        val type: GlobalNavAction,
    ) : ClickAction

    @Serializable
    data class DelayOnly(
        val waitMs: Long,
    ) : ClickAction
}

@Serializable
sealed interface StopCondition {
    @Serializable
    data object Infinite : StopCondition

    @Serializable
    data class Cycles(val count: Int) : StopCondition

    @Serializable
    data class Duration(val durationMillis: Long) : StopCondition
}

@Serializable
data class HumanizationConfig(
    val delayJitterPercent: Int = 0,
    val positionScatterPx: Int = 0,
    val durationVarianceMs: Int = 0,
)

@Serializable
data class ClickStep(
    val id: String,
    val order: Int,
    val label: String,
    val action: ClickAction,
    val delayAfterMs: Long = 250L,
    val repeatCount: Int = 1,
    val enabled: Boolean = true,
)

@Serializable
data class ClickProfile(
    val id: String,
    val name: String,
    val mode: ClickMode = ClickMode.SINGLE_TARGET,
    val steps: List<ClickStep> = emptyList(),
    val stopCondition: StopCondition = StopCondition.Infinite,
    val humanization: HumanizationConfig = HumanizationConfig(),
    val overlayOpacity: Float = 0.72f,
    val overlaySizeDp: Int = 46,
    val startDelaySeconds: Int = 3,
    val volumeKeyStopEnabled: Boolean = true,
    val stopOnScreenOff: Boolean = true,
    val backend: ClickBackend = ClickBackend.SHIZUKU,
    val recordedOrientation: ScreenOrientationTag = ScreenOrientationTag.PORTRAIT,
    val targetPackageName: String? = null,
)

@Serializable
data class ClickProfilesPayload(
    val schemaVersion: Int = 1,
    val activeProfileId: String? = null,
    val profiles: List<ClickProfile> = emptyList(),
)

enum class StopReason(val label: String) {
    USER_STOPPED("Stopped"),
    CYCLE_LIMIT_REACHED("Cycles complete"),
    DURATION_LIMIT_REACHED("Time limit reached"),
    VOLUME_KEY_STOP("Volume Down kill switch"),
    SCREEN_OFF("Screen turned off"),
    ORIENTATION_CHANGED("Orientation changed"),
    SHIZUKU_UNAVAILABLE("Shizuku unavailable"),
    NO_ENABLED_STEPS("No enabled steps"),
    GESTURE_CANCELLED("Gesture cancelled"),
}
