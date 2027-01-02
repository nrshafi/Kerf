package io.github.nrshafi.kerf.tools.autoclicker.domain

import io.github.nrshafi.kerf.tools.autoclicker.data.ClickProfileJson
import java.util.UUID

data class ClickTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val createProfile: () -> ClickProfile,
)

object AutoClickerTemplates {
    val all: List<ClickTemplate> = listOf(
        ClickTemplate(
            id = "rapid_tap",
            title = "Rapid Tapper",
            subtitle = "Fast center tap (~10/s) with subtle jitter",
            badge = "100 ms",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Rapid Tapper",
                        mode = ClickMode.SINGLE_TARGET,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 5,
                            positionScatterPx = 4,
                            durationVarianceMs = 5,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Center tap",
                                action = ClickAction.Tap(0.50f, 0.50f, pressDurationMs = 35L),
                                delayAfterMs = 100L,
                            ),
                        ),
                    ),
                )
            },
        ),
        ClickTemplate(
            id = "steady_tap",
            title = "Steady Tapper",
            subtitle = "Natural 1 tap per second rhythm",
            badge = "1.0 s",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Steady Tapper",
                        mode = ClickMode.SINGLE_TARGET,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 10,
                            positionScatterPx = 8,
                            durationVarianceMs = 10,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Center tap",
                                action = ClickAction.Tap(0.50f, 0.50f, pressDurationMs = 35L),
                                delayAfterMs = 1_000L,
                            ),
                        ),
                    ),
                )
            },
        ),
        ClickTemplate(
            id = "auto_scroll",
            title = "Auto-Scroll Feed",
            subtitle = "Vertical swipe up every 6 seconds for Shorts/Reels",
            badge = "Swipe ↑",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Auto-Scroll Feed",
                        mode = ClickMode.MULTI_SEQUENCE,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 8,
                            positionScatterPx = 10,
                            durationVarianceMs = 15,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Swipe up",
                                action = ClickAction.Swipe(
                                    startXNorm = 0.50f,
                                    startYNorm = 0.78f,
                                    endXNorm = 0.50f,
                                    endYNorm = 0.22f,
                                    swipeDurationMs = 260L,
                                ),
                                delayAfterMs = 6_000L,
                            ),
                        ),
                    ),
                )
            },
        ),
        ClickTemplate(
            id = "page_turner",
            title = "Page Turner",
            subtitle = "Right-edge tap every 8 seconds for e-books",
            badge = "8.0 s",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Page Turner",
                        mode = ClickMode.SINGLE_TARGET,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 10,
                            positionScatterPx = 10,
                            durationVarianceMs = 10,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Next page",
                                action = ClickAction.Tap(0.88f, 0.55f, pressDurationMs = 35L),
                                delayAfterMs = 8_000L,
                            ),
                        ),
                    ),
                )
            },
        ),
        ClickTemplate(
            id = "long_press",
            title = "Long-Press & Release",
            subtitle = "900 ms hold repeated every 1.2 seconds",
            badge = "Hold",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Long-Press & Release",
                        mode = ClickMode.SINGLE_TARGET,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 8,
                            positionScatterPx = 6,
                            durationVarianceMs = 15,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Hold center",
                                action = ClickAction.Hold(0.50f, 0.50f, holdDurationMs = 900L),
                                delayAfterMs = 1_200L,
                            ),
                        ),
                    ),
                )
            },
        ),
        ClickTemplate(
            id = "two_point",
            title = "Two-Point Alternator",
            subtitle = "Alternates between left and right buttons",
            badge = "2 pts",
            createProfile = {
                ClickProfileJson.normalizeProfile(
                    ClickProfile(
                        id = UUID.randomUUID().toString(),
                        name = "Two-Point Alternator",
                        mode = ClickMode.MULTI_SEQUENCE,
                        startDelaySeconds = 3,
                        humanization = HumanizationConfig(
                            delayJitterPercent = 8,
                            positionScatterPx = 6,
                            durationVarianceMs = 8,
                        ),
                        steps = listOf(
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 0,
                                label = "Left button",
                                action = ClickAction.Tap(0.30f, 0.62f, pressDurationMs = 35L),
                                delayAfterMs = 400L,
                            ),
                            ClickStep(
                                id = UUID.randomUUID().toString(),
                                order = 1,
                                label = "Right button",
                                action = ClickAction.Tap(0.70f, 0.62f, pressDurationMs = 35L),
                                delayAfterMs = 400L,
                            ),
                        ),
                    ),
                )
            },
        ),
    )

    fun findById(id: String): ClickTemplate? = all.firstOrNull { it.id == id }
}
