package com.lumenconnection.stream.ui

import com.lumenconnection.stream.ui.screens.RemoteScreen
import com.lumenconnection.stream.ui.screens.RecapScreen
import com.lumenconnection.stream.ui.screens.GapScreen
import com.lumenconnection.stream.ui.screens.Gap
import com.lumenconnection.stream.ui.screens.CareScreen
import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lumenconnection.stream.Graph
import com.lumenconnection.stream.R
import com.lumenconnection.stream.library.Smart
import com.lumenconnection.stream.player.PlayerController
import com.lumenconnection.stream.ui.screens.AppearanceScreen
import com.lumenconnection.stream.ui.screens.ArtistScreen
import com.lumenconnection.stream.ui.screens.AutoScreen
import com.lumenconnection.stream.ui.screens.ConverterScreen
import com.lumenconnection.stream.ui.screens.DownloadsScreen
import com.lumenconnection.stream.ui.screens.HelpScreen
import com.lumenconnection.stream.ui.screens.HomeScreen
import com.lumenconnection.stream.ui.screens.LibraryScreen
import com.lumenconnection.stream.ui.screens.LikedScreen
import com.lumenconnection.stream.ui.screens.PlaylistScreen
import com.lumenconnection.stream.ui.screens.RepairScreen
import com.lumenconnection.stream.ui.screens.RuleEditorScreen
import com.lumenconnection.stream.ui.screens.RulePlaylistScreen
import com.lumenconnection.stream.ui.screens.SearchScreen
import com.lumenconnection.stream.ui.screens.SettingsScreen
import com.lumenconnection.stream.ui.screens.SoundScreen
import com.lumenconnection.stream.ui.screens.SyncScreen
import com.lumenconnection.stream.ui.screens.VideoScreen
import com.lumenconnection.stream.ui.theme.Bathed
import com.lumenconnection.stream.ui.theme.Lumen
import com.lumenconnection.stream.ui.theme.LumenText
import com.lumenconnection.stream.ui.theme.skinBackdrop
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val LIBRARY = "library"
    const val DOWNLOADS = "downloads"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val APPEARANCE = "settings/appearance"
    const val SOUND = "settings/sound"
    const val SYNC = "sync"
    const val HELP = "help"
    const val REPAIR = "repair"
    const val CARE = "care"
    const val GAP = "care/{name}"
    const val RECAP = "recap"
    const val REMOTE = "remote"
    const val ARTIST = "artist/{name}"
    const val AUTO = "auto/{name}"
    const val RULES = "rules/{id}"
    const val EDIT_RULES = "rules/{id}/edit"
    const val LIKED = "liked"
    const val PLAYLIST = "playlist/{id}"
    const val VIDEO = "video/{id}"
    const val CONVERT = "convert?uri={uri}"

    fun playlist(id: Long) = "playlist/$id"
    fun artist(name: String) = "artist/${Uri.encode(name)}"
    fun auto(list: Smart) = "auto/${list.name}"
    fun care(gap: Gap) = "care/${gap.name}"
    fun rules(id: Long) = "rules/$id"
    fun editRules(id: Long) = "rules/$id/edit"
    fun video(id: Long) = "video/$id"
    fun convert(uri: String? = null) = if (uri == null) "convert" else "convert?uri=${Uri.encode(uri)}"
}

private enum class Tab(val route: String, val label: Int, val icon: ImageVector) {
    Home(Routes.HOME, R.string.nav_home, Icons.Rounded.Home),
    Library(Routes.LIBRARY, R.string.nav_library, Icons.Rounded.LibraryMusic),
    Downloads(Routes.DOWNLOADS, R.string.nav_downloads, Icons.Rounded.Download),
    Search(Routes.SEARCH, R.string.nav_search, Icons.Rounded.Search),
}

