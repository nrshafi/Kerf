# Kerf future roadmap (50 offline FOSS tools)

Do NOT implement these in v1. This catalog exists so the `KerfTool` plugin contract, `ToolCategory` enum, and Navigation 3 routing stay forward-compatible as Kerf grows past the 4 v1 tools. Every tool stays 100% offline, F-Droid Main Repo compliant, and focused on files, media, documents, text, and device hygiene.

## Storage and file hygiene (1 to 10)

1. Exact duplicate file finder (size buckets + partial hash + full SHA-256) `[AllFiles]`
2. Perceptual near-duplicate photo finder (dHash / pHash for burst shots and resized memes) `[AllFiles]`
3. Empty folder and zero-byte orphan file sweeper with dry-run `[AllFiles]`
4. APK archive manager scanning Downloads for stale or already-installed installers `[AllFiles]`
5. Batch file renamer with regex, date tokens, counters, and live dry-run + Undo `[AllFiles]`
6. Archive inspector and creator for ZIP, 7z, and TAR without full extraction `[AllFiles]`
7. Folder diff comparator highlighting added, removed, and modified files across two directories `[AllFiles]`
8. Large-file age radar listing files above a chosen MB threshold untouched for 30/90/180 days `[AllFiles]`
9. Hidden `.nomedia` manager toggling media-scanner visibility per folder `[AllFiles]`
10. Local checksum generator and verifier (SHA-256, SHA-512, MD5) `[Share]`

## Image workflow (11 to 20)

11. Batch image resizer by exact pixels, percentage, or target max KB `[Share]`
12. Vertical screenshot stitcher joining multi-screen captures cleanly `[Share]`
13. Privacy redactor with snap-to-rectangle blur, pixelate, or solid black blocks `[Share]`
14. SVG to PNG/WebP rasterizer with custom DPI and transparent background controls `[Share]`
15. Image grid splitter for multi-panel carousels and sprite sheets `[Share]`
16. Color palette extractor pulling dominant hex codes and M3 tonal swatches `[Share]`
17. Watermark stamper supporting tiled text or vector marks with opacity and corner presets `[Share]`
18. Background padding and aspect-ratio fitter (1:1, 4:5, 16:9) with solid or sampled colors `[Share]`
19. Photo compare slider showing before/after compression quality and byte savings `[Share]`
20. EXIF metadata editor and capture-date timezone shifter `[Share]`

## Video and audio workflow (21 to 29)

21. Frame-accurate video trimmer built on Media3 Transformer `[Share]`
22. Video-to-audio extractor exporting AAC, Opus, or WAV tracks `[Share]`
23. Video mute and audio-track swapper using Media3 remuxing without re-encoding video `[Share]`
24. Target-size video compressor with upload presets (8 MB, 25 MB, 50 MB) `[Share]`
25. Video frame grabber exporting full-resolution PNG stills from any timestamp `[Share]`
26. Audio cutter and fade-in/fade-out trimmer for voice notes and ringtones `[Share]`
27. Offline audio tag editor (title, artist, album, cover art) for MP3, M4A, and OGG `[Share]`
28. Video speed ramp and silent-clip looper `[Share]`
29. Subtitle (SRT/VTT) timing shifter and format converter `[Share]`

## Documents and PDF (30 to 37)

30. PDF merger and drag-and-drop page reorderer `[Share]`
31. PDF splitter extracting page ranges or individual pages `[Share]`
32. Images-to-PDF builder with A4/Letter margins, orientation fix, and compression `[Share]`
33. PDF-to-PNG page renderer powered by native `PdfRenderer` `[Share]`
34. PDF metadata stripper removing author, producer, and timestamps `[Share]`
35. Offline PDF image downsampler and compressor `[Share]`
36. Offline document scanner with perspective crop, contrast cleanup, and B&W filter `[QuickTile]`
37. Markdown and plain-text viewer/exporter to clean printable PDF `[Share]`

## Text, clipboard, and developer utilities (38 to 44)

38. Offline text diff checker comparing two pasted blocks or local files `[Share]`
39. Local regex tester with match highlighting and capture-group table
40. Structured data formatter and validator for JSON, XML, CSV, and YAML `[Share]`
41. Offline Base64, URL, Hex, and JWT inspector/encoder/decoder `[Share]`
42. Offline QR and barcode generator (Wi-Fi, URL, text, vCard) exporting crisp SVG/PNG `[Share]`
43. Share Sheet URL sanitizer stripping tracking query parameters (`utm_*`, `fbclid`, `si`, `igsh`) `[Share]`
44. Offline unit, byte-size (MiB vs MB), bitrate, and transfer-time calculator

## Transfer and inspection utilities (45 to 50)

45. Local Wi-Fi HTTP file drop hosting a temporary QR-code LAN inbox/outbox (explicit opt-in LAN module in future version)
46. Installed APK exporter backing up base/split APKs locally
47. File MIME and magic-byte inspector identifying true file types regardless of extension `[Share]`
48. App permission and manifest inspector showing exported components and signing certs
49. Clipboard history vault (manual paste or Shizuku-assisted) with pinned snippets and auto-expiry `[Shizuku]`
50. Shizuku `Android/data` backup zipper exporting chosen app folders to timestamped local archives `[Shizuku]`
