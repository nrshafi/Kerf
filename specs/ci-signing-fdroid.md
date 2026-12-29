# CI, signing, and F-Droid compliance specification

## 1. Committed dev-only debug keystore

To guarantee that every APK built by Antigravity or GitHub Actions installs cleanly over the previous day's build on the user's phone (preserving DataStore preferences and Auto-Sorter Undo history), Unit 1 must generate and commit a deterministic dev-only keystore once:

```bash
mkdir -p signing
keytool -genkeypair -v   -keystore signing/dev-debug.keystore   -storetype PKCS12   -storepass kerfdev   -keypass kerfdev   -alias kerfdev   -keyalg RSA   -keysize 2048   -validity 10000   -dname "CN=Kerf Dev Debug, OU=Dev, O=Kerf, C=BD"
```

Add `signing/README.md` stating explicitly that `dev-debug.keystore` is a public dev-only debug key for consistent local and CI dogfood upgrades, and that official public / F-Droid releases will use a separate offline release key (or F-Droid's reproducible build signing).

## 2. Gradle signing and lean `arm64-v8a` packaging

Configure `app/build.gradle.kts`:

- `applicationId = "io.github.nrshafi.kerf"`
- `minSdk = 29`
- `compileSdk = 37` (check container SDK; install `platforms;android-37` if missing)
- `targetSdk = 36` (or `37` if stable in container)
- `signingConfigs`:
  - Configure `debug` to point to `rootProject.file("signing/dev-debug.keystore")` with `kerfdev` credentials.
  - Keep `release` unsigned unless release keystore env vars (`KERF_RELEASE_STORE_FILE`, etc.) are provided, so F-Droid build servers can run `./gradlew assembleRelease` cleanly without failing on missing secrets.
- `splits { abi { isEnable = project.findProperty("kerfArm64Only") == "true"; reset(); include("arm64-v8a"); isUniversalApk = false } }` (or `ndk { abiFilters += listOf("arm64-v8a") }` on `debug`) so CI builds lean `arm64-v8a` dogfood APKs while F-Droid release builds remain universal/reproducible.
- Enable `isShrinkResources = true` and `isMinifyEnabled = true` on `release` with clean ProGuard/R8 rules keeping `KerfRoute` (`@Serializable`), `CacheCleanerUserService`, `ICacheCleanerService`, and `QuickSortTileService`.
- Disable Google dependency metadata block for F-Droid reproducibility:
  ```kotlin
  dependenciesInfo {
      includeInApk = false
      includeInBundle = false
  }
  ```

## 3. GitHub Actions CI workflow (`.github/workflows/android-ci.yml`)

Create `.github/workflows/android-ci.yml` triggered on `push` to `main`, `pull_request`, and `workflow_dispatch`:

1. `actions/checkout@v4`
2. `actions/setup-java@v4` with `distribution: 'temurin'`, `java-version: '21'`
3. `android-actions/setup-android@v3` (or preinstalled Android SDK) + ensure `platforms;android-37` and matching `build-tools` are installed via `sdkmanager --licenses` and `sdkmanager` if needed.
4. `gradle/actions/setup-gradle@v4` for caching.
5. Run `./gradlew testDebugUnitTest lintDebug assembleDebug -PkerfArm64Only=true`.
6. Verify zero `INTERNET` permission in the merged manifest (`! grep -q "android.permission.INTERNET" app/build/intermediates/merged_manifest/debug/processDebugMainManifest/AndroidManifest.xml`).
7. Upload the signed `arm64-v8a` APK via `actions/upload-artifact@v4` named `kerf-debug-arm64-${{ github.run_number }}` so the user can download and install directly on Android from GitHub Mobile or browser.

## 4. F-Droid Main Repo compliance checklist

Every PR and unit must maintain:
- `LICENSE` file at repo root containing full Apache License 2.0 text.
- Zero repositories other than `google()` and `mavenCentral()` (no JitPack snapshots, no proprietary repos).
- Zero `com.google.android.gms`, `com.google.firebase`, `com.google.mlkit`, or closed-source AARs.
- `dependenciesInfo { includeInApk = false; includeInBundle = false }` enabled so no Google Play signing metadata blob is embedded in the APK.
- Fastlane metadata directory initialized under `fastlane/metadata/android/en-US/`:
  - `title.txt` (`Kerf`)
  - `short_description.txt` (<= 80 chars: `Offline file, storage, media, EXIF, and cache toolkit built with Material 3.`)
  - `full_description.txt` (concise plain-text summary of all 4 v1 tools and privacy/offline guarantees)
  - `changelogs/1.txt` (v0.1.0 initial dogfood release notes)
