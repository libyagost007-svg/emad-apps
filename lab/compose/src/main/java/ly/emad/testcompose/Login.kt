package ly.emad.testcompose

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp

/** بلا أي تصريح عن التعبئة: كما يكتبها أغلب المبرمجين. */
class Login : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        setContent {
            var phone by remember { mutableStateOf("") }
            var pass by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().padding(24.dp, 160.dp, 24.dp, 0.dp)) {
                OutlinedTextField(phone, { phone = it; Log.i("TestBank", "field1=$it") }, Modifier.fillMaxWidth(), label = { Text("رقم الهاتف") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                Spacer(Modifier.height(20.dp))
                OutlinedTextField(pass, { pass = it; Log.i("TestBank", "field2=$it") }, Modifier.fillMaxWidth(), label = { Text("كلمة المرور") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true)
            }
        }
    }
}
