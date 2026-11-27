package com.example.ambience

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.darkColorScheme
import com.example.ambience.ui.AppViewModel
import com.example.ambience.ui.HomeScreen
import com.example.ambience.ui.LoadingScreen
import com.example.ambience.ui.ProblemScreen
import com.example.ambience.ui.ServerPickerScreen
import com.example.ambience.ui.SignInScreen
import com.example.ambience.ui.UiState

/** Launcher entry: Plex sign-in, then server choice, then home. */
class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    when (val s = state) {
                        is UiState.Loading -> LoadingScreen(s)
                        is UiState.SignIn -> SignInScreen(s)
                        is UiState.Problem -> ProblemScreen(s, onRetry = viewModel::retry, onSignOut = viewModel::signOut)
                        is UiState.PickServer -> ServerPickerScreen(
                            state = s,
                            onPick = viewModel::pickServer,
                            onRefresh = viewModel::refreshServers,
                            onSignOut = viewModel::signOut,
                            onCancel = viewModel::cancelServerPicker,
                        )
                        is UiState.Home -> HomeScreen(
                            state = s,
                            onPlayTest = { startActivity(Intent(this@MainActivity, PlayerActivity::class.java)) },
                            onChangeServer = viewModel::changeServer,
                            onSignOut = viewModel::signOut,
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppVisible()
    }

    override fun onStop() {
        viewModel.onAppHidden()
        super.onStop()
    }
}
