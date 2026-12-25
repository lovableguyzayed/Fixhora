package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.FixhoraApplication
import com.example.data.session.Session
import com.example.data.session.UserRole
import com.example.data.session.phoneLanguage
import com.example.ui.screens.auth.AuthViewModel
import com.example.ui.screens.auth.CreateAccountScreen
import com.example.ui.screens.auth.ForgotPasswordScreen
import com.example.ui.screens.auth.MobileLoginScreen
import com.example.ui.screens.auth.OtpVerificationScreen
import com.example.ui.screens.auth.PermissionRequestScreen
import com.example.ui.screens.auth.ProfileSetupScreen
import com.example.ui.screens.auth.SignInScreen
import com.example.ui.screens.auth.SplashScreen
import com.example.ui.screens.auth.WelcomeScreen
import com.example.ui.screens.datacopy.DataCopyScreen
import com.example.ui.screens.datacopy.DataCopyViewModel
import com.example.ui.screens.guest.GuestTasksDialog
import com.example.ui.screens.guest.GuestTasksViewModel
import com.example.ui.screens.guest.guestTasksPrompt
import com.example.ui.screens.helper.HelperFlowContainer
import com.example.ui.screens.helper.HelperViewModel
import com.example.ui.screens.legal.LegalDocument
import com.example.ui.screens.legal.LegalScreen
import com.example.ui.screens.mytasks.CustomerFlowContainer
import com.example.ui.screens.mytasks.MyTasksViewModel
import com.example.ui.screens.safety.SafetyScreen
import com.example.ui.screens.safety.SafetyViewModel
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.settings.SettingsViewModel
import com.example.ui.screens.update.UpdateDialog
import com.example.ui.screens.update.UpdateViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed class Screen(val route: String) {
  object Splash : Screen("splash")

  object Welcome : Screen("welcome")

  object SignIn : Screen("sign_in")

  object MobileLogin : Screen("mobile_login")

  object ForgotPassword : Screen("forgot_password")

  object Legal : Screen("legal/{doc}") {
    const val ARG_DOC = "doc"

    fun createRoute(document: LegalDocument) = "legal/${document.route}"
  }

  object ProfileSetup : Screen("profile_setup")

  object PermissionRequest : Screen("permission_request")

  object RoleSelection : Screen("role_selection")

  object Settings : Screen("settings")

  object EditProfile : Screen("edit_profile")

  object Safety : Screen("safety")

  object DataCopy : Screen("data_copy")

  object TaskFlow : Screen("task_flow")

  object HelperFlow : Screen("helper_flow")

  /** Carries the number whose code is being checked, so the screen can show it back. */
  object OtpVerification : Screen("otp_verification/{mobile}") {
    const val ARG_MOBILE = "mobile"

    fun createRoute(mobile: String) = "otp_verification/$mobile"
  }

  /** The mobile number is optional: it is pre-filled when arriving from a failed OTP sign-in. */
  object CreateAccount : Screen("create_account?mobile={mobile}") {
    const val ARG_MOBILE = "mobile"

    fun createRoute(mobile: String = "") = "create_account?mobile=$mobile"
  }
}

@Composable
fun FixhoraApp() {
  val navController = rememberNavController()
  val application = LocalContext.current.applicationContext as FixhoraApplication
  val scope = rememberCoroutineScope()

  // Hosted above the NavHost so the update dialog can appear over any screen, and survives
  // navigation: a download started on one screen keeps running after the user moves on.
  val updateViewModel: UpdateViewModel =
    viewModel(
      factory =
        UpdateViewModel.Factory(
          application.updateRepository,
          application.apkInstaller,
          application.sessionManager,
        )
    )
  LaunchedEffect(Unit) { updateViewModel.checkOnLaunch() }

  Box(modifier = Modifier.fillMaxSize()) {
    AppNavHost(
      navController = navController,
      application = application,
      scope = scope,
      onCheckForUpdates = updateViewModel::checkNow,
    )
    UpdateDialog(viewModel = updateViewModel)
  }
}

