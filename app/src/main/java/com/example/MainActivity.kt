package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.example.data.ai.AtlasAiExplainer
import com.example.data.ai.configureAppCheck
import com.example.data.local.AtlasDbProvider
import com.example.data.remote.BinancePublicAdapter
import com.example.data.remote.CoinbasePublicAdapter
import com.example.data.remote.FrankfurterFxAdapter
import com.example.data.remote.MarketHttpClient
import com.example.data.repository.AtlasRepository
import com.example.presentation.AtlasRootApp
import com.example.presentation.viewmodel.AtlasViewModel
import com.example.ui.theme.TereidTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory: Configure Firebase App Check before setContent, ViewModels, or Firebase calls
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        val httpClient = MarketHttpClient()
        val repository = AtlasRepository(
            db = AtlasDbProvider.get(applicationContext),
            binanceAdapter = BinancePublicAdapter(httpClient),
            coinbaseAdapter = CoinbasePublicAdapter(httpClient),
            frankfurterAdapter = FrankfurterFxAdapter(httpClient)
        )
        val aiExplainer = AtlasAiExplainer()
        val viewModel = ViewModelProvider(
            this,
            AtlasViewModel.Factory(repository, aiExplainer)
        )[AtlasViewModel::class.java]

        setContent {
            TereidTheme {
                AtlasRootApp(viewModel = viewModel)
            }
        }
    }
}
