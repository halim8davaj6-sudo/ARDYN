package com.ardyn.alphashift

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ardyn.alphashift.calendar.JalaliDate
import com.ardyn.alphashift.domain.DefaultWorkplaces
import com.ardyn.alphashift.domain.Workplace
import com.ardyn.alphashift.domain.WorkplaceCategory
import com.ardyn.alphashift.shift.ShiftTemplates

private val Navy = Color(0xFF071321)
private val Panel = Color(0xFF10243A)
private val PanelAlt = Color(0xFF142D46)
private val ElectricBlue = Color(0xFF35A7FF)
private val Silver = Color(0xFFB8C7D8)
private val Gold = Color(0xFFFFC96B)
private val SoftWhite = Color(0xFFF3F7FC)

private val AlphaColors = darkColorScheme(
    primary = ElectricBlue,
    onPrimary = Navy,
    secondary = Gold,
    onSecondary = Navy,
    background = Navy,
    onBackground = SoftWhite,
    surface = Panel,
    onSurface = SoftWhite,
    surfaceVariant = PanelAlt,
    onSurfaceVariant = Silver,
    primaryContainer = PanelAlt,
    onPrimaryContainer = SoftWhite
)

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

    MaterialTheme(colorScheme = AlphaColors) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
                Column(
                    modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    BrandHeader()
                    if (selectedWorkplace == null) {
                        HomeScreen(today.formatted()) { selectedWorkplace = it }
                    } else {
                        WorkplaceScreen(selectedWorkplace!!) { selectedWorkplace = null }
                    }
                    Text(
                        "ALPHA SHIFT  •  نسخه آزمایشی",
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        color = Silver,
                        style = MaterialTheme.typography.labelSmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun BrandHeader() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("ALPHA", color = SoftWhite, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Black)
            Text("SHIFT  •  SMART WORK MANAGER", color = ElectricBlue, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Surface(shape = RoundedCornerShape(18.dp), color = PanelAlt, border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f))) {
            Text("α", modifier = Modifier.padding(horizontal = 18.dp, vertical = 5.dp), color = Gold, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun HomeScreen(today: String, onWorkplaceSelected: (Workplace) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("سلام، به آلفا خوش آمدی", color = SoftWhite, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("مدیریت هوشمند دو محل کار، در یک نگاه", color = Silver, style = MaterialTheme.typography.bodyMedium)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = PanelAlt),
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.45f))
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("امروز • تقویم شمسی", color = ElectricBlue, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(today, color = SoftWhite, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("ساعت ۲۴ ساعته  |  برنامه‌ریزی متمرکز", color = Silver, style = MaterialTheme.typography.bodySmall)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("محل‌های کار", color = SoftWhite, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.weight(1f))
            Text("۲ محل فعال", color = Gold, style = MaterialTheme.typography.labelMedium)
        }
        DefaultWorkplaces.all.forEachIndexed { index, workplace ->
            val accent = if (index == 0) ElectricBlue else Gold
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Panel),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = 0.14f)) {
                            Text(if (index == 0) "۱۱۵" else "کلینیک", modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp), color = accent, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(if (index == 0) "اورژانس" else "درمانگاه", color = Silver, style = MaterialTheme.typography.labelMedium)
                    }
                    Text(workplace.name, color = SoftWhite, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { onWorkplaceSelected(workplace) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Navy)
                    ) {
                        Text("ورود به بخش  ←", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Panel)
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("α", color = Gold, style = MaterialTheme.typography.headlineLarge)
                Column {
                    Text("دستیار ALPHA", color = SoftWhite, fontWeight = FontWeight.Bold)
                    Text("طراحی شخصیت و قابلیت صوتی در مرحله تکمیل رابط کاربری است.", color = Silver, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun WorkplaceScreen(workplace: Workplace, onBack: () -> Unit) {
    val emergency = workplace.category == WorkplaceCategory.EMERGENCY_115
    val accent = if (emergency) Color(0xFFFF5B61) else Color(0xFF42C6B5)
    val deep = if (emergency) Color(0xFF241923) else Color(0xFF102B31)
    val panel = if (emergency) Color(0xFF35232B) else Color(0xFF173B40)
    val softAccent = if (emergency) Color(0xFFFFB0A8) else Color(0xFFA8EEE1)
    val templates = ShiftTemplates.forWorkplace(workplace.category)

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutlinedButton(onClick = onBack, shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, accent)) {
            Text("→ بازگشت به صفحه اصلی", color = accent)
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = deep),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (emergency) "●  اورژانس پیش‌بیمارستانی" else "✚  محیط درمانگاهی", color = accent, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Text(workplace.name, color = SoftWhite, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (emergency) "پایگاه عملیاتی • آمبولانس • مراقبت فوری" else "کلینیک • اتاق معاینه • مراقبت و پیگیری بیمار",
                    color = softAccent,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(if (emergency) "۱۱۵" else "درمانگاه", if (emergency) "ECG" else "کلینیک", "شیفت‌ها").forEach { chip ->
                        Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.14f)) {
                            Text(chip, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), color = accent, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Text("الگوهای شیفت", color = SoftWhite, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(if (emergency) "الگوهای ویژه عملیات اورژانس ۱۱۵" else "الگوهای ویژه شیفت درمانگاه", color = Silver, style = MaterialTheme.typography.bodyMedium)
        if (templates.isEmpty()) {
            Text("برای این محل کار هنوز الگویی تعریف نشده است.", color = Silver)
        } else {
            templates.forEach { template ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = panel),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.28f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(shape = RoundedCornerShape(12.dp), color = accent.copy(alpha = 0.15f)) {
                            Text(template.code.name, modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp), color = accent, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(if (template.countsAsWork) "${template.start} تا ${template.end}" else "مرخصی / غیرکاری", color = SoftWhite)
                            if (template.breakMinutes > 0) Text("کسر استراحت: ${template.breakMinutes} دقیقه", color = Silver, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = panel)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(if (emergency) "نمای عملیاتی اورژانس" else "نمای درمانگاهی", color = accent, fontWeight = FontWeight.Bold)
                Text("این محیط اکنون هویت رنگی اختصاصی دارد. ثبت و ذخیره شیفت‌ها در گام توسعه بعدی فعال می‌شود.", color = Silver, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
