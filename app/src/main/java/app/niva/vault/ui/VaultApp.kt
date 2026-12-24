package app.niva.vault.ui

import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.niva.vault.session.VaultSession
import app.niva.vault.ui.albums.AlbumDetailScreen
import app.niva.vault.ui.albums.AlbumsScreen
import app.niva.vault.ui.albums.PickFromVaultScreen
import app.niva.vault.ui.components.FloatingNavBar
import app.niva.vault.ui.components.ImportProgressCard
import app.niva.vault.ui.components.NavTab
import app.niva.vault.ui.library.LibraryScreen
import app.niva.vault.ui.files.AudioPlayerScreen
import app.niva.vault.ui.files.DocumentScreen
import app.niva.vault.ui.files.FilesScreen
import app.niva.vault.storage.FileTypes
import app.niva.vault.ui.privacy.BackupScreen
import app.niva.vault.ui.privacy.ChangeSecretScreen
import app.niva.vault.ui.privacy.NewRecoveryKeyScreen
import app.niva.vault.ui.privacy.PrivacyScreen
import app.niva.vault.ui.privacy.SecurityModelScreen
import app.niva.vault.ui.privacy.TrashScreen
import app.niva.vault.ui.theme.Motion
import app.niva.vault.ui.theme.Niva
import app.niva.vault.ui.viewer.ViewerScreen

object Routes {
    const val LIBRARY = "library"
    const val FILES = "files"
    const val AUDIO = "audio"
    const val DOCUMENT = "document/{id}"
    const val ALBUMS = "albums"
    const val PRIVACY = "privacy"
    const val VIEWER = "viewer"
    const val ALBUM = "album/{id}"
    const val PICK = "pick/{albumId}"
    const val TRASH = "trash"
    const val BACKUP = "backup"
    const val CHANGE_SECRET = "change-secret"
    const val NEW_RECOVERY = "new-recovery"
    const val SECURITY_MODEL = "security-model"
    fun document(id: String) = "document/$id"
    fun album(id: String) = "album/$id"
    fun pick(albumId: String) = "pick/$albumId"
    val tabs = setOf(LIBRARY, FILES, ALBUMS, PRIVACY)
}

