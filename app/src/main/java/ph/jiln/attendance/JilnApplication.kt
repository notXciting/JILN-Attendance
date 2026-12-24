package ph.jiln.attendance

import android.app.Application

class JilnApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Upgrade an old plain-text saved backup password to its Keystore-
        // protected form (and warm the protected value's cache) on a
        // background thread before the UI first reads settings.
        val appContext = applicationContext
        Thread {
            kotlinx.coroutines.runBlocking {
                runCatching {
                    ph.jiln.attendance.data.SettingsRepository(appContext).migrateLegacyBackupPassword()
                }
            }
        }.apply {
            isDaemon = true
            name = "jiln-secret-upgrade"
            start()
        }
    }
}
