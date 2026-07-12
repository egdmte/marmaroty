package com.avtgelt.marmaroty.ui.game

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.auth.LoginActivity
import com.google.android.material.card.MaterialCardView
import com.google.firebase.auth.FirebaseAuth

class GamesHubFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_games_hub, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        view.applyTopSystemBarPadding()

        val layoutLoginRequired = view.findViewById<View>(R.id.layoutLoginRequired)
        val layoutGames         = view.findViewById<View>(R.id.layoutGames)
        val cardQuiz            = view.findViewById<MaterialCardView>(R.id.cardQuiz)
        val cardMemory          = view.findViewById<MaterialCardView>(R.id.cardMemory)
        val cardDaily           = view.findViewById<MaterialCardView>(R.id.cardDaily)
        val btnLoginToPlay      = view.findViewById<View>(R.id.btnLoginToPlay)

        fun updateLoginState() {
            val isLoggedIn = FirebaseAuth.getInstance().currentUser != null
            layoutLoginRequired.visibility = if (isLoggedIn) View.GONE else View.VISIBLE
            layoutGames.visibility         = if (isLoggedIn) View.VISIBLE else View.GONE
        }

        updateLoginState()

        cardQuiz.setOnClickListener {
            startActivity(Intent(requireContext(), QuizActivity::class.java))
        }

        cardMemory.setOnClickListener {
            startActivity(Intent(requireContext(), MemoryGameActivity::class.java))
        }

        cardDaily.setOnClickListener {
            startActivity(Intent(requireContext(), DailyChallengeActivity::class.java))
        }

        btnLoginToPlay.setOnClickListener {
            startActivity(Intent(requireContext(), LoginActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        val isLoggedIn = FirebaseAuth.getInstance().currentUser != null
        view?.findViewById<View>(R.id.layoutLoginRequired)?.visibility =
            if (isLoggedIn) View.GONE else View.VISIBLE
        view?.findViewById<View>(R.id.layoutGames)?.visibility =
            if (isLoggedIn) View.VISIBLE else View.GONE
    }
}