@Composable
fun VaultApp(session: VaultSession) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val queue = remember { ViewerQueue() }

    // Unlock reveal: the vault rises in gently from the lock screen.
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, Motion.enter(Motion.LONG)) }

    var pendingAlbum by remember { mutableStateOf<String?>(null) }
    val galleryLauncher = rememberExternalLauncher(ActivityResultContracts.PickMultipleVisualMedia()) { uris: List<Uri> ->
        session.importer.start(uris, pendingAlbum)
    }
    val filesLauncher = rememberExternalLauncher(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        session.importer.start(uris, pendingAlbum)
    }
    val importActions = remember {
        object : ImportActions {
            override fun fromGallery(albumId: String?) {
                pendingAlbum = albumId
                galleryLauncher(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            }
            override fun fromFiles(albumId: String?) {
                pendingAlbum = albumId
                filesLauncher(FileTypes.pickerVisual)
            }
            override fun fromDocuments(mimeTypes: Array<String>, albumId: String?) {
                pendingAlbum = albumId
                filesLauncher(mimeTypes)
            }
        }
    }

    CompositionLocalProvider(LocalViewerQueue provides queue, LocalImportActions provides importActions) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Niva.colors.background)
                .graphicsLayer {
                    alpha = reveal.value
                    val s = 0.96f + 0.04f * reveal.value
                    scaleX = s; scaleY = s
                }
        ) {
            SharedTransitionLayout {
                CompositionLocalProvider(LocalSharedScope provides this) {
                    VaultNavHost(nav)
                }
            }
            AnimatedVisibility(
                visible = route in Routes.tabs,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(Motion.enter()) { it } + fadeIn(),
                exit = slideOutVertically(Motion.exit()) { it } + fadeOut(),
            ) {
                Column(Modifier.navigationBarsPadding().padding(bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ImportProgressCard(session.importer)
                    FloatingNavBar(
                        selected = when (route) { Routes.FILES -> NavTab.Files; Routes.ALBUMS -> NavTab.Albums; Routes.PRIVACY -> NavTab.Privacy; else -> NavTab.Library },
                        onSelect = { tab ->
                            val target = when (tab) { NavTab.Library -> Routes.LIBRARY; NavTab.Files -> Routes.FILES; NavTab.Albums -> Routes.ALBUMS; NavTab.Privacy -> Routes.PRIVACY }
                            nav.navigate(target) {
                                popUpTo(Routes.LIBRARY) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun VaultNavHost(nav: NavHostController) {
    NavHost(
        navController = nav,
        startDestination = Routes.LIBRARY,
        enterTransition = { fadeIn(Motion.enter()) + slideInHorizontally(Motion.enter()) { it / 12 } },
        exitTransition = { fadeOut(Motion.exit()) },
        popEnterTransition = { fadeIn(Motion.enter()) },
        popExitTransition = { fadeOut(Motion.exit()) + slideOutHorizontally(Motion.exit()) { it / 12 } },
    ) {
        tab(Routes.LIBRARY) { LibraryScreen(nav) }
        tab(Routes.FILES) { FilesScreen(nav) }
        tab(Routes.ALBUMS) { AlbumsScreen(nav) }
        tab(Routes.PRIVACY) { PrivacyScreen(nav) }
        composable(
            Routes.VIEWER,
            enterTransition = { fadeIn(Motion.enter()) },
            exitTransition = { fadeOut(Motion.exit()) },
            popExitTransition = { fadeOut(Motion.exit(Motion.MEDIUM)) },
        ) {
            CompositionLocalProvider(LocalAnimatedScope provides this) { ViewerScreen(nav) }
        }
        composable(Routes.AUDIO, enterTransition = { slideInVertically(Motion.enter()) { it / 6 } + fadeIn() }, popExitTransition = { slideOutVertically(Motion.exit()) { it / 6 } + fadeOut() }) {
            AudioPlayerScreen(nav)
        }
        composable(Routes.DOCUMENT) { e -> DocumentScreen(nav, e.arguments?.getString("id").orEmpty()) }
        composable(Routes.ALBUM) { e ->
            CompositionLocalProvider(LocalAnimatedScope provides this) { AlbumDetailScreen(nav, e.arguments?.getString("id").orEmpty()) }
        }
        composable(Routes.PICK, enterTransition = { slideInVertically(Motion.enter()) { it / 8 } + fadeIn() }, popExitTransition = { slideOutVertically(Motion.exit()) { it / 8 } + fadeOut() }) { e ->
            PickFromVaultScreen(nav, e.arguments?.getString("albumId").orEmpty())
        }
        composable(Routes.TRASH) { TrashScreen(nav) }
        composable(Routes.BACKUP) { BackupScreen(nav) }
        composable(Routes.CHANGE_SECRET) { ChangeSecretScreen(nav) }
        composable(Routes.NEW_RECOVERY) { NewRecoveryKeyScreen(nav) }
        composable(Routes.SECURITY_MODEL) { SecurityModelScreen(nav) }
    }
}

private fun androidx.navigation.NavGraphBuilder.tab(route: String, content: @Composable () -> Unit) {
    composable(
        route,
        enterTransition = { if (initialState.destination.route in Routes.tabs) fadeIn(Motion.enter()) + scaleIn(Motion.enter(), initialScale = 0.985f) else fadeIn(Motion.enter()) },
        exitTransition = { fadeOut(Motion.exit()) },
        popEnterTransition = { fadeIn(Motion.enter()) },
        popExitTransition = { fadeOut(Motion.exit()) + scaleOut(Motion.exit(), targetScale = 0.985f) },
    ) {
        CompositionLocalProvider(LocalAnimatedScope provides this) { content() }
    }
}
