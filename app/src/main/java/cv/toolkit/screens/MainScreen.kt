package cv.toolkit.screens

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import cv.toolkit.R
import cv.toolkit.navigation.DataCountry
import cv.toolkit.navigation.Screen
import cv.toolkit.navigation.Tool
import cv.toolkit.navigation.ToolCategory

enum class MainTab(@param:StringRes val label: Int, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME(R.string.nav_home, Icons.Outlined.Home, Icons.Filled.Home),
    TOOLS(R.string.nav_tools, Icons.Outlined.GridView, Icons.Filled.GridView),
    DATA(R.string.nav_data, Icons.Outlined.Public, Icons.Filled.Public),
    SETTINGS(R.string.settings_title, Icons.Outlined.Settings, Icons.Filled.Settings),
}

/** Hosts the four top-level tabs. Each keeps its own scroll position while you switch. */
@Composable
fun MainScreen(navController: NavController, initialTab: MainTab = MainTab.HOME) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    var category by rememberSaveable { mutableStateOf<ToolCategory?>(null) }
    var country by rememberSaveable { mutableStateOf(DataCountry.MALAYSIA) }
    var query by rememberSaveable { mutableStateOf("") }
    var focusSearch by rememberSaveable { mutableStateOf(false) }
    val tabStates = rememberSaveableStateHolder()
    val openTool: (Tool) -> Unit = { navController.navigate(it.route) { launchSingleTop = true } }

    BackHandler(enabled = tab != MainTab.HOME) { tab = MainTab.HOME }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                MainTab.entries.forEach { item ->
                    val selected = item == tab
                    NavigationBarItem(
                        selected = selected,
                        onClick = { tab = item },
                        icon = { Icon(if (selected) item.selectedIcon else item.icon, null) },
                        label = { Text(stringResource(item.label), maxLines = 1) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            tabStates.SaveableStateProvider(tab.name) {
                when (tab) {
                    MainTab.HOME -> HomeTab(
                        onOpen = openTool,
                        onSearch = {
                            category = null
                            focusSearch = true
                            tab = MainTab.TOOLS
                        },
                        onCategory = {
                            category = it
                            query = ""
                            tab = MainTab.TOOLS
                        },
                        onCountry = {
                            country = it
                            tab = MainTab.DATA
                        },
                    )
                    MainTab.TOOLS -> ToolsTab(
                        query = query,
                        onQueryChange = { query = it },
                        category = category,
                        onCategoryChange = { category = it },
                        focusSearch = focusSearch,
                        onSearchFocused = { focusSearch = false },
                        onOpen = openTool,
                    )
                    MainTab.DATA -> DataTab(country = country, onCountryChange = { country = it }, onOpen = openTool)
                    MainTab.SETTINGS -> SettingsTab(onOpenLegal = { navController.navigate(Screen.Legal.of(it)) { launchSingleTop = true } })
                }
            }
        }
    }
}