@Composable
fun AppNav(sharedUrl: String?, onSharedUrlConsumed: () -> Unit) {
    val nav = rememberNavController()
    val resources = LocalResources.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    var expanded by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val failed by PlayerController.playbackError.collectAsStateWithLifecycle()
    val active by remember { Graph.downloads.downloadDao().observeActiveCount() }
        .collectAsStateWithLifecycle(0)

    LaunchedEffect(sharedUrl) {
        if (sharedUrl != null) {
            expanded = false
            nav.openTab(Routes.DOWNLOADS)
        }
    }
    LaunchedEffect(failed) {
        failed?.let {
            PlayerController.consumeError()
            val text = when (it.why) {
                PlayerController.Why.BROKEN -> R.string.song_play_error
                PlayerController.Why.UNPAIRED -> R.string.song_only_on_pc
                PlayerController.Why.UNREACHABLE -> R.string.song_pc_unreachable
                PlayerController.Why.NOT_SENT -> R.string.song_pc_not_sent
            }
            snackbar.showSnackbar(resources.getString(text, it.title))
        }
    }

    val context = LocalContext.current
    LaunchedEffect(Unit) { News.atStart(context) }
    LaunchedEffect(Unit) {
        // Um aviso novo toma o lugar do que está na tela.
        Notices.current.filterNotNull().collectLatest { notice ->
            val undo = notice.undo
            val answer = snackbar.showSnackbar(
                notice.text,
                actionLabel = if (undo != null) resources.getString(R.string.action_undo) else null,
                duration = if (undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            Notices.done(notice)
            if (answer == SnackbarResult.ActionPerformed) undo?.invoke()
        }
    }
    val open: (String) -> Unit = {
        expanded = false
        nav.open(it)
    }

    val scope = rememberCoroutineScope()
    val motion = Lumen.motion
    val sheet = remember { PlayerSheet(expanded) }
    val covering by remember { derivedStateOf { sheet.at.value > 0f } }
    // Voltar, abrir outra tela ou receber um link também fecham o player.
    LaunchedEffect(expanded) { sheet.settle(expanded, motion) }
    val settle: (Boolean) -> Unit = {
        expanded = it
        scope.launch { sheet.settle(it, motion) }
    }
    val page = remember { PageTone() }

    CompositionLocalProvider(LocalOpen provides open, LocalPageTone provides page) {
        Bathed(page.tone) {
        Box(
            Modifier
                .fillMaxSize()
                // Antes do primeiro toque: é ela que converte o dedo em quanto o player abriu.
                .onSizeChanged { sheet.height = it.height.toFloat().coerceAtLeast(1f) }
                .background(Lumen.colors.bg)
                .skinBackdrop(),
        ) {
            // O vídeo ocupa a tela toda, sem barra nem player de música.
            val chrome = route != Routes.VIDEO
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val rail = maxWidth >= 600.dp
                Row(Modifier.fillMaxSize()) {
                    if (rail && chrome) SideRail(nav, active)
                    Column(Modifier.weight(1f)) {
                        var bars by remember { mutableIntStateOf(0) }
                        val sides = if (rail && chrome) WindowInsetsSides.Top + WindowInsetsSides.End
                        else WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                        Box(
                            Modifier
                                .weight(1f)
                                .then(
                                    if (chrome) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
                                    else Modifier
                                )
                                // As barras já afastam a tela do teclado: só falta o resto.
                                .consumeWindowInsets(PaddingValues(bottom = with(LocalDensity.current) { bars.toDp() })),
                        ) {
                            Screens(nav, sharedUrl, onSharedUrlConsumed)
                        }
                        Column(Modifier.onSizeChanged { bars = it.height }) {
                            if (chrome) {
                                MiniPlayer(
                                    sheet,
                                    settle,
                                    modifier = if (rail) Modifier.navigationBarsPadding() else Modifier,
                                )
                                if (!rail) BottomBar(nav, active)
                            }
                        }
                    }
                }
            }

            if (chrome && (expanded || covering)) NowPlaying(sheet, settle, onSound = { open(Routes.SOUND) })
            // Por cima do player também: dá para editar e desfazer dali.
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                    .padding(bottom = if (chrome && !expanded) 136.dp else 16.dp),
            ) {
                Snackbar(
                    it,
                    shape = RoundedCornerShape(Lumen.dimens.radius),
                    containerColor = Lumen.colors.hover,
                    contentColor = Lumen.colors.text,
                    actionColor = Lumen.colors.accent,
                )
            }
            NewsDialog(open)
        }
        }
    }
}

