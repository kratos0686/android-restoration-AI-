package com.restorationai.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.restorationai.android.sync.SyncScheduler
import com.restorationai.android.ui.AppViewModel
import com.restorationai.android.ui.RestorationAppMainView
import com.restorationai.android.ui.theme.RestorationAiTheme

class MainActivity : ComponentActivity() {
    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Background sweep for any job with unsent changes (no-op until API_BASE_URL is set)
        SyncScheduler.schedulePeriodic(applicationContext)
        enableEdgeToEdge()
        setContent {
            RestorationAiTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    RestorationAppMainView(viewModel = viewModel)
                }
            }
        }
    }
}

