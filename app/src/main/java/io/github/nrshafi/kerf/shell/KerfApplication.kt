package io.github.nrshafi.kerf.shell

import android.app.Application
import io.github.nrshafi.kerf.core.storage.CrashLogStore
import java.io.File

class KerfApplication : Application() {
    lateinit var appContainer: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        val crashLogStore = CrashLogStore(File(filesDir, "crash_logs"))
        installCrashHandler(crashLogStore)
        appContainer = AppContainer(this, crashLogStore)
    }

    private fun installCrashHandler(crashLogStore: CrashLogStore) {
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            crashLogStore.recordCrash(thread.name, throwable)
            previousHandler?.uncaughtException(thread, throwable)
        }
    }
}