@Composable
private fun Screens(nav: NavHostController, sharedUrl: String?, onSharedUrlConsumed: () -> Unit) {
    val id = listOf(navArgument("id") { type = NavType.LongType })
    val back: () -> Unit = { nav.popBackStack() }
    val fade = if (Lumen.motion) 160 else 0
    NavHost(
        nav,
        startDestination = Routes.HOME,
        modifier = Modifier.fillMaxSize(),
        enterTransition = { fadeIn(tween(fade)) },
        exitTransition = { fadeOut(tween(fade)) },
    ) {
        composable(Routes.HOME) { HomeScreen(nav::open) }
        composable(Routes.LIBRARY) { LibraryScreen(nav::open) }
        composable(Routes.DOWNLOADS) { DownloadsScreen(sharedUrl, onSharedUrlConsumed, nav::open) }
        composable(Routes.SEARCH) { SearchScreen(nav::open) }
        composable(Routes.SETTINGS) { SettingsScreen(back, nav::open) }
        composable(Routes.APPEARANCE) { AppearanceScreen(back) }
        composable(Routes.SOUND) { SoundScreen(back) }
        composable(Routes.SYNC) { SyncScreen(back, nav::open) }
        composable(Routes.LIKED) { LikedScreen(back) }
        composable(Routes.HELP) { HelpScreen(back) }
        composable(Routes.REPAIR) { RepairScreen(back) }
        composable(Routes.CARE) { CareScreen(back, nav::open) }
        composable(Routes.GAP) { entry ->
            GapScreen(Gap.entries.first { it.name == entry.arguments?.getString("name") }, back)
        }
        composable(Routes.RECAP) { RecapScreen(back) }
        composable(Routes.REMOTE) { RemoteScreen(back, nav::open) }
        composable(Routes.ARTIST) { ArtistScreen(it.arguments?.getString("name").orEmpty(), back) }
        composable(Routes.AUTO) { entry ->
            AutoScreen(Smart.entries.first { it.name == entry.arguments?.getString("name") }, back)
        }
        composable(Routes.RULES, id) { RulePlaylistScreen(it.arguments?.getLong("id") ?: 0, back, nav::open) }
        composable(Routes.EDIT_RULES, id) { entry ->
            val editing = entry.arguments?.getLong("id") ?: 0
            RuleEditorScreen(editing, back) { saved ->
                nav.popBackStack()
                if (editing == 0L) nav.open(Routes.rules(saved))
            }
        }
        composable(Routes.CONVERT, listOf(navArgument("uri") { type = NavType.StringType; nullable = true })) {
            ConverterScreen(it.arguments?.getString("uri"), back)
        }
        composable(Routes.PLAYLIST, id) { PlaylistScreen(it.arguments?.getLong("id") ?: 0, back) }
        composable(Routes.VIDEO, id) { VideoScreen(it.arguments?.getLong("id") ?: 0, back) }
    }
}

/** Abas não empilham: cada uma guarda onde estava e o voltar vai para o início. */
private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.startDestinationId) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private fun NavHostController.open(route: String) {
    if (Tab.entries.any { it.route == route }) openTab(route)
    else navigate(route) { launchSingleTop = true }
}

@Composable
private fun selectedTab(nav: NavHostController): Tab? {
    val entry by nav.currentBackStackEntryAsState()
    val routes = entry?.destination?.hierarchy?.mapNotNull { it.route }?.toSet().orEmpty()
    return Tab.entries.firstOrNull { it.route in routes }
}

@Composable
private fun BottomBar(nav: NavHostController, active: Int) {
    val selected = selectedTab(nav)
    Row(
        Modifier
            .fillMaxWidth()
            .background(Lumen.colors.bar)
            .navigationBarsPadding()
            .height(66.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) { Tab.entries.forEach { TabItem(it, it == selected, active, Modifier.weight(1f)) { nav.openTab(it.route) } } }
}

@Composable
private fun RowScope.SideRail(nav: NavHostController, active: Int) {
    val selected = selectedTab(nav)
    Column(
        Modifier
            .fillMaxHeight()
            .background(Lumen.colors.bar)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical + WindowInsetsSides.Start))
            .width(88.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) { Tab.entries.forEach { TabItem(it, it == selected, active, Modifier.fillMaxWidth()) { nav.openTab(it.route) } } }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, active: Int, modifier: Modifier, onClick: () -> Unit) {
    val c = Lumen.colors
    Column(
        modifier
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            Modifier
                .clip(CircleShape)
                .background(if (selected) c.selected else Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            BadgedBox(badge = {
                if (tab == Tab.Downloads && active > 0) {
                    Badge(containerColor = c.accent, contentColor = c.onAccent) { Text("$active") }
                }
            }) {
                Icon(tab.icon, null, tint = if (selected) c.text else c.muted, modifier = Modifier.size(24.dp))
            }
        }
        Text(
            stringResource(tab.label),
            style = LumenText.label.copy(
                color = if (selected) c.text else c.muted,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}
