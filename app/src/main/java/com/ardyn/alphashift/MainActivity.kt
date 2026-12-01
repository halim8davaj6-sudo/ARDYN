package com.ardyn.alphashift

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AlphaShiftApp() }
    }
}

@Composable
private fun AlphaShiftApp() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("ALPHA Shift", style = MaterialTheme.typography.headlineLarge)
                Text(
                    text = "دستیار هوشمند مدیریت شیفت‌های شما",
                    modifier = Modifier.padding(top = 12.dp, bottom = 28.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center
                )
                Text("محل‌های کار: اورژانس ۱۱۵ و درمانگاه تأمین اجتماعی")
                Button(onClick = { /* Shift calendar feature is implemented in the next milestone. */ },
                    modifier = Modifier.padding(top = 24.dp)) {
                    Text("شروع مدیریت شیفت‌ها")
                }
                Text(
                    text = "نسخه آزمایشی اولیه — زیرساخت در حال توسعه",
                    modifier = Modifier.padding(top = 32.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
