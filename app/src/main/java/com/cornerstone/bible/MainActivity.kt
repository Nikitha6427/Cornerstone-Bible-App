package com.cornerstone.bible

import android.content.Intent
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cornerstone.bible.core.database.prefs.UserPreferences
import com.cornerstone.bible.core.database.prefs.UserPreferencesRepository
import com.cornerstone.bible.core.designsystem.theme.CornerstoneTheme
import com.cornerstone.bible.core.designsystem.theme.CornerstoneThemeMode
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    @Inject
    lateinit var prefsRepo: UserPreferencesRepository

    private var deepLinkUri by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkUri = intent?.data?.toString()

        setContent {
            val prefs by prefsRepo.preferences.collectAsStateWithLifecycle(initialValue = UserPreferences())
            val themeMode = CornerstoneThemeMode.fromKey(prefs.themeMode)

            LaunchedEffect(themeMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (themeMode.isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (themeMode.isDark) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                    },
                )
            }

            CornerstoneTheme(
                themeMode = themeMode,
                highContrast = prefs.highContrast,
                reducedMotion = prefs.reducedMotion,
            ) {
                CornerstoneRootNavigation(
                    pendingDeepLink = deepLinkUri,
                    onConsumeDeepLink = { deepLinkUri = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        deepLinkUri = intent.data?.toString()
    }
}