@Composable
internal fun AppNavHost(
  navController: NavHostController,
  application: FixhoraApplication,
  scope: CoroutineScope,
  onCheckForUpdates: () -> Unit,
) {
  NavHost(
    navController = navController,
    startDestination = Screen.Splash.route,
    modifier = Modifier.fillMaxSize(),
  ) {
    composable(Screen.Splash.route) {
      SplashRoute(
        resolveStart = {
          val session = application.sessionManager.current()
          val guestTasksWaiting =
            session.userId?.let { userId ->
              guestTasksPrompt(application.taskRepository, application.sessionManager, userId).first()
            } != null
          startStack(session, guestTasksWaiting)
        },
        onReady = { routes ->
          navController.navigateClearingBackStack(routes.first())
          routes.drop(1).forEach { navController.navigate(it) }
        },
      )
    }

    composable(Screen.Welcome.route) {
      val session by
        application.sessionManager.session.collectAsStateWithLifecycle(
          initialValue = Session(language = phoneLanguage())
        )
      WelcomeScreen(
        onSignInClick = { navController.navigate(Screen.SignIn.route) },
        onCreateAccountClick = { navController.navigate(Screen.CreateAccount.createRoute()) },
        // Guests keep Welcome on the stack: backing out of role selection should return here,
        // where signing in is still offered.
        onGuestClick = { navController.navigate(Screen.RoleSelection.route) },
        onOpenLegal = { navController.navigate(Screen.Legal.createRoute(it)) },
        language = session.language,
        onLanguageChange = { chosen ->
          scope.launch { application.sessionManager.setLanguage(chosen) }
        },
      )
    }

    composable(
      route = Screen.Legal.route,
      arguments = listOf(navArgument(Screen.Legal.ARG_DOC) { type = NavType.StringType }),
    ) { backStackEntry ->
      LegalScreen(
        document = LegalDocument.fromRoute(backStackEntry.arguments?.getString(Screen.Legal.ARG_DOC)),
        onBack = { navController.popBackStack() },
      )
    }

    composable(Screen.SignIn.route) {
      SignInScreen(
        viewModel = authViewModel(application),
        onLoginSuccess = { navController.navigateClearingBackStack(Screen.RoleSelection.route) },
        onMobileLoginClick = { navController.navigate(Screen.MobileLogin.route) },
        onCreateAccountClick = { navController.navigate(Screen.CreateAccount.createRoute()) },
        onForgotPasswordClick = { navController.navigate(Screen.ForgotPassword.route) },
        onBack = { navController.popBackStack() },
      )
    }

    composable(Screen.MobileLogin.route) {
      MobileLoginScreen(
        onSendOtp = { mobile -> navController.navigate(Screen.OtpVerification.createRoute(mobile)) },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = Screen.OtpVerification.route,
      arguments = listOf(navArgument(Screen.OtpVerification.ARG_MOBILE) { type = NavType.StringType }),
    ) { backStackEntry ->
      val mobile = backStackEntry.arguments?.getString(Screen.OtpVerification.ARG_MOBILE).orEmpty()
      OtpVerificationScreen(
        viewModel = authViewModel(application),
        mobile = mobile,
        onVerifiedExistingAccount = {
          navController.navigateClearingBackStack(Screen.RoleSelection.route)
        },
        onNoAccountForMobile = { verifiedMobile ->
          navController.navigate(Screen.CreateAccount.createRoute(verifiedMobile)) {
            popUpTo(Screen.MobileLogin.route) { inclusive = true }
          }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = Screen.CreateAccount.route,
      arguments =
        listOf(
          navArgument(Screen.CreateAccount.ARG_MOBILE) {
            type = NavType.StringType
            defaultValue = ""
          }
        ),
    ) { backStackEntry ->
      val prefilledMobile =
        backStackEntry.arguments?.getString(Screen.CreateAccount.ARG_MOBILE).orEmpty()
      CreateAccountScreen(
        viewModel = authViewModel(application),
        prefilledMobile = prefilledMobile,
        onCreateSuccess = { navController.navigate(Screen.ProfileSetup.route) },
        onMobileOtpClick = { navController.navigate(Screen.MobileLogin.route) },
        onBack = { navController.popBackStack() },
        onOpenLegal = { navController.navigate(Screen.Legal.createRoute(it)) },
      )
    }

    composable(Screen.ForgotPassword.route) {
      ForgotPasswordScreen(
        viewModel = authViewModel(application),
        onPasswordReset = { navController.popBackStack() },
        onBack = { navController.popBackStack() },
      )
    }

    composable(Screen.ProfileSetup.route) {
      ProfileSetupScreen(
        viewModel = authViewModel(application),
        onProfileComplete = { navController.navigate(Screen.PermissionRequest.route) },
      )
    }

    composable(Screen.PermissionRequest.route) {
      PermissionRequestScreen(
        onPermissionsHandled = {
          navController.navigateClearingBackStack(Screen.RoleSelection.route)
        }
      )
    }

    composable(Screen.RoleSelection.route) {
      // Read from the session, not from local state: the pill used to forget the choice as soon as
      // you left the screen, because it only ever wrote to `remember`.
      val session by
        application.sessionManager.session.collectAsStateWithLifecycle(
          initialValue = Session(language = phoneLanguage())
        )
      var signedInName by remember { mutableStateOf<String?>(null) }
      LaunchedEffect(session.userId) {
        signedInName = session.userId?.let { application.userRepository.findById(it)?.fullName }
      }

      RoleSelectionScreen(
        signedInName = signedInName,
        onOpenSettings = { navController.navigate(Screen.Settings.route) },
        language = session.language,
        onLanguageChange = { chosen ->
          scope.launch { application.sessionManager.setLanguage(chosen) }
        },
        onRoleSelected = { role ->
          scope.launch { application.sessionManager.setActiveRole(role) }
          navController.navigate(role.homeRoute())
        },
      )

      // Here because signing up and every way of signing in end on this screen.
      val guestTasksViewModel: GuestTasksViewModel =
        viewModel(factory = GuestTasksViewModel.Factory(application.taskRepository, application.sessionManager))
      GuestTasksDialog(guestTasksViewModel)
    }

    composable(Screen.Settings.route) {
      val settingsViewModel: SettingsViewModel =
        viewModel(
          factory =
            SettingsViewModel.Factory(
              application.userRepository,
              application.sessionManager,
              application.accountRepository,
              application.taskPhotoStore,
            )
        )
      val state by settingsViewModel.state.collectAsStateWithLifecycle()
      val toWelcome = { navController.navigateClearingBackStack(Screen.Welcome.route) }
      SettingsScreen(
        state = state,
        onBack = { navController.popBackStack() },
        onEditProfile = { navController.navigate(Screen.EditProfile.route) },
        onSignIn = toWelcome,
        onLanguageChange = settingsViewModel::setLanguage,
        onThemeChange = settingsViewModel::setTheme,
        onOpenDocument = { navController.navigate(Screen.Legal.createRoute(it)) },
        onCheckForUpdates = onCheckForUpdates,
        onSignOut = { settingsViewModel.signOut(onSignedOut = toWelcome) },
        onDeleteAccount = { settingsViewModel.deleteAccount(onDeleted = toWelcome) },
        onDismissDeleteError = settingsViewModel::dismissDeleteError,
        onOpenSafety = { navController.navigate(Screen.Safety.route) },
        onOpenDataCopy = { navController.navigate(Screen.DataCopy.route) },
      )
    }

    composable(Screen.DataCopy.route) {
      val dataCopyViewModel: DataCopyViewModel =
        viewModel(
          factory =
            DataCopyViewModel.Factory(application.dataCopy, application.userRepository, application.sessionManager)
        )
      DataCopyScreen(
        viewModel = dataCopyViewModel,
        onBack = { navController.popBackStack() },
        onBroughtBack = { signedIn ->
          navController.navigateClearingBackStack(if (signedIn) Screen.RoleSelection.route else Screen.Welcome.route)
        },
      )
    }

    composable(Screen.Safety.route) {
      val safetyViewModel: SafetyViewModel =
        viewModel(
          factory =
            SafetyViewModel.Factory(
              application.safetyRepository,
              application.userRepository,
              application.sessionManager,
            )
        )
      val state by safetyViewModel.state.collectAsStateWithLifecycle()
      SafetyScreen(
        state = state,
        onBack = { navController.popBackStack() },
        onUnblock = safetyViewModel::unblock,
        onDeleteReport = safetyViewModel::deleteReport,
      )
    }

    composable(Screen.EditProfile.route) {
      ProfileSetupScreen(
        viewModel = authViewModel(application),
        onProfileComplete = { navController.popBackStack() },
        onBack = { navController.popBackStack() },
      )
    }

    composable(Screen.TaskFlow.route) {
      val myTasksViewModel: MyTasksViewModel =
        viewModel(
          factory =
            MyTasksViewModel.Factory(
              application.taskRepository,
              application.chatRepository,
              application.sessionManager,
              application.safetyRepository,
              application.taskPhotoStore,
              application.userRepository,
            )
        )
      CustomerFlowContainer(
        viewModel = myTasksViewModel,
        onBackToRoles = { navController.popBackStack() },
        onOpenSettings = { navController.navigate(Screen.Settings.route) },
      )
    }

    composable(Screen.HelperFlow.route) {
      val helperViewModel: HelperViewModel =
        viewModel(
          factory =
            HelperViewModel.Factory(
              application.taskRepository,
              application.chatRepository,
              application.userRepository,
              application.sessionManager,
              application.safetyRepository,
            )
        )
      HelperFlowContainer(
        onBackToRoles = { navController.popBackStack() },
        onOpenSettings = { navController.navigate(Screen.Settings.route) },
        onSignIn = { navController.navigateClearingBackStack(Screen.Welcome.route) },
        viewModel = helperViewModel,
      )
    }
  }
}

@Composable
private fun authViewModel(application: FixhoraApplication): AuthViewModel =
  viewModel(factory = AuthViewModel.Factory(application.userRepository, application.sessionManager))

private fun UserRole.homeRoute(): String =
  when (this) {
    UserRole.CUSTOMER -> Screen.TaskFlow.route
    UserRole.HELPER -> Screen.HelperFlow.route
  }

/**
 * The screens the app opens with, the visible one last.
 *
 * The role used to be asked on every launch although it was stored, so seeing your own jobs took
 * three taps. The screens that would have led there still lie underneath: "back" on a role's first
 * screen is how the role is changed.
 *
 * [guestTasksWaiting] keeps a signed-in user on the role choice, because that is the screen that asks
 * whose the tasks posted without an account are. Opened past it, they would never be asked.
 */
internal fun startStack(session: Session, guestTasksWaiting: Boolean): List<String> {
  val home = session.activeRole?.homeRoute()
  return when {
    session.isSignedIn -> listOfNotNull(Screen.RoleSelection.route, home.takeUnless { guestTasksWaiting })
    // A guest who has not been in either role yet is new here.
    home == null -> listOf(Screen.Welcome.route)
    else -> listOf(Screen.Welcome.route, Screen.RoleSelection.route, home)
  }
}

/**
 * The splash, held until the app knows where to go next.
 *
 * It used to leave after its animation whether or not the session had been read by then, and took
 * "not read yet" to mean "signed out". On a slow phone, or on the first start after an update, a
 * signed-in user was shown the welcome screen as if their account were gone.
 */
@Composable
internal fun SplashRoute(resolveStart: suspend () -> List<String>, onReady: (routes: List<String>) -> Unit) {
  var animationDone by remember { mutableStateOf(false) }
  var start by remember { mutableStateOf<List<String>?>(null) }
  LaunchedEffect(Unit) { start = resolveStart() }

  val routes = start
  LaunchedEffect(animationDone, routes) { if (animationDone && routes != null) onReady(routes) }
  SplashScreen(onSplashComplete = { animationDone = true })
}

/**
 * Navigates and drops everything behind it.
 *
 * Used at every point where going "back" would return to a screen the user has finished with —
 * previously, pressing back after signing in landed on the sign-in form again.
 */
private fun NavHostController.navigateClearingBackStack(route: String) {
  navigate(route) {
    popUpTo(graph.id) { inclusive = true }
    launchSingleTop = true
  }
}
