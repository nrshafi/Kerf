package io.github.nrshafi.kerf.tools.deviceinfo

data class DeviceOsSummary(
    val manufacturer: String,
    val model: String,
    val device: String,
    val androidRelease: String,
    val sdkInt: Int,
    val securityPatch: String,
    val kernelVersion: String,
)

data class CpuCoreFreq(
    val coreIndex: Int,
    val minKhz: Long?,
    val maxKhz: Long?,
    val curKhz: Long?,
)

data class SocCpuInfo(
    val socManufacturer: String,
    val socModel: String,
    val hardware: String,
    val board: String,
    val supportedAbis: List<String>,
    val coreCount: Int,
    val arch: String,
    val cores: List<CpuCoreFreq>,
    val sysfsRestricted: Boolean,
)

data class MemoryStorageInfo(
    val totalRamBytes: Long,
    val availRamBytes: Long,
    val usedRamBytes: Long,
    val lowMemory: Boolean,
    val ramThresholdBytes: Long,
    val internalTotalBytes: Long,
    val internalUsedBytes: Long,
    val internalFreeBytes: Long,
)

data class BatteryLiveInfo(
    val levelPercent: Int = -1,
    val statusLabel: String = "Unknown",
    val sourceLabel: String = "None",
    val healthLabel: String = "Unknown",
    val technology: String = "Unknown",
    val temperatureTenthsC: Int = Int.MIN_VALUE,
    val voltageMv: Int = -1,
    val currentNowMicroAmps: Int = Int.MIN_VALUE,
    val chargeCounterMicroAh: Int = Int.MIN_VALUE,
)

data class DisplayHardwareInfo(
    val widthPx: Int,
    val heightPx: Int,
    val widthDp: Int,
    val heightDp: Int,
    val densityDpi: Int,
    val activeRefreshHz: Float,
    val supportedRefreshRatesHz: List<Float>,
    val hdrTypes: List<String>,
    val isWideColorGamut: Boolean,
)

data class HardwareSensorItem(
    val name: String,
    val vendor: String,
    val type: Int,
    val typeLabel: String,
    val powerMa: Float,
    val maxRange: Float,
    val isWakeUp: Boolean,
)

data class LiveSensorReading(
    val type: Int,
    val label: String,
    val formattedValue: String,
    val unit: String,
)

data class CodecFamilyStatus(
    val name: String,
    val mimeType: String,
    val hasHwDecoder: Boolean,
    val hasSwDecoder: Boolean,
    val hasHwEncoder: Boolean,
    val hasSwEncoder: Boolean,
    val codecNames: List<String>,
)

data class DeviceInfoSnapshot(
    val os: DeviceOsSummary,
    val soc: SocCpuInfo,
    val memory: MemoryStorageInfo,
    val display: DisplayHardwareInfo,
    val codecs: List<CodecFamilyStatus>,
    val sensors: List<HardwareSensorItem>,
)

enum class DeviceInfoSection(val label: String) {
    ALL("All"),
    SOC("SoC & CPU"),
    MEMORY("Memory"),
    BATTERY("Battery"),
    DISPLAY("Display"),
    CODECS("Codecs"),
    SENSORS("Sensors"),
}

data class DeviceInfoUiState(
    val isLoading: Boolean = true,
    val snapshot: DeviceInfoSnapshot? = null,
    val battery: BatteryLiveInfo = BatteryLiveInfo(),
    val selectedSection: DeviceInfoSection = DeviceInfoSection.ALL,
    val sensorMonitorExpanded: Boolean = false,
    val liveSensorReadings: Map<Int, LiveSensorReading> = emptyMap(),
    val statusMessage: String? = null,
)
