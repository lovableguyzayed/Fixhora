package com.example.ui.screens.helper

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.room.TaskEntity
import com.example.ui.components.AppDialog
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.FloatingNavItem
import com.example.ui.screens.taskflow.categoryTitles
import com.example.ui.theme.FixTheme

sealed class HelperScreen(
    val route: String,
    @StringRes val titleRes: Int,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    object Home : HelperScreen("helper_home", R.string.nav_home, Icons.Default.Home)
    object Map : HelperScreen("helper_map", R.string.nav_map, Icons.Default.Map)
    object Chat : HelperScreen("helper_chat", R.string.nav_chat, Icons.AutoMirrored.Filled.Chat)
    object Tasks : HelperScreen("helper_tasks", R.string.nav_tasks, Icons.AutoMirrored.Filled.Assignment)
}

val helperBottomNavItems = listOf(
    HelperScreen.Home,
    HelperScreen.Map,
    HelperScreen.Chat,
    HelperScreen.Tasks
)

@Composable
fun HelperFlowContainer(
    onBackToRoles: () -> Unit,
    viewModel: HelperViewModel,
    onOpenSettings: () -> Unit = {},
    onSignIn: () -> Unit = {},
) {
    var askingToSignIn by rememberSaveable { mutableStateOf(false) }

    fun offer(task: TaskEntity) {
        if (viewModel.canOffer) viewModel.offerToHelp(task) else askingToSignIn = true
    }

    if (askingToSignIn) {
        AppDialog(
            onDismissRequest = { askingToSignIn = false },
            title = { Text(stringResource(R.string.worker_signin_title), fontWeight = FontWeight.SemiBold) },
            text = { Text(stringResource(R.string.worker_signin_body)) },
            confirmButton = {
                TextButton(onClick = {
                    askingToSignIn = false
                    onSignIn()
                }) {
                    Text(stringResource(R.string.settings_sign_in), color = FixTheme.colors.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { askingToSignIn = false }) {
                    Text(stringResource(R.string.update_action_not_now), color = FixTheme.colors.textSecondary)
                }
            }
        )
    }

    // Search matches the category names the user can actually see, so the ViewModel is told what
    // they say in the active language. Recomposes when the language changes, because
    // stringResource does.
    val titles = categoryTitles()
    LaunchedEffect(titles) { viewModel.onCategoryTitlesChanged(titles) }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        containerColor = FixTheme.colors.background,
        // The same bar as the customer side: a floating pill that pads itself for the system
        // navigation bar, with every tab named for screen readers.
        bottomBar = {
            val selectedIndex = helperBottomNavItems.indexOfFirst { screen ->
                navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } == true
            }.coerceAtLeast(0)
            FloatingNavBar(
                items = helperBottomNavItems.map { FloatingNavItem(it.titleRes, it.icon) },
                selectedIndex = selectedIndex,
                onSelect = { index ->
                    navController.navigate(helperBottomNavItems[index].route) {
                        popUpTo(navController.graph.startDestinationId) {
                            saveState = true
                        }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            )
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = HelperScreen.Home.route,
            // consumeWindowInsets: each tab draws its own top app bar, which would otherwise add
            // the status bar a second time on top of this Scaffold's padding.
            modifier = Modifier.padding(paddingValues).consumeWindowInsets(paddingValues)
        ) {
            // Asking a question about a job jumps to the Chat tab with that conversation open,
            // which is what makes the "Chat" action on a job card lead somewhere.
            fun openChat(taskId: Int) {
                viewModel.requestChat(taskId)
                navController.navigate(HelperScreen.Chat.route) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }

            composable(HelperScreen.Home.route) {
                WorkerHomeScreen(
                    viewModel = viewModel,
                    onOpenChat = ::openChat,
                    onOffer = ::offer,
                    onBack = onBackToRoles,
                    onOpenSettings = onOpenSettings,
                )
            }
            composable(HelperScreen.Map.route) {
                WorkerMapScreen(viewModel = viewModel, onOpenChat = ::openChat, onOffer = ::offer, onBack = onBackToRoles)
            }
            composable(HelperScreen.Chat.route) {
                WorkerChatScreen(viewModel = viewModel, onBack = onBackToRoles)
            }
            composable(HelperScreen.Tasks.route) {
                WorkerTasksScreen(viewModel = viewModel, onOpenChat = ::openChat, onOffer = ::offer, onBack = onBackToRoles)
            }
        }
    }
}
