package com.avtgelt.marmaroty.ui.history

import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.avtgelt.marmaroty.data.local.AppDatabase
import com.avtgelt.marmaroty.databinding.ActivitySavedJourneysBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

import com.avtgelt.marmaroty.BaseActivity

class SavedJourneysActivity : BaseActivity() {

    private lateinit var binding: ActivitySavedJourneysBinding
    private val adapter = SavedJourneysAdapter()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySavedJourneysBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.recyclerView.adapter = adapter

        binding.btnBack.setOnClickListener {
            finish()
        }

        lifecycleScope.launch {
            val dao = AppDatabase.getDatabase(applicationContext).journeyDao()
            dao.getAllJourneys().collectLatest { list ->
                adapter.submitList(list)
                if (list.isEmpty()) {
                    binding.tvEmpty.visibility = View.VISIBLE
                } else {
                    binding.tvEmpty.visibility = View.GONE
                }
            }
        }
    }
}
