package com.avtgelt.marmaroty.ui.game

import android.os.Bundle
import android.view.View
import com.google.android.material.button.MaterialButton
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.GameRepository
import com.avtgelt.marmaroty.data.QuizQuestions
import kotlinx.coroutines.launch
import java.util.Calendar

class DailyChallengeActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_daily_challenge)
        applyTopSystemBarPadding()

        val dayOfYear = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        val question  = QuizQuestions.getDailyQuestion(dayOfYear)

        val tvDate        = findViewById<TextView>(R.id.tvDate)
        val tvQuestion    = findViewById<TextView>(R.id.tvQuestion)
        val btnOptions    = listOf<MaterialButton>(
            findViewById(R.id.btnOption0),
            findViewById(R.id.btnOption1),
            findViewById(R.id.btnOption2),
            findViewById(R.id.btnOption3)
        )
        val tvResult      = findViewById<TextView>(R.id.tvResult)
        val tvExplanation = findViewById<TextView>(R.id.tvExplanation)
        val cardExplanation = findViewById<View>(R.id.cardExplanation)
        val tvAlreadyDone = findViewById<View>(R.id.tvAlreadyDone)

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        // Tarihi göster
        val today = GameRepository.todayKey()
        tvDate.text = getString(R.string.daily_date_format, today)
        tvQuestion.text = question.text

        // Seçenekleri ayarla
        btnOptions.forEachIndexed { idx, btn ->
            btn.text = question.options[idx]
        }

        // Bugün zaten cevapladı mı?
        lifecycleScope.launch {
            val solved = runCatching { GameRepository.hasSolvedDailyToday() }.getOrDefault(false)
            if (solved) {
                btnOptions.forEach { it.isEnabled = false }
                tvAlreadyDone.visibility = View.VISIBLE
                // Doğru cevabı göster
                btnOptions[question.correctIndex].backgroundTintList =
                    ContextCompat.getColorStateList(this@DailyChallengeActivity, R.color.text_positive)
                if (question.explanation.isNotBlank()) {
                    tvExplanation.text = question.explanation
                    cardExplanation.visibility = View.VISIBLE
                }
            }
        }

        // Cevap seçildiğinde
        var answered = false
        btnOptions.forEachIndexed { selectedIdx, btn ->
            btn.setOnClickListener {
                if (answered) return@setOnClickListener
                answered = true

                val correct = selectedIdx == question.correctIndex

                btnOptions.forEach { it.isEnabled = false }
                btnOptions[question.correctIndex].backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.text_positive)

                if (!correct) {
                    btnOptions[selectedIdx].backgroundTintList =
                        ContextCompat.getColorStateList(this, R.color.text_negative)
                }

                tvResult.text = if (correct) getString(R.string.daily_correct) else getString(R.string.daily_wrong)
                tvResult.setTextColor(
                    ContextCompat.getColor(this,
                        if (correct) R.color.text_positive else R.color.text_negative)
                )
                tvResult.visibility = View.VISIBLE

                if (question.explanation.isNotBlank()) {
                    tvExplanation.text = question.explanation
                    cardExplanation.visibility = View.VISIBLE
                }

                lifecycleScope.launch {
                    runCatching { GameRepository.saveDailyResult(correct) }
                }
            }
        }
    }
}


