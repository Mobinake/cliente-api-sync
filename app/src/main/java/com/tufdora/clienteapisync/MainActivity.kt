package com.tufdora.clienteapisync

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.tufdora.clienteapisync.ui.AppRoot
import com.tufdora.clienteapisync.ui.theme.ClienteApiSyncTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * Activity única Edge-to-Edge que aloja la navegación y el gate de autenticación.
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ClienteApiSyncTheme {
                AppRoot()
            }
        }
    }
}
