package com.ardyn.alphashift

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.ardyn.alphashift.calendar.HolidayCalendarRepository
import com.ardyn.alphashift.calendar.JalaliDate
import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.Workplace
import com.ardyn.alphashift.domain.WorkplaceCategory
import com.ardyn.alphashift.shift.Emergency115ProductivityCalculator
import com.ardyn.alphashift.shift.MonthlyWorkCalculator
import com.ardyn.alphashift.shift.ShiftCalculator
import com.ardyn.alphashift.shift.ShiftRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val archiveMonthNames = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
)

private fun archiveDuration(minutes: Int): String =
    "%d ساعت و %02d دقیقه".format(minutes / 60, minutes % 60)

/** Monthly and yearly history for one workplace, backed by saved shift records. */
@Composable
internal fun ShiftArchivePanel(workplace: Workplace) {
    val context = LocalContext.current
    val shiftRepository = remember(context) { ShiftRepository(context) }
    val holidayRepository = remember(context) { HolidayCalendarRepository(context) }
    var refreshKey by remember(workplace.id) { mutableIntStateOf(0) }
    val allEntries = remember(workplace.id, refreshKey) {
        shiftRepository.getForWorkplace(workplace.id).sortedWith(compareBy({ it.jalaliDate }, { it.start }))
    }
    val today = remember { JalaliDate.today() }
    var selectedYear by remember(workplace.id) { mutableStateOf(today.year) }
    var selectedMonth by remember(workplace.id) { mutableStateOf(today.month) }
    var holidays by remember(selectedYear) { mutableStateOf(holidayRepository.cachedYear(selectedYear)) }
    var holidayLoading by remember(selectedYear) { mutableStateOf(false) }

    LaunchedEffect(selectedYear) {
        holidayLoading = true
        holidays = withContext(Dispatchers.IO) {
            runCatching { holidayRepository.refreshYear(selectedYear) }.getOrNull()
                ?: holidayRepository.cachedYear(selectedYear)
        }
        holidayLoading = false
    }

    val yearEntries = allEntries.filter { it.jalaliDate.startsWith("%04d/".format(selectedYear)) }
    val monthPrefix = "%04d/%02d/".format(selectedYear, selectedMonth)
    val monthEntries = yearEntries.filter { it.jalaliDate.startsWith(monthPrefix) }
    val yearWorked = yearEntries.sumOf { runCatching { ShiftCalculator.duration(it).netMinutes }.getOrDefault(0) }
    val yearWorkShifts = yearEntries.count { it.code != ShiftCode.OFF && it.code != ShiftCode.H && it.code != ShiftCode.S }
    val annualLeave = yearEntries.count { it.code == ShiftCode.H }
    val sickLeave = yearEntries.count { it.code == ShiftCode.S }
    val daysOff = yearEntries.count { it.code == ShiftCode.OFF }
    val confirmedHolidays = holidays?.confirmedDates ?: emptySet()

    val clinicYearRequired = if (
        workplace.category == WorkplaceCategory.SOCIAL_SECURITY_CLINIC && holidays != null
    ) {
        (1..12).sumOf { month ->
            MonthlyWorkCalculator.clinicRequiredMinutes(selectedYear, month, confirmedHolidays)
        }
    } else null

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF102B48)),
            border = BorderStroke(1.dp, Color(0xFF28E0D0).copy(alpha = .55f))
        ) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("آرشیو شیفت‌ها • " + workplace.name, color = Color(0xFF28E0D0), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("سال قبل", color = Color(0xFF64B5F6), modifier = Modifier.clickable {
                        selectedYear = (selectedYear - 1).coerceAtLeast(1300)
                        selectedMonth = 1
                    }.padding(6.dp), fontSize = 11.sp)
                    Spacer(Modifier.weight(1f))
                    Text("سال " + selectedYear, color = Color.White, fontWeight = FontWeight.Black, fontSize = 18.sp)
                    Spacer(Modifier.weight(1f))
                    Text("سال بعد", color = Color(0xFF64B5F6), modifier = Modifier.clickable {
                        selectedYear = (selectedYear + 1).coerceAtMost(1500)
                        selectedMonth = 1
                    }.padding(6.dp), fontSize = 11.sp)
                }
                Divider(color = Color.White.copy(alpha = .15f))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArchiveMetric("کارکرد ثبت‌شده", archiveDuration(yearWorked), Modifier.weight(1f))
                    ArchiveMetric("شیفت کاری", yearWorkShifts.toString(), Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArchiveMetric("استحقاقی", annualLeave.toString() + " روز", Modifier.weight(1f))
                    ArchiveMetric("استعلاجی", sickLeave.toString() + " روز", Modifier.weight(1f))
                    ArchiveMetric("آف", daysOff.toString() + " روز", Modifier.weight(1f))
                }
                if (workplace.category == WorkplaceCategory.SOCIAL_SECURITY_CLINIC) {
                    Text(
                        if (clinicYearRequired != null)
                            "موظفی سال بر اساس تعطیلات رسمی دریافت‌شده: " + archiveDuration(clinicYearRequired.toInt())
                        else if (holidayLoading) "در حال دریافت تقویم تعطیلات رسمی برای محاسبه موظفی…"
                        else "تقویم تعطیلات رسمی این سال در دسترس نیست؛ موظفی و کسری/اضافه‌کار تا دریافت آن محاسبه نمی‌شود.",
                        color = if (clinicYearRequired != null) Color(0xFF28E0D0) else Color(0xFFFFC56E),
                        fontSize = 10.sp
                    )
                } else if (workplace.category == WorkplaceCategory.EMERGENCY_115 && selectedYear != 1405) {
                    Text(
                        "جدول ساعات موظفی تأییدشدهٔ اورژانس ۱۱۵ فعلاً فقط برای ماه‌های ۱ تا ۴ سال ۱۴۰۵ در داده‌های برنامه ثبت شده است.",
                        color = Color(0xFFFFC56E),
                        fontSize = 10.sp
                    )
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF102642)),
            border = BorderStroke(1.dp, Color(0xFF258BFF).copy(alpha = .45f))
        ) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("۱۲ ماه سال " + selectedYear, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text("تازه‌سازی سوابق", color = Color(0xFF64B5F6), modifier = Modifier.align(Alignment.End).clickable { refreshKey++ }.padding(4.dp), fontSize = 10.sp)
                archiveMonthNames.forEachIndexed { index, monthName ->
                    val monthNumber = index + 1
                    val prefix = "%04d/%02d/".format(selectedYear, monthNumber)
                    val records = yearEntries.filter { it.jalaliDate.startsWith(prefix) }
                    val worked = records.sumOf { runCatching { ShiftCalculator.duration(it).netMinutes }.getOrDefault(0) }
                    Row(
                        Modifier.fillMaxWidth().clickable { selectedMonth = monthNumber }.padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(monthName, color = if (selectedMonth == monthNumber) Color(0xFF28E0D0) else Color.White, fontWeight = if (selectedMonth == monthNumber) FontWeight.Bold else FontWeight.Medium, modifier = Modifier.weight(1f), fontSize = 11.sp)
                        Text(records.size.toString() + " رکورد", color = Color(0xFFA8BED8), fontSize = 10.sp)
                        Spacer(Modifier.weight(.15f))
                        Text(archiveDuration(worked), color = if (selectedMonth == monthNumber) Color(0xFF28E0D0) else Color(0xFFA8BED8), fontSize = 10.sp)
                    }
                    if (index != 11) Divider(color = Color.White.copy(alpha = .08f))
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF102642)),
            border = BorderStroke(1.dp, Color(0xFF28E0D0).copy(alpha = .35f))
        ) {
            Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(archiveMonthNames[selectedMonth - 1] + " " + selectedYear, color = Color(0xFF28E0D0), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                val workedMinutes = monthEntries.sumOf { runCatching { ShiftCalculator.duration(it).netMinutes }.getOrDefault(0) }
                Text("تعداد رکوردها: " + monthEntries.size + " • کارکرد خالص: " + archiveDuration(workedMinutes), color = Color.White, fontSize = 11.sp)
                val monthAnnualLeave = monthEntries.count { it.code == ShiftCode.H }
                val monthSickLeave = monthEntries.count { it.code == ShiftCode.S }
                val monthDaysOff = monthEntries.count { it.code == ShiftCode.OFF }
                Text("استحقاقی: " + monthAnnualLeave + " روز • استعلاجی: " + monthSickLeave + " روز • آف: " + monthDaysOff + " روز", color = Color(0xFFA8BED8), fontSize = 10.sp)

                when (workplace.category) {
                    WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> {
                        if (holidays != null) {
                            val summary = MonthlyWorkCalculator.clinicSummary(
                                monthEntries, workplace.id, selectedYear, selectedMonth, confirmedHolidays
                            )
                            val balance = summary.balanceMinutes ?: 0.0
                            Text("موظفی: " + archiveDuration(summary.requiredMinutes!!.toInt()), color = Color.White, fontSize = 11.sp)
                            if (summary.leaveCreditMinutes > 0) {
                                Text("اعتبار مرخصی (استحقاقی/استعلاجی): " + archiveDuration(summary.leaveCreditMinutes), color = Color(0xFFA8BED8), fontSize = 10.sp)
                            }
                            Text(
                                if (balance >= 0) "اضافه‌کار نسبت به موظفی: " + archiveDuration(balance.toInt())
                                else "کسری کار نسبت به موظفی: " + archiveDuration((-balance).toInt()),
                                color = if (balance >= 0) Color(0xFF28E0D0) else Color(0xFFFFC56E),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            )
                        } else {
                            Text("محاسبه موظفی درمانگاه به تقویم تعطیلات رسمی نیاز دارد.", color = Color(0xFFFFC56E), fontSize = 10.sp)
                        }
                    }
                    WorkplaceCategory.EMERGENCY_115 -> {
                        val requiredHours = MonthlyWorkCalculator.emergency115RequiredHours1405(selectedMonth).takeIf { selectedYear == 1405 }
                        val productivity = if (holidays != null) runCatching {
                            Emergency115ProductivityCalculator.calculateMonth(
                                monthEntries, selectedYear, selectedMonth, confirmedHolidays,
                                requiredMinutes = requiredHours?.times(60)
                            )
                        }.getOrNull() else null
                        Text("حضور واقعی: " + archiveDuration(workedMinutes), color = Color.White, fontSize = 11.sp)
                        if (productivity != null) {
                            Text("کارکرد محاسباتی با ضریب شب/تعطیل: " + archiveDuration(productivity.creditedMinutes), color = Color(0xFF28E0D0), fontSize = 11.sp)
                            Text("افزایش محاسباتی: " + archiveDuration(productivity.productivityBonusMinutes), color = Color(0xFFA8BED8), fontSize = 10.sp)
                            if (requiredHours != null) {
                                val balance = productivity.creditedMinutes - requiredHours * 60
                                Text(
                                    if (balance >= 0) "مازاد نسبت به موظفی ثبت‌شده: " + archiveDuration(balance)
                                    else "کسری نسبت به موظفی ثبت‌شده: " + archiveDuration(-balance),
                                    color = if (balance >= 0) Color(0xFF28E0D0) else Color(0xFFFFC56E),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text("این محاسبه برآورد برنامه‌ریزی است و تأیید نهایی حقوق و دستمزد محسوب نمی‌شود.", color = Color(0xFFA8BED8), fontSize = 9.sp)
                        } else {
                            Text("برای محاسبهٔ ضریب تعطیلات، تقویم رسمی سال باید در دسترس باشد.", color = Color(0xFFFFC56E), fontSize = 10.sp)
                        }
                    }
                    WorkplaceCategory.CUSTOM -> Unit
                }

                Divider(color = Color.White.copy(alpha = .14f))
                Text("پروندهٔ شیفت‌های ماه", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (monthEntries.isEmpty()) {
                    Text("برای این ماه هنوز رکوردی ثبت نشده است.", color = Color(0xFFA8BED8), fontSize = 11.sp)
                } else {
                    monthEntries.sortedWith(compareBy({ it.jalaliDate }, { it.start })).forEach { entry ->
                        val label = when (entry.code) {
                            ShiftCode.OFF -> "آف"
                            ShiftCode.H -> "مرخصی استحقاقی"
                            ShiftCode.S -> "مرخصی استعلاجی"
                            else -> "شیفت " + entry.code.name
                        }
                        val timeText = if (entry.code == ShiftCode.OFF || entry.code == ShiftCode.H || entry.code == ShiftCode.S)
                            label else label + " • " + entry.start + " تا " + entry.end
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(entry.jalaliDate, color = Color.White, modifier = Modifier.weight(1f), fontSize = 10.sp)
                            Text(timeText, color = Color(0xFFA8BED8), fontSize = 10.sp, textAlign = TextAlign.End)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchiveMetric(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, color = Color(0xFFA8BED8), fontSize = 9.sp)
        Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 10.sp)
    }
}
