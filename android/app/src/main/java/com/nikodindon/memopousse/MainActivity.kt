package com.nikodindon.memopousse

import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nikodindon.memopousse.ui.CaptureViewModel
import com.nikodindon.memopousse.ui.MemoPousseApp

class MainActivity : ComponentActivity() {
    private val reminderOpen = androidx.compose.runtime.mutableIntStateOf(0)
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == com.nikodindon.memopousse.reminders.AndroidReminderEffects.OPEN_REVIEWS) reminderOpen.intValue++
    }
    override fun onResume() {
        super.onResume()
        com.nikodindon.memopousse.sync.SyncScheduler.recover(this)
        lifecycleScope.launch { (application as MemoPousseApplication).reminderDelivery.reconcile() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null && intent.action == com.nikodindon.memopousse.reminders.AndroidReminderEffects.OPEN_REVIEWS) reminderOpen.intValue++
        // Compose rememberSaveable retains the route after recreation; do not replay old intents.
        enableEdgeToEdge()
        val repository = (application as MemoPousseApplication).captures
        setContent {
            val model: CaptureViewModel = viewModel(factory = viewModelFactory {
                initializer { CaptureViewModel(repository, createSavedStateHandle()) }
            })
            MemoPousseApp(model, application as MemoPousseApplication, reminderOpen.intValue)
        }
    }
}
