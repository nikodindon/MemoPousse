package com.nikodindon.memopousse

import android.os.Bundle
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
    override fun onResume() {
        super.onResume()
        com.nikodindon.memopousse.sync.SyncScheduler.recover(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = (application as MemoPousseApplication).captures
        setContent {
            val model: CaptureViewModel = viewModel(factory = viewModelFactory {
                initializer { CaptureViewModel(repository, createSavedStateHandle()) }
            })
            MemoPousseApp(model, application as MemoPousseApplication)
        }
    }
}
