package com.avtgelt.marmaroty.data.automation

import android.content.Context
import com.avtgelt.marmaroty.data.sync.CloudSync
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class AutomationRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = Gson()

    private val _rules = MutableStateFlow<List<AutomationRule>>(emptyList())
    val rules: StateFlow<List<AutomationRule>> = _rules.asStateFlow()

    init {
        loadRules()
    }

    private fun loadRules() {
        val json = prefs.getString(KEY_RULES, null)
        if (!json.isNullOrEmpty()) {
            try {
                val type = object : TypeToken<List<AutomationRule>>() {}.type
                val savedList: List<AutomationRule> = gson.fromJson(json, type) ?: emptyList()
                _rules.value = savedList
            } catch (e: Exception) {
                _rules.value = emptyList()
            }
        } else {
            _rules.value = emptyList()
        }
    }

    private fun saveRules(list: List<AutomationRule>) {
        _rules.value = list
        prefs.edit().putString(KEY_RULES, gson.toJson(list)).apply()
        CloudSync.requestSync(appContext)
    }

    fun addOrUpdateRule(rule: AutomationRule) {
        val current = _rules.value.toMutableList()
        val index = current.indexOfFirst { it.id == rule.id }
        if (index >= 0) {
            current[index] = rule
        } else {
            current.add(0, rule)
        }
        saveRules(current)
    }

    fun deleteRule(id: String) {
        val updated = _rules.value.filterNot { it.id == id }
        saveRules(updated)
    }

    fun toggleRule(id: String, enabled: Boolean) {
        val updated = _rules.value.map {
            if (it.id == id) it.copy(isEnabled = enabled) else it
        }
        saveRules(updated)
    }

    companion object {
        private const val PREFS_NAME = "marmaroty_automations_pref"
        private const val KEY_RULES = "saved_automation_rules"

        @Volatile
        private var INSTANCE: AutomationRepository? = null

        fun getInstance(context: Context): AutomationRepository {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AutomationRepository(context).also { INSTANCE = it }
            }
        }
    }
}
