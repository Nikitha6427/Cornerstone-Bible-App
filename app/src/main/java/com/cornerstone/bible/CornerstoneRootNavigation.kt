package com.cornerstone.bible

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.cornerstone.bible.feature.home.HomeScreen
import com.cornerstone.bible.feature.library.LibraryScreen
import com.cornerstone.bible.feature.plans.PlansScreen
import com.cornerstone.bible.feature.reader.ReaderScreen
import com.cornerstone.bible.feature.search.SearchScreen
import com.cornerstone.bible.feature.settings.ProfileSettingsScreen

private data class TopLevelDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

private val TOP_LEVEL_DESTINATIONS = listOf(
    TopLevelDestination("home", R.string.nav_home, Icons.Outlined.Home),
    TopLevelDestination("bible", R.string.nav_bible, Icons.AutoMirrored.Outlined.MenuBook),
    TopLevelDestination("library", R.string.nav_library, Icons.Outlined.Bookmarks),
    TopLevelDestination("profile", R.string.nav_profile, Icons.Outlined.PersonOutline),
)

@Composable
fun CornerstoneRootNavigation(
    pendingDeepLink: String?,
    onConsumeDeepLink: () -> Unit,
) {
    val navController = rememberNavController()
    var isImmersiveReader by remember { mutableStateOf(false) }

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: "home"
    val isTopLevel = currentRoute in setOf("home", "bible", "library", "profile") || currentRoute.startsWith("bible?")

    fun navigateToReader(translationId: String?, bookId: String, chapter: Int, verse: Int = 1) {
        val trParam = translationId ?: ""
        navController.navigate("bible?tr=$trParam&book=$bookId&ch=$chapter&v=$verse") {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
        }
    }

    // Handle widget & notification deep links (cornerstone://reader/{tr}/{book}/{ch}/{v} or cornerstone://plans)
    LaunchedEffect(pendingDeepLink) {
        val raw = pendingDeepLink ?: return@LaunchedEffect
        val uri = runCatching { Uri.parse(raw) }.getOrNull()
        when (uri?.host) {
            "plans" -> navController.navigate("plans") { launchSingleTop = true }
            "search" -> navController.navigate("search") { launchSingleTop = true }
            "reader" -> {
                val segs = uri.pathSegments
                if (segs.size >= 3) {
                    val tr = segs[0]
                    val book = segs[1]
                    val ch = segs[2].toIntOrNull() ?: 1
                    val v = segs.getOrNull(3)?.toIntOrNull() ?: 1
                    navigateToReader(tr, book, ch, v)
                } else {
                    navController.navigate("bible") { launchSingleTop = true }
                }
            }
            "home" -> navController.navigate("home") { launchSingleTop = true }
        }
        onConsumeDeepLink()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp
        val showPrimaryNav = isTopLevel && !isImmersiveReader

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavigationRail && showPrimaryNav) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Spacer(Modifier.height(16.dp))
                    TOP_LEVEL_DESTINATIONS.forEach { dest ->
                        val selected = currentRoute == dest.route || (dest.route == "bible" && currentRoute.startsWith("bible"))
                        NavigationRailItem(
                            selected = selected,
                            onClick = {
                                isImmersiveReader = false
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                }
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    if (!useNavigationRail) {
                        AnimatedVisibility(
                            visible = showPrimaryNav,
                            enter = slideInVertically { it },
                            exit = slideOutVertically { it },
                        ) {
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp,
                            ) {
                                TOP_LEVEL_DESTINATIONS.forEach { dest ->
                                    val selected = currentRoute == dest.route || (dest.route == "bible" && currentRoute.startsWith("bible"))
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = {
                                            isImmersiveReader = false
                                            navController.navigate(dest.route) {
                                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        icon = { Icon(dest.icon, contentDescription = stringResource(dest.labelRes)) },
                                        label = { Text(stringResource(dest.labelRes)) },
                                    )
                                }
                            }
                        }
                    }
                },
            ) { innerPadding ->
                NavHost(
                    navController = navController,
                    startDestination = "home",
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            bottom = if (!useNavigationRail && showPrimaryNav) innerPadding.calculateBottomPadding() else 0.dp,
                        ),
                ) {
                    composable("home") {
                        LaunchedEffect(Unit) { isImmersiveReader = false }
                        HomeScreen(
                            onOpenReader = { tr, book, ch, v -> navigateToReader(tr, book, ch, v) },
                            onOpenSearch = { navController.navigate("search") },
                            onOpenPlans = { navController.navigate("plans") },
                            onOpenLibrary = {
                                navController.navigate("library") {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                        )
                    }

                    composable(
                        route = "bible?tr={tr}&book={book}&ch={ch}&v={v}",
                        arguments = listOf(
                            navArgument("tr") { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument("book") { type = NavType.StringType; nullable = true; defaultValue = null },
                            navArgument("ch") { type = NavType.IntType; defaultValue = -1 },
                            navArgument("v") { type = NavType.IntType; defaultValue = 1 },
                        ),
                    ) { entry ->
                        val tr = entry.arguments?.getString("tr")?.takeIf { it.isNotBlank() }
                        val book = entry.arguments?.getString("book")?.takeIf { it.isNotBlank() }
                        val ch = entry.arguments?.getInt("ch")?.takeIf { it > 0 }
                        val v = entry.arguments?.getInt("v") ?: 1
                        ReaderScreen(
                            initialTranslationId = tr,
                            initialBookId = book,
                            initialChapter = ch,
                            initialVerse = v,
                            onImmersiveModeChanged = { isImmersiveReader = it },
                            onOpenSearch = { navController.navigate("search") },
                        )
                    }

                    composable("library") {
                        LaunchedEffect(Unit) { isImmersiveReader = false }
                        LibraryScreen(
                            onOpenPassage = { tr, book, ch, v -> navigateToReader(tr, book, ch, v) },
                        )
                    }

                    composable("profile") {
                        LaunchedEffect(Unit) { isImmersiveReader = false }
                        ProfileSettingsScreen(
                            onOpenPlans = { navController.navigate("plans") },
                        )
                    }

                    composable("search") {
                        LaunchedEffect(Unit) { isImmersiveReader = false }
                        SearchScreen(
                            onBack = { navController.popBackStack() },
                            onOpenResult = { tr, book, ch, v -> navigateToReader(tr, book, ch, v) },
                        )
                    }

                    composable("plans") {
                        LaunchedEffect(Unit) { isImmersiveReader = false }
                        PlansScreen(
                            onBack = { navController.popBackStack() },
                            onOpenChapter = { book, ch -> navigateToReader(null, book, ch, 1) },
                        )
                    }
                }
            }
        }
    }
}
