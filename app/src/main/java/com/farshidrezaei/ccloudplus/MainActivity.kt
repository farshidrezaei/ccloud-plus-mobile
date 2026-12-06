package com.farshidrezaei.ccloudplus

import android.Manifest
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.accompanist.systemuicontroller.rememberSystemUiController
import com.farshidrezaei.ccloudplus.core.theme.AppThemeMode
import com.farshidrezaei.ccloudplus.core.theme.CCloudColors
import com.farshidrezaei.ccloudplus.core.theme.CCloudTheme
import com.farshidrezaei.ccloudplus.core.theme.ThemeManager
import com.farshidrezaei.ccloudplus.core.update.AppUpdateManager
import com.farshidrezaei.ccloudplus.core.update.UpdateInfo
import com.farshidrezaei.ccloudplus.core.utils.DeviceUtils
import com.farshidrezaei.ccloudplus.ui.components.UpdateToastBanner
import com.farshidrezaei.ccloudplus.ui.navigation.AppNavigation
import com.farshidrezaei.ccloudplus.ui.navigation.AppScreens
import com.farshidrezaei.ccloudplus.ui.navigation.GlassBottomNavigation
import com.farshidrezaei.ccloudplus.ui.navigation.GlassSidebarNavigation

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        if (!DeviceUtils.isTv(this)) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            enableEdgeToEdge()
        }
        
        setContent {
            CCloudTheme {
                MainApp()
            }
        }
    }
}

@Composable
fun MainApp() {
    val context = LocalContext.current
    val isTv = remember { DeviceUtils.isTv(context) }
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val isDark = when (ThemeManager.currentThemeMode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    val systemUiController = rememberSystemUiController()
    LaunchedEffect(isDark) {
        systemUiController.setStatusBarColor(
            color = Color.Transparent,
            darkIcons = !isDark
        )
        systemUiController.setNavigationBarColor(
            color = Color.Transparent,
            darkIcons = !isDark
        )
    }

    val currentScreen = remember(currentRoute) {
        when {
            currentRoute?.startsWith("single_movie") == true -> AppScreens.SingleMovie
            currentRoute?.startsWith("single_series") == true -> AppScreens.SingleSeries
            currentRoute?.startsWith("country") == true -> AppScreens.Country
            currentRoute == "favorites" -> AppScreens.Favorites
            currentRoute == "about" -> AppScreens.About
            currentRoute == "downloads" -> AppScreens.Downloads
            currentRoute == "settings" -> AppScreens.Settings
            else -> AppScreens.navigationItems.find { it.route == currentRoute } ?: AppScreens.Home
        }
    }

    var availableUpdate by remember { mutableStateOf<UpdateInfo?>(null) }
    var isUpdateToastDismissed by remember { mutableStateOf(false) }
    var pendingDownloadUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        pendingDownloadUpdate?.let { info ->
            pendingDownloadUpdate = null
            AppUpdateManager.downloadAndInstall(context, info)
        }
    }

    LaunchedEffect(Unit) {
        availableUpdate = AppUpdateManager.checkForUpdate(context)
    }

    // Enforce 100% Native RTL Layout
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (isDark) CCloudColors.BackgroundOled else CCloudColors.BackgroundLight)
        ) {
            if (isTv) {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (currentScreen.showSidebar) {
                        GlassSidebarNavigation(navController = navController)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        AppNavigation(navController = navController)
                    }
                }
            } else {
                Scaffold(
                    containerColor = if (isDark) CCloudColors.BackgroundOled else CCloudColors.BackgroundLight,
                    contentWindowInsets = WindowInsets.statusBars,
                    bottomBar = {
                        if (currentScreen.showBottomBar) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            ) {
                                GlassBottomNavigation(navController = navController)
                            }
                        }
                    }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                top = innerPadding.calculateTopPadding(),
                                bottom = innerPadding.calculateBottomPadding()
                            )
                    ) {
                        AppNavigation(navController = navController)
                    }
                }
            }

            // Floating update toast banner when a newer GitHub release is available
            val updateToShow = availableUpdate
            AnimatedVisibility(
                visible = updateToShow != null && !isUpdateToastDismissed,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = if (!isTv && currentScreen.showBottomBar) 84.dp else 20.dp
                    )
            ) {
                if (updateToShow != null) {
                    UpdateToastBanner(
                        updateInfo = updateToShow,
                        onDownload = {
                            isUpdateToastDismissed = true
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) != PackageManager.PERMISSION_GRANTED
                            ) {
                                pendingDownloadUpdate = updateToShow
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                AppUpdateManager.downloadAndInstall(context, updateToShow)
                            }
                        },
                        onDismiss = { isUpdateToastDismissed = true }
                    )
                }
            }
        }
    }
}
