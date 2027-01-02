package io.github.nrshafi.kerf.tools.deviceinfo

import android.hardware.Sensor
import io.github.nrshafi.kerf.core.storage.ByteFormatter
import java.util.Locale

data class RawCodecDescriptor(
    val name: String,
    val isEncoder: Boolean,
    val isHardwareAccelerated: Boolean,
    val isSoftwareOnly: Boolean,
    val isAlias: Boolean,
    val supportedTypes: List<String>,
)

data class TargetCodecFamily(
    val name: String,
    val mimeType: String,
)

object DeviceInfoFormatter {
    val TARGET_CODEC_FAMILIES: List<TargetCodecFamily> = listOf(
        TargetCodecFamily(name = "H.264", mimeType = "video/avc"),
        TargetCodecFamily(name = "HEVC", mimeType = "video/hevc"),
        TargetCodecFamily(name = "VP9", mimeType = "video/x-vnd.on2.vp9"),
        TargetCodecFamily(name = "AV1", mimeType = "video/av01"),
        TargetCodecFamily(name = "AAC", mimeType = "audio/mp4a-latm"),
        TargetCodecFamily(name = "Opus", mimeType = "audio/opus"),
    )

    fun parseCpuFreqKhz(raw: String?): Long? {
        val cleaned = raw?.trim().orEmpty()
        if (cleaned.isEmpty()) return null
        val value = cleaned.toLongOrNull() ?: return null
        return if (value > 0L) value else null
    }

    fun formatFreqKhz(khz: Long?): String {
        if (khz == null || khz <= 0L) return "Unavailable"
        return if (khz >= 1_000_000L) {
            String.format(Locale.US, "%.2f GHz", khz / 1_000_000.0)
        } else {
            val mhz = khz / 1_000L
            "$mhz MHz"
        }
    }

    fun formatBatteryTempTenths(tenthsC: Int): String {
        if (tenthsC == Int.MIN_VALUE || tenthsC <= -1_000 || tenthsC >= 2_000) return "N/A"
        return String.format(Locale.US, "%.1f °C", tenthsC / 10.0)
    }

    fun formatBatteryCurrentMicroAmps(microAmps: Int): String {
        if (microAmps == Int.MIN_VALUE) return "N/A"
        if (microAmps == 0) return "0.0 mA"
        return String.format(Locale.US, "%+.1f mA", microAmps / 1_000.0)
    }

    fun formatChargeCounterMicroAh(microAh: Int): String {
        if (microAh == Int.MIN_VALUE || microAh <= 0) return "N/A"
        return "${microAh / 1_000} mAh"
    }

    fun formatRefreshRateHz(hz: Float): String {
        if (!hz.isFinite() || hz <= 0f) return "N/A"
        val rounded = Math.round(hz)
        return if (kotlin.math.abs(hz - rounded) < 0.05f) {
            "$rounded Hz"
        } else {
            String.format(Locale.US, "%.2f Hz", hz)
        }
    }

    fun mapHdrType(type: Int): String = when (type) {
        1 -> "Dolby Vision"
        2 -> "HDR10"
        3 -> "HLG"
        4 -> "HDR10+"
        else -> "HDR ($type)"
    }

    fun buildCodecMatrix(codecs: List<RawCodecDescriptor>): List<CodecFamilyStatus> {
        val realCodecs = codecs.filterNot { it.isAlias }
        return TARGET_CODEC_FAMILIES.map { family ->
            var hwDec = false
            var swDec = false
            var hwEnc = false
            var swEnc = false
            val names = mutableListOf<String>()

            for (codec in realCodecs) {
                val supports = codec.supportedTypes.any { it.equals(family.mimeType, ignoreCase = true) }
                if (!supports) continue
                names.add(codec.name)
                val isSw = codec.isSoftwareOnly || !codec.isHardwareAccelerated
                if (codec.isEncoder) {
                    if (codec.isHardwareAccelerated) hwEnc = true else if (isSw) swEnc = true
                } else {
                    if (codec.isHardwareAccelerated) hwDec = true else if (isSw) swDec = true
                }
            }

            CodecFamilyStatus(
                name = family.name,
                mimeType = family.mimeType,
                hasHwDecoder = hwDec,
                hasSwDecoder = swDec,
                hasHwEncoder = hwEnc,
                hasSwEncoder = swEnc,
                codecNames = names.distinct().sorted(),
            )
        }
    }

