# Autonomous kickoff prompt for Antigravity Mobile

Extract this zip into the root of your `kerf` GitHub repository, then paste the prompt below into Antigravity Mobile:

```text
Read `AGENTS.md` and follow the required reading order across `context/` and `specs/`.

All context files and specifications are already finalized and approved (`Status: In progress`). Operate in full autonomous execution mode with zero intervention from me:

1. Execute Units 1 through 6 from `context/ai-workflow-rules.md` sequentially from start to finish.
2. Follow every architectural invariant in `context/architecture.md` (100% FOSS, Apache-2.0 clean-room code only, zero `INTERNET` permission, zero Google Play Services, single `:app` module with isolated `tools/<name>` packages, AGP 9.x built-in Kotlin without `org.jetbrains.kotlin.android`).
3. Generate and commit `signing/dev-debug.keystore` in Unit 1 and wire both `app/build.gradle.kts` and `.github/workflows/android-ci.yml` so every build produces a consistently signed `arm64-v8a` APK that upgrades cleanly in place on my phone.
4. After each unit, run `./gradlew testDebugUnitTest lintDebug assembleDebug`, fix any errors until green, update `context/progress-tracker.md`, and create a clean commit before starting the next unit.
5. At the end of Unit 6, run `./gradlew clean testDebugUnitTest lintDebug assembleDebug`, confirm zero `INTERNET` permission in the merged manifest, and provide the downloadable signed `arm64-v8a` APK plus a concise summary of all completed units, test results, and APK size.
```
