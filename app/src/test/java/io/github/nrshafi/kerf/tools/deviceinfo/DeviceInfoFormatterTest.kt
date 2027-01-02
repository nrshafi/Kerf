package io.github.nrshafi.kerf.tools.deviceinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceInfoFormatterTest {
    @Test
    fun parsesAndFormatsCpuFrequencies() {
        assertEquals(1_804_800L, DeviceInfoFormatter.parseCpuFreqKhz("1804800\n"))
        assertNull(DeviceInfoFormatter.parseCpuFreqKhz("0"))
        assertNull(DeviceInfoFormatter.parseCpuFreqKhz("-100"))
        assertNull(DeviceInfoFormatter.parseCpuFreqKhz("denied"))
        assertNull(DeviceInfoFormatter.parseCpuFreqKhz(null))

        assertEquals("1.80 GHz", DeviceInfoFormatter.formatFreqKhz(1_804_800L))
        assertEquals("850 MHz", DeviceInfoFormatter.formatFreqKhz(850_000L))
        assertEquals("Unavailable", DeviceInfoFormatter.formatFreqKhz(null))
    }

    @Test
    fun formatsBatteryMetricsSafely() {
        assertEquals("34.5 °C", DeviceInfoFormatter.formatBatteryTempTenths(345))
        assertEquals("N/A", DeviceInfoFormatter.formatBatteryTempTenths(Int.MIN_VALUE))
        assertEquals("+450.5 mA", DeviceInfoFormatter.formatBatteryCurrentMicroAmps(450_500))
        assertEquals("-120.0 mA", DeviceInfoFormatter.formatBatteryCurrentMicroAmps(-120_000))
        assertEquals("0.0 mA", DeviceInfoFormatter.formatBatteryCurrentMicroAmps(0))
        assertEquals("N/A", DeviceInfoFormatter.formatBatteryCurrentMicroAmps(Int.MIN_VALUE))
        assertEquals("4500 mAh", DeviceInfoFormatter.formatChargeCounterMicroAh(4_500_000))
        assertEquals("N/A", DeviceInfoFormatter.formatChargeCounterMicroAh(0))
        assertEquals("N/A", DeviceInfoFormatter.formatChargeCounterMicroAh(Int.MIN_VALUE))
    }

    @Test
    fun mapsHdrTypesAndRefreshRates() {
        assertEquals("Dolby Vision", DeviceInfoFormatter.mapHdrType(1))
        assertEquals("HDR10", DeviceInfoFormatter.mapHdrType(2))
        assertEquals("HLG", DeviceInfoFormatter.mapHdrType(3))
        assertEquals("HDR10+", DeviceInfoFormatter.mapHdrType(4))
        assertEquals("HDR (9)", DeviceInfoFormatter.mapHdrType(9))

        assertEquals("120 Hz", DeviceInfoFormatter.formatRefreshRateHz(120.01f))
        assertEquals("59.94 Hz", DeviceInfoFormatter.formatRefreshRateHz(59.94f))
        assertEquals("N/A", DeviceInfoFormatter.formatRefreshRateHz(Float.NaN))
    }

    @Test
    fun buildsCodecMatrixSkippingAliases() {
        val matrix = DeviceInfoFormatter.buildCodecMatrix(
            listOf(
                RawCodecDescriptor("c2.qti.avc.decoder", false, true, false, false, listOf("video/avc")),
                RawCodecDescriptor("c2.android.avc.decoder", false, false, true, false, listOf("video/avc")),
                RawCodecDescriptor("c2.qti.avc.encoder", true, true, false, false, listOf("video/avc")),
                RawCodecDescriptor("OMX.qti.avc.alias", true, true, false, true, listOf("video/avc")),
                RawCodecDescriptor("c2.android.av1.decoder", false, false, true, false, listOf("video/av01")),
                RawCodecDescriptor("c2.android.opus.decoder", false, false, true, false, listOf("audio/opus")),
            ),
        )
        assertEquals(6, matrix.size)

        val h264 = matrix.first { it.name == "H.264" }
        assertTrue(h264.hasHwDecoder)
        assertTrue(h264.hasSwDecoder)
        assertTrue(h264.hasHwEncoder)
        assertFalse(h264.hasSwEncoder)
        assertFalse(h264.codecNames.contains("OMX.qti.avc.alias"))

        val av1 = matrix.first { it.name == "AV1" }
        assertFalse(av1.hasHwDecoder)
        assertTrue(av1.hasSwDecoder)
        assertFalse(av1.hasHwEncoder)
        assertFalse(av1.hasSwEncoder)

        val hevc = matrix.first { it.name == "HEVC" }
        assertEquals("None", DeviceInfoFormatter.formatCodecSummaryLabel(hevc.hasHwDecoder, hevc.hasSwDecoder))
    }

    @Test
    fun formatsPlainTextHardwareReport() {
        val snapshot = DeviceInfoSnapshot(
            os = DeviceOsSummary("Google", "Pixel 9", "tokay", "16", 36, "2026-12-05", "6.1.0"),
            soc = SocCpuInfo("Google", "Tensor G4", "tokay", "tokay", listOf("arm64-v8a"), 8, "aarch64", emptyList(), true),
            memory = MemoryStorageInfo(12_000_000_000L, 4_000_000_000L, 8_000_000_000L, false, 200_000_000L, 256_000_000_000L, 100_000_000_000L, 156_000_000_000L),
            display = DisplayHardwareInfo(1080, 2424, 412, 924, 420, 120f, listOf(120f, 60f), listOf("HDR10", "HDR10+"), true),
            codecs = DeviceInfoFormatter.buildCodecMatrix(emptyList()),
            sensors = listOf(HardwareSensorItem("Accel", "Bosch", 1, "Accelerometer", 0.15f, 16f, false)),
        )
        val battery = BatteryLiveInfo(84, "Discharging", "Battery", "Good", "Li-ion", 312, 4120, -250_000, 4_100_000)
        val report = DeviceInfoFormatter.formatPlainTextReport(snapshot, battery)

        assertTrue(report.contains("Kerf Device & Hardware Report"))
        assertTrue(report.contains("Tensor G4"))
        assertTrue(report.contains("Restricted by SELinux/sysfs"))
        assertTrue(report.contains("31.2 °C"))
        assertTrue(report.contains("-250.0 mA"))
        assertTrue(report.contains("HDR10, HDR10+"))
        assertTrue(report.contains("H.264 (video/avc)"))
    }
}
