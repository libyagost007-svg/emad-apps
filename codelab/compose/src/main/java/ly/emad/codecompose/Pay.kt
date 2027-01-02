package ly.emad.codecompose

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** mode: one (خانة واحدة خلف ستة مربعات) · six (ست خانات). بلا أي وصف، كما يكتبها أغلب المبرمجين. */
class Pay : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val six = intent.getStringExtra("mode") == "six"
        setContent {
            val num = KeyboardOptions(keyboardType = KeyboardType.Number)
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(Modifier.fillMaxSize().background(Color(0xFFEFF2F1)).padding(24.dp, 120.dp, 24.dp, 0.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("أدخل رمز العمليات", fontSize = 21.sp, color = Color(0xFF0E5A4F))
                    Spacer(Modifier.height(16.dp))
                    if (six) {
                        val v = remember { mutableStateListOf("", "", "", "", "", "") }
                        val f = remember { List(6) { FocusRequester() } }
                        LaunchedEffect(Unit) { delay(500); f[0].requestFocus() }
                        Row { for (i in 0..5) BasicTextField(v[i], { if (it.length <= 1) { v[i] = it; Log.i("TestBank", "code=" + v.joinToString("")); if (it.length == 1 && i < 5) f[i + 1].requestFocus() } },
                            Modifier.padding(4.dp).width(46.dp).height(54.dp).focusRequester(f[i]).background(Color.White, RoundedCornerShape(12.dp)).padding(16.dp), keyboardOptions = num, singleLine = true) }
                    } else {
                        var v by remember { mutableStateOf("") }
                        val f = remember { FocusRequester() }
                        LaunchedEffect(Unit) { delay(500); f.requestFocus() }
                        BasicTextField(v, { if (it.length <= 6) { v = it; Log.i("TestBank", "code=$it") } }, Modifier.focusRequester(f), keyboardOptions = num, singleLine = true,
                            decorationBox = { Row { for (i in 0..5) Box(Modifier.padding(4.dp).size(46.dp, 54.dp).background(Color.White, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Text(if (i < v.length) "•" else "", fontSize = 26.sp) } } })
                    }
                }
            }
        }
    }
}
