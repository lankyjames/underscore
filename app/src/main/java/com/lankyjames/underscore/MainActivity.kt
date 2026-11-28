package com.lankyjames.underscore

import com.lankyjames.underscore.ui.AmbienceTheme
import androidx.tv.material3.SurfaceDefaults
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
import com.lankyjames.underscore.ui.AppViewModel
import com.lankyjames.underscore.ui.LibraryPickerScreen
import com.lankyjames.underscore.ui.LibraryScreen
import com.lankyjames.underscore.ui.LoadingScreen
import com.lankyjames.underscore.ui.ProblemAction
import com.lankyjames.underscore.ui.ProblemScreen
import com.lankyjames.underscore.ui.ServerPickerScreen
import com.lankyjames.underscore.ui.SignInScreen
import com.lankyjames.underscore.ui.UiEvent
import com.lankyjames.underscore.ui.UiState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch

/** Launcher entry: Plex sign-in → server → library → grid (the home screen). */
class MainActivity : ComponentActivity() {

    private val viewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        collectEvents()
        setContent {
            AmbienceTheme {
                // Pine background (tv-material's Surface defaults to the Surface color).
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    colors = SurfaceDefaults.colors(containerColor = MaterialTheme.colorScheme.background),
                ) {
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    when (val s = state) {
                        is UiState.Loading -> LoadingScreen(s)
                        is UiState.SignIn -> SignInScreen(s)
                        is UiState.Problem -> ProblemScreen(s) { action ->
                            when (action) {
                                ProblemAction.RETRY -> viewModel.retry()
                                ProblemAction.CHANGE_SERVER -> viewModel.changeServer()
                                ProblemAction.SIGN_OUT -> viewModel.signOut()
                            }
                        }
                        is UiState.PickServer -> ServerPickerScreen(
                            state = s,
                            onPick = viewModel::pickServer,
                            onRefresh = viewModel::refreshServers,
                            onSignOut = viewModel::signOut,
                            onCancel = viewModel::cancelServerPicker,
                        )
                        is UiState.PickLibrary -> LibraryPickerScreen(
                            state = s,
                            onPick = viewModel::pickLibrary,
                            onChangeServer = viewModel::changeServer,
                            onCancel = viewModel::cancelLibraryPicker,
                        )
                        is UiState.Library -> LibraryScreen(
                            state = s,
                            onSelect = viewModel::play,
                            onChangeLibrary = viewModel::changeLibrary,
                            onChangeServer = viewModel::changeServer,
                            onPlayTest = viewModel::playTestVideo,
                            onSignOut = viewModel::signOut,
                        )
                    }
                }
            }
        }
    }

    private fun collectEvents() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.events.collect { event ->
                    when (event) {
                        UiEvent.OpenPlayer -> startActivity(Intent(this@MainActivity, PlayerActivity::class.java))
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
