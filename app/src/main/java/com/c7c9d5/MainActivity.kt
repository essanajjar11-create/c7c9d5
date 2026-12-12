package com.c7c9d5

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.c7c9d5.di.AppContainerProvider
import com.c7c9d5.ui.navigation.C7C9D5AppShell
import com.c7c9d5.ui.theme.C7C9D5Theme
import com.c7c9d5.ui.theme.ThemePreference

class MainActivity : ComponentActivity() {

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val container = (application as AppContainerProvider).container
        val prefs = getSharedPreferences("c7c9d5_ui_prefs", Context.MODE_PRIVATE)
        val savedTheme = runCatching {
            ThemePreference.valueOf(prefs.getString("theme_pref", ThemePreference.SYSTEM.name) ?: ThemePreference.SYSTEM.name)
        }.getOrDefault(ThemePreference.SYSTEM)
        val savedDynamic = prefs.getBoolean("dynamic_color", true)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            var themePreference by remember { mutableStateOf(savedTheme) }
            var dynamicColorEnabled by remember { mutableStateOf(savedDynamic) }

            C7C9D5Theme(
                themePreference = themePreference,
                dynamicColor = dynamicColorEnabled,
            ) {
                C7C9D5AppShell(
                    container = container,
                    widthSizeClass = windowSizeClass.widthSizeClass,
                    themePreference = themePreference,
                    dynamicColorEnabled = dynamicColorEnabled,
                    onThemePreferenceChange = { next ->
                        themePreference = next
                        prefs.edit().putString("theme_pref", next.name).apply()
                    },
                    onDynamicColorChange = { enabled ->
                        dynamicColorEnabled = enabled
                        prefs.edit().putBoolean("dynamic_color", enabled).apply()
                    },
                )
            }
        }
    }
}
