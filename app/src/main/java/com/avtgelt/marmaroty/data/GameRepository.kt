package com.avtgelt.marmaroty.data

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object GameRepository {

    private val db by lazy { FirebaseFirestore.getInstance() }
    private val auth get() = FirebaseAuth.getInstance()

    data class LeaderboardEntry(
        val userId: String = "",
        val displayName: String = "",
        val score: Long = 0,
        val timestamp: Long = 0
    )

    // ── Quiz ──────────────────────────────────────────────────────────────────

    suspend fun saveQuizScore(score: Int, totalQuestions: Int) {
        val user = auth.currentUser ?: return
        val data = hashMapOf(
            "userId"       to user.uid,
            "displayName"  to (user.displayName ?: user.email?.substringBefore("@") ?: "?"),
            "score"        to score,
            "total"        to totalQuestions,
            "percentage"   to (score * 100 / totalQuestions),
            "timestamp"    to FieldValue.serverTimestamp()
        )
        db.collection("quiz_scores")
            .document(user.uid)
            .set(data)
            .await()
    }

    suspend fun getQuizLeaderboard(): List<LeaderboardEntry> {
        return db.collection("quiz_scores")
            .orderBy("percentage", Query.Direction.DESCENDING)
            .limit(10)
            .get().await()
            .documents.mapNotNull { doc ->
                LeaderboardEntry(
                    userId      = doc.getString("userId") ?: return@mapNotNull null,
                    displayName = doc.getString("displayName") ?: "?",
                    score       = (doc.getLong("percentage") ?: 0)
                )
            }
    }

    // ── Memory ────────────────────────────────────────────────────────────────

    suspend fun saveMemoryScore(timeSeconds: Int, pairCount: Int) {
        val user = auth.currentUser ?: return
        val data = hashMapOf(
            "userId"      to user.uid,
            "displayName" to (user.displayName ?: user.email?.substringBefore("@") ?: "?"),
            "score"       to timeSeconds,   // düşük = iyi
            "pairCount"   to pairCount,
            "timestamp"   to FieldValue.serverTimestamp()
        )
        // En iyi skoru güncelle (düşük süre daha iyi)
        val existing = db.collection("memory_scores").document(user.uid).get().await()
        val existingScore = existing.getLong("score") ?: Long.MAX_VALUE
        if (timeSeconds < existingScore) {
            db.collection("memory_scores").document(user.uid).set(data).await()
        }
    }

    suspend fun getMemoryLeaderboard(): List<LeaderboardEntry> {
        return db.collection("memory_scores")
            .orderBy("score", Query.Direction.ASCENDING) // düşük süre = iyi
            .limit(10)
            .get().await()
            .documents.mapNotNull { doc ->
                LeaderboardEntry(
                    userId      = doc.getString("userId") ?: return@mapNotNull null,
                    displayName = doc.getString("displayName") ?: "?",
                    score       = doc.getLong("score") ?: 0
                )
            }
    }

    // ── Daily Challenge ───────────────────────────────────────────────────────

    fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())

    suspend fun hasSolvedDailyToday(): Boolean {
        val user = auth.currentUser ?: return false
        val snap = db.collection("daily_results")
            .document("${user.uid}_${todayKey()}")
            .get().await()
        return snap.exists()
    }

    suspend fun saveDailyResult(correct: Boolean) {
        val user = auth.currentUser ?: return
        val data = hashMapOf(
            "userId"      to user.uid,
            "displayName" to (user.displayName ?: user.email?.substringBefore("@") ?: "?"),
            "date"        to todayKey(),
            "correct"     to correct,
            "timestamp"   to FieldValue.serverTimestamp()
        )
        db.collection("daily_results")
            .document("${user.uid}_${todayKey()}")
            .set(data).await()

        if (correct) {
            // Toplam doğru sayısını artır
            db.collection("daily_streak")
                .document(user.uid)
                .update("correctCount", FieldValue.increment(1))
                .addOnFailureListener {
                    db.collection("daily_streak").document(user.uid)
                        .set(hashMapOf(
                            "userId"       to user.uid,
                            "displayName"  to (user.displayName ?: "?"),
                            "correctCount" to 1L
                        ))
                }
        }
    }

    suspend fun getDailyLeaderboard(): List<LeaderboardEntry> {
        return db.collection("daily_streak")
            .orderBy("correctCount", Query.Direction.DESCENDING)
            .limit(10)
            .get().await()
            .documents.mapNotNull { doc ->
                LeaderboardEntry(
                    userId      = doc.getString("userId") ?: return@mapNotNull null,
                    displayName = doc.getString("displayName") ?: "?",
                    score       = doc.getLong("correctCount") ?: 0
                )
            }
    }
}


