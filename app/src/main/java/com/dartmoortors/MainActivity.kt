package com.dartmoortors

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import com.dartmoortors.billing.OsMapsStore
import com.dartmoortors.ui.DartmoorTorsApp
import com.dartmoortors.ui.theme.DartmoorTorsTheme
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var osMapsStore: OsMapsStore

    override fun onResume() {
        super.onResume()
        // Picks up refunds, approvals and purchases made while the app was in the background.
        lifecycleScope.launch { osMapsStore.refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DartmoorTorsTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    DartmoorTorsApp()
                }
            }
        }
    }
}
