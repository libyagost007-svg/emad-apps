package ly.emad.matn

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable
import ly.emad.matn.edit.EditorScreen
import ly.emad.matn.home.HomeViewModel
import ly.emad.matn.home.ListPane
import ly.emad.matn.home.Shelf
import ly.emad.matn.photo.PaperScreen
import ly.emad.matn.photo.rememberPaperSources
import ly.emad.matn.settings.DataScreen
import ly.emad.matn.settings.SettingsScreen
import ly.emad.matn.ui.Empty
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.MatnTheme
import ly.emad.matn.ui.NavBar
import ly.emad.matn.ui.Rail
import ly.emad.matn.ui.Tab
import ly.emad.matn.ui.tones
import java.io.File
import javax.inject.Inject

@Serializable object HomeRoute
@Serializable data class EditRoute(val id: Long, val isNew: Boolean)
@Serializable data class PaperRoute(val id: Long)
@Serializable object SettingsRoute
@Serializable object DataRoute

@AndroidEntryPoint class MainActivity : ComponentActivity() {
    @Inject lateinit var prefs: Prefs
    @Inject lateinit var messages: Messages
    override fun attachBaseContext(base: Context) = super.attachBaseContext(Prefs.localized(base))
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        setContent {
            val theme by prefs.theme.collectAsStateWithLifecycle()
            MatnTheme(theme) {
                val dark = tones.dark
                LaunchedEffect(dark) { val clear = android.graphics.Color.TRANSPARENT; val s = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, clear); enableEdgeToEdge(s, s); if (android.os.Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false }
                val rtl = LocalContext.current.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
                CompositionLocalProvider(LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { Root(prefs, messages) { recreate() } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Root(prefs: Prefs, messages: Messages, relaunch: () -> Unit) {
    val nav = rememberNavController(); val home: HomeViewModel = hiltViewModel(); val shelf by home.shelf.collectAsStateWithLifecycle(); val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty(); val inSettings = "SettingsRoute" in route || "DataRoute" in route; val inEdit = "EditRoute" in route || "PaperRoute" in route
    val bar = remember { SnackbarHostState() }; val size by prefs.size.collectAsStateWithLifecycle(); val context = LocalContext.current
    fun go(s: Shelf) { home.show(s); nav.popBackStack(HomeRoute, false) }
    fun open(id: Long, new: Boolean) = nav.navigate(EditRoute(id, new)) { popUpTo<HomeRoute>(); launchSingleTop = false }
    fun openPaper(id: Long) = nav.navigate(PaperRoute(id)) { popUpTo<HomeRoute>(); launchSingleTop = false }
    val papers = rememberPaperSources(messages) { if (it.isNotEmpty()) { if (shelf == Shelf.TRASH) home.show(Shelf.ALL); openPaper(home.newPaper(it)) } }
    fun create() { if (shelf == Shelf.TRASH) home.show(Shelf.ALL); open(home.newId(), true) }
    LaunchedEffect(Unit) { messages.flow.collect { m ->
        bar.currentSnackbarData?.dismiss()
        if (bar.showSnackbar(context.getString(m.text), m.action?.let(context::getString), duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short) == SnackbarResult.ActionPerformed) m.act?.invoke()
    } }
    val tabs = listOf(
        Tab(Icons.docs, stringResource(R.string.tab_docs), !inSettings && shelf == Shelf.ALL) { go(Shelf.ALL) }, Tab(Icons.star, stringResource(R.string.tab_fav), !inSettings && shelf == Shelf.FAVORITES) { go(Shelf.FAVORITES) },
        Tab(Icons.trash, stringResource(R.string.tab_trash), !inSettings && shelf == Shelf.TRASH) { go(Shelf.TRASH) }, Tab(Icons.gear, stringResource(R.string.tab_settings), inSettings) { if (!inSettings) nav.navigate(SettingsRoute) { popUpTo<HomeRoute>(); launchSingleTop = true } })
    BoxWithConstraints(Modifier.fillMaxSize().background(tones.surface).windowInsetsPadding(WindowInsets.safeDrawing)) {
        // المساحة تقرر الشكل لا نوع الجهاز، فيعمل أيضًا مع تقسيم الشاشة
        val wide = maxWidth >= 720.dp && LocalConfiguration.current.screenHeightDp >= 480
        val still = { _: Any? -> if (wide) EnterTransition.None else fadeIn(tween(140)) }; val leave = { _: Any? -> if (wide) ExitTransition.None else fadeOut(tween(100)) }
        val pane = @Composable { current: Long? -> ListPane(home, wide, current, { if (it.id != current) { if (it.paper) openPaper(it.id) else open(it.id, false) } }, papers::ask, ::create) }
        Row(Modifier.fillMaxSize()) {
            if (wide) Rail(tabs, stringResource(R.string.new_doc), ::create)
            Column(Modifier.weight(1f)) {
                NavHost(nav, HomeRoute, Modifier.weight(1f), enterTransition = { still(null) }, exitTransition = { leave(null) }, popEnterTransition = { still(null) }, popExitTransition = { leave(null) }) {
                    composable<HomeRoute> { Panes(wide, { pane(null) }) { Empty(stringResource(R.string.pick_doc), stringResource(R.string.pick_doc_text), Modifier.background(tones.back)) } }
                    composable<EditRoute> { e -> val edit: ly.emad.matn.edit.EditorViewModel = hiltViewModel(); val id = e.toRoute<EditRoute>().id
                        val screen = @Composable { EditorScreen(edit, size, wide) { nav.leave(id) } }
                        if (wide) Panes(true, { pane(id) }, screen) else screen() }
                    composable<PaperRoute> { e -> val vm: ly.emad.matn.photo.PaperViewModel = hiltViewModel(); val id = e.toRoute<PaperRoute>().id
                        val screen = @Composable { PaperScreen(vm, messages, { open(it, false) }) { nav.leave(id) } }
                        if (wide) Panes(true, { pane(id) }, screen) else screen() }
                    composable<SettingsRoute> { SettingsScreen(hiltViewModel(), { relaunch() }) { nav.navigate(DataRoute) { launchSingleTop = true } } }
                    composable<DataRoute> { DataScreen(hiltViewModel(), { nav.popBackStack() }) { home.show(Shelf.ALL); nav.popBackStack(HomeRoute, false) } }
                }
                if (!wide && !inEdit && !WindowInsets.isImeVisible) NavBar(tabs)
            }
        }
        SnackbarHost(bar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (wide) 16.dp else 140.dp).widthIn(max = 560.dp)) { Snackbar(it, shape = RoundedCornerShape(16.dp), containerColor = tones.ink, contentColor = tones.back, actionColor = if (tones.dark) androidx.compose.ui.graphics.Color(0xFF5A2A5E) else androidx.compose.ui.graphics.Color(0xFFE4B6E7)) }
    }
}
/** يغلق هذا المستند وحده: لو فُتح غيره في هذه اللحظة لا يُغلق معه. */
private fun NavController.leave(id: Long) { val now = currentBackStackEntry ?: return; if ("EditRoute" in now.destination.route.orEmpty() && now.toRoute<EditRoute>().id == id || "PaperRoute" in now.destination.route.orEmpty() && now.toRoute<PaperRoute>().id == id) popBackStack() }

@Composable private fun Panes(wide: Boolean, list: @Composable () -> Unit, page: @Composable () -> Unit) {
    if (!wide) list() else Row(Modifier.fillMaxSize()) { Box(Modifier.width(348.dp)) { list() }; Box(Modifier.width(1.dp).fillMaxHeight().background(tones.line)); Box(Modifier.weight(1f)) { page() } }
}

/** يسلّم النسخة للتطبيق الذي يختاره المستخدم، بإذن قراءة لهذا الملف وحده. */
fun shareText(context: Context, f: File) = shareFile(context, f, "text/plain")
fun shareFile(context: Context, f: File, mime: String) {
    val u = FileProvider.getUriForFile(context, context.packageName + ".share", f)
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, u).putExtra(Intent.EXTRA_TITLE, f.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); i.clipData = ClipData.newRawUri(null, u)
    try { context.startActivity(Intent.createChooser(i, null)) } catch (_: ActivityNotFoundException) { }
}
