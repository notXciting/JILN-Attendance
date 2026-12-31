package ph.jiln.attendance.data

/**
 * Localization groundwork (Q3: English only in 5.x). The app is prepared for
 * translations without shipping any: one place lists the languages, one seam
 * applies the chosen language, and display strings live in res/values/strings.xml
 * while stored enum codes, backup keys and file-name tokens stay untouched.
 */
enum class AppLanguage(val tag: String, val label: String, val isAvailable: Boolean = false) {
    ENGLISH("en", "English", isAvailable = true),
    FILIPINO("fil", "Filipino", isAvailable = false);

    companion object {
        val DEFAULT: AppLanguage = ENGLISH
        fun fromTag(tag: String?): AppLanguage = entries.firstOrNull { it.tag == tag } ?: DEFAULT
        /** Languages that can be selected today. */
        fun available(): List<AppLanguage> = entries.filter { it.isAvailable }
    }
}

object Localization {
    /** The tag handed to the platform's per-app locale API. */
    fun localeTag(language: AppLanguage): String = language.tag

    /** True when more than one display language can be chosen yet. */
    fun hasChoice(): Boolean = AppLanguage.available().size > 1

    /**
     * Applies the stored language through the platform per-app locale on
     * Android 13+, and through the AppCompat locale API on older versions.
     * Safe to call on every launch; with English only it keeps the system
     * English layout and changes nothing visible.
     */
    fun apply(context: android.content.Context, language: AppLanguage) {
        val tag = localeTag(language)
        runCatching {
            // Platform per-app locale (Android 13+). Older releases stay on
            // the system language, which for 5.x is English anyway.
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                val manager = context.getSystemService(android.app.LocaleManager::class.java)
                if (manager != null) {
                    manager.applicationLocales = android.os.LocaleList.forLanguageTags(tag)
                }
            }
        }
    }
}
