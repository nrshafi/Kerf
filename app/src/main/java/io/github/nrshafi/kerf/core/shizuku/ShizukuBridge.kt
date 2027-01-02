package io.github.nrshafi.kerf.core.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import io.github.nrshafi.kerf.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import rikka.shizuku.Shizuku

class ShizukuBridge(
    private val context: Context,
) {
    private val _state = MutableStateFlow(computeState())
    val state: StateFlow<ShizukuState> = _state.asStateFlow()

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refresh() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refresh() }
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, _ ->
        if (requestCode == REQUEST_CODE_SHIZUKU) {
            refresh()
        }
    }

    init {
        try {
            Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
        } catch (_: RuntimeException) {
            // Binder listener registration fails gracefully when Shizuku isn't active.
        }
    }

    fun refresh() {
        _state.value = computeState()
    }

    fun requestPermission() {
        try {
            if (!Shizuku.pingBinder()) {
                refresh()
                return
            }
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refresh()
                return
            }
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
        } catch (_: RuntimeException) {
            refresh()
        }
    }

    fun openShizukuApp(launchContext: Context): Boolean {
        val intent = launchContext.packageManager.getLaunchIntentForPackage(SHIZUKU_PACKAGE)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ?: return false
        return try {
            launchContext.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun <T> withUserService(block: (ICacheCleanerService) -> T): Result<T> {
        val current = computeState()
        _state.value = current
        if (current !is ShizukuState.Ready) {
            return Result.failure(IllegalStateException("Shizuku is not ready: ${current.shortLabel}"))
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, CacheCleanerUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("kerf_cache_cleaner")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val deferred = CompletableDeferred<ICacheCleanerService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val svc = binder?.let { ICacheCleanerService.Stub.asInterface(it) }
                if (svc != null && !deferred.isCompleted) {
                    deferred.complete(svc)
                } else if (!deferred.isCompleted) {
                    deferred.completeExceptionally(IllegalStateException("Null IBinder from Shizuku UserService"))
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(IllegalStateException("Shizuku UserService disconnected"))
                }
            }
        }

        var didBind = false
        return try {
            withContext(Dispatchers.Main.immediate) {
                Shizuku.bindUserService(args, connection)
                didBind = true
            }
            val service = withTimeout(BIND_TIMEOUT_MS) { deferred.await() }
            val result = withContext(Dispatchers.IO) {
                block(service)
            }
            Result.success(result)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (ex: Exception) {
            Result.failure(ex)
        } finally {
            if (didBind) {
                try {
                    withContext(Dispatchers.Main.immediate) {
                        Shizuku.unbindUserService(args, connection, true)
                    }
                } catch (_: RuntimeException) {
                    // Ignore disconnect race on unbind.
                }
            }
        }
    }

    suspend fun captureBackdropScreenshot(outputPath: String): Boolean =
        withUserService { it.captureScreenshot(outputPath) == 0 }.getOrDefault(false)

    suspend fun bringHostAppToFront(): Boolean =
        withUserService { it.bringHostAppToFront() == 0 }.getOrDefault(false)

    suspend fun openInputSession(): Result<ShizukuInputSession> {
        val current = computeState()
        _state.value = current
        if (current !is ShizukuState.Ready) {
            return Result.failure(IllegalStateException("Shizuku is not ready: ${current.shortLabel}"))
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, CacheCleanerUserService::class.java.name),
        )
            .daemon(false)
            .processNameSuffix("kerf_input_injector")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val deferred = CompletableDeferred<ICacheCleanerService>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val svc = binder?.let { ICacheCleanerService.Stub.asInterface(it) }
                if (svc != null && !deferred.isCompleted) {
                    deferred.complete(svc)
                } else if (!deferred.isCompleted) {
                    deferred.completeExceptionally(IllegalStateException("Null IBinder from Shizuku UserService"))
                }
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) {
                    deferred.completeExceptionally(IllegalStateException("Shizuku UserService disconnected"))
                }
            }
        }

        return try {
            withContext(Dispatchers.Main.immediate) {
                Shizuku.bindUserService(args, connection)
            }
            val service = withTimeout(BIND_TIMEOUT_MS) { deferred.await() }
            Result.success(ShizukuInputSession(args = args, connection = connection, service = service))
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            try {
                withContext(Dispatchers.Main.immediate) {
                    Shizuku.unbindUserService(args, connection, true)
                }
            } catch (_: RuntimeException) {
                // Ignore unbind race.
            }
            throw cancelled
        } catch (ex: Exception) {
            try {
                withContext(Dispatchers.Main.immediate) {
                    Shizuku.unbindUserService(args, connection, true)
                }
            } catch (_: RuntimeException) {
                // Ignore unbind race.
            }
            Result.failure(ex)
        }
    }

    private fun computeState(): ShizukuState {
        val installed = isShizukuInstalled()
        val binderAlive = try {
            Shizuku.pingBinder()
        } catch (_: RuntimeException) {
            false
        }
        if (!binderAlive) {
            return if (installed) ShizukuState.NotRunning else ShizukuState.NotInstalled
        }
        return try {
            val version = Shizuku.getVersion()
            if (version < MIN_SUPPORTED_SHIZUKU_VERSION) {
                return ShizukuState.Outdated(version)
            }
            val granted = Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                ShizukuState.PermissionRequired
            } else {
                ShizukuState.Ready(uid = Shizuku.getUid(), version = version)
            }
        } catch (_: RuntimeException) {
            if (installed) ShizukuState.NotRunning else ShizukuState.NotInstalled
        }
    }

    private fun isShizukuInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    companion object {
        const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
        private const val MIN_SUPPORTED_SHIZUKU_VERSION = 11
        private const val REQUEST_CODE_SHIZUKU = 5109
        private const val BIND_TIMEOUT_MS = 10_000L
    }
}

class ShizukuInputSession(
    private val args: Shizuku.UserServiceArgs,
    private val connection: ServiceConnection,
    private val service: ICacheCleanerService,
) {
    suspend fun tap(x: Int, y: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            service.injectInputTap(x, y) == 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            service.injectInputSwipe(x1, y1, x2, y2, durationMs) == 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun keyEvent(keyCode: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            service.injectInputKeyEvent(keyCode) == 0
        } catch (_: Exception) {
            false
        }
    }

    suspend fun close() {
        try {
            withContext(Dispatchers.Main.immediate) {
                Shizuku.unbindUserService(args, connection, true)
            }
        } catch (_: RuntimeException) {
            // Ignore unbind race.
        }
    }
}
