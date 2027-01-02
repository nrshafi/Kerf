package io.github.nrshafi.kerf.tools.deviceinfo

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorManager
import android.hardware.display.DisplayManager
import android.media.MediaCodecList
import android.os.BatteryManager
import android.os.Build
import android.view.Display
import io.github.nrshafi.kerf.core.storage.StoragePermissionHelper
import java.io.File
import java.io.IOException

object DeviceInfoCollector {
    val MONITORED_SENSOR_TYPES: List<Int> = listOf(
        Sensor.TYPE_ACCELEROMETER,
        Sensor.TYPE_GYROSCOPE,
        Sensor.TYPE_MAGNETIC_FIELD,
        Sensor.TYPE_LIGHT,
        Sensor.TYPE_PROXIMITY,
        Sensor.TYPE_PRESSURE,
    )

    fun collectSnapshot(context: Context): DeviceInfoSnapshot {
        val os = collectOsSummary()
        val soc = collectSocCpuInfo()
        val memory = collectMemoryStorage(context)
        val display = collectDisplayInfo(context)
        val codecs = collectCodecMatrix()
        val sensors = collectSensors(context)
        return DeviceInfoSnapshot(
            os = os,
            soc = soc,
            memory = memory,
            display = display,
            codecs = codecs,
            sensors = sensors,
        )
    }

