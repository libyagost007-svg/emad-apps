package ly.emad.docslab

import android.graphics.Typeface
import android.os.Bundle
import android.text.*
import android.text.style.StyleSpan
import android.widget.EditText
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.input.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalLayoutDirection

val Taj = FontFamily(Font(R.font.tajawal))

/** تفتح محررًا واحدًا بعدد صفحات، والتجارب تحرّكه. */
class LabActivity : ComponentActivity() {
    companion object { var now: LabActivity? = null; var insert: ((String) -> Unit)? = null; var focus: (() -> Unit)? = null; var ed: Ed? = null; var state: TextFieldState? = null; var edit: EditText? = null; val scroll = mutableIntStateOf(0) }
    fun paint(sp: Float = 17f) = TextPaint(TextPaint.ANTI_ALIAS_FLAG).apply { textSize = sp * resources.displayMetrics.scaledDensity; typeface = resources.getFont(R.font.tajawal); color = 0xFF1B2420.toInt() }
    override fun onCreate(b: Bundle?) {
        super.onCreate(b); now = this; insert = null; scroll.intValue = 0
        val kind = intent.getStringExtra("kind") ?: "ed"; val n = intent.getIntExtra("pages", 1); val ps = if (n == 0) listOf("") else Gen.pages(n)
        val full = ps.joinToString("\n"); val mid = full.length / 2
        when (kind) {
            "ed", "table" -> {
                val sb = SpannableStringBuilder(); val st = ArrayList<PStyle>(); val p = paint()
                ps.forEachIndexed { i, t -> val s = sb.length; sb.append(t); if (t.length > 20) sb.setSpan(StyleSpan(Typeface.BOLD), s + 4, s + 18, Spanned.SPAN_EXCLUSIVE_INCLUSIVE); st += PStyle(justify = i % 3 == 0)
                    if (kind == "table" && i == 0) { sb.append("\n$OBJ\n$OBJ\n$OBJ"); st += PStyle(obj = Table(3, 3, p)); st += PStyle(obj = Pic(240)); st += PStyle(obj = Break()) }
                    if (i < ps.lastIndex) sb.append("\n") }
                val e = Ed(sb, p, st); ed = e; var at = if (kind == "ed") sb.length / 2 else 0; Selection.setSelection(sb, at)
                insert = { t -> e.text.insert(at, t); at += t.length; Selection.setSelection(e.text, at) }
                setContent { Box(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp)) { EdView(e, scroll) } }
                window.decorView.post { if (kind == "ed" && n > 1) { val (i, _) = e.at(at); var y = 0; for (k in 0 until i) y += e.pars[k].h; scroll.intValue = y } }
            }
            "field" -> {
                val s = TextFieldState(full, TextRange(mid)); state = s
                s.edit { var o = 0; ps.forEachIndexed { i, t -> if (t.length > 20) addStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(o + 4, o + 18), ExpandPolicy.AtEnd); o += t.length + 1 } }
                insert = { t -> s.edit { replace(selection.min, selection.max, t) } }
                setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { val f = remember { androidx.compose.ui.focus.FocusRequester() }
                    BasicTextField(s, Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp).focusRequester(f), textStyle = TextStyle(fontFamily = Taj, fontSize = 17.sp, lineHeight = 28.sp))
                    LaunchedEffect(Unit) { focus = { f.requestFocus() } } } }
            }
            "edit" -> setContent { AndroidView({ c -> EditText(c).also { v -> edit = v; v.textSize = 17f; v.typeface = resources.getFont(R.font.tajawal); v.gravity = android.view.Gravity.TOP
                val sb = SpannableStringBuilder(full); var o = 0; ps.forEach { t -> if (t.length > 20) sb.setSpan(StyleSpan(Typeface.BOLD), o + 4, o + 18, Spanned.SPAN_EXCLUSIVE_INCLUSIVE); o += t.length + 1 }
                v.setText(sb, android.widget.TextView.BufferType.EDITABLE); v.setSelection(mid); insert = { t -> v.text.insert(v.selectionStart, t) }; focus = { v.requestFocus() } } }, Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp)) }
            "blocks" -> { val l = ps.map { TextFieldState(it) }; val m = l.size / 2; insert = { t -> l[m].edit { append(t) } }
                setContent { CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { LazyColumn(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), rememberLazyListState(m)) { itemsIndexed(l) { _, s -> BasicTextField(s, Modifier.fillMaxWidth(), textStyle = TextStyle(fontFamily = Taj, fontSize = 17.sp, lineHeight = 28.sp)) } } } } }
        }
    }
}
