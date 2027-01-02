package ly.emad.zoocomp

import android.os.Bundle
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay
import org.json.JSONObject

/** Invented pages: one field each, as described by the test. */
class Zoo : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val k = JSONObject(String(Base64.decode(intent.getStringExtra("k"), Base64.URL_SAFE)))
        setContent {
            Column(Modifier.fillMaxSize().background(Color.White).padding(24.dp, 110.dp, 24.dp, 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (k.optString("b").isEmpty()) One(k) else {
                    var up by remember { mutableStateOf(false) }
                    Text(k.optString("b"), fontSize = 20.sp)
                    OutlinedTextField("250", {}, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    LaunchedEffect(Unit) { delay(300); up = true }
                    if (up) Dialog({ }) { Column(Modifier.background(Color.White).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) { One(k) } }
                }
            }
        }
    }
}

@Composable fun One(k: JSONObject) {
    val t = k.optString("t")
    if (t.isNotEmpty()) { if (k.optString("d").isEmpty()) Text(t, fontSize = 22.sp) else Canvas(Modifier.size(300.dp, 50.dp)) { drawIntoCanvas { c -> c.nativeCanvas.drawText(t, 20f, 80f, android.graphics.Paint().apply { textSize = 60f }) } } }
    if (k.optString("s").isNotEmpty()) Text(k.optString("s"), fontSize = 14.sp)
    val o = KeyboardOptions(keyboardType = when (k.optString("y")) { "decimal" -> KeyboardType.Decimal; "phone" -> KeyboardType.Phone; "pin" -> KeyboardType.NumberPassword; else -> KeyboardType.Number })
    val f = remember { FocusRequester() }
    val n = if (k.optString("q") == "six") 6 else 1
    Row { for (i in 0 until n) {
        var v by remember { mutableStateOf("") }
        val m = if (i == 0) Modifier.focusRequester(f) else Modifier
        if (n == 1 && k.optString("q") == "plain") OutlinedTextField(v, { v = it }, m, keyboardOptions = o, singleLine = true, placeholder = { if (k.optString("h").isNotEmpty()) Text(k.optString("h")) })
        else BasicTextField(v, { if (it.length <= (if (n == 6) 1 else 6)) v = it }, m.padding(4.dp).width(if (n == 6) 44.dp else 300.dp).height(54.dp).background(Color(0xFFE6ECEA)), keyboardOptions = o, singleLine = true)
    } }
    if (k.optString("u").isNotEmpty()) Text(k.optString("u"), fontSize = 14.sp)
    Button({}) { Text("متابعة") }
    LaunchedEffect(Unit) { delay(600); f.requestFocus() }
}
