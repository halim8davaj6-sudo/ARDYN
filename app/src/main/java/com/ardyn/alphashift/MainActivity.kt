package com.ardyn.alphashift

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ardyn.alphashift.calendar.JalaliDate
import com.ardyn.alphashift.domain.DefaultWorkplaces
import com.ardyn.alphashift.domain.Workplace
import com.ardyn.alphashift.shift.ShiftTemplates

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AlphaShiftApp() }
    }
}

@Composable
private fun AlphaShiftApp() {
    var selectedWorkplace by remember { mutableStateOf<Workplace?>(null) }
    val today = JalaliDate.today()

    MaterialTheme {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        "ALPHA Shift",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold
                    )

                    if (selectedWorkplace == null) {
                        HomeScreen(
                            today = today.formatted(),
                            onWorkplaceSelected = { selectedWorkplace = it }
                        )
                    } else {
                        WorkplaceScreen(
                            workplace = selectedWorkplace!!,
                            onBack = { selectedWorkplace = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(
    today: String,
    onWorkplaceSelected: (Workplace) -> Unit
) {
    Text(
        "دستیار هوشمند مدیریت شیفت‌های شما",
        style = MaterialTheme.typography.titleMedium
    )
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        )
    ) {
        Column(Modifier.padding(18.dp)) {
            Text("امروز", style = MaterialTheme.typography.labelLarge)
            Text(
                today,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text("تقویم شمسی", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(
        "محل‌های کار",
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold
    )
    DefaultWorkplaces.all.forEach { workplace ->
        Card(
            onClick = { onWorkplaceSelected(workplace) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(workplace.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    "ورود به بخش",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
    Text(
        "برای مشاهده الگوهای شیفت، محل کار را انتخاب کن.",
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center
    )
    Text(
        "نسخه آزمایشی توسعه",
        modifier = Modifier.fillMaxWidth(),
        style = MaterialTheme.typography.labelSmall,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun WorkplaceScreen(
    workplace: Workplace,
    onBack: () -> Unit
) {
    OutlinedButton(onClick = onBack) {
        Text("بازگشت به صفحه اصلی")
    }
    Text(
        workplace.name,
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.Bold
    )
    Text(
        "الگوهای شیفت این محل کار",
        style = MaterialTheme.typography.titleMedium
    )
    val templates = ShiftTemplates.forWorkplace(workplace.category)
    if (templates.isEmpty()) {
        Text("برای این محل کار هنوز الگویی تعریف نشده است.")
    } else {
        templates.forEach { template ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        template.code.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (template.countsAsWork) "${template.start} تا ${template.end}" else "مرخصی / غیرکاری")
                        if (template.breakMinutes > 0) {
                            Text("کسر استراحت: ${template.breakMinutes} دقیقه")
                        }
                    }
                }
            }
        }
    }
    Text(
        "نمایش الگوها فعال شده؛ ثبت و ذخیره شیفت در مرحله بعدی توسعه اضافه می‌شود.",
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
