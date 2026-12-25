package ly.emad.matn.photo

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import ly.emad.matn.Messages
import ly.emad.matn.R
import ly.emad.matn.paper.PaperStore
import ly.emad.matn.ui.Icons
import ly.emad.matn.ui.Sheet
import ly.emad.matn.ui.SheetRow
import ly.emad.matn.ui.SheetTitle
import ly.emad.matn.ui.Type
import ly.emad.matn.ui.tones

/** من أين تأتي الورقة. الكاميرا هي كاميرا الهاتف نفسها، فلا يحتاج التطبيق إلى إذنها. */
class PaperSources internal constructor(val ask: () -> Unit, val camera: () -> Unit)
@Composable fun rememberPaperSources(messages: Messages, got: (List<Uri>) -> Unit): PaperSources {
    val c = LocalContext.current; val give by rememberUpdatedState(got); var asking by rememberSaveable { mutableStateOf(false) }; var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val u = shot; shot = null; if (ok && u != null) give(listOf(Uri.parse(u))) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(PaperStore.MAX_PAGES)) { give(it) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { give(listOfNotNull(it)) }
    fun camera() { val f = PaperStore(c).shot(); val u = FileProvider.getUriForFile(c, c.packageName + ".share", f); shot = u.toString(); try { take.launch(u) } catch (_: ActivityNotFoundException) { shot = null; messages.show(R.string.paper_no_camera) } catch (_: SecurityException) { shot = null; messages.show(R.string.paper_no_camera) } }
    if (asking) Sheet({ asking = false }) {
        SheetTitle(stringResource(R.string.paper_start)); Text(stringResource(R.string.paper_start_text), Modifier.padding(bottom = 8.dp), color = tones.mute, style = Type.small)
        SheetRow(Icons.picture, stringResource(R.string.paper_pick)) { asking = false; try { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) } catch (_: ActivityNotFoundException) { file.launch(arrayOf("image/*")) } }
        SheetRow(Icons.docs, stringResource(R.string.paper_file)) { asking = false; try { file.launch(arrayOf("application/pdf", "image/*")) } catch (_: ActivityNotFoundException) { messages.show(R.string.action_failed) } }
        SheetRow(Icons.camera, stringResource(R.string.paper_camera)) { asking = false; camera() }
    }
    return remember { PaperSources({ asking = true }, ::camera) }
}
