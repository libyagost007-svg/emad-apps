package ly.emad.matn.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ly.emad.matn.bold

/** نص المستخدم: اتجاهه من حروفه، ومكانه مع حافة الواجهة. */
@Composable fun UserText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, lines: Int = 1) = UserText(AnnotatedString(text), style, color, modifier, lines)
@Composable fun UserText(text: AnnotatedString, style: TextStyle, color: Color, modifier: Modifier = Modifier, lines: Int = 1) =
    Text(text, modifier, color = color, style = style.copy(textDirection = TextDirection.Content, textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left), maxLines = lines, overflow = TextOverflow.Ellipsis)

@Composable fun IconBtn(icon: ImageVector, label: String, tint: Color = tones.mute, size: Dp = 22.dp, enabled: Boolean = true, click: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(enabled, onClickLabel = null, role = Role.Button, onClick = click), Alignment.Center) { Icon(icon, label, Modifier.size(size), tint) }

/** البيانات في الأعلى دائمًا. */
@Composable fun Banner(vararg parts: String, modifier: Modifier = Modifier, plain: Boolean = false) = FlowRow(
    modifier.fillMaxWidth().then(if (plain) Modifier else Modifier.clip(RoundedCornerShape(16.dp)).background(tones.soft).padding(horizontal = 14.dp, vertical = 10.dp)), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp),
) { for (p in parts) if (p.isNotEmpty()) Text(bold(p), color = if (plain) tones.mute else tones.ink, style = Type.small) }

@Composable fun ScreenHead(title: String, vararg banner: String, back: (() -> Unit)? = null, backLabel: String = "") = Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (back != null) { Box(Modifier.padding(end = 4.dp)) { IconBtn(Icons.back, backLabel, tones.ink, click = back) } }
        Text(title, Modifier.semantics { heading() }, color = tones.ink, style = if (back == null) Type.screen else Type.title)
    }
    if (banner.any { it.isNotEmpty() }) Banner(*banner, modifier = Modifier.padding(top = 6.dp))
}

@Composable fun MainButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, danger: Boolean = false, enabled: Boolean = true, click: () -> Unit) {
    val back = if (!enabled) tones.line else if (danger) tones.error else tones.primary; val on = if (!enabled) tones.mute else if (danger) tones.onError else tones.onPrimary
    Row(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(back).clickable(enabled, role = Role.Button, onClick = click).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), on); Text(text, color = on, style = Type.button, textAlign = TextAlign.Center)
    }
}
@Composable fun QuietButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, danger: Boolean = false, click: () -> Unit) =
    Row(modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, tones.line, RoundedCornerShape(16.dp)).background(tones.surface).clickable(role = Role.Button, onClick = click).padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val c = if (danger) tones.error else tones.ink
        if (icon != null) Icon(icon, null, Modifier.size(20.dp), c); Text(text, color = c, style = Type.button, textAlign = TextAlign.Center)
    }

/** اختيار واحد من عدة خيارات قصيرة. */
@Composable fun <T> Segments(options: List<Pair<T, String>>, chosen: T, modifier: Modifier = Modifier, pick: (T) -> Unit) =
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp)).background(tones.back).border(1.dp, tones.line, RoundedCornerShape(15.dp)).padding(3.dp).height(IntrinsicSize.Min).selectableGroup(), Arrangement.spacedBy(2.dp)) {
        for ((v, t) in options) { val on = v == chosen
            Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp)).background(if (on) tones.primary else Color.Transparent).selectable(on, role = Role.RadioButton) { pick(v) }.padding(horizontal = 4.dp, vertical = 6.dp), Alignment.Center) { Text(t, color = if (on) tones.onPrimary else tones.ink, style = if (on) Type.small.merge(Type.button.copy(fontSize = Type.small.fontSize, lineHeight = Type.small.lineHeight)) else Type.small, textAlign = TextAlign.Center) } }
    }

/** ورقة تخرج من الأسفل، قريبة من الإبهام. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Sheet(close: () -> Unit, content: @Composable ColumnScope.() -> Unit) =
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = tones.surface, contentColor = tones.ink, shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)) {
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 20.dp), content = content)
    }
@Composable fun SheetTitle(t: String) = Text(t, Modifier.padding(bottom = 10.dp).semantics { heading() }, color = tones.ink, style = Type.title)

/** تأكيد ما لا يمكن الرجوع عنه. الزر الآمن أولًا. */
@Composable fun Confirm(title: String, text: String, keep: String, go: String, close: () -> Unit, extra: @Composable () -> Unit = {}, enabled: Boolean = true, act: () -> Unit) = Sheet(close) {
    SheetTitle(title); Text(text, color = tones.mute, style = Type.body); extra()
    Row(Modifier.padding(top = 18.dp), Arrangement.spacedBy(10.dp)) { QuietButton(keep, Modifier.weight(1f), click = close); MainButton(go, Modifier.weight(1f), danger = true, enabled = enabled, click = act) }
}

