package ly.emad.matn.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ly.emad.matn.AppScope
import ly.emad.matn.BuildConfig
import ly.emad.matn.Closing
import ly.emad.matn.Format
import ly.emad.matn.Language
import ly.emad.matn.Messages
import ly.emad.matn.Prefs
import ly.emad.matn.R
import ly.emad.matn.WritingSize
import ly.emad.matn.data.DocumentRepository
import ly.emad.matn.model.Arabic
import ly.emad.matn.ui.Amiri
import ly.emad.matn.ui.Card
import ly.emad.matn.ui.Confirm
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.QuietButton
import ly.emad.matn.ui.ScreenHead
import ly.emad.matn.ui.Segments
import ly.emad.matn.ui.ThemeChoice
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.tones
import javax.inject.Inject

@HiltViewModel class SettingsViewModel @Inject constructor(private val repo: DocumentRepository, val prefs: Prefs, private val messages: Messages, private val closing: Closing, @AppScope private val app: CoroutineScope, @dagger.hilt.android.qualifiers.ApplicationContext c: android.content.Context) : ViewModel() {
    private val fonts = ly.emad.matn.fonts.OwnFontFiles.of(c)
    val usage = repo.usage.catch { }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(3000), null)
    suspend fun bytes() = withContext(Dispatchers.IO) { repo.bytes() + fonts.bytes() }
    fun eraseAll(done: () -> Unit) { app.launch { try { closing.waitAll(); repo.eraseAll(); fonts.clear(); messages.show(R.string.all_erased); done() } catch (e: CancellationException) { throw e } catch (_: Exception) { messages.show(R.string.action_failed) } } }
}

@Composable fun SettingsScreen(vm: SettingsViewModel, language: (Language) -> Unit, data: () -> Unit) {
    val theme by vm.prefs.theme.collectAsStateWithLifecycle(); val size by vm.prefs.size.collectAsStateWithLifecycle(); val lang by vm.prefs.language.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().background(tones.back), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHead(stringResource(R.string.tab_settings), stringResource(R.string.privacy))
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(14.dp, Alignment.Bottom)) {
            Card(Modifier.fillMaxWidth()) { Text(stringResource(R.string.size_sample), Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = tones.ink, style = TextStyle(fontFamily = Amiri, fontSize = size.sp.sp, lineHeight = (size.sp * 1.8f).sp)) }
            Choice(R.string.text_size) { Segments(listOf(WritingSize.SMALL to stringResource(R.string.size_s), WritingSize.MEDIUM to stringResource(R.string.size_m), WritingSize.LARGE to stringResource(R.string.size_l), WritingSize.LARGER to stringResource(R.string.size_xl)), size) { vm.prefs.size(it) } }
            Choice(R.string.theme) { Segments(listOf(ThemeChoice.SYSTEM to stringResource(R.string.theme_system), ThemeChoice.LIGHT to stringResource(R.string.theme_light), ThemeChoice.DARK to stringResource(R.string.theme_dark)), theme) { vm.prefs.theme(it) } }
            Choice(R.string.language) { Segments(listOf(Language.SYSTEM to stringResource(R.string.lang_system), Language.ARABIC to "العربية", Language.ENGLISH to "English"), lang) { if (it != lang) { vm.prefs.language(it); language(it) } } }
            Card(Modifier.fillMaxWidth()) { Row(Modifier.clickable(role = Role.Button, onClick = data).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Icons.phone, null, Modifier.size(24.dp), tones.primary); Column(Modifier.weight(1f)) { Text(stringResource(R.string.data), color = tones.ink, style = Type.item); Text(stringResource(R.string.data_text), color = tones.mute, style = Type.small) }; Icon(Icons.forward, null, Modifier.size(20.dp), tones.mute) } }
            var notices by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
            Text(stringResource(R.string.version, BuildConfig.VERSION_NAME) + " · " + stringResource(R.string.licences), Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { notices = true }.heightIn(min = 48.dp).padding(vertical = 14.dp, horizontal = 4.dp), color = tones.mute, style = Type.tiny)
            if (notices) { val a = LocalContext.current.assets; val t = remember { listOf("Waraqa-NOTICE", "fonts", "OFL", "Apache-2.0").joinToString("\n\n") { n -> a.open("licenses/$n.txt").use { it.readBytes().decodeToString() } } }; ly.emad.matn.ui.Sheet({ notices = false }) { ly.emad.matn.ui.SheetTitle(stringResource(R.string.licences)); androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) { Text(t, color = tones.mute, style = Type.tiny) } } }
        }
    }
}
@Composable private fun Choice(label: Int, content: @Composable () -> Unit) = Column { Text(stringResource(label), Modifier.padding(start = 4.dp, bottom = 5.dp), color = tones.mute, style = Type.small); content() }

@Composable fun DataScreen(vm: SettingsViewModel, back: () -> Unit, erased: () -> Unit) {
    val usage by vm.usage.collectAsStateWithLifecycle(); val c = LocalContext.current; var bytes by remember { mutableLongStateOf(-1) }; var asking by rememberSaveable { mutableStateOf(false) }; var typed by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(usage) { bytes = vm.bytes() }
    Column(Modifier.fillMaxSize().background(tones.back), horizontalAlignment = Alignment.CenterHorizontally) {
        ScreenHead(stringResource(R.string.data), stringResource(R.string.data_place), back = back, backLabel = stringResource(R.string.back))
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), Arrangement.spacedBy(2.dp)) {
            val u = usage
            Line(R.string.data_docs, u?.let { Format.number(it.documents - it.trashed) }); Line(R.string.data_trash, u?.let { Format.number(it.trashed) }); Line(R.string.data_chars, u?.let { Format.number(it.chars) }); Line(R.string.data_size, if (bytes >= 0) Format.bytes(c, bytes) else null)
        }
        QuietButton(stringResource(R.string.erase_all), Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(16.dp), Icons.trash, danger = true) { typed = ""; asking = true }
    }
    val word = stringResource(R.string.erase_all_word)
    if (asking) Confirm(stringResource(R.string.erase_all_title), stringResource(R.string.erase_all_text, word), stringResource(R.string.keep), stringResource(R.string.erase_all), { asking = false }, enabled = Arabic.key(typed.trim()) == Arabic.key(word), extra = {
        OutlinedTextField(typed, { typed = it.take(20) }, Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true, textStyle = Type.body.copy(textDirection = TextDirection.Content), shape = RoundedCornerShape(14.dp))
    }) { asking = false; vm.eraseAll(erased) }
}
@Composable private fun Line(label: Int, value: String?) = Column { Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(stringResource(label), Modifier.weight(1f), color = tones.ink, style = Type.body); Text(value ?: "…", color = tones.ink, style = Type.item) }; Box(Modifier.fillMaxWidth().size(1.dp).background(tones.line)) }
