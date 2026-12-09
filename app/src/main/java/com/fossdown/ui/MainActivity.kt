package com.fossdown.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.fossdown.FossdownApp
import com.fossdown.notifications.NotificationHelper
import com.fossdown.ui.edit.EditEventScreen
import com.fossdown.ui.edit.EditEventViewModel
import com.fossdown.ui.home.HomeScreen
import com.fossdown.ui.home.HomeViewModel
import com.fossdown.ui.theme.FossdownTheme
import com.fossdown.widget.WidgetUpdater

class MainActivity : ComponentActivity() {
    private var pendingEventId by mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingEventId = extractEventId(intent)

        val app = application as FossdownApp
        setContent {
            FossdownTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val navController = rememberNavController()

                    LaunchedEffect(pendingEventId) {
                        val targetId = pendingEventId
                        if (targetId != null && targetId > 0L) {
                            pendingEventId = null
                            navController.navigate("edit/$targetId") {
                                launchSingleTop = true
                            }
                        }
                    }

                    NavHost(navController = navController, startDestination = "home") {
                        composable("home") {
                            val vm: HomeViewModel = viewModel(
                                factory = HomeViewModel.factory(app, app.repository, app.userPreferences)
                            )
                            HomeScreen(
                                viewModel = vm,
                                onAdd = { navController.navigate("edit/-1") },
                                onOpen = { id -> navController.navigate("edit/$id") }
                            )
                        }
                        composable(
                            route = "edit/{eventId}",
                            arguments = listOf(navArgument("eventId") { type = NavType.LongType })
                        ) { entry ->
                            val eventId = entry.arguments?.getLong("eventId") ?: -1L
                            val vm: EditEventViewModel = viewModel(
                                factory = EditEventViewModel.factory(app, app.repository, eventId)
                            )
                            EditEventScreen(
                                viewModel = vm,
                                onDone = {
                                    WidgetUpdater.refreshAll(this@MainActivity)
                                    NotificationHelper.scheduleAsync(this@MainActivity)
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val targetId = extractEventId(intent)
        if (targetId != null) {
            pendingEventId = targetId
        }
    }

    override fun onResume() {
        super.onResume()
        WidgetUpdater.refreshAll(this)
    }

    private fun extractEventId(intent: Intent?): Long? {
        val id = intent?.getLongExtra(NotificationHelper.EXTRA_EVENT_ID, -1L) ?: -1L
        return id.takeIf { it > 0L }
    }
}
