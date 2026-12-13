package com.avtgelt.marmaroty.data

import android.content.Context

/**
 * Blood group + medical notes from the emergency setup.
 *
 * Lives in its own prefs file (not app_prefs) so backup_rules.xml and
 * data_extraction_rules.xml can keep health data out of Google backups
 * without also dropping every ordinary setting in app_prefs. Values written
 * by older versions into app_prefs are moved over on first access.
 */
class MedicalInfoStore(context: Context) {

    companion object {
        private const val PREF_NAME = "medical_prefs"
        private const val LEGACY_PREF_NAME = "app_prefs"
        private const val KEY_BLOOD_GROUP = "user_blood_group"
        private const val KEY_MEDICAL_NOTES = "user_medical_notes"
    }

    private val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
    private val legacyPrefs = context.getSharedPreferences(LEGACY_PREF_NAME, Context.MODE_PRIVATE)

    init {
        migrateFromAppPrefs()
    }

    val bloodGroup: String get() = prefs.getString(KEY_BLOOD_GROUP, "") ?: ""
    val medicalNotes: String get() = prefs.getString(KEY_MEDICAL_NOTES, "") ?: ""

    fun hasInfo(): Boolean = bloodGroup.isNotBlank() || medicalNotes.isNotBlank()

    fun save(bloodGroup: String, medicalNotes: String) {
        prefs.edit()
            .putString(KEY_BLOOD_GROUP, bloodGroup)
            .putString(KEY_MEDICAL_NOTES, medicalNotes)
            .apply()
    }

    private fun migrateFromAppPrefs() {
        if (!legacyPrefs.contains(KEY_BLOOD_GROUP) && !legacyPrefs.contains(KEY_MEDICAL_NOTES)) return

        // Don't let stale legacy values overwrite anything already saved here
        if (!prefs.contains(KEY_BLOOD_GROUP) && !prefs.contains(KEY_MEDICAL_NOTES)) {
            save(
                legacyPrefs.getString(KEY_BLOOD_GROUP, "") ?: "",
                legacyPrefs.getString(KEY_MEDICAL_NOTES, "") ?: ""
            )
        }
        legacyPrefs.edit()
            .remove(KEY_BLOOD_GROUP)
            .remove(KEY_MEDICAL_NOTES)
            .apply()
    }
}
