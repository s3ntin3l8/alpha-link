package dev.alpharemote.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import dev.alpharemote.app.ui.RemoteApp
import dev.alpharemote.app.ui.theme.AlphaRemoteTheme

class MainActivity : ComponentActivity() {
    private val viewModel: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AlphaRemoteTheme {
                RemoteApp(viewModel)
            }
        }
    }
}