/** صورة ورقة صغيرة ترمز للمستند. ليست صورة عن نصه. */
@Composable fun Leaf(seed: Long, width: Dp = 38.dp) {
    val k = width / 38.dp; val rows = WIDTHS[((seed % 4 + 4) % 4).toInt()]
    Column(Modifier.size(width, 50.dp * k).clip(RoundedCornerShape(5.dp * k)).background(Color.White).border(1.dp, Color(0xFFD9D0DB), RoundedCornerShape(5.dp * k)).padding(horizontal = 5.dp * k, vertical = 7.dp * k), Arrangement.spacedBy(4.dp * k)) {
        rows.forEachIndexed { i, w -> Box(Modifier.fillMaxWidth(w).height((if (i == 0) 4.dp else 2.5.dp) * k).clip(CircleShape).background(if (i == 0) Color(0xFF5A2A5E) else Color(0xFFB3A6B7))) }
    }
}
/** الورقة المصوّرة تُعرف من شكلها في القائمة: ورقة داخل صورة. */
@Composable fun PhotoLeaf(seed: Long) = Box(Modifier.size(38.dp, 50.dp).clip(RoundedCornerShape(8.dp)).background(tones.primary), Alignment.Center) { Box(Modifier.rotate(-5f)) { Leaf(seed, 25.dp) } }
private val WIDTHS = listOf(listOf(.6f, .9f, .84f, .92f, .5f), listOf(.44f, .92f, .7f, .9f, .86f), listOf(.7f, .5f, .92f, .88f, .6f), listOf(.52f, .9f, .9f, .4f, .8f))

@Composable fun Empty(title: String, text: String, modifier: Modifier = Modifier, picture: Boolean = true) = Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 16.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    if (picture) { Box(Modifier.rotate(-4f)) { Leaf(0, 92.dp) }; Spacer(Modifier.height(20.dp)) }
    Text(title, color = tones.ink, style = Type.title, textAlign = TextAlign.Center); Spacer(Modifier.height(4.dp))
    Text(text, Modifier.widthIn(max = 420.dp), color = tones.mute, style = Type.body, textAlign = TextAlign.Center)
}

/** سطر في ورقة الخيارات. */
@Composable fun SheetRow(icon: ImageVector, text: String, danger: Boolean = false, click: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = click).padding(horizontal = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(22.dp), if (danger) tones.error else tones.primary); Text(text, color = if (danger) tones.error else tones.ink, style = Type.body)
}

class Tab(val icon: ImageVector, val text: String, val on: Boolean, val click: () -> Unit)
@Composable fun NavBar(tabs: List<Tab>, modifier: Modifier = Modifier) = Surface(modifier.fillMaxWidth(), color = tones.surface, border = null) {
    Column { Box(Modifier.fillMaxWidth().height(1.dp).background(tones.line))
        Row(Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 6.dp, vertical = 4.dp)) { for (t in tabs) TabCell(t, Modifier.weight(1f)) } }
}
@Composable private fun RowScope.TabCell(t: Tab, m: Modifier) = Column(m.heightIn(min = 54.dp).clip(RoundedCornerShape(14.dp)).selectable(t.on, role = Role.Tab, onClick = t.click).padding(vertical = 5.dp), Arrangement.Center, Alignment.CenterHorizontally) {
    val c = if (t.on) tones.primary else tones.mute; Icon(t.icon, null, Modifier.size(23.dp), c); Label(t.text, c, if (t.on) Type.tiny.copy(fontWeight = Type.button.fontWeight) else Type.tiny)
}
/** شريط جانبي على الأجهزة العريضة، وأزراره في الأسفل. */
@Composable fun Rail(tabs: List<Tab>, plus: String, create: () -> Unit) = Row {
    Column(Modifier.width(76.dp).padding(vertical = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Spacer(Modifier.weight(1f))
        for (t in tabs) Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(if (t.on) tones.soft else Color.Transparent).selectable(t.on, role = Role.Tab, onClick = t.click), Alignment.Center) { Icon(t.icon, t.text, Modifier.size(24.dp), if (t.on) tones.primary else tones.mute) }
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(tones.primary).clickable(role = Role.Button, onClick = create), Alignment.Center) { Icon(Icons.plus, plus, Modifier.size(26.dp), tones.onPrimary) }
    }
    Box(Modifier.width(1.dp).fillMaxHeight().background(tones.line))
}
@Composable fun Card(modifier: Modifier = Modifier, on: Boolean = false, content: @Composable () -> Unit) = Surface(modifier, RoundedCornerShape(18.dp), if (on) tones.soft else tones.surface, border = BorderStroke(1.dp, if (on) tones.primary else tones.line), content = content)
/** اسم تحت أيقونة: يكبر مع خط الهاتف حتى 1.3 فقط، وإلا انقطع بين أربعة أزرار. */
@Composable fun Label(text: String, color: Color, style: TextStyle) { val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density, minOf(d.fontScale, 1.3f))) { Text(text, color = color, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center) } }
