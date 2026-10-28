package com.avtgelt.marmaroty.ui.automation

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.avtgelt.marmaroty.data.automation.AutomationRepository
import com.avtgelt.marmaroty.ui.theme.MarmarotyTheme

class AutomationActivity : ComponentActivity() {

    private lateinit var repository: AutomationRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = AutomationRepository.getInstance(applicationContext)
        // Named on the redesigned Automations tab: go straight to the builder
        val presetName = intent.getStringExtra(EXTRA_RULE_NAME)?.takeIf { it.isNotBlank() }

        setContent {
            MarmarotyTheme {
                AutomationNavGraph(
                    presetName = presetName,
                    onFinish = { finish() },
                    onRuleSaved = { rule ->
                        repository.addOrUpdateRule(rule)
                        Toast.makeText(this, "Otomasyon kaydedildi: ${rule.name}", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                )
            }
        }
    }

    companion object {
        private const val EXTRA_RULE_NAME = "rule_name"

        fun start(context: Context, ruleName: String? = null) {
            val intent = Intent(context, AutomationActivity::class.java)
                .putExtra(EXTRA_RULE_NAME, ruleName)
            context.startActivity(intent)
        }
    }
}

private enum class AutomationScreenState {
    INTRO,
    BUILDER
}

@Composable
fun AutomationNavGraph(
    presetName: String? = null,
    onFinish: () -> Unit,
    onRuleSaved: (com.avtgelt.marmaroty.data.automation.AutomationRule) -> Unit
) {
    var screenState by remember {
        mutableStateOf(if (presetName != null) AutomationScreenState.BUILDER else AutomationScreenState.INTRO)
    }
    var currentRuleName by remember { mutableStateOf(presetName ?: "Benim ilk otomasyonum") }

    when (screenState) {
        AutomationScreenState.INTRO -> {
            AutomationIntroScreen(
                onNext = { name ->
                    currentRuleName = name
                    screenState = AutomationScreenState.BUILDER
                },
                onSettingsClick = { /* Settings action */ },
                onProfileClick = { /* Profile action */ }
            )
        }
        AutomationScreenState.BUILDER -> {
            AutomationBuilderScreen(
                initialRuleName = currentRuleName,
                // Opened from the Automations tab: back returns to its name page
                onBack = { if (presetName != null) onFinish() else screenState = AutomationScreenState.INTRO },
                onSaveRule = { rule ->
                    onRuleSaved(rule)
                }
            )
        }
    }
}
