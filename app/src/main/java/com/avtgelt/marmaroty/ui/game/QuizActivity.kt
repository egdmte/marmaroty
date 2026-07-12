package com.avtgelt.marmaroty.ui.game

import android.animation.ObjectAnimator
import android.os.Bundle
import android.view.View
import com.google.android.material.button.MaterialButton
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.GameRepository
import com.avtgelt.marmaroty.data.QuizQuestions
import kotlinx.coroutines.launch

class QuizActivity : BaseActivity() {

    private val questions = QuizQuestions.getRandomQuestions(10)
    private var currentIndex = 0
    private var score = 0
    private var answered = false

    private lateinit var tvProgress: TextView
    private lateinit var tvQuestion: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var btnOptions: List<MaterialButton>
    private lateinit var tvExplanation: TextView
    private lateinit var cardExplanation: View
    private lateinit var btnNext: MaterialButton
    private lateinit var layoutResult: View
    private lateinit var tvResultScore: TextView
    private lateinit var tvResultMsg: TextView
    private lateinit var btnPlayAgain: MaterialButton

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_quiz)
        applyTopSystemBarPadding()

        tvProgress    = findViewById(R.id.tvProgress)
        tvQuestion    = findViewById(R.id.tvQuestion)
        progressBar   = findViewById(R.id.progressBar)
        tvExplanation = findViewById(R.id.tvExplanation)
        cardExplanation = findViewById(R.id.cardExplanation)
        btnNext       = findViewById(R.id.btnNext)
        layoutResult  = findViewById(R.id.layoutResult)
        tvResultScore = findViewById(R.id.tvResultScore)
        tvResultMsg   = findViewById(R.id.tvResultMsg)
        btnPlayAgain  = findViewById(R.id.btnPlayAgain)

        btnOptions = listOf(
            findViewById(R.id.btnOption0),
            findViewById(R.id.btnOption1),
            findViewById(R.id.btnOption2),
            findViewById(R.id.btnOption3)
        )

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }

        btnOptions.forEachIndexed { idx, btn ->
            btn.setOnClickListener { onOptionSelected(idx) }
        }

        btnNext.setOnClickListener {
            currentIndex++
            if (currentIndex < questions.size) showQuestion()
            else showResult()
        }

        btnPlayAgain.setOnClickListener {
            finish()
            startActivity(intent)
        }

        showQuestion()
    }

    private fun showQuestion() {
        answered = false
        val q = questions[currentIndex]

        tvProgress.text = getString(R.string.quiz_question_count_format, currentIndex + 1, questions.size)
        tvQuestion.text = q.text
        tvExplanation.visibility = View.GONE
        cardExplanation.visibility = View.GONE
        btnNext.visibility = View.GONE

        ObjectAnimator.ofInt(progressBar, "progress",
            progressBar.progress,
            ((currentIndex + 1) * 100) / questions.size
        ).setDuration(300).start()

        btnOptions.forEachIndexed { idx, btn ->
            btn.text = q.options[idx]
            btn.isEnabled = true
            btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.brand_primary)
                .also { btn.setTextColor(ContextCompat.getColor(this, android.R.color.white)) }
        }
    }

    private fun onOptionSelected(selectedIdx: Int) {
        if (answered) return
        answered = true
        val q = questions[currentIndex]

        btnOptions.forEachIndexed { idx, btn ->
            btn.isEnabled = false
            when {
                idx == q.correctIndex -> {
                    btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.text_positive)
                    btn.setTextColor(ContextCompat.getColor(this, android.R.color.white))
                }
                idx == selectedIdx -> {
                    btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.text_negative)
                    btn.setTextColor(ContextCompat.getColor(this, android.R.color.white))
                }
            }
        }

        if (selectedIdx == q.correctIndex) score++

        if (q.explanation.isNotBlank()) {
            tvExplanation.text = q.explanation
            cardExplanation.visibility = View.VISIBLE
        }

        btnNext.text = if (currentIndex < questions.size - 1)
            getString(R.string.quiz_next) else getString(R.string.quiz_finish)
        btnNext.visibility = View.VISIBLE
    }

    private fun showResult() {
        layoutResult.visibility = View.VISIBLE
        findViewById<View>(R.id.layoutGame).visibility = View.GONE

        val pct = score * 100 / questions.size
        tvResultScore.text = getString(R.string.quiz_score_format, score, questions.size)
        tvResultMsg.text = when {
            pct >= 90 -> getString(R.string.quiz_result_perfect)
            pct >= 70 -> getString(R.string.quiz_result_good)
            pct >= 50 -> getString(R.string.quiz_result_ok)
            else      -> getString(R.string.quiz_result_try_again)
        }

        lifecycleScope.launch {
            runCatching { GameRepository.saveQuizScore(score, questions.size) }
        }
    }
}





