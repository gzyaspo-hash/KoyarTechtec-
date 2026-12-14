package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.security.configureAppCheck
import com.example.ui.LensightViewModel
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ViewfinderScreen
import com.example.ui.theme.LensightTheme

const val ROUTE_VIEWFINDER = "viewfinder"
const val ROUTE_HISTORY = "history"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before any UI or ViewModel creation.
        configureAppCheck(this, intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            LensightTheme {
                val navController = rememberNavController()
                val lensightViewModel: LensightViewModel = viewModel()

                NavHost(
                    navController = navController,
                    startDestination = ROUTE_VIEWFINDER
                ) {
                    composable(ROUTE_VIEWFINDER) {
                        ViewfinderScreen(
                            viewModel = lensightViewModel,
                            onNavigateToHistory = {
                                navController.navigate(ROUTE_HISTORY)
                            }
                        )
                    }
                    composable(ROUTE_HISTORY) {
                        HistoryScreen(
                            viewModel = lensightViewModel,
                            onNavigateBack = {
                                navController.popBackStack()
                            }
                        )
                    }
                }
            }
        }
    }
}