    fun formatSensorValues(type: Int, values: FloatArray): String {
        if (values.isEmpty()) return "—"
        return when (type) {
            Sensor.TYPE_ACCELEROMETER,
            Sensor.TYPE_GYROSCOPE,
            Sensor.TYPE_MAGNETIC_FIELD,
            -> {
                val x = values.getOrElse(0) { 0f }
                val y = values.getOrElse(1) { 0f }
                val z = values.getOrElse(2) { 0f }
                String.format(Locale.US, "X %.2f  Y %.2f  Z %.2f", x, y, z)
            }
            Sensor.TYPE_LIGHT -> String.format(Locale.US, "%.1f", values[0])
            Sensor.TYPE_PROXIMITY -> String.format(Locale.US, "%.1f", values[0])
            Sensor.TYPE_PRESSURE -> String.format(Locale.US, "%.2f", values[0])
            else -> values.take(3).joinToString("  ") { String.format(Locale.US, "%.2f", it) }
        }
    }

    fun sensorUnitForType(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "m/s²"
        Sensor.TYPE_GYROSCOPE -> "rad/s"
        Sensor.TYPE_MAGNETIC_FIELD -> "µT"
        Sensor.TYPE_LIGHT -> "lx"
        Sensor.TYPE_PROXIMITY -> "cm"
        Sensor.TYPE_PRESSURE -> "hPa"
        else -> ""
    }

    fun sensorLabelForType(type: Int): String = when (type) {
        Sensor.TYPE_ACCELEROMETER -> "Accelerometer"
        Sensor.TYPE_GYROSCOPE -> "Gyroscope"
        Sensor.TYPE_MAGNETIC_FIELD -> "Magnetometer"
        Sensor.TYPE_LIGHT -> "Ambient light"
        Sensor.TYPE_PROXIMITY -> "Proximity"
        Sensor.TYPE_PRESSURE -> "Barometer"
        Sensor.TYPE_GRAVITY -> "Gravity"
        Sensor.TYPE_LINEAR_ACCELERATION -> "Linear acceleration"
        Sensor.TYPE_ROTATION_VECTOR -> "Rotation vector"
        Sensor.TYPE_STEP_COUNTER -> "Step counter"
        Sensor.TYPE_STEP_DETECTOR -> "Step detector"
        Sensor.TYPE_AMBIENT_TEMPERATURE -> "Ambient temp"
        Sensor.TYPE_RELATIVE_HUMIDITY -> "Humidity"
        else -> "Sensor ($type)"
    }

    fun formatCodecSummaryLabel(hasHw: Boolean, hasSw: Boolean): String = when {
        hasHw && hasSw -> "HW + SW"
        hasHw -> "HW"
        hasSw -> "SW"
        else -> "None"
    }

