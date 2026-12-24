package com.bonklabs.rootvault

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bonklabs.rootvault.ui.RootVaultApp
import com.bonklabs.rootvault.ui.RootVaultTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RootVaultTheme {
                val vm: VaultViewModel = viewModel()
                RootVaultApp(vm)
            }
        }
    }
}