    fun collectSocCpuInfo(): SocCpuInfo {
        val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER.orEmpty().ifBlank { Build.MANUFACTURER.orEmpty() }
        } else {
            Build.MANUFACTURER.orEmpty()
        }
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL.orEmpty().ifBlank { Build.HARDWARE.orEmpty() }
        } else {
            Build.HARDWARE.orEmpty()
        }
        val coreCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val cores = (0 until coreCount).map { idx ->
            val base = "/sys/devices/system/cpu/cpu$idx/cpufreq"
            CpuCoreFreq(
                coreIndex = idx,
                minKhz = readSysfsKhz("$base/cpuinfo_min_freq"),
                maxKhz = readSysfsKhz("$base/cpuinfo_max_freq"),
                curKhz = readSysfsKhz("$base/scaling_cur_freq"),
            )
        }
        val sysfsRestricted = cores.all { it.minKhz == null && it.maxKhz == null && it.curKhz == null }
        return SocCpuInfo(
            socManufacturer = socManufacturer,
            socModel = socModel,
            hardware = Build.HARDWARE.orEmpty(),
            board = Build.BOARD.orEmpty(),
            supportedAbis = Build.SUPPORTED_ABIS?.toList().orEmpty(),
            coreCount = coreCount,
            arch = System.getProperty("os.arch").orEmpty().ifBlank { "unknown" },
            cores = cores,
            sysfsRestricted = sysfsRestricted,
        )
    }

    fun collectMemoryStorage(context: Context): MemoryStorageInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        if (am != null) {
            am.getMemoryInfo(memInfo)
        }
        val totalRam = memInfo.totalMem.coerceAtLeast(0L)
        val availRam = memInfo.availMem.coerceAtLeast(0L)
        val usedRam = (totalRam - availRam).coerceAtLeast(0L)
        val storage = StoragePermissionHelper.getExternalStorageStats()
        return MemoryStorageInfo(
            totalRamBytes = totalRam,
            availRamBytes = availRam,
            usedRamBytes = usedRam,
            lowMemory = memInfo.lowMemory,
            ramThresholdBytes = memInfo.threshold.coerceAtLeast(0L),
            internalTotalBytes = storage.totalBytes,
            internalUsedBytes = storage.usedBytes,
            internalFreeBytes = storage.freeBytes,
        )
    }

    fun parseBatteryIntent(context: Context, intent: Intent?): BatteryLiveInfo {
        if (intent == null) return BatteryLiveInfo()
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val levelPercent = if (level >= 0 && scale > 0) (level * 100) / scale else -1

        val statusLabel = when (intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not charging"
            else -> "Unknown"
        }
        val sourceLabel = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            BatteryManager.BATTERY_PLUGGED_DOCK -> "Dock"
            else -> "Battery"
        }
        val healthLabel = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }
        val technology = intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY).orEmpty().ifBlank { "Unknown" }
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentNow = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
        } catch (_: Exception) {
            Int.MIN_VALUE
        }
        val chargeCounter = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: Int.MIN_VALUE
        } catch (_: Exception) {
            Int.MIN_VALUE
        }
        return BatteryLiveInfo(
            levelPercent = levelPercent,
            statusLabel = statusLabel,
            sourceLabel = sourceLabel,
            healthLabel = healthLabel,
            technology = technology,
            temperatureTenthsC = tempTenths,
            voltageMv = voltageMv,
            currentNowMicroAmps = currentNow,
            chargeCounterMicroAh = chargeCounter,
        )
    }

    private fun collectOsSummary(): DeviceOsSummary {
        return DeviceOsSummary(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = Build.VERSION.SECURITY_PATCH.orEmpty(),
            kernelVersion = System.getProperty("os.version").orEmpty().ifBlank { "unknown" },
        )
    }

    private fun collectDisplayInfo(context: Context): DisplayHardwareInfo {
        val dm = context.resources.displayMetrics
        val density = dm.density.takeIf { it > 0f } ?: 1f
        val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display: Display? = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val activeMode = display?.mode
        val widthPx = activeMode?.physicalWidth ?: dm.widthPixels
        val heightPx = activeMode?.physicalHeight ?: dm.heightPixels
        val widthDp = (dm.widthPixels / density).toInt()
        val heightDp = (dm.heightPixels / density).toInt()
        val activeRefreshHz = activeMode?.refreshRate ?: display?.refreshRate ?: 60f
        val supportedRates = display?.supportedModes
            ?.map { it.refreshRate }
            ?.distinct()
            ?.sortedDescending()
            .orEmpty()
            .ifEmpty { listOf(activeRefreshHz) }

        val rawHdrTypes: IntArray = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && activeMode != null) {
            activeMode.supportedHdrTypes
        } else {
            @Suppress("DEPRECATION")
            display?.hdrCapabilities?.supportedHdrTypes ?: IntArray(0)
        }
        val hdrTypes = rawHdrTypes.map(DeviceInfoFormatter::mapHdrType).distinct()
        val isWideColor = display?.isWideColorGamut ?: false

        return DisplayHardwareInfo(
            widthPx = widthPx,
            heightPx = heightPx,
            widthDp = widthDp,
            heightDp = heightDp,
            densityDpi = dm.densityDpi,
            activeRefreshHz = activeRefreshHz,
            supportedRefreshRatesHz = supportedRates,
            hdrTypes = hdrTypes,
            isWideColorGamut = isWideColor,
        )
    }

    private fun collectCodecMatrix(): List<CodecFamilyStatus> {
        val list = try {
            MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        } catch (_: Exception) {
            return DeviceInfoFormatter.buildCodecMatrix(emptyList())
        }
        val descriptors = list.map { info ->
            val isHw = info.isHardwareAccelerated
            val isSw = info.isSoftwareOnly
            val isAlias = info.isAlias
            RawCodecDescriptor(
                name = info.name,
                isEncoder = info.isEncoder,
                isHardwareAccelerated = isHw,
                isSoftwareOnly = isSw,
                isAlias = isAlias,
                supportedTypes = info.supportedTypes.toList(),
            )
        }
        return DeviceInfoFormatter.buildCodecMatrix(descriptors)
    }

    private fun collectSensors(context: Context): List<HardwareSensorItem> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        return sm.getSensorList(Sensor.TYPE_ALL).map { sensor ->
            HardwareSensorItem(
                name = sensor.name.orEmpty().ifBlank { "Unnamed sensor" },
                vendor = sensor.vendor.orEmpty().ifBlank { "Unknown" },
                type = sensor.type,
                typeLabel = DeviceInfoFormatter.sensorLabelForType(sensor.type),
                powerMa = sensor.power,
                maxRange = sensor.maximumRange,
                isWakeUp = sensor.isWakeUpSensor,
            )
        }.sortedBy { it.typeLabel }
    }

    private fun readSysfsKhz(path: String): Long? {
        return try {
            val file = File(path)
            if (!file.exists() || !file.canRead()) return null
            DeviceInfoFormatter.parseCpuFreqKhz(file.readText())
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }
}
