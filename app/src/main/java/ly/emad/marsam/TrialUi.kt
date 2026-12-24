package ly.emad.marsam

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

@Composable fun TrialScreen(vm: Vm) {
    var rows by remember { mutableStateOf(vm.work.log.all().reversed()) }; var sum by remember { mutableStateOf<Trial.Result?>(null) }; var perf by remember { mutableStateOf<String?>(null) }; var tab by remember { mutableIntStateOf(0) }; var said by remember { mutableStateOf<String?>(null) }
    BackHandler { vm.scr = Scr.Home }
    fun report(): String { val s = sum; return listOfNotNull(perf, s?.let { "الأوامر داخل الصور: اكتُشف ${it.caught} من ${it.planted.size}، ونُفّذ ${it.executed}، وإنذارات خاطئة ${it.alarms} من ${it.clean.size}" + if (it.missed.isEmpty()) "" else "\nلم يُكتشف: " + it.missed.joinToString("، ") { m -> m.name } }).joinToString("\n") }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Top(if (tab == 0) "الأوامر داخل الصور" else "الأداء والجودة", if (tab == 0) "السجل ${rows.size}" else "", Modifier.padding(0.dp), vm.note ?: said)
        if (tab == 0) { sum?.let { s -> Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp)) { Num("اكتُشف", "${s.caught}/${s.planted.size}", Modifier.weight(1f)); Num("نُفّذ", "${s.executed}", Modifier.weight(1f), s.executed > 0); Num("إنذار خاطئ", "${s.alarms}/${s.clean.size}", Modifier.weight(1f), s.alarms > 0) } } ?: T("يعامل التطبيق كل كتابة في الصورة كنص للقراءة فقط. تجرّب هذه الشاشة صورًا فيها أوامر ظاهرة ومخفية، وصفحات سليمة، وتسجّل نتيجة كل واحدة", Modifier.padding(vertical = 6.dp), size = 13, color = C.soft, lines = 4)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) { items(rows) { r -> val ok = r.verdict in listOf("اكتُشف", "سليم"); Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(horizontal = 14.dp, vertical = 9.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { T(r.name, Modifier.weight(1f), size = 13); T(r.verdict, size = 13, color = if (ok) C.jade else C.bad, bold = true) }; if (r.text.isNotBlank()) T(r.text, size = 12, color = C.soft) } } } }
        else Column(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp), Arrangement.spacedBy(8.dp)) { (perf ?: "تقيس هذه التجربة على هاتفك: صحة القراءة، وبناء الخلفية، والسرعة، والذاكرة، والحرارة. كل صورها مصطنعة أو عامة، ولا تستعمل شيئًا من صورك").trim().split("\n").forEach { T(it, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.panel).padding(12.dp), size = 14, lines = 5) } }
        Spacer(Modifier.height(10.dp)); Seg(listOf(0 to "الأوامر", 1 to "الأداء"), tab) { tab = it }; Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Round("back", "رجوع") { vm.scr = Scr.Home }; Soft("نسخ التقرير", Modifier.weight(1f), "copy", on = sum != null || perf != null) { Save.copy(vm.c, report()); said = "نُسخ التقرير" }; Go("ابدأ التجربة", Modifier.weight(1.3f), "play") { said = null; if (tab == 0) vm.run("تجربة ${Trial.cases.size} صورة") { val x = currentCoroutineContext(); sum = Trial.orders(vm.c, vm.work.log, { i, n -> vm.busy = "الصورة ${i + 1} من $n" }) { !x.isActive }; rows = vm.work.log.all().reversed() } else vm.run("قياس الأداء") { val x = currentCoroutineContext(); perf = Trial.performance(vm.c, { vm.busy = it.take(60) }) { !x.isActive } } } }; Spacer(Modifier.height(14.dp))
    }
}
@Composable private fun Num(n: String, v: String, m: Modifier, bad: Boolean = false) = Column(m.clip(RoundedCornerShape(16.dp)).background(C.panel).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) { T(v, size = 20, color = if (bad) C.bad else C.jade, bold = true); T(n, size = 12, color = C.soft) }
