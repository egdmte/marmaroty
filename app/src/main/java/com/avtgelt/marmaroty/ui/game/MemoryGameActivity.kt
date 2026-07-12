package com.avtgelt.marmaroty.ui.game

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.BaseActivity
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.GameRepository
import kotlinx.coroutines.launch

class MemoryGameActivity : BaseActivity() {

    // 8 çift = 16 kart
    private val stations = listOf(
        "Halkalı","Bakırköy","Yenikapı","Sirkeci",
        "Üsküdar","Ayrılık Çeşmesi","Pendik","Gebze"
    )

    private data class Card(val stationName: String, var isFlipped: Boolean = false, var isMatched: Boolean = false)

    private lateinit var cards: MutableList<Card>
    private lateinit var cardButtons: List<Button>
    private var firstCard: Int? = null
    private var secondCard: Int? = null
    private var matchCount = 0
    private var moves = 0
    private var startTime = 0L
    private val handler = Handler(Looper.getMainLooper())
    private var timerRunnable: Runnable? = null

    private lateinit var tvTimer: TextView
    private lateinit var tvMoves: TextView
    private lateinit var layoutResult: View
    private lateinit var tvResultTime: TextView
    private lateinit var tvResultMoves: TextView
    private lateinit var btnPlayAgain: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_memory)
        applyTopSystemBarPadding()

        tvTimer      = findViewById(R.id.tvTimer)
        tvMoves      = findViewById(R.id.tvMoves)
        layoutResult = findViewById(R.id.layoutResult)
        tvResultTime = findViewById(R.id.tvResultTime)
        tvResultMoves = findViewById(R.id.tvResultMoves)
        btnPlayAgain = findViewById(R.id.btnPlayAgain)

        cardButtons = listOf(
            findViewById(R.id.card0),  findViewById(R.id.card1),
            findViewById(R.id.card2),  findViewById(R.id.card3),
            findViewById(R.id.card4),  findViewById(R.id.card5),
            findViewById(R.id.card6),  findViewById(R.id.card7),
            findViewById(R.id.card8),  findViewById(R.id.card9),
            findViewById(R.id.card10), findViewById(R.id.card11),
            findViewById(R.id.card12), findViewById(R.id.card13),
            findViewById(R.id.card14), findViewById(R.id.card15)
        )

        findViewById<View>(R.id.btnBack).setOnClickListener { finish() }
        btnPlayAgain.setOnClickListener { recreate() }

        startGame()
    }

    private fun startGame() {
        matchCount = 0
        moves = 0
        firstCard = null
        secondCard = null
        layoutResult.visibility = View.GONE

        // Kartları oluştur ve karıştır
        cards = (stations + stations).map { s -> Card(s) }.toMutableList()
        cards.shuffle()

        // Butonları güncelle
        cardButtons.forEachIndexed { idx, btn ->
            btn.text = getString(R.string.icon_train)
            btn.isEnabled = true
            btn.backgroundTintList = ContextCompat.getColorStateList(this, R.color.brand_primary)
            btn.setTextColor(ContextCompat.getColor(this, android.R.color.white))
            btn.setOnClickListener { onCardClick(idx) }
        }

        startTime = System.currentTimeMillis()
        startTimer()
    }

    private fun startTimer() {
        timerRunnable?.let { handler.removeCallbacks(it) }
        timerRunnable = object : Runnable {
            override fun run() {
                val elapsed = (System.currentTimeMillis() - startTime) / 1000
                tvTimer.text = getString(R.string.memory_timer_format, elapsed)
                handler.postDelayed(this, 1000)
            }
        }
        handler.post(timerRunnable!!)
    }

    private fun onCardClick(idx: Int) {
        val card = cards[idx]
        if (card.isFlipped || card.isMatched) return

        // Kartı çevir
        card.isFlipped = true
        cardButtons[idx].text = card.stationName
        cardButtons[idx].backgroundTintList =
            ContextCompat.getColorStateList(this, R.color.brand_secondary)

        when {
            firstCard == null -> {
                firstCard = idx
            }
            secondCard == null && idx != firstCard -> {
                secondCard = idx
                moves++
                tvMoves.text = getString(R.string.memory_moves_format, moves)
                checkMatch()
            }
        }
    }

    private fun checkMatch() {
        val a = firstCard ?: return
        val b = secondCard ?: return

        // Tüm kartları geçici olarak devre dışı bırak
        cardButtons.forEach { it.isEnabled = false }

        if (cards[a].stationName == cards[b].stationName) {
            // Eşleşme!
            cards[a].isMatched = true
            cards[b].isMatched = true
            cardButtons[a].backgroundTintList =
                ContextCompat.getColorStateList(this, R.color.text_positive)
            cardButtons[b].backgroundTintList =
                ContextCompat.getColorStateList(this, R.color.text_positive)

            matchCount++
            firstCard = null
            secondCard = null

            // Eşleşmeyen kartları tekrar aç
            cardButtons.forEachIndexed { idx, btn ->
                if (!cards[idx].isMatched) btn.isEnabled = true
            }

            if (matchCount == stations.size) showResult()
        } else {
            // Eşleşme yok — 800ms sonra kapat
            handler.postDelayed({
                cards[a].isFlipped = false
                cards[b].isFlipped = false
                cardButtons[a].text = getString(R.string.icon_train)
                cardButtons[b].text = getString(R.string.icon_train)
                cardButtons[a].backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.brand_primary)
                cardButtons[b].backgroundTintList =
                    ContextCompat.getColorStateList(this, R.color.brand_primary)
                firstCard = null
                secondCard = null
                cardButtons.forEachIndexed { idx, btn ->
                    if (!cards[idx].isMatched) btn.isEnabled = true
                }
            }, 800)
        }
    }

    private fun showResult() {
        timerRunnable?.let { handler.removeCallbacks(it) }
        val elapsed = ((System.currentTimeMillis() - startTime) / 1000).toInt()

        layoutResult.visibility = View.VISIBLE
        tvResultTime.text = getString(R.string.memory_result_time, elapsed)
        tvResultMoves.text = getString(R.string.memory_result_moves, moves)

        lifecycleScope.launch {
            runCatching { GameRepository.saveMemoryScore(elapsed, stations.size) }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        timerRunnable?.let { handler.removeCallbacks(it) }
    }
}






