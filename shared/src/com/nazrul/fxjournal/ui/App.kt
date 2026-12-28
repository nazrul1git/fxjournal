package com.nazrul.fxjournal.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.preloadFont
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.nazrul.fxjournal.presentation.BackupViewModel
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

private const val PRIVACY_URL = "https://nazrul404.github.io/fxjournal/privacy.html"
private const val FEEDBACK_URL = "https://t.me/FxJournalFeedback"
private val DESKTOP_WIDTH = 1100.dp

@OptIn(ExperimentalResourceApi::class)
@Composable
fun App() {
    // Used as a fallback for Bangla text, which the built-in font does not cover.
    val bangla by preloadFont(Res.font.noto_sans_bengali)
    val fonts = LocalFontFamilyResolver.current
    LaunchedEffect(bangla) { bangla?.let { fonts.preload(FontFamily(it)) } }
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
        Surface(Modifier.fillMaxSize()) { Shell() }
    }
}

@Composable
private fun Shell(viewModel: JournalViewModel = koinViewModel(), backup: BackupViewModel = koinViewModel()) {
    var moreTab by rememberSaveable { mutableStateOf(0) }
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

    BackupDialogs(backup)
    if (!state.status.loading && !state.status.loadFailed) CleanupDialog(state.data, backup)

    fun open(section: Section) {
        navigation.navigate(section.route) {
            popUpTo(Section.JOURNAL.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val desktop by backup.desktopView.collectAsStateWithLifecycle()
    val links = LocalUriHandler.current

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val small = maxWidth < 840.dp
        val wide = desktop || !small
        // Desktop view on a small screen keeps text readable and scrolls sideways.
        val page = if (desktop && maxWidth < DESKTOP_WIDTH) {
            Modifier.horizontalScroll(rememberScrollState()).requiredWidth(DESKTOP_WIDTH).fillMaxHeight()
        } else {
            Modifier.fillMaxSize()
        }
        Column(Modifier.fillMaxSize()) {
        // The section title and the links share one line, so no empty band is left above the page.
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val title = Section.entries.firstOrNull { it.route == route } ?: Section.JOURNAL
            Text(stringResource(title.label), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1)
            if (small) TopLink(stringResource(if (desktop) Res.string.mobile_view else Res.string.desktop_view)) {
                backup.setDesktopView(!desktop)
            }
            TopLink(stringResource(Res.string.feedback)) { links.openUri(FEEDBACK_URL) }
            TopLink(stringResource(Res.string.privacy_policy)) { links.openUri(PRIVACY_URL) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
        Box(page) {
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
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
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
                            composable(Section.DASHBOARD.route) { DashboardScreen(state, viewModel, wide) }
                            composable(Section.JOURNAL.route) { JournalScreen(state, viewModel, wide) }
                            composable(Section.ANALYSIS.route) { AnalysisScreen(state, viewModel, wide) }
                            composable(Section.CALENDAR.route) { CalendarScreen(state, viewModel) }
                            composable(Section.MORE.route) {
                                SettingsScreen(state.data, viewModel, backup, moreTab) { moreTab = it }
                            }
                        }
                    }
                    }
                }
            }
        }
    }
        }
        }
        }
}

@Composable
private fun TopLink(text: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 6.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
