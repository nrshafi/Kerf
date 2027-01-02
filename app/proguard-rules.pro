# Keep kotlinx.serialization serializers for Navigation 3 routes and JSON models
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class io.github.nrshafi.kerf.**$$serializer { *; }
-keep @kotlinx.serialization.Serializable class io.github.nrshafi.kerf.** { *; }
-keepclassmembers class io.github.nrshafi.kerf.** {
    *** Companion;
}
-keepclasseswithmembers class io.github.nrshafi.kerf.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Keep Navigation 3 route interface and all concrete KerfRoute implementations
-keep interface io.github.nrshafi.kerf.core.plugin.KerfRoute { *; }
-keep class * implements io.github.nrshafi.kerf.core.plugin.KerfRoute { *; }

# Keep Quick Settings Tile service
-keep class io.github.nrshafi.kerf.tools.sorter.QuickSortTileService { *; }

# Keep LosslessMetadataScrubber, IsoBmffMetadataScrubber, and result/option types intact under R8
-keep class io.github.nrshafi.kerf.tools.media.LosslessMetadataScrubber { *; }
-keep class io.github.nrshafi.kerf.tools.media.LosslessMetadataScrubber$** { *; }
-keep class io.github.nrshafi.kerf.tools.media.IsoBmffMetadataScrubber { *; }
-keep class io.github.nrshafi.kerf.tools.media.IsoBmffMetadataScrubber$** { *; }

# Keep Shizuku UserService (including Context constructor) and AIDL stubs
-keep class io.github.nrshafi.kerf.core.shizuku.CacheCleanerUserService {
    public <init>();
    public <init>(android.content.Context);
    *;
}
-keep interface io.github.nrshafi.kerf.core.shizuku.ICacheCleanerService { *; }
-keep class io.github.nrshafi.kerf.core.shizuku.ICacheCleanerService$** { *; }

# Keep Counter models and home screen widget components
-keep class io.github.nrshafi.kerf.tools.counter.domain.** { *; }
-keep class io.github.nrshafi.kerf.tools.counter.widget.CounterAppWidgetProvider { *; }
-keep class io.github.nrshafi.kerf.tools.counter.widget.CounterWidgetConfigActivity { *; }

# Keep Torch & Screen Light Quick Settings Tile services
-keep class io.github.nrshafi.kerf.tools.light.tile.KerfTorchTileService { *; }
-keep class io.github.nrshafi.kerf.tools.light.tile.KerfScreenLightTileService { *; }

# Keep Auto Clicker serializable models, runtime bridge/runner, and QS tile
-keep class io.github.nrshafi.kerf.tools.autoclicker.domain.** { *; }
-keep class io.github.nrshafi.kerf.tools.autoclicker.service.ShizukuAutoClickerRunner { *; }
-keep class io.github.nrshafi.kerf.tools.autoclicker.service.AutoClickerRuntimeBridge { *; }
-keep class io.github.nrshafi.kerf.tools.autoclicker.tile.KerfAutoClickerTileService { *; }

# Keep cross-tool handoff contracts, unified backup payloads, EXIF editor, device info, and screenshot validator
-keep interface io.github.nrshafi.kerf.core.plugin.ToolHandoff { *; }
-keep class * implements io.github.nrshafi.kerf.core.plugin.ToolHandoff { *; }
-keep class io.github.nrshafi.kerf.core.storage.KerfBackup** { *; }
-keep class io.github.nrshafi.kerf.core.shizuku.ScreenshotPathValidator { *; }
-keep class io.github.nrshafi.kerf.tools.deviceinfo.** { *; }
-keep class io.github.nrshafi.kerf.tools.media.Exif** { *; }
