package io.github.nrshafi.kerf.shell

import android.app.Application
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

class KerfApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    private var appScope: CoroutineScope? = null

    override fun onCreate() {
        super.onCreate()
        val crashLogStore = CrashLogStore(File(filesDir, "crash_logs"))
        installCrashHandler(crashLogStore)
        val container = AppContainer(this, crashLogStore)
        appContainer = container
        val scope = CoroutineScope(SupervisorJob() + container.dispatchers.io)
        appScope = scope
        scope.launch {
            container.preferencesRepository.preferencesFlow.collect { prefs ->
                container.exclusionRegistry.update(prefs.excludedFolderPaths)
            }
        }
    }

    private fun installCrashHandler(crashLogStore: CrashLogStore) {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            crashLogStore.recordCrash(thread.name, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
