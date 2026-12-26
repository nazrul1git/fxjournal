package com.nazrul.fxjournal.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nazrul.fxjournal.presentation.JournalViewModel
import com.nazrul.fxjournal.res.*
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

private enum class Section(val route: String, val label: StringResource, val icon: DrawableResource) {
    DASHBOARD("dashboard", Res.string.nav_dashboard, Res.drawable.ic_dashboard),
    JOURNAL("journal", Res.string.nav_journal, Res.drawable.ic_journal),
    ANALYSIS("analysis", Res.string.nav_analysis, Res.drawable.ic_analysis),
    CALENDAR("calendar", Res.string.nav_calendar, Res.drawable.ic_calendar),
    MORE("more", Res.string.nav_more, Res.drawable.ic_more),
}

@Composable
fun App() {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) { Shell() }
    }
}

@Composable
private fun Shell(viewModel: JournalViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val navigation = rememberNavController()
    val route = navigation.currentBackStackEntryAsState().value?.destination?.route
    val snackbar = remember { SnackbarHostState() }

    val removed = state.status.removedOrder
    val removedText = stringResource(Res.string.order_removed)
    val undoText = stringResource(Res.string.undo)
    LaunchedEffect(removed) {
        if (removed != null) {
            val result = snackbar.showSnackbar(removedText, undoText, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.undoRemove(removed)
            viewModel.forgetRemoved()
        }
    }
    state.status.actionError?.let { MessageDialog(errorText(it), viewModel::clearError) }

    fun open(section: Section) {
        navigation.navigate(section.route) {
            popUpTo(Section.JOURNAL.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val wide = maxWidth >= 840.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (!wide) NavigationBar {
                    Section.entries.forEach { section ->
                        NavigationBarItem(
                            selected = route == section.route,
                            onClick = { open(section) },
                            icon = { Icon(painterResource(section.icon), contentDescription = null) },
                            label = { Text(stringResource(section.label), maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
            },
        ) { padding ->
            Row(Modifier.fillMaxSize().padding(padding)) {
                if (wide) NavigationRail {
                    Section.entries.forEach { section ->
                        NavigationRailItem(
                            selected = route == section.route,
                            onClick = { open(section) },
                            icon = { Icon(painterResource(section.icon), contentDescription = null) },
                            label = { Text(stringResource(section.label)) },
                        )
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when {
                        state.status.loading -> Centered(stringResource(Res.string.loading))
                        state.status.loadFailed -> Column(
                            Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(stringResource(Res.string.load_failed), Modifier.padding(16.dp))
                            Button(onClick = viewModel::load) { Text(stringResource(Res.string.retry)) }
                        }
                        else -> NavHost(navigation, startDestination = Section.JOURNAL.route) {
                            composable(Section.DASHBOARD.route) { Centered(stringResource(Res.string.coming_phase4)) }
                            composable(Section.JOURNAL.route) { JournalScreen(state, viewModel, wide) }
                            composable(Section.ANALYSIS.route) { Centered(stringResource(Res.string.coming_phase5)) }
                            composable(Section.CALENDAR.route) { Centered(stringResource(Res.string.coming_phase4)) }
                            composable(Section.MORE.route) { SettingsScreen(state.data.settings, viewModel) }
                        }
                    }
                }
            }
        }
    }
}
