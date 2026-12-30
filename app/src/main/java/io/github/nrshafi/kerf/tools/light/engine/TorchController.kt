package io.github.nrshafi.kerf.tools.light.engine

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class TorchState(
    val isAvailable: Boolean = false,
    val isOn: Boolean = false,
    val isBusyOrUnavailable: Boolean = false,
    val currentLevel: Int = 1,
    val maxLevel: Int = 1,
    val defaultLevel: Int = 1,
    val statusNotice: String? = null,
) {
    val supportsStrengthControl: Boolean
        get() = maxLevel > 1
}

/**
 * Hardware rear-LED controller using CameraManager without declaring android.permission.CAMERA.
 * Uses API 33+ turnOnTorchWithStrengthLevel when supported, with clean setTorchMode fallback.
 */
class TorchController(context: Context) {
    private val cameraManager: CameraManager? =
        context.applicationContext.getSystemService(CameraManager::class.java)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var flashCameraId: String? = null
    private var maxStrengthLevel: Int = 1
    private var defaultStrengthLevel: Int = 1
    private var callbackRegistered: Boolean = false

    private val _state = MutableStateFlow(TorchState())
    val state: StateFlow<TorchState> = _state.asStateFlow()

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId != flashCameraId) return
            _state.update {
                it.copy(
                    isOn = enabled,
                    isBusyOrUnavailable = false,
                    statusNotice = null,
                )
            }
        }

        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId != flashCameraId) return
            _state.update {
                it.copy(
                    isOn = false,
                    isBusyOrUnavailable = true,
                    statusNotice = "Flash busy by camera",
                )
            }
        }

        override fun onTorchStrengthLevelChanged(cameraId: String, newStrengthLevel: Int) {
            if (cameraId != flashCameraId) return
            _state.update {
                it.copy(currentLevel = newStrengthLevel.coerceIn(1, maxStrengthLevel))
            }
        }
    }

    init {
        discoverFlashCamera()
        registerCallbackIfNeeded()
    }

    fun refreshCapabilities() {
        discoverFlashCamera()
        registerCallbackIfNeeded()
    }

    fun setTorch(enabled: Boolean, requestedLevel: Int = _state.value.currentLevel): Boolean {
        val manager = cameraManager ?: run {
            _state.update { it.copy(isAvailable = false, statusNotice = "No camera flash hardware") }
            return false
        }
        val camId = flashCameraId ?: run {
            discoverFlashCamera()
            flashCameraId
        } ?: run {
            _state.update { it.copy(isAvailable = false, statusNotice = "No flash LED found") }
            return false
        }

        val clampedLevel = requestedLevel.coerceIn(1, maxStrengthLevel)
        return try {
            if (enabled) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1) {
                    manager.turnOnTorchWithStrengthLevel(camId, clampedLevel)
                } else {
                    manager.setTorchMode(camId, true)
                }
                _state.update {
                    it.copy(
                        isOn = true,
                        currentLevel = clampedLevel,
                        isBusyOrUnavailable = false,
                        statusNotice = null,
                    )
                }
            } else {
                manager.setTorchMode(camId, false)
                _state.update {
                    it.copy(
                        isOn = false,
                        isBusyOrUnavailable = false,
                        statusNotice = null,
                    )
                }
            }
            true
        } catch (_: CameraAccessException) {
            _state.update {
                it.copy(
                    isOn = false,
                    isBusyOrUnavailable = true,
                    statusNotice = "Flash busy by camera",
                )
            }
            false
        } catch (_: IllegalArgumentException) {
            _state.update {
                it.copy(
                    isOn = false,
                    statusNotice = "Flash control unsupported on this device",
                )
            }
            false
        } catch (_: SecurityException) {
            _state.update {
                it.copy(
                    isOn = false,
                    isBusyOrUnavailable = true,
                    statusNotice = "Flash temporarily unavailable",
                )
            }
            false
        }
    }

    fun setStrengthLevel(level: Int) {
        val clamped = level.coerceIn(1, maxStrengthLevel)
        _state.update { it.copy(currentLevel = clamped) }
        if (_state.value.isOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && maxStrengthLevel > 1) {
            setTorch(enabled = true, requestedLevel = clamped)
        }
    }

    fun toggle(savedDefaultStrength: Int): Boolean {
        val current = _state.value
        val targetLevel = if (savedDefaultStrength in 1..maxStrengthLevel) savedDefaultStrength else current.currentLevel
        return setTorch(enabled = !current.isOn, requestedLevel = targetLevel)
    }

    private fun discoverFlashCamera() {
        val manager = cameraManager ?: return
        try {
            var chosenId: String? = null
            var fallbackId: String? = null
            for (id in manager.cameraIdList) {
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                if (!hasFlash) continue
                if (fallbackId == null) fallbackId = id
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing == CameraCharacteristics.LENS_FACING_BACK) {
                    chosenId = id
                    break
                }
            }
            val finalId = chosenId ?: fallbackId
            flashCameraId = finalId
            if (finalId != null) {
                val chars = manager.getCameraCharacteristics(finalId)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    maxStrengthLevel = (chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1)
                        .coerceAtLeast(1)
                    defaultStrengthLevel = (chars.get(CameraCharacteristics.FLASH_INFO_STRENGTH_DEFAULT_LEVEL) ?: 1)
                        .coerceIn(1, maxStrengthLevel)
                } else {
                    maxStrengthLevel = 1
                    defaultStrengthLevel = 1
                }
                _state.update {
                    it.copy(
                        isAvailable = true,
                        maxLevel = maxStrengthLevel,
                        defaultLevel = defaultStrengthLevel,
                        currentLevel = it.currentLevel.coerceIn(1, maxStrengthLevel).let { lvl ->
                            if (lvl == 1 && defaultStrengthLevel > 1) defaultStrengthLevel else lvl
                        },
                    )
                }
            } else {
                _state.update {
                    it.copy(isAvailable = false, statusNotice = "No flash LED detected")
                }
            }
        } catch (_: CameraAccessException) {
            _state.update {
                it.copy(isBusyOrUnavailable = true, statusNotice = "Flash busy by camera")
            }
        } catch (_: RuntimeException) {
            _state.update {
                it.copy(isAvailable = false, statusNotice = "Flash hardware unavailable")
            }
        }
    }

    private fun registerCallbackIfNeeded() {
        if (callbackRegistered) return
        val manager = cameraManager ?: return
        try {
            manager.registerTorchCallback(torchCallback, mainHandler)
            callbackRegistered = true
        } catch (_: RuntimeException) {
            // Safe fallback if system camera service is unavailable.
        }
    }
}
