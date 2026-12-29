# Curated open-source benchmark references

Use these 7 open-source Android repositories as explicit UX, architecture, and packaging references while building Kerf.

## License boundary (mandatory)

Kerf is licensed under Apache-2.0.
- Permissive repos (Apache-2.0 / MIT). Safe to study deeply for architecture and conventions; still write Kerf code clean-room to keep the codebase cohesive and minimal.
- Copyleft repos (GPL-3.0). Strictly UX, layout, and architectural inspiration ONLY. Never copy, translate, or adapt source code from any GPL-3.0 repository.

## Benchmark table

| Repository | License | Patterns to study for Kerf | Strict rule |
| --- | --- | --- | --- |
| `https://github.com/T8RIN/ImageToolbox` | Apache-2.0 | Multi-tool Compose hub ergonomics, batch image conversion and EXIF inspector UX, OLED pure-black theme toggle, Fastlane F-Droid metadata | Study UX and packaging; keep Kerf minimal and lightweight |
| `https://github.com/sameerasw/essentials` | MIT | Material 3 Expressive modular hub layout, tool visibility/reorder toggles, Quick Settings tile ergonomics, Shizuku onboarding flow | Study shell UX and Shizuku flow; avoid overlapping its system-tweak modules |
| `https://github.com/Tommy-Geenexus/exif-eraser` | MIT | Share Sheet multi-image intake, JPEG/PNG/WebP EXIF-stripped summary reports, output folder and suffix UX | Study UX and EXIF tag coverage only |
| `https://github.com/sadellie/unitto` | GPL-3.0 | Material 3 Expressive Compose typography, motion polish, clean multi-tool navigation, strict Kotlin discipline | UX/visual reference only; zero copied code |
| `https://github.com/d4rken-org/sdmaid-se` | GPL-3.0 | Storage analyzer drill-down UX, Shizuku `UserService` boundary architecture, dry-run confirmation before file deletion | UX/architecture reference only; zero copied code |
| `https://github.com/JunkFood02/Seal` | GPL-3.0 | Single-activity Compose M3 polish, Dynamic Color settings, `arm64-v8a` GitHub Release and F-Droid packaging | UI and release-pipeline reference only; zero copied code |
| `https://github.com/zhanghai/MaterialFiles` | GPL-3.0 | Fast `java.nio.file` filesystem traversal, symlink safety, file-conflict handling, true-black OLED dark theme | Storage engineering reference only; zero copied code |
