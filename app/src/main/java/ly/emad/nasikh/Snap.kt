package ly.emad.nasikh

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File

/** الكاميرا تصوّر لمين: وثيقة لتبويب «صلاحية وثائق»، ولا كرت لتبويب «كَرت». */
enum class Purpose { EXPIRY, CARD }

/** آخر صورة من «صلاحية وثائق» ولا «كَرت»: تنقرا في الخلفية، والشاشة تستنى الكلام. */
object Snaps {
    var view by mutableStateOf<File?>(null)
    var lines by mutableStateOf<List<String>?>(null)
    var failed by mutableStateOf(false)
    private var job: Job? = null
    fun start(photo: File, latin: Boolean = false) {
        job?.cancel(); view = null; lines = null; failed = false
        val v = File(photo.parentFile, "v" + System.nanoTime() + ".jpg")
        job = Engine.scope.launch {
            try { val s = Engine.readSnap(photo, v, latin); view = s.view; lines = s.lines }
            catch (e: CancellationException) { throw e }
            catch (e: Throwable) { android.util.Log.e("nasikh", "snap", e); failed = true }
            finally { photo.delete() }
        }
    }
    fun clear() { job?.cancel(); view?.delete(); view = null; lines = null; failed = false }
}

/** «صلاحية وثائق» ولا «كَرت» من الكاميرا: صورة جديدة. */
fun snapCamera(p: Purpose) = Nav.go(Scr.Cam(Store.create(Mode.COLOR), purpose = p))

@Composable fun FileImage(f: File?, modifier: Modifier = Modifier, busy: Boolean = false) {
    var bmp by remember(f) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(f) { bmp = if (f != null && f.exists()) picture(f, f.lastModified().toInt(), 1100) else null }
    val missing = !busy && (f == null || !f.exists())
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(if (missing) Raised else Color(0xFFDCE6F2)).then(if (busy || (bmp == null && !missing)) Modifier.sweep(Color(0xFF1C9BE0)) else Modifier), Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
        if (missing) Icon(Icons.Rounded.Lock, null, tint = Beam)
    }
}

@Composable fun Header(title: String, back: () -> Unit = { Nav.pop() }) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(Icons.Rounded.ArrowForward, "رجوع", onClick = back); Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f), fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
    }
}

/** خانة كتابة باسمها فوقها. الأرقام والإيميل من الشمال لليمين. */
@Composable fun Labeled(label: String, value: String, ltr: Boolean = false, type: KeyboardType = KeyboardType.Text, icon: ImageVector? = null, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, Modifier.padding(bottom = 6.dp, start = 4.dp), color = Mist, fontSize = 14.sp)
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(16.dp)).background(Raised).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(20.dp), tint = Mist); Spacer(Modifier.width(10.dp)) }
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("لم أجدها، اكتبها إن أردت", color = Mist.copy(alpha = .6f), fontSize = 16.sp)
                BasicTextField(value, { onChange(it.replace("\n", " ").take(120)) }, Modifier.fillMaxWidth().semantics { contentDescription = label }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = type),
                    textStyle = TextStyle(fontFamily = Tajawal, color = Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, textDirection = if (ltr) TextDirection.Ltr else TextDirection.Content, textAlign = if (ltr) TextAlign.Left else TextAlign.Start), cursorBrush = SolidColor(Beam))
            }
        }
    }
}

/** ما قدرناش نقروا الصورة: نقوله، ونخليه يعاود. */
@Composable fun SnapFailed(p: Purpose) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Text("تعذّرت قراءة الصورة. أعد تصويرها في إضاءة جيدة", color = Alarm, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        WideButton("أعد التصوير", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth()) { Snaps.clear(); Nav.pop(); snapCamera(p) }
    }
}