    fun formatPlainTextReport(snapshot: DeviceInfoSnapshot, battery: BatteryLiveInfo): String = buildString {
        appendLine("Kerf Device & Hardware Report")
        appendLine("==============================")
        appendLine()
        appendLine("[Device & OS]")
        appendLine("Model: ${snapshot.os.manufacturer} ${snapshot.os.model} (${snapshot.os.device})")
        appendLine("Android: ${snapshot.os.androidRelease} (API ${snapshot.os.sdkInt})")
        if (snapshot.os.securityPatch.isNotBlank()) {
            appendLine("Security patch: ${snapshot.os.securityPatch}")
        }
        appendLine("Kernel: ${snapshot.os.kernelVersion}")
        appendLine()
        appendLine("[SoC & CPU]")
        appendLine("SoC: ${snapshot.soc.socManufacturer} ${snapshot.soc.socModel}".trim())
        appendLine("Hardware / Board: ${snapshot.soc.hardware} / ${snapshot.soc.board}")
        appendLine("ABIs: ${snapshot.soc.supportedAbis.joinToString(", ")}")
        appendLine("Cores: ${snapshot.soc.coreCount} (${snapshot.soc.arch})")
        if (snapshot.soc.sysfsRestricted) {
            appendLine("Core clocks: Restricted by SELinux/sysfs")
        } else {
            snapshot.soc.cores.forEach { core ->
                appendLine(
                    "  cpu${core.coreIndex}: cur=${formatFreqKhz(core.curKhz)}, " +
                        "min=${formatFreqKhz(core.minKhz)}, max=${formatFreqKhz(core.maxKhz)}",
                )
            }
        }
        appendLine()
        appendLine("[Memory & Storage]")
        appendLine(
            "RAM: ${ByteFormatter.formatDecimal(snapshot.memory.usedRamBytes)} used / " +
                "${ByteFormatter.formatDecimal(snapshot.memory.totalRamBytes)} total " +
                "(${ByteFormatter.formatDecimal(snapshot.memory.availRamBytes)} avail, lowMem=${snapshot.memory.lowMemory})",
        )
        appendLine(
            "Internal storage: ${ByteFormatter.formatDecimal(snapshot.memory.internalUsedBytes)} used / " +
                "${ByteFormatter.formatDecimal(snapshot.memory.internalTotalBytes)} total " +
                "(${ByteFormatter.formatDecimal(snapshot.memory.internalFreeBytes)} free)",
        )
        appendLine()
        appendLine("[Battery]")
        appendLine("Level: ${if (battery.levelPercent >= 0) "${battery.levelPercent}%" else "N/A"} (${battery.statusLabel}, ${battery.sourceLabel})")
        appendLine("Health: ${battery.healthLabel} | Tech: ${battery.technology}")
        appendLine("Temp: ${formatBatteryTempTenths(battery.temperatureTenthsC)} | Voltage: ${if (battery.voltageMv > 0) "${battery.voltageMv} mV" else "N/A"}")
        appendLine("Current: ${formatBatteryCurrentMicroAmps(battery.currentNowMicroAmps)} | Charge counter: ${formatChargeCounterMicroAh(battery.chargeCounterMicroAh)}")
        appendLine()
        appendLine("[Display]")
        appendLine("Resolution: ${snapshot.display.widthPx}x${snapshot.display.heightPx} px (${snapshot.display.widthDp}x${snapshot.display.heightDp} dp, ${snapshot.display.densityDpi} dpi)")
        val rates = snapshot.display.supportedRefreshRatesHz.joinToString(", ") { formatRefreshRateHz(it) }
        appendLine("Refresh rate: ${formatRefreshRateHz(snapshot.display.activeRefreshHz)} (supported: $rates)")
        appendLine("HDR: ${if (snapshot.display.hdrTypes.isEmpty()) "None" else snapshot.display.hdrTypes.joinToString(", ")}")
        appendLine("Wide color gamut: ${if (snapshot.display.isWideColorGamut) "Yes" else "No"}")
        appendLine()
        appendLine("[Media Codecs]")
        snapshot.codecs.forEach { codec ->
            val dec = formatCodecSummaryLabel(codec.hasHwDecoder, codec.hasSwDecoder)
            val enc = formatCodecSummaryLabel(codec.hasHwEncoder, codec.hasSwEncoder)
            appendLine("${codec.name} (${codec.mimeType}): dec=$dec, enc=$enc")
        }
        appendLine()
        appendLine("[Sensors (${snapshot.sensors.size})]")
        snapshot.sensors.forEach { s ->
            appendLine("- ${s.name} (${s.typeLabel}) · ${s.vendor} · ${String.format(Locale.US, "%.2f", s.powerMa)} mA")
        }
    }.trimEnd()
}
