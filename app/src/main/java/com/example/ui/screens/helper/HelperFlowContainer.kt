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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.annotation.StringRes
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.example.R
import com.example.data.room.TaskEntity
import com.example.ui.components.AppDialog
import com.example.ui.components.FloatingNavBar
import com.example.ui.components.FloatingNavItem
import com.example.ui.screens.safety.ReportAndBlockDialogs
import com.example.ui.screens.safety.SafetyTarget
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

/** One job on its own page, reached from a card on Home, Map or Tasks. Not a tab. */
private const val JOB_ID_ARG = "taskId"
private const val JOB_ROUTE = "helper_job/{$JOB_ID_ARG}"

private fun jobRoute(taskId: Int) = "helper_job/$taskId"

/** Where a helper types their price, for an offer or for a job they already hold. */
private const val PRICE_ROUTE = "helper_price/{$JOB_ID_ARG}"

private fun priceRoute(taskId: Int) = "helper_price/$taskId"

@Composable
fun HelperFlowContainer(
    onBackToRoles: () -> Unit,
    viewModel: HelperViewModel,
    onOpenSettings: () -> Unit = {},
    onSignIn: () -> Unit = {},
) {
    var askingToSignIn by rememberSaveable { mutableStateOf(false) }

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

    // Single top, so a double tap does not open the page twice.
    fun changePrice(task: TaskEntity) = navController.navigate(priceRoute(task.id)) { launchSingleTop = true }

    fun offer(task: TaskEntity) {
        if (viewModel.canOffer) changePrice(task) else askingToSignIn = true
    }

    var reporting by rememberSaveable { mutableStateOf<SafetyTarget?>(null) }
    fun report(task: TaskEntity) {
        reporting = viewModel.safetyTarget(task)
    }
    ReportAndBlockDialogs(
        target = reporting,
        onDismiss = { reporting = null },
        onSubmit = { target, reason, details, block ->
            viewModel.reportAndBlock(target, reason, details, block)
            // The job is out of this helper's sight from here on, so its page has nothing to show.
            if (block && navController.currentDestination?.route == JOB_ROUTE) navController.popBackStack()
        }
    )

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentTab = helperBottomNavItems.indexOfFirst { screen ->
        navBackStackEntry?.destination?.hierarchy?.any { it.route == screen.route } == true
    }
    // A job's page belongs to no tab, so the bar keeps showing the one it was opened from.
    var lastTab by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(currentTab) { if (currentTab >= 0) lastTab = currentTab }

    /**
     * Switches tab, closing an open job first. Left on the stack it would be saved with its tab and
     * put back on top the next time, so tapping the tab would not lead to the list.
     */
    fun openTab(route: String) {
        // The price can have been opened from the job, so it goes first.
        if (navController.currentDestination?.route == PRICE_ROUTE) navController.popBackStack()
        if (navController.currentDestination?.route == JOB_ROUTE) navController.popBackStack()
        navController.navigate(route) {
            popUpTo(navController.graph.startDestinationId) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = FixTheme.colors.background,
        // The same bar as the customer side: a floating pill that pads itself for the system
        // navigation bar, with every tab named for screen readers.
        bottomBar = {
            FloatingNavBar(
                items = helperBottomNavItems.map { FloatingNavItem(it.titleRes, it.icon) },
                selectedIndex = if (currentTab >= 0) currentTab else lastTab,
                onSelect = { index -> openTab(helperBottomNavItems[index].route) }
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
                openTab(HelperScreen.Chat.route)
            }

            // Single top, so a double tap on a card does not open its page twice.
            fun openJob(taskId: Int) = navController.navigate(jobRoute(taskId)) { launchSingleTop = true }

            composable(HelperScreen.Home.route) {
                WorkerHomeScreen(
                    viewModel = viewModel,
                    onOpenChat = ::openChat,
                    onOffer = ::offer,
                    onOpenJob = ::openJob,
                    onBack = onBackToRoles,
                    onOpenSettings = onOpenSettings,
                )
            }
            composable(HelperScreen.Map.route) {
                WorkerMapScreen(
                    viewModel = viewModel,
                    onOpenChat = ::openChat,
                    onOffer = ::offer,
                    onOpenJob = ::openJob,
                    onBack = onBackToRoles,
                )
            }
            composable(HelperScreen.Chat.route) {
                WorkerChatScreen(viewModel = viewModel, onReport = ::report, onBack = onBackToRoles)
            }
            composable(HelperScreen.Tasks.route) {
                WorkerTasksScreen(
                    viewModel = viewModel,
                    onOpenChat = ::openChat,
                    onOffer = ::offer,
                    onChangePrice = ::changePrice,
                    onOpenJob = ::openJob,
                    onBack = onBackToRoles,
                )
            }
            composable(
                route = JOB_ROUTE,
                arguments = listOf(navArgument(JOB_ID_ARG) { type = NavType.IntType }),
            ) { entry ->
                JobDetailScreen(
                    taskId = entry.arguments?.getInt(JOB_ID_ARG) ?: 0,
                    viewModel = viewModel,
                    onOpenChat = ::openChat,
                    onOffer = ::offer,
                    onChangePrice = ::changePrice,
                    onReport = ::report,
                    onBack = { navController.popBackStack() },
                )
            }
            composable(
                route = PRICE_ROUTE,
                arguments = listOf(navArgument(JOB_ID_ARG) { type = NavType.IntType }),
            ) { entry ->
                PriceScreen(
                    taskId = entry.arguments?.getInt(JOB_ID_ARG) ?: 0,
                    viewModel = viewModel,
                    // By name, so that closing it twice does not close the page behind it too.
                    onDone = { navController.popBackStack(PRICE_ROUTE, inclusive = true) },
                )
            }
        }
    }
}
