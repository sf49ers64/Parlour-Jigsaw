package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.audio.ParlorSoundEngine
import com.example.data.ExpansionPackStore
import com.example.data.ParlorPreferencesRepository
import com.example.viewmodel.ParlorViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContext = applicationContext
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ParlorViewModel(
                    storage = ParlorPreferencesRepository(appContext),
                    soundEngine = ParlorSoundEngine(appContext),
                    expansionPacks = ExpansionPackStore(appContext)
                ) as T
            }
        }
        setContent {
            val viewModel: ParlorViewModel = viewModel(factory = factory)
            val lifecycleOwner = LocalLifecycleOwner.current

            DisposableEffect(lifecycleOwner, viewModel) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> viewModel.onAppForegroundChanged(true)
                        Lifecycle.Event.ON_PAUSE -> viewModel.onAppForegroundChanged(false)
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            ParlorJigsawApp(viewModel = viewModel)
        }
    }
}
