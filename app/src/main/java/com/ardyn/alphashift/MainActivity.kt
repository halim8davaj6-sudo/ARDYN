package com.ardyn.alphashift

import android.os.Bundle
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.delay
import java.util.Locale
import androidx.fragment.app.FragmentActivity
import androidx.activity.ComponentActivity
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.net.Uri
import android.graphics.BitmapFactory
import com.ardyn.alphashift.backup.BackupManager
import com.ardyn.alphashift.backup.BackupScheduler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.ui.res.painterResource
import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.LayoutDirection
import android.icu.util.Calendar as IcuCalendar
import android.icu.util.TimeZone as IcuTimeZone
import android.icu.util.ULocale
import com.ardyn.alphashift.calendar.JalaliDate
import com.ardyn.alphashift.assistant.AlphaEngineCoordinator
import com.ardyn.alphashift.assistant.TodayShiftQueryEngine
import com.ardyn.alphashift.assistant.ColleagueShiftQueryEngine
import com.ardyn.alphashift.colleagues.ColleagueShift
import com.ardyn.alphashift.colleagues.ColleagueShiftRepository
import com.ardyn.alphashift.domain.DefaultWorkplaces
import com.ardyn.alphashift.domain.WorkplaceRepository
import com.ardyn.alphashift.domain.Workplace
import com.ardyn.alphashift.domain.WorkplaceCategory
import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.shift.ShiftTemplates
import com.ardyn.alphashift.shift.ShiftEntryFactory
import com.ardyn.alphashift.shift.ShiftRepository
import com.ardyn.alphashift.shift.ShiftConflictDetector
import com.ardyn.alphashift.shift.ShiftCalculator
import com.ardyn.alphashift.shift.ShiftConflictType
import java.util.UUID

private val Navy = Color(0xFF07152B)
private val Panel = Color(0xFF102642)
private val Panel2 = Color(0xFF183654)
private val Blue = Color(0xFF258BFF)
private val Gold = Color(0xFFFFC56E)
private val White = Color(0xFFF3F8FF)
private val Muted = Color(0xFFA8BED8)
private val Teal = Color(0xFF28E0D0)
private val Red = Color(0xFFFF647C)
private val Violet = Color(0xFF9A7BFF)
private val scheme = darkColorScheme(primary=Blue, onPrimary=Color.White, secondary=Teal, background=Navy, onBackground=White, surface=Panel, onSurface=White, surfaceVariant=Panel2, onSurfaceVariant=Muted)

private data class ShiftDraft(val date: String, val start: String, val end: String)

private fun normalizeDigits(value: String): String = buildString {
    value.forEach { ch ->
        append(when (ch) {
            in '۰'..'۹' -> ('0'.code + ch.code - '۰'.code).toChar()
            in '٠'..'٩' -> ('0'.code + ch.code - '٠'.code).toChar()
            else -> ch
        })
    }
}

private fun parseShiftDraft(raw: String, defaultDate: String): ShiftDraft? {
    val normalized = normalizeDigits(raw).replace('٫', ':').replace('.', ':')
    val dateMatch = Regex("""\d{4}[/-]\d{1,2}[/-]\d{1,2}""").find(normalized)
    val date = dateMatch?.value?.replace('-', '/')?.split('/')?.let { parts ->
        if (parts.size == 3) "%04d/%02d/%02d".format(
            parts[0].toIntOrNull() ?: return@let null,
            parts[1].toIntOrNull() ?: return@let null,
            parts[2].toIntOrNull() ?: return@let null
        ) else null
    } ?: normalizeDigits(defaultDate).replace('-', '/')
    val times = Regex("""(?<!\d)(?:[01]?\d|2[0-3]):[0-5]\d(?!\d)""")
        .findAll(normalized).map { match ->
            val pieces = match.value.split(':')
            "%02d:%02d".format(pieces[0].toInt(), pieces[1].toInt())
        }.toList()
    if (times.size < 2) return null
    return ShiftDraft(date, times[0], times[1])
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); setContent { AlphaShiftApp() } }
}

@Composable
private fun AlphaShiftApp() {
    val context = LocalContext.current
    LaunchedEffect(context) { BackupScheduler.ensureScheduled(context) }
    val onboardingPrefs = remember(context) { SecurePreferences.get(context,"alpha_shift_onboarding") }
    var hasEntered by remember { mutableStateOf(onboardingPrefs.getBoolean("guest_entered", false)) }
    var needsSecuritySetup by remember { mutableStateOf(!SecurityStore.hasPin(context)) }
    var locked by remember { mutableStateOf(SecurityStore.shouldLock(context)) }
    val activity = context as? ComponentActivity
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) SecurityStore.markBackground(context)
            if (event == Lifecycle.Event.ON_START) locked = SecurityStore.shouldLock(context)
        }
        activity?.lifecycle?.addObserver(observer)
        onDispose { activity?.lifecycle?.removeObserver(observer) }
    }
    if (!hasEntered) {
        MaterialTheme(colorScheme=scheme) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize(), color=Navy) {
                    WelcomePage(onGuest={
                        onboardingPrefs.edit().putBoolean("guest_entered", true).apply()
                        hasEntered=true
                    })
                }
            }
        }
        return
    }
    if (needsSecuritySetup) {
        MaterialTheme(colorScheme=scheme) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize(), color=Navy) {
                    FirstRunSecuritySetup(onComplete={
                        needsSecuritySetup=false
                        locked=false
                    })
                }
            }
        }
        return
    }
    if (locked) {
        MaterialTheme(colorScheme=scheme) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Surface(Modifier.fillMaxSize(), color=Navy) {
                    PinLockScreen(onUnlock={ locked=false })
                }
            }
        }
        return
    }
    val workplaceRepository = remember(context) { WorkplaceRepository(context) }
    var workplaces by remember { mutableStateOf(workplaceRepository.getAll()) }
    var tab by remember { mutableIntStateOf(0) }
    var returnTab by remember { mutableIntStateOf(0) }
    var workplace by remember { mutableStateOf<Workplace?>(null) }
    val assistantPrefs=remember(context) { SecurePreferences.get(context,"alpha_assistant_preferences") }
    var avatar by remember { mutableStateOf(assistantPrefs.getString("avatar","ربات") ?: "ربات") }
    var avatarImageUri by remember { mutableStateOf(assistantPrefs.getString("avatar_image_uri", null)) }
    val avatarPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                avatarImageUri = uri.toString()
                assistantPrefs.edit().putString("avatar_image_uri", uri.toString()).apply()
            }
        }
    }
    var voice by remember { mutableStateOf(assistantPrefs.getString("voice","زن") ?: "زن") }
    var continuous by remember { mutableStateOf(assistantPrefs.getBoolean("continuous",false)) }
    LaunchedEffect(avatar,voice,continuous) {
        assistantPrefs.edit()
            .putString("avatar",avatar)
            .putString("voice",voice)
            .putBoolean("continuous",continuous)
            .apply()
    }
    BackHandler(enabled = workplace != null || tab != 0) {
        if (workplace != null) {
            workplace = null
            tab = returnTab
        } else {
            tab = 0
        }
    }
    MaterialTheme(colorScheme=scheme) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Surface(Modifier.fillMaxSize(), color=Navy) {
                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(1f).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xFF0A2344), Color(0xFF091A35), Color(0xFF101A3A)))).then(if (workplace == null && tab == 0) Modifier else Modifier.verticalScroll(rememberScrollState())).padding(horizontal=16.dp, vertical=8.dp), verticalArrangement=Arrangement.spacedBy(16.dp)) {
                        if (workplace != null || tab != 0) Header()
                        if (workplace != null || tab != 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        if (workplace != null) {
                                            workplace = null
                                            tab = returnTab
                                        } else {
                                            tab = 0
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text("← بازگشت") }
                                Button(
                                    onClick = { workplace = null; tab = 0 },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp)
                                ) { Text("⌂ خانه") }
                            }
                        }
                        if (workplace != null) WorkplacePage(workplace!!, workplaces) { workplace=null; tab=returnTab }
                        else when(tab) {
                            0 -> HomePage(avatar, avatarImageUri, workplaces.filter { it.isEnabled }, onOpen={ returnTab=0; workplace=it; tab=1 }, onAssistant={tab=2}, onCalendar={tab=3}, onWorkplaces={tab=1}, onColleagues={tab=5}, onSettings={tab=4}, onArchive={tab=6})
                            1 -> WorkplacesPage(workplaces, onOpen={ returnTab=1; workplace=it })
                            2 -> AssistantPage(avatar, {avatar=it}, avatarImageUri, { avatarPicker.launch(arrayOf("image/*")) }, { avatarImageUri=null; assistantPrefs.edit().remove("avatar_image_uri").apply() }, voice, {voice=it}, continuous, {continuous=it}, onNavigate={ tab=it; workplace=null })
                            3 -> CalendarPage(workplaces, onOpen={ returnTab=3; workplace=it; tab=1 })
                            5 -> ColleaguesPage(workplaces)
                             6 -> ArchivePage(workplaces)
                            else -> SettingsPage(avatar, {avatar=it}, avatarImageUri, { avatarPicker.launch(arrayOf("image/*")) }, { avatarImageUri=null; assistantPrefs.edit().remove("avatar_image_uri").apply() }, voice, {voice=it}, workplaces) { workplaces=workplaceRepository.getAll() }
                        }
                        if (tab != 0 || workplace != null) Text("ALPHA SHIFT  •  نسخه ${BuildConfig.VERSION_NAME}  •  داشبورد آینده‌نگر مدیریت شیفت", Modifier.fillMaxWidth().padding(vertical=10.dp), color=Muted.copy(alpha=.65f), fontSize=10.sp, textAlign=TextAlign.Center)
                    }
                    BottomBar(tab) { tab=it; workplace=null }
                }
            }
        }
    }
}

@Composable private fun FirstRunSecuritySetup(onComplete:()->Unit) {
    val context=LocalContext.current
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().background(Navy).verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.Center
    ) {
        RobotAvatar(104.dp)
        Text("راه‌اندازی امنیت ALPHA Shift",color=White,fontSize=22.sp,fontWeight=FontWeight.Bold,textAlign=TextAlign.Center)
        Text("برای محافظت از برنامه و اطلاعات شیفت‌ها، پیش از ورود یک رمز چهاررقمی تعیین کن. این مرحله قابل رد کردن نیست.",color=Muted,fontSize=13.sp,textAlign=TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        androidx.compose.material3.OutlinedTextField(
            value=first,onValueChange={if(it.length<=4 && it.all(Char::isDigit)) first=it},
            label={Text("رمز چهاررقمی")},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.NumberPassword)
        )
        androidx.compose.material3.OutlinedTextField(
            value=second,onValueChange={if(it.length<=4 && it.all(Char::isDigit)) second=it},
            label={Text("تکرار رمز")},singleLine=true,
            visualTransformation=PasswordVisualTransformation(),
            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.NumberPassword)
        )
        if(error.isNotBlank()) Text(error,color=Red,fontSize=11.sp)
        Button(
            onClick={
                runCatching {
                    SecurityStore.setPin(context,first)
                    val biometricAvailable = androidx.biometric.BiometricManager.from(context)
                        .canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                        androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS
                    SecurePreferences.get(context,"alpha_security").edit()
                        .putInt("timeout_seconds",60)
                        .putBoolean("biometric_enabled",biometricAvailable)
                        .commit()
                    if(biometricAvailable) SecurityStore.logEvent(context,"BIOMETRIC_ENABLED")
                    SecurityStore.logEvent(context,"FIRST_RUN_SECURITY_SETUP_COMPLETED")
                    SecurityStore.clearBackground(context)
                }.onSuccess { onComplete() }.onFailure { error="ذخیره تنظیمات امنیتی انجام نشد. دوباره تلاش کن." }
            },
            enabled=first.length==4 && first==second,
            modifier=Modifier.fillMaxWidth()
        ) { Text("فعال‌سازی قفل و ورود به برنامه") }
    }
}

@Composable private fun WelcomePage(onGuest:()->Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0B2944), Navy, Color(0xFF101D38))))
            .padding(horizontal=24.dp, vertical=28.dp),
        contentAlignment=Alignment.Center
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment=Alignment.CenterHorizontally,
            verticalArrangement=Arrangement.spacedBy(17.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Image(painter=painterResource(id=R.drawable.alpha_shift_logo), contentDescription="لوگوی ALPHA Shift", modifier=Modifier.size(112.dp))
            Text("به ALPHA Shift خوش آمدی", color=White, fontSize=25.sp, fontWeight=FontWeight.Bold, textAlign=TextAlign.Center)
            Text("همراه هوشمند مدیریت شیفت‌ها و برنامه روزانه تو", color=Muted, fontSize=13.sp, textAlign=TextAlign.Center)
            CardBox(border=Teal.copy(.55f), background=Color(0xFF102D49)) {
                Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    RobotAvatar(66.dp)
                    Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        Text("من آلفا هستم", color=White, fontWeight=FontWeight.Bold, fontSize=17.sp)
                        Text("برای شروع، روش ورودت را انتخاب کن.", color=Muted, fontSize=11.sp)
                    }
                }
            }
            CardBox {
                Text("ورود و فعال‌سازی حساب", color=Blue, fontWeight=FontWeight.Bold, fontSize=15.sp)
                Text("روش ورود را انتخاب کن. اتصال امن این روش‌ها در مرحله بعدی توسعه فعال می‌شود.", color=Muted, fontSize=11.sp)
                OutlinedButton(onClick={}, enabled=false, modifier=Modifier.fillMaxWidth()) {
                    Text("ورود با شماره تلفن  •  به‌زودی", color=Muted)
                }
                OutlinedButton(onClick={}, enabled=false, modifier=Modifier.fillMaxWidth()) {
                    Text("ورود با ایمیل  •  به‌زودی", color=Muted)
                }
                OutlinedButton(onClick={}, enabled=false, modifier=Modifier.fillMaxWidth()) {
                    Text("ورود با حساب گوگل  •  به‌زودی", color=Muted)
                }
            }
            Button(
                onClick=onGuest,
                modifier=Modifier.fillMaxWidth().height(54.dp),
                colors=ButtonDefaults.buttonColors(containerColor=Blue),
                shape=RoundedCornerShape(16.dp)
            ) {
                Text("ورود مهمان و استفاده بدون حساب", color=Navy, fontWeight=FontWeight.Bold, fontSize=14.sp)
            }
            Text("در حالت مهمان، می‌توانی بدون ساخت حساب و بدون فعال‌سازی آنلاین از امکانات فعلی برنامه استفاده کنی.", color=Muted, fontSize=10.sp, textAlign=TextAlign.Center)
            Text("ALPHA SHIFT  •  SMART SHIFT COMPANION", color=Blue.copy(.8f), fontSize=9.sp, letterSpacing=1.sp)
        }
    }
}

@Composable private fun Header() {
    Row(Modifier.fillMaxWidth().padding(top=5.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.SpaceBetween) {
        Column(verticalArrangement=Arrangement.spacedBy(2.dp)) {
            Text("ALPHA", color=White, fontSize=27.sp, fontWeight=FontWeight.Black, letterSpacing=2.sp)
            Text("SMART SHIFT COMPANION", color=Blue, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.5.sp)
        }
        Image(painter=painterResource(id=R.drawable.alpha_shift_logo), contentDescription="لوگوی ALPHA Shift", modifier=Modifier.size(76.dp))
    }
}

@Composable private fun HomePage(avatar:String, avatarImageUri:String?, workplaces:List<Workplace>, onOpen:(Workplace)->Unit, onAssistant:()->Unit, onCalendar:()->Unit, onWorkplaces:()->Unit, onColleagues:()->Unit, onSettings:()->Unit, onArchive:()->Unit) {
    val context=LocalContext.current
    var showMoreMenu by remember { mutableStateOf(false) }
    val today=JalaliDate.today()
    val todayText=today.formatted()
    var liveClock by remember { mutableStateOf(java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))) }
    LaunchedEffect(Unit) {
        while (true) {
            liveClock=java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
            delay(1000)
        }
    }
    val active=workplaces.filter { it.isEnabled }
    val emergency=active.firstOrNull { it.category==WorkplaceCategory.EMERGENCY_115 }
    val clinic=active.firstOrNull { it.category==WorkplaceCategory.SOCIAL_SECURITY_CLINIC }
    val entries=ShiftRepository(context).getAll().filter { e -> active.any { it.id==e.workplaceId } }
    val todayEntries=entries.filter { it.jalaliDate==todayText }.sortedBy { it.start }
    val monthPrefix=todayText.substringBeforeLast("/")
    val monthEntries=entries.filter { it.jalaliDate.startsWith(monthPrefix+"/") }
    val monthEntriesByDay=monthEntries.groupBy { it.jalaliDate.substringAfterLast("/").toIntOrNull() ?: 0 }
    val monthDayCount=JalaliDate.daysInMonth(today.year,today.month)
    val firstWeekdayOffset=remember(today.year,today.month) {
        val monthCalendar=IcuCalendar.getInstance(IcuTimeZone.getDefault(),ULocale("fa_IR@calendar=persian"))
        monthCalendar.clear()
        monthCalendar.set(IcuCalendar.YEAR,today.year)
        monthCalendar.set(IcuCalendar.MONTH,today.month-1)
        monthCalendar.set(IcuCalendar.DAY_OF_MONTH,1)
        (monthCalendar.get(IcuCalendar.DAY_OF_WEEK)-IcuCalendar.SATURDAY+7)%7
    }
    val calendarWeekCount=(firstWeekdayOffset+monthDayCount+6)/7
    val monthMinutes=monthEntries.sumOf { runCatching { it.durationMinutes() }.getOrDefault(0) }
    val nextEntry=entries.filter { it.jalaliDate>todayText }.minByOrNull { it.jalaliDate+it.start }
    val glow=Color(0xFF16DDF4)
    val electric=Color(0xFF087BFF)
    val deep=Color(0xFF071A49)
    val cardBrush=Brush.linearGradient(listOf(Color(0xFF0754A9),Color(0xFF102B70),Color(0xFF241A68)))
    Column(
        Modifier.fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .background(Brush.linearGradient(listOf(Color(0xFF031A48),Color(0xFF0756A8),Color(0xFF123D83),Color(0xFF25165F))),RoundedCornerShape(28.dp))
            .padding(9.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp)
    ) {
        // Brand header
        Row(Modifier.fillMaxWidth().padding(horizontal=5.dp, vertical=3.dp),verticalAlignment=Alignment.CenterVertically) {
            Image(painter=painterResource(id=R.drawable.alpha_shift_logo),contentDescription="نشان آلفا",modifier=Modifier.size(43.dp))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(1.dp)) {
                Text("ALPHA Shift",color=White,fontSize=22.sp,fontWeight=FontWeight.Black,fontStyle=androidx.compose.ui.text.font.FontStyle.Italic)
                Text("Smart Assistant  •  Shift Manager",color=Color(0xFFBDEFFF),fontSize=8.sp,fontWeight=FontWeight.Bold)
            }
            Text("●",color=glow,fontSize=13.sp)
            Text("⚙",color=White,fontSize=21.sp,modifier=Modifier.clickable { onSettings() }.padding(horizontal=9.dp))
            Box {
                Text("⋮",color=White,fontSize=23.sp,modifier=Modifier.clickable { showMoreMenu=true }.padding(horizontal=8.dp))
                DropdownMenu(expanded=showMoreMenu,onDismissRequest={showMoreMenu=false}) {
                    DropdownMenuItem(text={Text("تقویم و شیفت‌ها")},onClick={showMoreMenu=false;onCalendar()})
                    DropdownMenuItem(text={Text("محل‌های کار")},onClick={showMoreMenu=false;onWorkplaces()})
                    DropdownMenuItem(text={Text("همکاران")},onClick={showMoreMenu=false;onColleagues()})
                    DropdownMenuItem(text={Text("دستیار آلفا")},onClick={showMoreMenu=false;onAssistant()})
                    DropdownMenuItem(text={Text("تنظیمات")},onClick={showMoreMenu=false;onSettings()})
                }
            }
        }

        // Hero: large robot portrait, greeting and real command actions.
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp),verticalAlignment=Alignment.Top) {
        Card(modifier=Modifier.weight(1.15f),shape=RoundedCornerShape(24.dp),colors=CardDefaults.cardColors(containerColor=Color(0xCC082D65)),border=BorderStroke(1.5.dp,glow.copy(.8f))) {
            Row(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF087CB5),Color(0xFF123B83),Color(0xFF34206F)))).padding(9.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                Box(Modifier.weight(.92f).height(148.dp).background(Brush.radialGradient(listOf(Color(0xFF14DFFF).copy(.58f),Color(0xFF1266D8).copy(.20f),Color.Transparent)),CircleShape),contentAlignment=Alignment.Center) {
                    AlphaAvatar(138.dp, avatarImageUri, avatar)
                }
                Column(Modifier.weight(1.08f),verticalArrangement=Arrangement.spacedBy(7.dp),horizontalAlignment=Alignment.End) {
                    Text("👋 سلام! من آلفا هستم",color=White,fontSize=14.sp,fontWeight=FontWeight.Black,textAlign=TextAlign.End)
                    Text("چه کاری برات انجام بدم؟",color=Color(0xFFD8EDFF),fontSize=10.sp,textAlign=TextAlign.End)
                    Surface(onClick=onAssistant,shape=RoundedCornerShape(24.dp),color=Color(0xFF0879D7),border=BorderStroke(1.dp,glow.copy(.8f))) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=9.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                            Text("🎙 فرمان صوتی",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        }
                    }
                    Surface(onClick=onAssistant,shape=RoundedCornerShape(24.dp),color=Color(0xFF293C91),border=BorderStroke(1.dp,Violet.copy(.8f))) {
                        Row(Modifier.fillMaxWidth().padding(horizontal=9.dp,vertical=7.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.Center) {
                            Text("⌨ فرمان تایپی",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Time/date and today's shift occupy the right-hand information rail in the reference.
            Column(Modifier.weight(.85f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Card(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF092C72)),border=BorderStroke(1.2.dp,electric.copy(.85f))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text(liveClock,color=glow,fontSize=27.sp,fontWeight=FontWeight.Black)
                    Text(todayText,color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                    Text("تقویم شمسی",color=Color(0xFFB7D5F5),fontSize=8.sp)
                }
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                Card(modifier=Modifier.weight(1f).clickable { onCalendar() },shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF09265C)),border=BorderStroke(1.2.dp,glow.copy(.8f))) {
                    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("شیفت امروز",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        if(todayEntries.isEmpty()) {
                            Text("—",color=glow,fontSize=22.sp,fontWeight=FontWeight.Black)
                            Text("شیفتی ثبت نشده",color=Muted,fontSize=8.sp)
                        } else todayEntries.forEach { entry ->
                            Text(entry.code.name,color=glow,fontSize=21.sp,fontWeight=FontWeight.Black)
                            Text(entry.start+" – "+entry.end,color=White,fontSize=9.sp,fontWeight=FontWeight.Bold)
                            Text(active.firstOrNull { it.id==entry.workplaceId }?.name ?: "محل کار",color=Muted,fontSize=8.sp,maxLines=1)
                        }
                    }
                }
                Card(modifier=Modifier.weight(1f).clickable { onCalendar() },shape=RoundedCornerShape(18.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF101F5B)),border=BorderStroke(1.2.dp,Violet.copy(.85f))) {
                    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text("شیفت بعدی",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                        if(nextEntry==null) {
                            Text("—",color=Violet,fontSize=22.sp,fontWeight=FontWeight.Black)
                            Text("شیفت آینده ثبت نشده",color=Muted,fontSize=8.sp,textAlign=TextAlign.Center)
                        } else {
                            Text(nextEntry.code.name,color=Violet,fontSize=21.sp,fontWeight=FontWeight.Black)
                            Text(nextEntry.start+" – "+nextEntry.end,color=White,fontSize=9.sp,fontWeight=FontWeight.Bold)
                            Text(nextEntry.jalaliDate,color=Color(0xFFD8CCFF),fontSize=8.sp)
                            Text(active.firstOrNull { it.id==nextEntry.workplaceId }?.name ?: "محل کار",color=Muted,fontSize=8.sp,maxLines=1)
                        }
                    }
                }
            }
            }
        }

        // The hero row now mirrors the reference: assistant portrait on the left, live information rail on the right.
        // Full-width monthly calendar, followed by two horizontal workplace cards.
        Card(modifier=Modifier.fillMaxWidth().clickable { onCalendar() },shape=RoundedCornerShape(20.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF08265E)),border=BorderStroke(1.3.dp,glow.copy(.85f))) {
            Column(Modifier.fillMaxWidth().padding(9.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("تقویم و برنامه شیفت",color=White,fontSize=11.sp,fontWeight=FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text("▦",color=glow,fontSize=20.sp)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                    listOf("ش","ی","د","س","چ","پ","ج").forEach { day ->
                        Box(Modifier.weight(1f).background(Color(0xFF17417E),RoundedCornerShape(5.dp)).padding(vertical=5.dp),contentAlignment=Alignment.Center) {
                            Text(day,color=Color(0xFFD7E9FF),fontSize=8.sp,fontWeight=FontWeight.Bold)
                        }
                    }
                }
                repeat(calendarWeekCount) { week ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                        repeat(7) { weekday ->
                            val dayNumber=week*7+weekday-firstWeekdayOffset+1
                            if(dayNumber in 1..monthDayCount) {
                                val dayEntries=monthEntriesByDay[dayNumber].orEmpty()
                                val isToday=dayNumber==today.day
                                Column(
                                    Modifier.weight(1f).height(39.dp)
                                        .background(when { isToday -> Color(0xFF0877D8); dayEntries.isNotEmpty() -> Color(0xFF12447B); else -> Color(0xFF0D2B61) },RoundedCornerShape(6.dp))
                                        .padding(top=3.dp),
                                    horizontalAlignment=Alignment.CenterHorizontally,
                                    verticalArrangement=Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(dayNumber.toString(),color=if(isToday) Color.White else Color(0xFFE2F0FF),fontSize=9.sp,fontWeight=if(isToday || dayEntries.isNotEmpty()) FontWeight.Bold else FontWeight.Normal)
                                    Text(dayEntries.firstOrNull()?.code?.name ?: " ",color=glow,fontSize=7.sp,fontWeight=FontWeight.Black,maxLines=1)
                                }
                            } else Spacer(Modifier.weight(1f).height(34.dp))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text(todayText,color=glow,fontSize=11.sp,fontWeight=FontWeight.Black)
                    Spacer(Modifier.weight(1f))
                    Text("مشاهده تقویم کامل  ‹",color=glow,fontSize=9.sp,fontWeight=FontWeight.Bold)
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Card(modifier=Modifier.weight(1f).clickable { if(emergency!=null) onOpen(emergency) else onWorkplaces() },shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF092C65)),border=BorderStroke(1.dp,electric.copy(.8f))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text("اورژانس ۱۱۵",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold)
                    Text("🚑",color=Red,fontSize=22.sp)
                    Text(emergency?.name ?: "محل کار اول",color=Color(0xFFDCEEFF),fontSize=8.sp,maxLines=1)
                }
            }
            Card(modifier=Modifier.weight(1f).clickable { if(clinic!=null) onOpen(clinic) else onWorkplaces() },shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF092C65)),border=BorderStroke(1.dp,glow.copy(.7f))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text("درمانگاه تأمین اجتماعی",color=White,fontSize=10.sp,fontWeight=FontWeight.Bold,maxLines=1)
                    Text("🏥",color=glow,fontSize=22.sp)
                    Text(clinic?.name ?: "محل کار دوم",color=Color(0xFFDCEEFF),fontSize=8.sp,maxLines=1)
                }
            }
        }

        // Main action cards.
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            HomeShortcut("مدیریت شیفت‌ها","ثبت و ویرایش","▦",glow,Modifier.weight(1f),onCalendar)
            HomeShortcut("آرشیو شیفت‌ها","مشاهده سوابق","▤",Violet,Modifier.weight(1f),onArchive)
            HomeShortcut("مسیر و رفت‌وآمد","در حال توسعه","⌖",electric,Modifier.weight(1f),null)
            HomeShortcut("برنامه روزانه","در حال توسعه","☷",Violet,Modifier.weight(1f),null)
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(7.dp)) {
            Card(modifier=Modifier.weight(1f),shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF0A2B62)),border=BorderStroke(1.dp,Violet.copy(.65f))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("گزارش کارکرد",color=White,fontSize=11.sp,fontWeight=FontWeight.Bold)
                    Text((monthMinutes/60).toString()+" ساعت و "+(monthMinutes%60).toString()+" دقیقه",color=glow,fontSize=12.sp,fontWeight=FontWeight.Black)
                    Text(monthEntries.size.toString()+" شیفت ثبت‌شده",color=Muted,fontSize=8.sp)
                    Text("گزارش تفصیلی در نسخه بعدی",color=Violet,fontSize=8.sp)
                }
            }
            Card(onClick=onColleagues,modifier=Modifier.weight(1f),shape=RoundedCornerShape(17.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF0A2B62)),border=BorderStroke(1.dp,electric.copy(.65f))) {
                Column(Modifier.fillMaxWidth().padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Text("همکاران",color=White,fontSize=11.sp,fontWeight=FontWeight.Bold)
                    Text("♟",color=glow,fontSize=21.sp)
                    Text("ثبت برنامه و تطبیق شیفت",color=Muted,fontSize=8.sp)
                    Text("مدیریت همکاران  ‹",color=Color(0xFFBBD8F8),fontSize=8.sp)
                }
            }
        }
        Card(
            modifier=Modifier.fillMaxWidth(),
            shape=RoundedCornerShape(20.dp),
            colors=CardDefaults.cardColors(containerColor=Color(0xFF0A2A63)),
            border=BorderStroke(1.dp,glow.copy(.65f))
        ) {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xFF102B68),Color(0xFF075C9B),Color(0xFF17265D)))).padding(12.dp),
                verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(12.dp)
            ) {
                Text("🏛",color=glow,fontSize=34.sp)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text("گنبد قابوس",color=White,fontSize=13.sp,fontWeight=FontWeight.Black)
                    Text("میراث تاریخی گلستان",color=Color(0xFFD4E8FF),fontSize=9.sp)
                }
                Text("گلستان",color=glow,fontSize=10.sp,fontWeight=FontWeight.Bold)
            }
        }
        Text("ALPHA Shift  •  همراه هوشمند مدیریت شیفت",Modifier.fillMaxWidth(),color=glow.copy(.85f),fontSize=8.sp,textAlign=TextAlign.Center)
    }
}


@Composable private fun ArchivePage(workplaces:List<Workplace>) {
    val availableWorkplaces = workplaces
    var selectedId by remember(workplaces) {
        mutableStateOf(availableWorkplaces.firstOrNull()?.id.orEmpty())
    }
    var menuExpanded by remember { mutableStateOf(false) }
    val selectedWorkplace = availableWorkplaces.firstOrNull { it.id == selectedId }

    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        PageTitle("آرشیو شیفت‌ها", "سوابق ماهانه و سالانه، به تفکیک محل کار")
        if (availableWorkplaces.isEmpty()) {
            CardBox(border=Gold.copy(.5f)) {
                Text("هنوز محل کاری ثبت نشده است.", color=Gold, fontWeight=FontWeight.Bold)
                Text("ابتدا از تنظیمات، محل کار موردنظر را اضافه کن.", color=Muted, fontSize=11.sp)
            }
        } else {
            CardBox(border=Violet.copy(.5f)) {
                Text("انتخاب پرونده محل کار", color=Violet, fontWeight=FontWeight.Bold)
                Box {
                    OutlinedButton(onClick={ menuExpanded=true }, modifier=Modifier.fillMaxWidth()) {
                        Text(selectedWorkplace?.name ?: "انتخاب محل کار", color=White)
                    }
                    DropdownMenu(expanded=menuExpanded, onDismissRequest={menuExpanded=false}) {
                        availableWorkplaces.forEach { item ->
                            DropdownMenuItem(
                                text={ Text(item.name) },
                                onClick={ menuExpanded=false; selectedId=item.id }
                            )
                        }
                    }
                }
            }
            selectedWorkplace?.let { ShiftArchivePanel(it) }
        }
    }
}

@Composable private fun ColleaguesPage(workplaces:List<Workplace>) {
    val context = LocalContext.current
    val repository = remember(context) { ColleagueShiftRepository(context) }
    var entries by remember { mutableStateOf(repository.getAll()) }
    var name by remember { mutableStateOf("") }
    var workplaceId by remember(workplaces) { mutableStateOf(workplaces.firstOrNull { it.isEnabled }?.id.orEmpty()) }
    var date by remember { mutableStateOf(JalaliDate.today().formatted()) }
    var start by remember { mutableStateOf("07:30") }
    var end by remember { mutableStateOf("13:30") }
    var message by remember { mutableStateOf("") }
    var workplaceMenu by remember { mutableStateOf(false) }
    val selectedWorkplace = workplaces.firstOrNull { it.id == workplaceId && it.isEnabled }

    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        PageTitle("مدیریت همکاران", "ثبت برنامه همکاران برای تطبیق شیفت‌های مشترک")
        CardBox(border=Teal.copy(.55f)) {
            Text("ثبت برنامه همکار", color=Teal, fontWeight=FontWeight.Bold)
            OutlinedTextField(value=name, onValueChange={name=it}, label={Text("نام و نام خانوادگی همکار")}, modifier=Modifier.fillMaxWidth(), singleLine=true)
            Box {
                OutlinedButton(onClick={workplaceMenu=true}, modifier=Modifier.fillMaxWidth()) {
                    Text(selectedWorkplace?.name ?: "انتخاب محل کار")
                }
                DropdownMenu(expanded=workplaceMenu, onDismissRequest={workplaceMenu=false}) {
                    workplaces.filter { it.isEnabled }.forEach { workplace ->
                        DropdownMenuItem(text={Text(workplace.name)}, onClick={workplaceMenu=false; workplaceId=workplace.id})
                    }
                }
            }
            OutlinedTextField(value=date, onValueChange={date=it}, label={Text("تاریخ شمسی (مثلاً ۱۴۰۵/۰۹/۱۴)")}, modifier=Modifier.fillMaxWidth(), singleLine=true)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value=start,onValueChange={start=it},label={Text("شروع")},modifier=Modifier.weight(1f),singleLine=true)
                OutlinedTextField(value=end,onValueChange={end=it},label={Text("پایان")},modifier=Modifier.weight(1f),singleLine=true)
            }
            Button(
                onClick={
                    runCatching {
                        require(selectedWorkplace != null) { "ابتدا محل کار را انتخاب کن." }
                        ColleagueShift(
                            id=UUID.randomUUID().toString(),
                            colleagueName=name.trim(),
                            workplaceId=selectedWorkplace.id,
                            jalaliDate=normalizeDigits(date.trim()).replace('-', '/'),
                            start=normalizeDigits(start.trim()),
                            end=normalizeDigits(end.trim())
                        )
                    }.onSuccess { entry ->
                        repository.upsert(entry)
                        entries=repository.getAll()
                        name=""
                        message="برنامه همکار ذخیره شد."
                    }.onFailure { error ->
                        message=error.message ?: "ذخیره برنامه همکار انجام نشد."
                    }
                },
                modifier=Modifier.fillMaxWidth(),
                enabled=workplaces.any { it.isEnabled }
            ) { Text("ذخیره برنامه همکار") }
            if(message.isNotBlank()) Text(message,color=Teal,fontSize=12.sp)
        }
        CardBox {
            Text("برنامه‌های ثبت‌شده",color=Teal,fontWeight=FontWeight.Bold)
            if(entries.isEmpty()) {
                Text("هنوز برنامه‌ای برای همکاران ثبت نشده است.",color=Muted,fontSize=12.sp)
            } else {
                entries.sortedWith(compareBy({it.jalaliDate},{it.start},{it.colleagueName})).forEach { entry ->
                    val workplaceName=workplaces.firstOrNull { it.id==entry.workplaceId }?.name ?: "محل کار حذف‌شده"
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text(entry.colleagueName,color=White,fontWeight=FontWeight.Bold)
                            Text("$workplaceName • ${entry.jalaliDate}",color=Muted,fontSize=11.sp)
                            Text("${entry.start} تا ${entry.end}",color=Teal,fontSize=11.sp)
                        }
                        TextButton(onClick={
                            repository.delete(entry.id)
                            entries=repository.getAll()
                            message="برنامه همکار حذف شد."
                        }) { Text("حذف",color=Red) }
                    }
                    Divider(color=Muted.copy(.18f))
                }
            }
        }
        Text("آلفا فقط بر اساس برنامه‌هایی که اینجا ثبت می‌کنی، همکاران دارای ساعت مشترک را تشخیص می‌دهد.",color=Muted,fontSize=11.sp)
    }
}

@Composable private fun CalendarPage(workplaces:List<Workplace>, onOpen:(Workplace)->Unit) {
    val context=LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val today=remember { JalaliDate.today() }
    var year by remember { mutableIntStateOf(today.year) }
    var month by remember { mutableIntStateOf(today.month) }
    var selectedDay by remember { mutableIntStateOf(today.day) }
    val entries=remember(refresh,workplaces) {
        ShiftRepository(context).getAll().filter { e -> workplaces.any { it.isEnabled && it.id==e.workplaceId } }
            .sortedWith(compareBy({it.jalaliDate},{it.start}))
    }
    val days=remember(year,month) { JalaliDate.daysInMonth(year,month) }
    val offset=remember(year,month) {
        val c=IcuCalendar.getInstance(IcuTimeZone.getDefault(),ULocale("fa_IR@calendar=persian"))
        c.clear(); c.set(IcuCalendar.YEAR,year); c.set(IcuCalendar.MONTH,month-1); c.set(IcuCalendar.DAY_OF_MONTH,1)
        c.get(IcuCalendar.DAY_OF_WEEK)%7
    }
    val byDate=remember(entries,year,month) { entries.groupBy { it.jalaliDate }.filterKeys { key ->
        val p=key.split('/'); p.size==3 && p[0].toIntOrNull()==year && p[1].toIntOrNull()==month
    } }
    val day=selectedDay.coerceIn(1,days)
    val date="%04d/%02d/%02d".format(year,month,day)
    val monthNames=listOf("فروردین","اردیبهشت","خرداد","تیر","مرداد","شهریور","مهر","آبان","آذر","دی","بهمن","اسفند")
    fun move(delta:Int) {
        val total=year*12+month-1+delta
        year=Math.floorDiv(total,12); month=Math.floorMod(total,12)+1; selectedDay=1
    }
    Column(verticalArrangement=Arrangement.spacedBy(12.dp)) {
        PageTitle("تقویم شیفت‌ها","نمای کامل ماه شمسی؛ انتخاب روز و مشاهدهٔ شیفت‌ها")
        CardBox(border=Teal.copy(.55f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text("امروز",color=Muted,fontSize=10.sp)
                    Text(today.formatted(),color=Teal,fontSize=20.sp,fontWeight=FontWeight.Black)
                }
                Text(entries.size.toString()+" شیفت ثبت‌شده",color=White,fontSize=11.sp,fontWeight=FontWeight.Bold)
            }
        }
        CardBox(border=Blue.copy(.55f)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={move(-1)}) { Text("ماه قبل",color=Teal) }
                Spacer(Modifier.weight(1f))
                Text(monthNames[month-1]+" "+year,color=White,fontSize=17.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick={move(1)}) { Text("ماه بعد",color=Teal) }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                listOf("ش","ی","د","س","چ","پ","ج").forEach { label ->
                    Box(Modifier.weight(1f),contentAlignment=Alignment.Center) { Text(label,color=Muted,fontSize=10.sp) }
                }
            }
            val cellCount=((offset+days+6)/7)*7
            repeat(cellCount/7) { week ->
                Row(horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                    repeat(7) { col ->
                        val n=week*7+col-offset+1
                        Box(Modifier.weight(1f).aspectRatio(.66f)) {
                            if(n in 1..days) {
                                val key="%04d/%02d/%02d".format(year,month,n)
                                val hasShift=byDate[key].orEmpty().isNotEmpty()
                                val isToday=year==today.year && month==today.month && n==today.day
                                val isSelected=n==day
                                Surface(onClick={selectedDay=n},modifier=Modifier.fillMaxSize(),shape=RoundedCornerShape(10.dp),
                                    color=when { isSelected -> Blue.copy(.42f); isToday -> Teal.copy(.16f); else -> Color(0xFF102943) },
                                    border=BorderStroke(if(isSelected||isToday) 1.5.dp else .5.dp,when { isSelected -> Blue; isToday -> Teal; hasShift -> Violet.copy(.75f); else -> Color(0xFF24415E) })) {
                                    Column(Modifier.fillMaxSize().padding(top=4.dp, start=1.dp, end=1.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                        Text(n.toString(),color=if(isToday) Teal else White,fontSize=12.sp,fontWeight=if(isSelected||isToday) FontWeight.Black else FontWeight.Medium)
                                        val dayEntries=byDate[key].orEmpty()
                                        dayEntries.take(2).forEach { shift ->
                                            val workplaceIndex=workplaces.indexOfFirst { it.id==shift.workplaceId }
                                            val shiftColor=if(workplaceIndex==0) Teal else Violet
                                            Text(
                                                shift.code.name,
                                                modifier=Modifier.fillMaxWidth().background(shiftColor.copy(alpha=.16f),RoundedCornerShape(4.dp)).padding(horizontal=1.dp, vertical=1.dp),
                                                color=shiftColor,
                                                fontSize=9.sp,
                                                lineHeight=10.sp,
                                                fontWeight=FontWeight.Bold,
                                                textAlign=TextAlign.Center,
                                                maxLines=1
                                            )
                                        }
                                        if(dayEntries.size>2) Text("+${dayEntries.size-2}",color=Gold,fontSize=7.sp,lineHeight=8.sp,fontWeight=FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                Text("● امروز",color=Teal,fontSize=9.sp); Text("● دارای شیفت",color=Violet,fontSize=9.sp); Text("● انتخاب‌شده",color=Blue,fontSize=9.sp)
            }
        }
        CardBox(border=Teal.copy(.45f)) {
            Text("شیفت‌های "+date,color=Teal,fontSize=14.sp,fontWeight=FontWeight.Bold)
            val selected=byDate[date].orEmpty()
            if(selected.isEmpty()) Text("برای این روز شیفتی ثبت نشده است.",color=Muted,fontSize=11.sp)
            selected.forEach { entry ->
                val wp=workplaces.firstOrNull { it.id==entry.workplaceId }
                Row(Modifier.fillMaxWidth().background(Color(0xFF0B315A),RoundedCornerShape(12.dp)).clickable { if(wp!=null) onOpen(wp) }.padding(10.dp),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                        Text(wp?.name ?: "محل کار",color=White,fontSize=11.sp,fontWeight=FontWeight.Bold)
                        Text(entry.code.name+"  •  "+entry.start+" تا "+entry.end,color=Teal,fontSize=11.sp)
                    }
                    Text("ویرایش  ‹",color=Blue,fontSize=10.sp)
                }
            }
            workplaces.filter { it.isEnabled }.forEach { wp ->
                OutlinedButton(onClick={onOpen(wp)},modifier=Modifier.fillMaxWidth()) { Text("ثبت یا مدیریت شیفت "+wp.name) }
            }
        }
        OutlinedButton(onClick={refresh++},modifier=Modifier.fillMaxWidth()) { Text("به‌روزرسانی تقویم") }
    }
}

@Composable private fun HomeWorkplaceCard(title:String, subtitle:String, active:Boolean, accent:Color, modifier:Modifier, onClick:()->Unit) {
    Card(onClick=onClick, modifier=modifier, shape=RoundedCornerShape(17.dp), colors=CardDefaults.cardColors(containerColor=Color(0xFF132D49)), border=BorderStroke(1.dp,accent.copy(.55f))) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(accent,CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(if(active) "فعال" else "تنظیم نشده", color=if(active) accent else Muted, fontSize=9.sp)
            }
            Text(title, color=White, fontSize=13.sp, fontWeight=FontWeight.Bold)
            Text(subtitle, color=Muted, fontSize=9.sp)
            Text("مشاهده  ‹", color=accent, fontSize=10.sp, fontWeight=FontWeight.Bold)
        }
    }
}

@Composable private fun HomeShortcut(title:String, subtitle:String, symbol:String, accent:Color, modifier:Modifier, onClick:(()->Unit)?) {
    val content: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(9.dp), verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(symbol,color=accent,fontSize=24.sp,fontWeight=FontWeight.Bold)
            Text(title,color=White,fontSize=12.sp,fontWeight=FontWeight.Bold)
            Text(subtitle,color=Muted,fontSize=9.sp)
        }
    }
    if(onClick!=null) {
        Card(onClick=onClick, modifier=modifier, shape=RoundedCornerShape(17.dp), colors=CardDefaults.cardColors(containerColor=Color(0xFF122943)), border=BorderStroke(1.dp,accent.copy(.48f))) { content() }
    } else {
        Card(modifier=modifier, shape=RoundedCornerShape(17.dp), colors=CardDefaults.cardColors(containerColor=Color(0xFF122943)), border=BorderStroke(1.dp,accent.copy(.48f))) { content() }
    }
}

@Composable private fun QabusTowerBanner() {
    Card(
        modifier=Modifier.fillMaxWidth(),
        shape=RoundedCornerShape(22.dp),
        colors=CardDefaults.cardColors(containerColor=Color(0xFF0D2542)),
        border=BorderStroke(1.dp,Teal.copy(.28f)),
        elevation=CardDefaults.cardElevation(defaultElevation=7.dp)
    ) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(Color(0xFF102E50), Color(0xFF101E3B), Color(0xFF171D43))))
                .padding(start=17.dp, end=12.dp, top=13.dp, bottom=12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                    Text("ALPHA  /  همراه هوشمند تو", color=Teal, fontSize=9.sp, fontWeight=FontWeight.Bold, letterSpacing=1.sp)
                    Text("ریشه در گنبدکاووس؛ همراه در مسیر پیشرفت", color=White, fontSize=12.sp, fontWeight=FontWeight.Bold)
                    Text("هوشمندانه برنامه‌ریزی کن؛ با آرامش پیش برو", color=Muted, fontSize=9.sp)
                }
                Canvas(Modifier.width(104.dp).height(128.dp)) {
                    val w=size.width
                    val h=size.height
                    val cx=w*.50f
                    val base=h*.94f
                    val bodyTop=h*.25f
                    val bodyLeft=cx-w*.25f
                    val bodyRight=cx+w*.25f
                    val brick=Color(0xFFC99B62)
                    val lightBrick=Color(0xFFE0BC87)
                    val shade=Color(0xFF76563F)
                    // Architectural shadow and tapered cylindrical brick shaft.
                    val shadow=androidx.compose.ui.graphics.Path().apply {
                        moveTo(bodyLeft+w*.025f,base)
                        lineTo(cx-w*.16f,bodyTop)
                        lineTo(cx+w*.16f,bodyTop)
                        lineTo(bodyRight-w*.025f,base)
                        close()
                    }
                    drawPath(shadow, Brush.horizontalGradient(listOf(Color(0xFF77543A),Color(0xFFE0B77C),Color(0xFF8A6243))))
                    // Distinct conical roof, characteristic of Gonbad-e Qabus.
                    val roof=androidx.compose.ui.graphics.Path().apply {
                        moveTo(cx-w*.205f,bodyTop+h*.015f)
                        lineTo(cx, h*.035f)
                        lineTo(cx+w*.205f,bodyTop+h*.015f)
                        close()
                    }
                    drawPath(roof, Brush.horizontalGradient(listOf(Color(0xFF8D6748),Color(0xFFE7C18A),Color(0xFF98704B))))
                    drawLine(lightBrick,Offset(cx,h*.035f),Offset(cx,h*.13f),strokeWidth=1.2.dp.toPx())
                    // Fine horizontal brick courses follow the tower's taper.
                    for(i in 0..12) {
                        val t=i/12f
                        val y=bodyTop+(base-bodyTop)*t
                        val half=w*(.16f+.09f*t)
                        drawLine(if(i%3==0) lightBrick else shade.copy(alpha=.78f),
                            Offset(cx-half,y),Offset(cx+half,y),strokeWidth=if(i%3==0) 1.35.dp.toPx() else .65.dp.toPx())
                    }
                    // Subtle vertical joints create a masonry rhythm without cartoon outlines.
                    for(side in listOf(-1f,1f)) {
                        for(i in 0..5) {
                            val t=(i+.5f)/6f
                            val y=bodyTop+(base-bodyTop)*t
                            val half=w*(.16f+.09f*t)
                            val x=cx+side*half*.52f
                            drawLine(shade.copy(alpha=.62f),Offset(x,y-h*.035f),Offset(x,y+h*.025f),strokeWidth=.7.dp.toPx())
                        }
                    }
                    // Recessed entrance and a narrow shadowed plinth.
                    drawRoundRect(shade,Offset(cx-w*.065f,base-h*.19f),Size(w*.13f,h*.19f),CornerRadius(w*.06f))
                    drawRoundRect(Color(0xFF182A3A),Offset(cx-w*.045f,base-h*.16f),Size(w*.09f,h*.16f),CornerRadius(w*.045f))
                    drawLine(lightBrick,Offset(cx-w*.29f,base),Offset(cx+w*.29f,base),strokeWidth=2.dp.toPx())
                    drawLine(Color(0xFFE6C28F).copy(alpha=.65f),Offset(cx-w*.20f,base+h*.018f),Offset(cx+w*.20f,base+h*.018f),strokeWidth=1.dp.toPx())
                }
            }
        }
    }
}
@Composable private fun WorkplacesPage(workplaces:List<Workplace>, onOpen:(Workplace)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(13.dp)) {
        PageTitle("محل‌های کار", "یک شغل، دو شغل یا هر تعداد محل کاری که نیاز داری")
        if(workplaces.isEmpty()) Text("هیچ محل کاری فعال نیست. از تنظیمات، محل کار اضافه یا فعال کن.", color=Muted, fontSize=12.sp)
        workplaces.filter { it.isEnabled }.forEach { WorkplaceTile(it) { onOpen(it) } }
        CardBox { Text("هماهنگی و رفت‌وآمد", color=Gold, fontWeight=FontWeight.Bold); Text("زمان انتقال برای هر محل کار جداگانه قابل تنظیم است.", color=Muted, fontSize=12.sp) }
    }
}

@Composable private fun WorkplaceTile(wp:Workplace, onClick:()->Unit) {
    val emergency=wp.category==WorkplaceCategory.EMERGENCY_115
    val accent=if(emergency) Red else Teal
    val categoryLabel=when(wp.category) {
        WorkplaceCategory.EMERGENCY_115 -> "اورژانس پیش‌بیمارستانی"
        WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "محیط درمانگاهی"
        WorkplaceCategory.CUSTOM -> "محل کار اختصاصی"
    }
    val categoryDescription=when(wp.category) {
        WorkplaceCategory.EMERGENCY_115 -> "پایگاه عملیاتی  •  آمبولانس  •  مراقبت فوری"
        WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "کلینیک  •  معاینه  •  مراقبت و پیگیری"
        WorkplaceCategory.CUSTOM -> "ثبت دستی ساعت شروع، پایان و استراحت شیفت"
    }
    val workplaceSurface = when(wp.category) {
        WorkplaceCategory.EMERGENCY_115 -> Color(0xFFFFF0F1)
        WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> Color(0xFFEDF8FF)
        WorkplaceCategory.CUSTOM -> Panel
    }
    Card(onClick=onClick, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=workplaceSurface), border=BorderStroke(1.dp,accent.copy(.55f))) {
        Column(Modifier.padding(17.dp), verticalArrangement=Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Surface(shape=RoundedCornerShape(12.dp), color=accent.copy(.14f)) { Text(when(wp.category) { WorkplaceCategory.EMERGENCY_115 -> "۱۱۵"; WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "✚"; WorkplaceCategory.CUSTOM -> "◆" }, Modifier.padding(horizontal=13.dp, vertical=9.dp), color=accent, fontWeight=FontWeight.Bold) }
                Spacer(Modifier.weight(1f)); Text(categoryLabel, color=accent, fontSize=11.sp)
            }
            Text(wp.name, color=White, fontSize=19.sp, fontWeight=FontWeight.Bold)
            Text(categoryDescription, color=Muted, fontSize=11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.End) { Text("ورود به محیط  ←", color=accent, fontWeight=FontWeight.Bold, fontSize=12.sp) }
        }
    }
}

@Composable private fun WorkplacePage(wp:Workplace, workplaces:List<Workplace>, onBack:()->Unit) {
    val emergency=wp.category==WorkplaceCategory.EMERGENCY_115
    val accent=if(emergency) Red else Teal
    val templates=ShiftTemplates.forWorkplace(wp.category)
    val context=LocalContext.current
    val repository=remember(wp.id) { ShiftRepository(context) }
    var selectedDate by remember(wp.id) { mutableStateOf(JalaliDate.today().formatted()) }
    var selectedCode by remember(wp.id) { mutableStateOf(templates.firstOrNull()?.code ?: ShiftCode.OFF) }
    var customStart by remember(wp.id) { mutableStateOf("08:00") }
    var customEnd by remember(wp.id) { mutableStateOf("16:00") }
    var customBreak by remember(wp.id) { mutableStateOf("0") }
    var editingId by remember(wp.id) { mutableStateOf<String?>(null) }
    var entries by remember(wp.id) { mutableStateOf(repository.getForWorkplace(wp.id)) }
    var message by remember(wp.id) { mutableStateOf("") }
    var conflictRefresh by remember(wp.id) { mutableIntStateOf(0) }
    var detailEntry by remember(wp.id) { mutableStateOf<com.ardyn.alphashift.domain.ShiftEntry?>(null) }
    var showArchive by remember(wp.id) { mutableStateOf(false) }
    var showDraftDialog by remember(wp.id) { mutableStateOf(false) }
    var draftDate by remember(wp.id) { mutableStateOf(selectedDate) }
    var draftStart by remember(wp.id) { mutableStateOf("19:30") }
    var draftEnd by remember(wp.id) { mutableStateOf("07:30") }
    var draftSourceText by remember(wp.id) { mutableStateOf("") }
    var typedShiftText by remember(wp.id) { mutableStateOf("") }
    val photoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            runCatching { InputImage.fromFilePath(context, uri) }
                .onSuccess { image ->
                    TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image)
                        .addOnSuccessListener { result ->
                            val extracted = result.text
                            val parsed = parseShiftDraft(extracted, selectedDate)
                            draftDate = parsed?.date ?: selectedDate
                            draftStart = parsed?.start ?: customStart
                            draftEnd = parsed?.end ?: customEnd
                            draftSourceText = extracted
                            showDraftDialog = true
                            if (parsed == null) message = "متن تصویر خوانده شد؛ ساعت شروع و پایان را در پنجره بازبینی وارد کن."
                        }
                        .addOnFailureListener { message = "خواندن تصویر ناموفق بود؛ تصویر واضح‌تری انتخاب کن." }
                }
                .onFailure { message = "بازکردن تصویر ناموفق بود." }
        }
    }
    val voiceLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            val parsed = parseShiftDraft(spoken, selectedDate)
            draftDate = parsed?.date ?: selectedDate
            draftStart = parsed?.start ?: customStart
            draftEnd = parsed?.end ?: customEnd
            draftSourceText = spoken
            showDraftDialog = true
            if (parsed == null) message = "گفتار دریافت شد؛ ساعت شروع و پایان را در پنجره بازبینی تکمیل کن."
        }
    }
    val conflicts = remember(conflictRefresh, workplaces) { ShiftConflictDetector.detect(repository.getAll().filter { entry -> workplaces.any { it.id==entry.workplaceId && it.isEnabled } }, workplaces.filter { it.isEnabled }) }

    Column(verticalArrangement=Arrangement.spacedBy(13.dp)) {
        OutlinedButton(onClick={ showArchive = !showArchive }, modifier=Modifier.fillMaxWidth(), border=BorderStroke(1.dp,accent)) {
            Text(if (showArchive) "بستن آرشیو شیفت‌ها" else "مشاهده آرشیو ماهانه و سالانه", color=accent)
        }
        if (showArchive) ShiftArchivePanel(wp)
        OutlinedButton(onClick=onBack, border=BorderStroke(1.dp,accent)) { Text("بازگشت به داشبورد", color=accent) }
        CardBox(border=accent.copy(.65f), background=if(emergency) Color(0xFFFFE5E9) else Color(0xFFE1F4FF)) {
            Text(when(wp.category) { WorkplaceCategory.EMERGENCY_115 -> "●  اورژانس پیش‌بیمارستانی"; WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "✚  درمانگاه و مراقبت"; WorkplaceCategory.CUSTOM -> "◆  محل کار اختصاصی" }, color=accent, fontWeight=FontWeight.Bold, fontSize=12.sp)
            Text(wp.name, color=White, fontSize=24.sp, fontWeight=FontWeight.Bold)
            Text(when(wp.category) { WorkplaceCategory.EMERGENCY_115 -> "محیط عملیاتی، آمبولانس و مراقبت فوری"; WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "فضای کلینیکی، اتاق معاینه و پیگیری بیمار"; WorkplaceCategory.CUSTOM -> "الگوی اختصاصی با زمان‌بندی قابل ورود توسط کاربر" }, color=Muted, fontSize=12.sp)
        }

        CardBox(border=accent.copy(.55f)) {
            Text(if(editingId==null) "ثبت شیفت جدید" else "ویرایش شیفت", color=accent, fontWeight=FontWeight.Bold, fontSize=17.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick={ photoLauncher.launch("image/*") }, modifier=Modifier.weight(1f)) { Text("ثبت با عکس", color=accent, fontSize=11.sp) }
                OutlinedButton(
                    onClick={
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                            putExtra(RecognizerIntent.EXTRA_PROMPT, "شیفت و ساعت شروع و پایان را بگو")
                        }
                        runCatching { voiceLauncher.launch(intent) }
                            .onFailure { message = "سرویس تشخیص گفتار فارسی روی این گوشی در دسترس نیست." }
                    },
                    modifier=Modifier.weight(1f)
                ) { Text("ثبت با صدا", color=accent, fontSize=11.sp) }
            }
            Text("اطلاعات استخراج‌شده پیش از ذخیره قابل بازبینی و اصلاح است. تشخیص متن فارسی در عکس ممکن است کامل نباشد.", color=Muted, fontSize=10.sp)
            OutlinedTextField(
                value=typedShiftText,
                onValueChange={ typedShiftText=it; message="" },
                label={ Text("ثبت تایپی شیفت (فارسی یا انگلیسی)") },
                placeholder={ Text("مثلاً ۱۴۰۵/۰۹/۱۲ شیفت شب ۱۹:۳۰ تا ۰۷:۳۰") },
                modifier=Modifier.fillMaxWidth(),
                minLines=2
            )
            OutlinedButton(
                onClick={
                    val parsed=parseShiftDraft(typedShiftText, selectedDate)
                    if(parsed==null) {
                        message="متن را به شکل تاریخ (اختیاری) و دو ساعت شروع و پایان وارد کن."
                    } else {
                        draftDate=parsed.date
                        draftStart=parsed.start
                        draftEnd=parsed.end
                        draftSourceText=typedShiftText
                        showDraftDialog=true
                    }
                },
                enabled=typedShiftText.isNotBlank(),
                modifier=Modifier.fillMaxWidth()
            ) { Text("بررسی متن و آماده‌سازی شیفت", color=accent) }
            OutlinedTextField(
                value=selectedDate,
                onValueChange={ selectedDate=it; message="" },
                label={ Text("تاریخ شمسی (مثلاً ۱۴۰۵/۰۹/۱۲)") },
                placeholder={ Text("1405/09/12") },
                singleLine=true,
                modifier=Modifier.fillMaxWidth()
            )
            if(wp.category==WorkplaceCategory.CUSTOM) {
                Text("زمان شیفت را برای این محل کار وارد کن؛ الگوی زمانی پیش‌فرضی اعمال نمی‌شود.", color=Muted, fontSize=11.sp)
                OutlinedTextField(value=customStart, onValueChange={customStart=it}, label={Text("شروع (HH:mm)")}, singleLine=true, modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=customEnd, onValueChange={customEnd=it}, label={Text("پایان (HH:mm)")}, singleLine=true, modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=customBreak, onValueChange={if(it.all(Char::isDigit)) customBreak=it}, label={Text("استراحت به دقیقه")}, singleLine=true, modifier=Modifier.fillMaxWidth())
            } else {
            Text("انتخاب کد شیفت", color=Muted, fontSize=12.sp)
            templates.chunked(3).forEach { rowTemplates ->
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    rowTemplates.forEach { template ->
                        FilterChip(
                            selected=selectedCode==template.code,
                            onClick={ selectedCode=template.code; message="" },
                            label={ Text(template.code.name) }
                        )
                    }
                }
            }
            val chosen=templates.firstOrNull { it.code==selectedCode }
            if(chosen!=null) {
                Text(
                    if(chosen.countsAsWork) "ساعت کاری: ${chosen.start} تا ${chosen.end}" else "ثبت روز غیرکاری / مرخصی",
                    color=White, fontSize=12.sp
                )
                if (chosen.countsAsWork && chosen.end <= chosen.start) Text("پایان در روز بعد: ${chosen.end} (فردا)", color=Teal, fontSize=11.sp, fontWeight=FontWeight.SemiBold)
                if(chosen.breakMinutes>0) Text("کسر استراحت: ${chosen.breakMinutes} دقیقه", color=Muted, fontSize=11.sp)
            }
            }
            Button(
                onClick={
                    try {
                        val entry=if(wp.category==WorkplaceCategory.CUSTOM) {
                            com.ardyn.alphashift.domain.ShiftEntry(
                                id=editingId ?: UUID.randomUUID().toString(),
                                workplaceId=wp.id,
                                jalaliDate=selectedDate.trim(),
                                code=ShiftCode.D,
                                start=customStart.trim(),
                                end=customEnd.trim(),
                                breakMinutes=customBreak.toIntOrNull() ?: 0
                            ).also { ShiftCalculator.duration(it) }
                        } else ShiftEntryFactory.fromTemplate(
                            id=editingId ?: UUID.randomUUID().toString(),
                            workplace=wp,
                            jalaliDate=selectedDate.trim(),
                            code=selectedCode
                        )
                        repository.upsert(entry)
                        entries=repository.getForWorkplace(wp.id)
                        conflictRefresh++
                        editingId=null
                        message="شیفت با موفقیت ذخیره شد."
                    } catch(error:IllegalArgumentException) {
                        message=error.message ?: "تاریخ یا کد شیفت معتبر نیست."
                    } catch(error:Exception) {
                        message="ذخیره شیفت انجام نشد؛ دوباره تلاش کن."
                    }
                },
                modifier=Modifier.fillMaxWidth(),
                colors=ButtonDefaults.buttonColors(containerColor=accent)
            ) { Text(if(editingId==null) "ثبت شیفت" else "ذخیره تغییرات", color=Navy, fontWeight=FontWeight.Bold) }
            if(editingId!=null) {
                TextButton(onClick={ editingId=null; message="" }) { Text("انصراف از ویرایش", color=Muted) }
            }
            if(message.isNotBlank()) Text(message, color=if(message.contains("موفقیت")) Teal else Gold, fontSize=11.sp)
        }

        CardBox {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("شیفت‌های ثبت‌شده", color=accent, fontWeight=FontWeight.Bold, fontSize=16.sp)
                Spacer(Modifier.weight(1f))
                Text("${entries.size} مورد", color=Muted, fontSize=11.sp)
            }
            if(entries.isEmpty()) {
                Text("هنوز شیفتی برای این محل کار ثبت نشده است.", color=Muted, fontSize=12.sp)
            } else {
                entries.sortedByDescending { it.jalaliDate }.forEach { entry ->
                    Divider(color=accent.copy(.18f))
                    Row(Modifier.fillMaxWidth().clickable { detailEntry=entry }, verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(3.dp)) {
                            Text("${entry.jalaliDate}  •  ${entry.code.name}", color=White, fontWeight=FontWeight.Bold, fontSize=13.sp)
                            Text(
                                if(entry.code==ShiftCode.OFF || entry.code==ShiftCode.H || entry.code==ShiftCode.S) "غیرکاری / مرخصی"
                                else if(entry.end <= entry.start) "${entry.start} تا ${entry.end}  •  پایان فردا"
                                else "${entry.start} تا ${entry.end}",
                                color=Muted, fontSize=11.sp
                            )
                            Text("برای مشاهده جزئیات لمس کن", color=Blue.copy(.85f), fontSize=9.sp)
                        }
                        TextButton(onClick={
                            selectedDate=entry.jalaliDate
                            selectedCode=entry.code
                            if(wp.category==WorkplaceCategory.CUSTOM) {
                                customStart=entry.start
                                customEnd=entry.end
                                customBreak=entry.breakMinutes.toString()
                            }
                            editingId=entry.id
                            message=""
                        }) { Text("ویرایش", color=accent, fontSize=11.sp) }
                        TextButton(onClick={
                            repository.delete(entry.id)
                            entries=repository.getForWorkplace(wp.id)
                            conflictRefresh++
                            if(editingId==entry.id) editingId=null
                        }) { Text("حذف", color=Red, fontSize=11.sp) }
                    }
                }
            }
        }

        val workplaceConflicts = conflicts.filter { it.earlierShift.workplaceId == wp.id || it.laterShift.workplaceId == wp.id }
        CardBox(border=if(workplaceConflicts.isEmpty()) Teal.copy(.35f) else Gold.copy(.75f)) {
            Text("بررسی تداخل و زمان رفت‌وآمد", color=if(workplaceConflicts.isEmpty()) Teal else Gold, fontWeight=FontWeight.Bold, fontSize=15.sp)
            if(workplaceConflicts.isEmpty()) {
                Text("در شیفت‌های ذخیره‌شده، تداخل یا کمبود زمان انتقال شناسایی نشد.", color=Muted, fontSize=11.sp)
            } else {
                workplaceConflicts.forEach { conflict ->
                    val firstWorkplace = workplaces.firstOrNull { it.id == conflict.earlierShift.workplaceId }?.name ?: "محل کار"
                    val secondWorkplace = workplaces.firstOrNull { it.id == conflict.laterShift.workplaceId }?.name ?: "محل کار"
                    val detail = if(conflict.type == ShiftConflictType.OVERLAP) {
                        "هم‌پوشانی " + conflict.minutes + " دقیقه‌ای بین " + firstWorkplace + " و " + secondWorkplace
                    } else {
                        "برای انتقال از " + firstWorkplace + " به " + secondWorkplace + "، " + conflict.minutes + " دقیقه زمان کم است."
                    }
                    Text("•  " + conflict.earlierShift.jalaliDate + ": " + detail, color=White, fontSize=11.sp)
                }
            }
        }

        PageTitle("الگوهای شیفت", if(emergency) "الگوهای اختصاصی اورژانس ۱۱۵" else "الگوهای اختصاصی درمانگاه")
        templates.forEach { t ->
            CardBox(border=accent.copy(.25f)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Surface(shape=RoundedCornerShape(11.dp), color=accent.copy(.14f)) { Text(t.code.name, Modifier.padding(horizontal=14.dp, vertical=9.dp), color=accent, fontSize=17.sp, fontWeight=FontWeight.Bold) }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment=Alignment.End) {
                        Text(if(t.countsAsWork) "${t.start} تا ${t.end}" else "مرخصی / غیرکاری", color=White, fontSize=12.sp)
                        if(t.breakMinutes>0) Text("کسر استراحت: ${t.breakMinutes} دقیقه", color=Muted, fontSize=10.sp)
                    }
                }
            }
        }
    }

    if (showDraftDialog) AlertDialog(
        onDismissRequest={ showDraftDialog=false },
        containerColor=Panel,
        title={ Text("بازبینی شیفت استخراج‌شده", color=White, fontWeight=FontWeight.Bold) },
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if (draftSourceText.isNotBlank()) Text("متن دریافت‌شده: $draftSourceText", color=Muted, fontSize=10.sp)
                OutlinedTextField(value=draftDate, onValueChange={draftDate=it}, label={Text("تاریخ شروع (شمسی)")}, singleLine=true, modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=draftStart, onValueChange={draftStart=it}, label={Text("ساعت شروع")}, singleLine=true, modifier=Modifier.fillMaxWidth())
                OutlinedTextField(value=draftEnd, onValueChange={draftEnd=it}, label={Text("ساعت پایان")}, singleLine=true, modifier=Modifier.fillMaxWidth())
                if (normalizeDigits(draftEnd) <= normalizeDigits(draftStart)) Text("پایان این شیفت در روز بعد ثبت می‌شود.", color=Teal, fontSize=11.sp)
            }
        },
        confirmButton={
            TextButton(onClick={
                runCatching {
                    val date = normalizeDigits(draftDate).replace('-', '/')
                    val start = normalizeDigits(draftStart)
                    val end = normalizeDigits(draftEnd)
                    val matchedTemplate = templates.firstOrNull { it.start == start && it.end == end }
                    val code = matchedTemplate?.code
                        ?: if (wp.category == WorkplaceCategory.CUSTOM) ShiftCode.D else selectedCode
                    val breakMinutes = matchedTemplate?.breakMinutes
                        ?: if (wp.category == WorkplaceCategory.CUSTOM) customBreak.toIntOrNull() ?: 0 else 0
                    val entry = com.ardyn.alphashift.domain.ShiftEntry(
                        id=UUID.randomUUID().toString(), workplaceId=wp.id, jalaliDate=date,
                        code=code, start=start, end=end, breakMinutes=breakMinutes
                    )
                    ShiftCalculator.duration(entry)
                    repository.upsert(entry)
                    entries=repository.getForWorkplace(wp.id)
                    conflictRefresh++
                    selectedDate=date
                    selectedCode=code
                    message="شیفت پس از بازبینی ذخیره شد."
                    showDraftDialog=false
                }.onFailure { message=it.message ?: "اطلاعات شیفت معتبر نیست؛ تاریخ و ساعت را بررسی کن." }
            }) { Text("تأیید و ذخیره", color=Teal) }
        },
        dismissButton={ TextButton(onClick={showDraftDialog=false}) { Text("انصراف", color=Muted) } }
    )

    detailEntry?.let { entry ->
        val duration = ShiftCalculator.duration(entry)
        fun formatMinutes(minutes:Int):String = "%02d:%02d".format(minutes / 60, minutes % 60)
        AlertDialog(
            onDismissRequest={ detailEntry=null },
            containerColor=Panel,
            title={ Text("جزئیات شیفت", color=White, fontWeight=FontWeight.Bold) },
            text={
                Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                    Text(wp.name, color=Teal, fontWeight=FontWeight.Bold)
                    Text("تاریخ: ${entry.jalaliDate}", color=White)
                    Text("کد شیفت: ${entry.code.name}", color=White)
                    if(entry.code==ShiftCode.OFF || entry.code==ShiftCode.H || entry.code==ShiftCode.S) {
                        Text(if(entry.code==ShiftCode.OFF) "روز غیرکاری" else if(entry.code==ShiftCode.H) "مرخصی استحقاقی" else "مرخصی استعلاجی", color=Muted)
                    } else {
                        Text("ساعت شروع: ${entry.start}", color=White)
                        Text("ساعت پایان: ${entry.end}" + if(entry.end <= entry.start) "  •  روز بعد (فردا)" else "", color=White)
                        Divider(color=Muted.copy(.25f))
                        Text("مدت حضور خام: ${formatMinutes(duration.grossMinutes)}", color=White)
                        Text("کسر استراحت: ${formatMinutes(duration.breakMinutes)}", color=Gold)
                        Text("کارکرد خالص: ${formatMinutes(duration.netMinutes)}", color=Teal, fontWeight=FontWeight.Bold)
                    }
                }
            },
            confirmButton={
                TextButton(onClick={ detailEntry=null }) { Text("بستن", color=Blue) }
            }
        )
    }
}

@Composable private fun AssistantPage(
    avatar:String,
    setAvatar:(String)->Unit,
    avatarImageUri:String?,
    onChooseAvatar:()->Unit,
    onResetAvatar:()->Unit,
    voice:String,
    setVoice:(String)->Unit,
    continuous:Boolean,
    setContinuous:(Boolean)->Unit,
    onNavigate:(Int)->Unit
) {
    val context=LocalContext.current
    var typedCommand by remember { mutableStateOf("") }
    var lastCommand by remember { mutableStateOf("") }
    var response by remember { mutableStateOf("می‌توانی فرمان را تایپ کنی یا با صدا بگویی.") }
    var ttsReady by remember { mutableStateOf(false) }
    var ttsStatus by remember { mutableStateOf("در حال آماده‌سازی موتور گفتار فارسی…") }
    val ttsEngine = remember { mutableStateOf<TextToSpeech?>(null) }

    // Own the speech engine for this screen and release it when the screen leaves.
    DisposableEffect(context, voice) {
        var engine: TextToSpeech? = null
        val created = TextToSpeech(context.applicationContext) { status ->
            val active = engine
            if (status == TextToSpeech.SUCCESS && active != null) {
                val languageStatus = active.setLanguage(Locale("fa", "IR"))
                val supported = languageStatus != TextToSpeech.LANG_MISSING_DATA &&
                    languageStatus != TextToSpeech.LANG_NOT_SUPPORTED
                active.setSpeechRate(0.96f)
                // The selected preference adjusts vocal pitch; the actual voice is supplied by
                // the Persian TTS engine installed on the user's Android device.
                active.setPitch(if (voice == "زن") 1.08f else 0.88f)
                ttsReady = supported
                ttsStatus = if (supported) "پاسخ صوتی فارسی آماده است." else
                    "موتور گفتار گوشی از زبان فارسی پشتیبانی نمی‌کند یا دادهٔ صوتی آن نصب نیست."
            } else {
                ttsReady = false
                ttsStatus = "راه‌اندازی موتور گفتار ناموفق بود؛ موتور گفتار گوشی را بررسی کن."
            }
        }
        engine = created
        ttsEngine.value = created
        onDispose {
            created.stop()
            created.shutdown()
            if (ttsEngine.value === created) ttsEngine.value = null
            ttsReady = false
        }
    }

    fun speakResponse(text: String) {
        if (text.isNotBlank() && ttsReady) {
            val result = ttsEngine.value?.speak(
                text,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "alpha-response"
            )
            if (result == TextToSpeech.ERROR) {
                ttsStatus = "پخش پاسخ صوتی ناموفق بود."
            }
        }
    }

    // Speak each new assistant reply automatically; the button below also allows replay.
    LaunchedEffect(response, ttsReady, lastCommand) {
        if (ttsReady && lastCommand.isNotBlank()) speakResponse(response)
    }
    val engineCoordinator = remember(context) {
        AlphaEngineCoordinator(listOf(ColleagueShiftQueryEngine(), TodayShiftQueryEngine()))
    }
    fun executeCommand(raw:String) {
        val command=raw.trim().lowercase()
        lastCommand=raw
        val engineResult = engineCoordinator.handle(command, context)
        when {
            command == "سلام" || command.startsWith("سلام ") || command.startsWith("سلام،") ||
                command == "درود" || command.startsWith("درود ") ||
                command == "صبح بخیر" || command == "عصر بخیر" || command == "شب بخیر" -> {
                response = "سلام! خوش اومدی."
            }
            engineResult != null -> {
                response = engineResult.response
                engineResult.navigateTo?.let(onNavigate)
            }
            command.contains("همکار") -> {
                response = "در حال باز کردن بخش مدیریت همکاران."
                onNavigate(5)
            }
            command.contains("تقویم") || command.contains("برنامه") || command.contains("شیفت") || command.contains("ثبت") -> {
                response="در حال باز کردن تقویم و مدیریت شیفت‌ها."
                onNavigate(3)
            }
            command.contains("محل") || command.contains("درمانگاه") || command.contains("اورژانس") || command.contains("۱۱۵") -> {
                response="در حال باز کردن محل‌های خدمت."
                onNavigate(1)
            }
            command.contains("تنظیم") || command.contains("پروفایل") -> {
                response="در حال باز کردن تنظیمات."
                onNavigate(4)
            }
            command.contains("خانه") || command.contains("داشبورد") -> {
                response="در حال بازگشت به داشبورد."
                onNavigate(0)
            }
            else -> response="این فرمان هنوز به قابلیت مشخصی متصل نشده است. می‌توانی از فرمان‌های پایهٔ نمایش‌داده‌شده استفاده کنی."
        }
    }
    val voiceLauncher=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if(result.resultCode==android.app.Activity.RESULT_OK) {
            val spoken=result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull().orEmpty()
            if(spoken.isNotBlank()) executeCommand(spoken)
            else response="صدایی دریافت نشد؛ دوباره تلاش کن."
        }
    }
    Column(verticalArrangement=Arrangement.spacedBy(14.dp)) {
        PageTitle("دستیار ALPHA", "فرمان صوتی و تایپی برای دسترسی سریع به بخش‌های برنامه")
        CardBox(border=Teal.copy(.72f), background=Color(0xFF102D49)) {
            Box(
                Modifier.fillMaxWidth()
                    .background(
                        Brush.radialGradient(
                            colors=listOf(Color(0xFF176D83), Color(0xFF173B5B), Color(0xFF172344), Color(0xFF102D49))
                        ),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(vertical=22.dp, horizontal=12.dp),
                contentAlignment=Alignment.Center
            ) {
                Column(horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(11.dp)) {
                    Box(
                        Modifier.size(174.dp)
                            .background(Brush.radialGradient(listOf(Teal.copy(alpha=.28f), Blue.copy(alpha=.12f), Color.Transparent)),CircleShape)
                            .padding(9.dp),
                        contentAlignment=Alignment.Center
                    ) { AlphaAvatar(142.dp, avatarImageUri, avatar) }
                    Text("من ALPHA هستم", color=White, fontSize=23.sp, fontWeight=FontWeight.Bold)
                    Text("دستیار مدیریت شیفت و برنامه روزانه", color=Muted, fontSize=12.sp)
                    Surface(shape=RoundedCornerShape(50), color=Teal.copy(alpha=.15f), border=BorderStroke(1.dp, Teal.copy(.45f))) {
                        Text("●  آماده دریافت فرمان", Modifier.padding(horizontal=18.dp, vertical=8.dp), color=Teal, fontSize=11.sp, fontWeight=FontWeight.SemiBold)
                    }
                }
            }
        }
        CardBox(border=Blue.copy(.6f)) {
            Text("فرمان صوتی",color=Teal,fontWeight=FontWeight.Bold,fontSize=15.sp)
            Text("زبان فرمان روی فارسی ایران تنظیم می‌شود. تشخیص گفتار به موتور صوتی سازگار نصب‌شده روی گوشی نیاز دارد.",color=Muted,fontSize=11.sp)
            Button(
                onClick={
                    val intent=Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE,"fa-IR")
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"fa-IR")
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,false)
                        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,3)
                        putExtra(RecognizerIntent.EXTRA_PROMPT,"فرمانت را برای آلفا بگو")
                    }
                    if(intent.resolveActivity(context.packageManager)==null) {
                        response="سرویس تشخیص گفتار روی گوشی پیدا نشد؛ سرویس گفتار گوگل یا موتور سازگار را نصب یا فعال کن."
                    } else runCatching { voiceLauncher.launch(intent) }
                        .onFailure { response="اجرای تشخیص گفتار ممکن نشد؛ سرویس گفتار و مجوز میکروفون را بررسی کن." }
                },
                modifier=Modifier.fillMaxWidth(),
                colors=ButtonDefaults.buttonColors(containerColor=Blue)
            ) { Text("🎙  شروع فرمان صوتی",color=White,fontWeight=FontWeight.Bold) }
            OutlinedButton(
                onClick={
                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)) }
                        .onFailure { response="تنظیمات موتور تشخیص گفتار در این گوشی در دسترس نیست." }
                },
                modifier=Modifier.fillMaxWidth()
            ) { Text("تنظیم موتور تشخیص گفتار") }
        }
        CardBox(border=Violet.copy(.55f)) {
            Text("فرمان تایپی",color=Violet,fontWeight=FontWeight.Bold,fontSize=15.sp)
            OutlinedTextField(
                value=typedCommand,
                onValueChange={typedCommand=it},
                modifier=Modifier.fillMaxWidth(),
                label={Text("فرمانت را بنویس")},
                placeholder={Text("مثلاً: تقویم شیفت‌ها را باز کن")},
                minLines=2
            )
            Button(
                onClick={executeCommand(typedCommand)},
                enabled=typedCommand.isNotBlank(),
                modifier=Modifier.fillMaxWidth()
            ) { Text("اجرای فرمان") }
        }
        CardBox(border=Teal.copy(.45f)) {
            Text("پاسخ آلفا",color=Teal,fontWeight=FontWeight.Bold)
            if(lastCommand.isNotBlank()) Text("فرمان دریافت‌شده: $lastCommand",color=White,fontSize=11.sp)
            Text(response,color=Muted,fontSize=11.sp)
            Text(ttsStatus,color=if(ttsReady) Teal else Gold,fontSize=10.sp)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick={ speakResponse(response) },
                    enabled=ttsReady && response.isNotBlank(),
                    modifier=Modifier.weight(1f)
                ) { Text("🔊 پخش پاسخ") }
                OutlinedButton(
                    onClick={
                        runCatching { context.startActivity(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) }
                            .onFailure { ttsStatus="بازکردن تنظیمات دادهٔ گفتار ممکن نیست." }
                    },
                    modifier=Modifier.weight(1f)
                ) { Text("نصب دادهٔ صدای پاسخ") }
            }
        }
        ChoiceCard("ظاهر دستیار", avatar, listOf("مرد","زن"), setAvatar)
        ChoiceCard("ترجیح زیر و بمی صدای دستیار", voice, listOf("مرد","زن"), setVoice)
        CardBox {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("حالت مکالمه پیوسته", color=White, fontWeight=FontWeight.Bold)
                    Text("این گزینه فعلاً حالت آزمایشی دارد؛ شنود پس‌زمینه و بیدارباش هنوز فعال نیست.", color=Muted, fontSize=10.sp)
                }
                Switch(checked=continuous, onCheckedChange=setContinuous)
            }
        }
        CardBox {
            Text("دستورهای پایهٔ قابل اجرا", color=Gold, fontWeight=FontWeight.Bold)
            Text("«تقویم»، «برنامه شیفت»، «ثبت شیفت»، «محل‌های کار»، «اورژانس ۱۱۵»، «تنظیمات» و «خانه».", color=Muted, fontSize=11.sp)
            Text("فرمان‌های پیچیده، ثبت مستقیم شیفت از گفتار و پاسخ‌گویی هوشمند در مراحل بعدی توسعه تکمیل می‌شوند.",color=Muted,fontSize=10.sp)
        }
    }
}

@Composable private fun SettingsPage(avatar:String, setAvatar:(String)->Unit, avatarImageUri:String?, onChooseAvatar:()->Unit, onResetAvatar:()->Unit, voice:String, setVoice:(String)->Unit, workplaces:List<Workplace>, onWorkplacesChanged:()->Unit) {
    val context = LocalContext.current
    val generalPrefs = remember(context) { SecurePreferences.get(context, "alpha_general_preferences") }
    var defaultTravel by remember { mutableStateOf(generalPrefs.getInt("default_travel_minutes", 15).toString()) }
    var generalMessage by remember { mutableStateOf("") }
    var section by remember { mutableStateOf<String?>(null) }

    if (section == null) {
        Column(verticalArrangement=Arrangement.spacedBy(13.dp)) {
            PageTitle("تنظیمات", "برای دیدن گزینه‌ها، وارد بخش موردنظر شو")
            SettingsMenuItem("هویت و صدای ALPHA", "آواتار، صدای دستیار و شیوه تعامل") { section="assistant" }
            SettingsMenuItem("مدیریت محل‌های کار", "افزودن، ویرایش و فعال‌سازی یک یا چند شغل") { section="workplaces" }
            SettingsMenuItem("امنیت و حریم خصوصی", "رمز، قفل خودکار و روش‌های ورود امن") { section="security" }
            SettingsMenuItem("پشتیبان‌گیری و بازیابی", "نسخه محلی و ابری اطلاعات") { section="backup" }
            SettingsMenuItem("تنظیمات عمومی", "زبان، تقویم، ساعت و رفت‌وآمد") { section="general" }
            SettingsMenuItem("درباره برنامه", "اطلاعات نسخه و وضعیت توسعه ALPHA Shift") { section="about" }
        }
    } else {
        Column(verticalArrangement=Arrangement.spacedBy(13.dp)) {
            TextButton(onClick={ section=null }, modifier=Modifier.align(Alignment.Start)) {
                Text("← بازگشت به تنظیمات", color=Blue, fontWeight=FontWeight.SemiBold)
            }
            when(section) {
                "assistant" -> {
                    PageTitle("هویت و صدای ALPHA", "شخصی‌سازی ظاهر و صدای دستیار")
                    ChoiceCard("سبک آواتار ALPHA", avatar, listOf("ربات","مرد","زن","دوستانه"), setAvatar)
                    CardBox(border=Teal.copy(.45f)) {
                        Text("تصویر آواتار", color=Teal, fontWeight=FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                            AlphaAvatar(88.dp, avatarImageUri, avatar)
                            Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(7.dp)) {
                                Text(if (avatarImageUri.isNullOrBlank()) "آواتار پیش‌فرض آلفا فعال است." else "تصویر دلخواه تو فعال است.", color=White, fontSize=11.sp)
                                Button(onClick=onChooseAvatar, modifier=Modifier.fillMaxWidth()) { Text("انتخاب عکس از گالری") }
                                OutlinedButton(onClick=onResetAvatar, enabled=!avatarImageUri.isNullOrBlank(), modifier=Modifier.fillMaxWidth()) { Text("بازگشت به آواتار پیش‌فرض") }
                            }
                        }
                        Text("فرمت‌های تصویری رایج؛ انتخاب عکس فقط روی همین دستگاه ذخیره می‌شود.", color=Muted, fontSize=10.sp)
                    }
                    ChoiceCard("صدای ALPHA", voice, listOf("مرد","زن"), setVoice)
                    val context = LocalContext.current
                    val assistantPrefs = remember(context) { SecurePreferences.get(context,"alpha_assistant_preferences") }
                    var assistantMode by remember { mutableStateOf(assistantPrefs.getString("interaction_mode","هوشمند و فعال") ?: "هوشمند و فعال") }
                    var responseStyle by remember { mutableStateOf(assistantPrefs.getString("response_style","سازگار و دوستانه") ?: "سازگار و دوستانه") }
                    var languageMode by remember { mutableStateOf(assistantPrefs.getString("language_mode","تشخیص خودکار") ?: "تشخیص خودکار") }
                    LaunchedEffect(assistantMode,responseStyle,languageMode) {
                        assistantPrefs.edit()
                            .putString("interaction_mode",assistantMode)
                            .putString("response_style",responseStyle)
                            .putString("language_mode",languageMode)
                            .apply()
                    }
                    ChoiceCard("شیوهٔ تعامل", assistantMode, listOf("هوشمند و فعال","فقط با درخواست"), { assistantMode=it })
                    ChoiceCard("لحن پاسخ‌گویی", responseStyle, listOf("سازگار و دوستانه","رسمی","صمیمی"), { responseStyle=it })
                    ChoiceCard("زبان دستیار", languageMode, listOf("تشخیص خودکار","فارسی","انتخاب دستی"), { languageMode=it })
                    Text("حالت گفت‌وگوی پیوسته از تنظیمات اصلی حفظ شده است.",color=Muted,fontSize=10.sp)
                }
                "workplaces" -> {
                    PageTitle("مدیریت محل‌های کار", "تنظیم مستقل هر محل کار؛ از یک شغل تا چند شغل")
                    WorkplaceManagementCard(workplaces, generalPrefs.getInt("default_travel_minutes", 15), onWorkplacesChanged)
                }
                "security" -> {
                    PageTitle("امنیت و حریم خصوصی", "کنترل دسترسی به برنامه و اطلاعات")
                    SecuritySettingsCard()
                }
                "backup" -> {
                    PageTitle("پشتیبان‌گیری و بازیابی", "از اطلاعات شیفت‌ها و تنظیمات محافظت کن")
                    BackupSettingsCard()
                }
                "general" -> {
                    PageTitle("تنظیمات عمومی", "تنظیمات پایه تجربه کاربری")
                    CardBox {
                        Text("زبان برنامه", color=Blue, fontWeight=FontWeight.Bold)
                        Text("فارسی", color=White, fontSize=13.sp)
                        Text("زبان فارسی در نسخه فعلی فعال است.", color=Muted, fontSize=10.sp)
                        Divider(color=Muted.copy(.16f))
                        Text("تقویم پیش‌فرض", color=Blue, fontWeight=FontWeight.Bold)
                        Text("هجری شمسی", color=White, fontSize=13.sp)
                        Text("تقویم شمسی، مبنای فعلی ثبت و نمایش تاریخ‌هاست.", color=Muted, fontSize=10.sp)
                        Divider(color=Muted.copy(.16f))
                        Text("قالب ساعت", color=Blue, fontWeight=FontWeight.Bold)
                        Text("۲۴ ساعته", color=White, fontSize=13.sp)
                        Text("نمایش ساعت در قالب ۲۴ ساعته انجام می‌شود.", color=Muted, fontSize=10.sp)
                        Divider(color=Muted.copy(.16f))
                        Text("فاصله پیش‌فرض بین محل‌های کار (دقیقه)", color=Blue, fontWeight=FontWeight.Bold)
                        OutlinedTextField(
                            value=defaultTravel,
                            onValueChange={ value -> if(value.all(Char::isDigit) && value.length <= 3) defaultTravel=value },
                            singleLine=true,
                            label={ Text("۰ تا ۳۶۰ دقیقه") },
                            keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.Number),
                            modifier=Modifier.fillMaxWidth()
                        )
                        Text("این مقدار فقط پیش‌فرض محل کار جدید است؛ مقدار هر محل کار را می‌توان جداگانه تغییر داد.", color=Muted, fontSize=10.sp)
                        Button(
                            onClick={
                                val minutes=defaultTravel.toIntOrNull()
                                if(minutes != null && minutes in 0..360) {
                                    val saved=generalPrefs.edit().putInt("default_travel_minutes", minutes).commit()
                                    generalMessage=if(saved) "تنظیمات عمومی ذخیره شد." else "ذخیره تنظیمات انجام نشد؛ دوباره تلاش کن."
                                } else {
                                    generalMessage="زمان باید عددی بین ۰ تا ۳۶۰ دقیقه باشد."
                                }
                            },
                            modifier=Modifier.fillMaxWidth()
                        ) { Text("ذخیره تنظیمات عمومی") }
                        if(generalMessage.isNotBlank()) Text(generalMessage, color=if(generalMessage.contains("ذخیره شد")) Teal else Gold, fontSize=11.sp)
                    }
                }
                "about" -> {
                    PageTitle("درباره ALPHA Shift", "اطلاعات برنامه")
                    CardBox {
                        Text("ALPHA Shift", color=Gold, fontWeight=FontWeight.Bold, fontSize=17.sp)
                        Text("نسخه آزمایشی در حال توسعه", color=White, fontSize=13.sp)
                        Text("امکانات و بخش‌ها به‌تدریج تکمیل و پس از آزمون در نسخه‌های بعدی ارائه می‌شوند.", color=Muted, fontSize=11.sp)
                    }
                }
            }
        }
    }
}

@Composable private fun SettingsMenuItem(title:String, subtitle:String, onClick:()->Unit) {
    Card(
        modifier=Modifier.fillMaxWidth().clickable(onClick=onClick),
        shape=RoundedCornerShape(17.dp),
        colors=CardDefaults.cardColors(containerColor=Panel),
        border=BorderStroke(1.dp, Blue.copy(alpha=.22f))
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal=16.dp, vertical=15.dp),
            verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(5.dp)) {
                Text(title, color=White, fontSize=14.sp, fontWeight=FontWeight.Bold)
                Text(subtitle, color=Muted, fontSize=10.sp)
            }
            Text("‹", color=Blue, fontSize=25.sp, fontWeight=FontWeight.Bold)
        }
    }
}


@Composable private fun WorkplaceManagementCard(workplaces:List<Workplace>, defaultTravelMinutes:Int, onChanged:()->Unit) {
    val context=LocalContext.current
    val repository=remember(context) { WorkplaceRepository(context) }
    var editing by remember { mutableStateOf<Workplace?>(null) }
    var adding by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var travel by remember { mutableStateOf(defaultTravelMinutes.toString()) }
    var message by remember { mutableStateOf("") }
    val dialogOpen=adding || editing!=null

    CardBox(border=Blue.copy(.5f)) {
        Text("مدیریت محل‌های کار", color=Blue, fontWeight=FontWeight.Bold, fontSize=16.sp)
        Text("ALPHA Shift برای یک شغل یا چند شغل طراحی شده است. هر محل کار برنامه و محاسبات مستقل خودش را دارد.", color=Muted, fontSize=11.sp)
        Text("محل‌های فعال: ${workplaces.count { it.isEnabled }}  •  مجموع ثبت‌شده: ${workplaces.size}", color=Teal, fontSize=11.sp)
        workplaces.forEach { wp ->
            Divider(color=Muted.copy(.16f))
            Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Text(wp.name, color=White, fontSize=13.sp, fontWeight=FontWeight.SemiBold)
                    Text(
                        when(wp.category) {
                            WorkplaceCategory.EMERGENCY_115 -> "الگوی اورژانس ۱۱۵"
                            WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> "الگوی درمانگاه"
                            WorkplaceCategory.CUSTOM -> "محل کار با ساعت شیفت دلخواه"
                        } + "  •  انتقال: ${wp.defaultTravelMinutes} دقیقه",
                        color=Muted, fontSize=10.sp
                    )
                }
                Switch(
                    checked=wp.isEnabled,
                    onCheckedChange={ enabled ->
                        repository.setEnabled(wp.id, enabled)
                        onChanged()
                    }
                )
                TextButton(onClick={
                    editing=wp
                    adding=false
                    name=wp.name
                    travel=wp.defaultTravelMinutes.toString()
                    message=""
                }) { Text("ویرایش", color=Blue, fontSize=11.sp) }
                if(wp.category==WorkplaceCategory.CUSTOM) {
                    TextButton(onClick={
                        runCatching { repository.deleteCustom(wp.id) }
                            .onSuccess { message="محل کار حذف شد."; onChanged() }
                            .onFailure { message=it.message ?: "حذف انجام نشد." }
                    }) { Text("حذف", color=Red, fontSize=11.sp) }
                }
            }
        }
        Button(
            onClick={ adding=true; editing=null; name=""; travel=defaultTravelMinutes.toString(); message="" },
            modifier=Modifier.fillMaxWidth(),
            colors=ButtonDefaults.buttonColors(containerColor=Blue)
        ) { Text("افزودن محل کار جدید", color=Navy, fontWeight=FontWeight.Bold) }
        if(message.isNotBlank()) Text(message, color=Teal, fontSize=11.sp)
        Text("برای استفاده از یک شغل، محل دیگر را غیرفعال کن. محل‌های پیش‌فرض حذف نمی‌شوند تا اطلاعات و شیفت‌های قبلی محفوظ بمانند.", color=Gold, fontSize=10.sp)
    }

    if(dialogOpen) AlertDialog(
        onDismissRequest={ adding=false; editing=null },
        containerColor=Panel,
        title={ Text(if(adding) "افزودن محل کار" else "ویرایش محل کار", color=White) },
        text={
            Column(verticalArrangement=Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(
                    value=name,
                    onValueChange={name=it},
                    label={Text("نام محل کار")},
                    singleLine=true,
                    modifier=Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value=travel,
                    onValueChange={if(it.all(Char::isDigit)) travel=it},
                    label={Text("زمان رفت‌وآمد به دقیقه")},
                    singleLine=true,
                    modifier=Modifier.fillMaxWidth()
                )
                if(adding) Text("محل جدید با الگوی ساعت دلخواه ساخته می‌شود؛ ساعت شیفت را هنگام ثبت هر شیفت وارد می‌کنی.", color=Muted, fontSize=10.sp)
            }
        },
        confirmButton={
            TextButton(onClick={
                runCatching {
                    val old=editing
                    val item=Workplace(
                        id=old?.id ?: UUID.randomUUID().toString(),
                        name=name.trim(),
                        category=old?.category ?: WorkplaceCategory.CUSTOM,
                        defaultTravelMinutes=travel.toIntOrNull() ?: 15,
                        isEnabled=old?.isEnabled ?: true
                    )
                    repository.save(item)
                }.onSuccess {
                    adding=false
                    editing=null
                    message="تنظیمات محل کار ذخیره شد."
                    onChanged()
                }.onFailure { message=it.message ?: "ذخیره انجام نشد." }
            }, enabled=name.isNotBlank() && (travel.toIntOrNull()?.let { it in 0..360 } == true)) {
                Text("ذخیره")
            }
        },
        dismissButton={TextButton(onClick={adding=false;editing=null}){Text("انصراف")}}
    )
}


@Composable private fun BackupSettingsCard() {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var showExportPassword by remember { mutableStateOf(false) }
    var showRestorePassword by remember { mutableStateOf(false) }
    var showLocalRestoreConfirm by remember { mutableStateOf(false) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var localInfo by remember { mutableStateOf(BackupManager.latestLocalBackup(context)) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            try {
                val output = context.contentResolver.openOutputStream(uri, "wt")
                    ?: error("امکان نوشتن در محل انتخاب‌شده وجود ندارد.")
                output.use { BackupManager.writeCloudBackup(context, it, password.toCharArray()) }
                message = "نسخه پشتیبان رمزگذاری‌شده ذخیره شد."
            } catch (error: Exception) {
                message = error.message ?: "ساخت نسخه پشتیبان ابری ناموفق بود."
            }
        }
        password = ""
    }
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
            password = ""
            showRestorePassword = true
        }
    }

    CardBox(border=Blue.copy(.55f)) {
        Text("پشتیبان‌گیری و بازیابی اطلاعات", color=Blue, fontWeight=FontWeight.Bold, fontSize=16.sp)
        Text("نسخه محلی به‌صورت خودکار پس از تغییر شیفت و به‌طور روزانه ساخته می‌شود. نسخه ابری را می‌توانی در Google Drive یا فضای ابری دیگری که در گوشی فعال است ذخیره کنی.", color=Muted, fontSize=11.sp)
        Text(
            if (localInfo == null) "وضعیت نسخه محلی: هنوز نسخه‌ای ثبت نشده است."
            else "آخرین نسخه محلی: " + java.text.SimpleDateFormat("yyyy/MM/dd  HH:mm", java.util.Locale.getDefault()).format(java.util.Date(localInfo!!.modifiedAt)),
            color=Teal, fontSize=11.sp
        )
        Button(
            onClick = { BackupScheduler.requestNow(context); message="پشتیبان‌گیری محلی در صف اجرا قرار گرفت." },
            modifier=Modifier.fillMaxWidth(),
            colors=ButtonDefaults.buttonColors(containerColor=Blue)
        ) { Text("پشتیبان‌گیری محلی اکنون", color=Navy, fontWeight=FontWeight.Bold) }
        OutlinedButton(
            onClick={ showExportPassword=true; password="" },
            modifier=Modifier.fillMaxWidth()
        ) { Text("ساخت و ذخیره نسخه ابری رمزگذاری‌شده", color=Teal) }
        OutlinedButton(
            onClick={ showLocalRestoreConfirm=true },
            enabled=localInfo != null,
            modifier=Modifier.fillMaxWidth()
        ) { Text("بازیابی آخرین نسخه محلی", color=White) }
        OutlinedButton(
            onClick={ importLauncher.launch(arrayOf("*/*")) },
            modifier=Modifier.fillMaxWidth()
        ) { Text("بازیابی از فایل ابری", color=White) }
        Text("برای نسخه ابری، گذرواژه‌ای حداقل ۱۰ نویسه‌ای انتخاب کن و آن را جداگانه در جای امن نگه دار. بدون آن، بازیابی فایل ممکن نیست.", color=Gold, fontSize=10.sp)
        if (message.isNotBlank()) Text(message, color=if(message.contains("موفق") || message.contains("صف")) Teal else Gold, fontSize=11.sp)
    }

    if (showExportPassword) AlertDialog(
        onDismissRequest={showExportPassword=false; password=""},
        containerColor=Panel,
        title={Text("رمزگذاری نسخه ابری", color=White)},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("این گذرواژه برای رمزگذاری فایل پیش از ذخیره در فضای ابری استفاده می‌شود.", color=Muted, fontSize=11.sp)
                OutlinedTextField(
                    value=password,
                    onValueChange={password=it},
                    label={Text("گذرواژه پشتیبان")},
                    singleLine=true,
                    visualTransformation=PasswordVisualTransformation(),
                    modifier=Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton={
            TextButton(onClick={
                if(password.length>=10) {
                    showExportPassword=false
                    exportLauncher.launch("ALPHA_Shift_Backup_" + java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date()) + ".alphabackup")
                } else message="گذرواژه باید حداقل ۱۰ نویسه باشد."
            }) { Text("ادامه و انتخاب فضای ابری") }
        },
        dismissButton={TextButton(onClick={showExportPassword=false;password=""}){Text("انصراف")}}
    )

    if (showRestorePassword) AlertDialog(
        onDismissRequest={showRestorePassword=false;password="";pendingRestoreUri=null},
        containerColor=Panel,
        title={Text("بازیابی نسخه ابری", color=White)},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text("اطلاعات فعلی برنامه با نسخه داخل فایل جایگزین می‌شود. گذرواژه‌ای را وارد کن که هنگام ساخت همان فایل استفاده کردی.", color=Gold, fontSize=11.sp)
                OutlinedTextField(
                    value=password,
                    onValueChange={password=it},
                    label={Text("گذرواژه پشتیبان")},
                    singleLine=true,
                    visualTransformation=PasswordVisualTransformation(),
                    modifier=Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton={
            TextButton(onClick={
                val uri=pendingRestoreUri
                if(uri!=null && password.length>=10) {
                    try {
                        val input=context.contentResolver.openInputStream(uri) ?: error("فایل انتخاب‌شده قابل خواندن نیست.")
                        input.use { BackupManager.restoreCloudBackup(context,it,password.toCharArray()) }
                        localInfo=BackupManager.latestLocalBackup(context)
                        message="بازیابی نسخه ابری انجام شد. برنامه را یک‌بار ببند و دوباره باز کن."
                        showRestorePassword=false
                        pendingRestoreUri=null
                        password=""
                    } catch(error:Exception) {
                        message=error.message ?: "بازیابی انجام نشد؛ گذرواژه و فایل را بررسی کن."
                    }
                }
            }) { Text("تأیید و بازیابی") }
        },
        dismissButton={TextButton(onClick={showRestorePassword=false;password="";pendingRestoreUri=null}){Text("انصراف")}}
    )

    if (showLocalRestoreConfirm) AlertDialog(
        onDismissRequest={showLocalRestoreConfirm=false},
        containerColor=Panel,
        title={Text("بازیابی نسخه محلی", color=White)},
        text={Text("اطلاعات فعلی با آخرین نسخه محلی جایگزین می‌شود. ادامه می‌دهی؟", color=Muted)},
        confirmButton={TextButton(onClick={
            try {
                BackupManager.restoreLatestLocal(context)
                message="بازیابی نسخه محلی انجام شد. برنامه را یک‌بار ببند و دوباره باز کن."
                localInfo=BackupManager.latestLocalBackup(context)
            } catch(error:Exception) {
                message=error.message ?: "بازیابی نسخه محلی ناموفق بود."
            }
            showLocalRestoreConfirm=false
        }){Text("بازیابی")}},
        dismissButton={TextButton(onClick={showLocalRestoreConfirm=false}){Text("انصراف")}}
    )
}


@Composable private fun SecuritySettingsCard() {
    val context=LocalContext.current
    val prefs=remember(context) { SecurePreferences.get(context,"alpha_security") }
    var pinSet by remember { mutableStateOf(SecurityStore.hasPin(context)) }
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var showSetup by remember { mutableStateOf(false) }
    var timeout by remember { mutableIntStateOf(prefs.getInt("timeout_seconds", 60)) }
    var biometricEnabled by remember { mutableStateOf(prefs.getBoolean("biometric_enabled", false)) }
    val biometricAvailable = remember(context) { androidx.biometric.BiometricManager.from(context).canAuthenticate(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK) == androidx.biometric.BiometricManager.BIOMETRIC_SUCCESS }
    var patternSet by remember { mutableStateOf(SecurityStore.hasPattern(context)) }
    var showPatternSetup by remember { mutableStateOf(false) }
    var auditEvents by remember { mutableStateOf(SecurityStore.recentEvents(context,8)) }
    val setupPattern = remember { mutableStateListOf<Int>() }
    CardBox(border=Teal.copy(.45f)) {
        Text("امنیت و قفل برنامه", color=Teal, fontWeight=FontWeight.Bold)
        Text(if(pinSet) "رمز ورود برنامه فعال است." else "برای فعال‌کردن قفل، یک رمز چهاررقمی تعیین کن.", color=Muted, fontSize=11.sp)
        Button(onClick={ showSetup=true; first=""; second="" }, modifier=Modifier.fillMaxWidth(), colors=ButtonDefaults.buttonColors(containerColor=Blue)) {
            Text(if(pinSet) "تغییر رمز چهاررقمی" else "تنظیم رمز چهاررقمی", color=Navy)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ورود با اثر انگشت یا چهره", color=White, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
                Text(if(biometricAvailable) "ورود زیست‌سنجی در این گوشی در دسترس است." else "برای فعال‌سازی، اثر انگشت یا چهره را در تنظیمات گوشی ثبت کن.", color=Muted, fontSize=10.sp)
            }
            Switch(checked=biometricEnabled, enabled=pinSet && biometricAvailable, onCheckedChange={ biometricEnabled=it; prefs.edit().putBoolean("biometric_enabled",it).apply(); SecurityStore.logEvent(context,if(it) "BIOMETRIC_ENABLED" else "BIOMETRIC_DISABLED"); auditEvents=SecurityStore.recentEvents(context,8) })
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("الگوی ترسیمی", color=White, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
                Text(if(patternSet) "الگوی ورود تنظیم شده است." else "برای ورود، یک الگوی حداقل چهار نقطه‌ای تعیین کن.", color=Muted, fontSize=10.sp)
            }
            OutlinedButton(onClick={setupPattern.clear(); showPatternSetup=true}, enabled=pinSet) { Text(if(patternSet) "تغییر" else "تنظیم") }
        }
        Text("قفل خودکار پس از خروج از برنامه", color=White, fontSize=12.sp, fontWeight=FontWeight.SemiBold)
        val options=listOf(0 to "بلافاصله", 30 to "۳۰ ثانیه", 60 to "۱ دقیقه", 120 to "۲ دقیقه", 300 to "۵ دقیقه", 600 to "۱۰ دقیقه", 900 to "۱۵ دقیقه", 1800 to "۳۰ دقیقه", 3600 to "۱ ساعت")
        options.forEach { (seconds,label) ->
            Row(Modifier.fillMaxWidth().clickable { timeout=seconds; prefs.edit().putInt("timeout_seconds",seconds).apply(); SecurityStore.logEvent(context,"AUTO_LOCK_TIMEOUT_CHANGED"); auditEvents=SecurityStore.recentEvents(context,8) }.padding(vertical=3.dp), verticalAlignment=Alignment.CenterVertically) {
                RadioButton(selected=timeout==seconds, onClick={ timeout=seconds; prefs.edit().putInt("timeout_seconds",seconds).apply(); SecurityStore.logEvent(context,"AUTO_LOCK_TIMEOUT_CHANGED"); auditEvents=SecurityStore.recentEvents(context,8) })
                Text(label, color=White, fontSize=12.sp)
            }
        }
        if(!pinSet) Text("تا زمانی که رمز تنظیم نشود، قفل خودکار فعال نخواهد شد.", color=Gold, fontSize=10.sp)
        Divider(color=Muted.copy(.18f))
        Text("گزارش رویدادهای امنیتی",color=Teal,fontWeight=FontWeight.Bold,fontSize=12.sp)
        if(auditEvents.isEmpty()) Text("هنوز رویداد امنیتی ثبت نشده است.",color=Muted,fontSize=10.sp)
        auditEvents.forEach { event ->
            val label=when(event.action) {
                "PIN_CREATED" -> "رمز برنامه ایجاد شد"
                "PIN_CHANGED" -> "رمز برنامه تغییر کرد"
                "PIN_UNLOCK_SUCCESS" -> "ورود موفق با رمز"
                "PIN_UNLOCK_FAILED" -> "تلاش ناموفق برای ورود با رمز"
                "PATTERN_CONFIGURED" -> "الگوی ورود تنظیم شد"
                "PATTERN_UNLOCK_SUCCESS" -> "ورود موفق با الگو"
                "PATTERN_UNLOCK_FAILED" -> "تلاش ناموفق برای ورود با الگو"
                "BIOMETRIC_ENABLED" -> "ورود زیست‌سنجی فعال شد"
                "BIOMETRIC_DISABLED" -> "ورود زیست‌سنجی غیرفعال شد"
                "AUTO_LOCK_TIMEOUT_CHANGED" -> "زمان قفل خودکار تغییر کرد"
                "TEMPORARY_LOCKOUT" -> "قفل موقت پس از تلاش‌های ناموفق"
                "APP_BACKGROUNDED" -> "برنامه به پس‌زمینه رفت"
                else -> event.action
            }
            Text("• $label  |  "+java.text.SimpleDateFormat("MM/dd HH:mm",Locale.getDefault()).format(java.util.Date(event.timestamp)),color=Muted,fontSize=10.sp)
        }
    }
    if(showPatternSetup) AlertDialog(
        onDismissRequest={showPatternSetup=false},
        title={Text("تنظیم الگوی ترسیمی")},
        text={ Column(horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("حداقل چهار نقطه را به ترتیب انتخاب کن.", color=Muted, fontSize=11.sp)
            PatternGrid(setupPattern) { index -> if(!setupPattern.contains(index)) setupPattern.add(index) }
            Text("تعداد نقاط: ${setupPattern.size}", color=Blue, fontSize=12.sp)
            TextButton(onClick={setupPattern.clear()}) { Text("پاک‌کردن الگو") }
        } },
        confirmButton={ TextButton(onClick={SecurityStore.setPattern(context,setupPattern.toList());patternSet=true;showPatternSetup=false},enabled=setupPattern.size>=4) { Text("ذخیره الگو") } },
        dismissButton={TextButton(onClick={showPatternSetup=false}){Text("انصراف")}}
    )
    if(showSetup) AlertDialog(
        onDismissRequest={showSetup=false},
        title={Text("تنظیم رمز چهاررقمی")},
        text={
            Column(verticalArrangement=Arrangement.spacedBy(10.dp)) {
                androidx.compose.material3.OutlinedTextField(value=first,onValueChange={if(it.length<=4 && it.all(Char::isDigit)) first=it},label={Text("رمز جدید")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
                androidx.compose.material3.OutlinedTextField(value=second,onValueChange={if(it.length<=4 && it.all(Char::isDigit)) second=it},label={Text("تکرار رمز")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
                if(first.isNotEmpty() && second.isNotEmpty() && first!=second) Text("دو رمز یکسان نیستند.",color=Red,fontSize=11.sp)
            }
        },
        confirmButton={ TextButton(onClick={
            if(first.length==4 && first==second) { SecurityStore.setPin(context,first); pinSet=true; auditEvents=SecurityStore.recentEvents(context,8); showSetup=false }
        }, enabled=first.length==4 && first==second) { Text("ذخیره") } },
        dismissButton={TextButton(onClick={showSetup=false}){Text("انصراف")}}
    )
}

@Composable private fun PinLockScreen(onUnlock:()->Unit) {
    val context=LocalContext.current
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    var usePattern by remember { mutableStateOf(false) }
    var lockoutSeconds by remember { mutableLongStateOf(SecurityStore.lockoutRemainingSeconds(context)) }
    val enteredPattern = remember { mutableStateListOf<Int>() }
    LaunchedEffect(error,pin,usePattern) {
        while(SecurityStore.isTemporarilyLocked(context)) {
            lockoutSeconds=SecurityStore.lockoutRemainingSeconds(context)
            delay(1000)
        }
        lockoutSeconds=0L
    }
    Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.Center) {
        RobotAvatar(100.dp)
        Text("قفل امنیتی ALPHA Shift", color=White, fontSize=21.sp, fontWeight=FontWeight.Bold)
        Text("برای ادامه، رمز چهاررقمی را وارد کن.", color=Muted, fontSize=12.sp)
        Spacer(Modifier.height(18.dp))
        if(usePattern && SecurityStore.hasPattern(context)) {
            PatternGrid(enteredPattern) { index -> if(!enteredPattern.contains(index)) enteredPattern.add(index); error=false }
            Text("الگوی انتخاب‌شده: ${enteredPattern.size} نقطه",color=Muted,fontSize=10.sp)
            TextButton(onClick={enteredPattern.clear()}) { Text("پاک‌کردن الگو") }
            Button(onClick={if(SecurityStore.verifyPattern(context,enteredPattern.toList())){SecurityStore.clearBackground(context);onUnlock()}else{error=true;enteredPattern.clear()}},enabled=enteredPattern.size>=4 && lockoutSeconds==0L,modifier=Modifier.fillMaxWidth()) { Text("تأیید الگو") }
            TextButton(onClick={usePattern=false;enteredPattern.clear();error=false}) { Text("استفاده از رمز عددی") }
        } else {
            androidx.compose.material3.OutlinedTextField(value=pin,onValueChange={if(it.length<=4 && it.all(Char::isDigit)){pin=it;error=false}},label={Text("رمز چهاررقمی")},singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
            if(SecurityStore.hasPattern(context)) TextButton(onClick={usePattern=true;pin="";error=false}) { Text("ورود با الگوی ترسیمی") }
        }
        val activity=context as? FragmentActivity
        if(SecurityStore.isBiometricEnabled(context) && activity!=null) {
            OutlinedButton(onClick={
                val prompt=BiometricPrompt(activity,ContextCompat.getMainExecutor(context),object:BiometricPrompt.AuthenticationCallback(){
                    override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){ SecurityStore.logEvent(context,"BIOMETRIC_UNLOCK_SUCCESS"); SecurityStore.clearBackground(context); onUnlock() }
                })
                val info=BiometricPrompt.PromptInfo.Builder().setTitle("باز کردن قفل ALPHA Shift").setSubtitle("اثر انگشت، چهره یا روش امن دستگاه").setAllowedAuthenticators(androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK or androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
                prompt.authenticate(info)
            }, modifier=Modifier.fillMaxWidth()) { Text("ورود با اثر انگشت / چهره") }
        }
        if(lockoutSeconds>0) Text("به‌دلیل تلاش‌های ناموفق، ورود موقتاً محدود شده است. $lockoutSeconds ثانیه دیگر تلاش کن.",color=Red,fontSize=11.sp,textAlign=TextAlign.Center)
        else if(error) Text(if(usePattern) "الگوی واردشده صحیح نیست." else "رمز واردشده صحیح نیست.",color=Red,fontSize=11.sp)
        if(!usePattern) Button(onClick={ if(SecurityStore.verifyPin(context,pin)) { SecurityStore.clearBackground(context); onUnlock() } else { error=true; pin="" } }, enabled=pin.length==4 && lockoutSeconds==0L, modifier=Modifier.fillMaxWidth().padding(top=14.dp), colors=ButtonDefaults.buttonColors(containerColor=Blue)) { Text("باز کردن قفل",color=Navy) }
    }
}

@Composable private fun PatternGrid(selected:List<Int>,onSelect:(Int)->Unit) {
    Column(verticalArrangement=Arrangement.spacedBy(10.dp), horizontalAlignment=Alignment.CenterHorizontally) {
        for(row in 0..2) Row(horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            for(col in 0..2) {
                val index=row*3+col
                Surface(
                    modifier=Modifier.size(54.dp).clickable { onSelect(index) },
                    shape=CircleShape,
                    color=if(selected.contains(index)) Blue.copy(.35f) else Panel2,
                    border=BorderStroke(1.dp,if(selected.contains(index)) Teal else Muted.copy(.35f))
                ) { Box(contentAlignment=Alignment.Center) { Text(if(selected.contains(index)) (selected.indexOf(index)+1).toString() else "•",color=White,fontSize=20.sp,fontWeight=FontWeight.Bold) } }
            }
        }
    }
}

@Composable private fun BottomBar(selected:Int, onSelect:(Int)->Unit) {
    Surface(
        color=Color(0xFF071B42),
        shadowElevation=18.dp,
        border=BorderStroke(1.dp,Blue.copy(.55f))
    ) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal=5.dp, vertical=5.dp),
            horizontalArrangement=Arrangement.SpaceAround,
            verticalAlignment=Alignment.CenterVertically
        ) {
            val items=listOf(0 to ("خانه" to "⌂"),1 to ("بخش‌ها" to "▦"),2 to ("فرمان" to "🎙"),3 to ("تقویم" to "▤"),4 to ("پروفایل" to "♙"))
            items.forEach { (index,item) ->
                if(index==2) {
                    Column(Modifier.weight(1f),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(1.dp)) {
                        Box(
                            Modifier.size(62.dp)
                                .background(Brush.radialGradient(listOf(Teal,Blue,Violet)),CircleShape)
                                .clickable { onSelect(2) },
                            contentAlignment=Alignment.Center
                        ) {
                            Text(item.second,color=White,fontSize=30.sp,fontWeight=FontWeight.Bold)
                        }
                        Text(item.first,color=if(selected==2) Teal else Muted,fontSize=9.sp,fontWeight=FontWeight.Bold)
                    }
                } else {
                    val active=selected==index
                    Column(
                        Modifier.weight(1f).clickable { onSelect(index) }.padding(vertical=7.dp),
                        horizontalAlignment=Alignment.CenterHorizontally,
                        verticalArrangement=Arrangement.spacedBy(3.dp)
                    ) {
                        Text(item.second,color=if(active) Teal else White,fontSize=22.sp,fontWeight=FontWeight.Bold)
                        Text(item.first,color=if(active) Teal else Muted,fontSize=9.sp,fontWeight=if(active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

@Composable private fun PageTitle(title:String, subtitle:String) {
    Column(verticalArrangement=Arrangement.spacedBy(4.dp)) { Text(title, color=White, fontSize=22.sp, fontWeight=FontWeight.Bold); Text(subtitle, color=Muted, fontSize=12.sp) }
}

@Composable private fun MiniMetric(value:String, label:String, color:Color) {
    Column(horizontalAlignment=Alignment.CenterHorizontally, verticalArrangement=Arrangement.spacedBy(3.dp)) { Text(value, color=color, fontSize=18.sp, fontWeight=FontWeight.Bold); Text(label, color=Muted, fontSize=10.sp) }
}

@Composable private fun CardBox(border:Color=Color.Transparent, background:Color=Panel, content:@Composable ColumnScope.()->Unit) {
    Card(
        modifier=Modifier.fillMaxWidth(),
        shape=RoundedCornerShape(20.dp),
        colors=CardDefaults.cardColors(containerColor=background),
        border=BorderStroke(1.dp,border),
        elevation=CardDefaults.cardElevation(defaultElevation=5.dp)
    ) {
        Column(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(background, Panel2.copy(alpha=.96f))))
                .padding(16.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp),
            content=content
        )
    }
}

// Restored shared dashboard components required by the 0.6.1 screens.

@Composable private fun AlphaAvatar(size:Dp, imageUri:String?, style:String = "مرد") {
    val context=LocalContext.current
    val bitmap=remember(imageUri) {
        if (imageUri.isNullOrBlank()) null else runCatching {
            context.contentResolver.openInputStream(Uri.parse(imageUri))?.use { BitmapFactory.decodeStream(it)?.asImageBitmap() }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap=bitmap, contentDescription="تصویر آواتار آلفا", modifier=Modifier.size(size), contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    } else if (style == "ربات") {
        RobotAvatar(size)
    } else {
        Image(painter=painterResource(id=when(style) { "زن" -> R.drawable.alpha_avatar_female; "دوستانه" -> R.drawable.alpha_avatar_friendly; else -> R.drawable.alpha_avatar_default }), contentDescription="آواتار پیش‌فرض آلفا", modifier=Modifier.size(size), contentScale=androidx.compose.ui.layout.ContentScale.Crop)
    }
}

@Composable private fun RobotAvatar(size: Dp) {
    Canvas(Modifier.size(size)) {
        val w=this.size.width; val h=this.size.height
        val cyan=Color(0xFF67F5EA); val ice=Color(0xFFBDFBFF); val glow=Color(0xFF36DFFF)
        drawCircle(Brush.radialGradient(listOf(glow.copy(alpha=.30f),Color.Transparent)),w*.49f,Offset(w*.5f,h*.51f))
        drawArc(Brush.sweepGradient(listOf(Color(0xFF145B91),cyan,Color(0xFF7C69D9),Color(0xFF145B91))),205f,130f,false,
            Offset(w*.115f,h*.105f),Size(w*.77f,h*.78f),style=androidx.compose.ui.graphics.drawscope.Stroke(width=w*.075f,cap=androidx.compose.ui.graphics.StrokeCap.Round))
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFFECFFFF),Color(0xFFB8DCEB),Color(0xFF79B8D4))),Offset(w*.155f,h*.18f),Size(w*.69f,h*.69f),CornerRadius(w*.29f))
        drawRoundRect(Brush.linearGradient(listOf(Color(0xFF174A70),Color(0xFF071E39),Color(0xFF123C60))),Offset(w*.205f,h*.285f),Size(w*.59f,h*.47f),CornerRadius(w*.205f))
        for(x in listOf(.385f,.615f)) {
            drawCircle(glow.copy(alpha=.18f),w*.105f,Offset(w*x,h*.485f))
            drawRoundRect(Brush.verticalGradient(listOf(ice,cyan,glow)),Offset(w*(x-.052f),h*.438f),Size(w*.104f,h*.105f),CornerRadius(w*.052f))
            drawCircle(Color.White.copy(alpha=.95f),w*.014f,Offset(w*(x-.018f),h*.458f))
        }
        drawArc(cyan.copy(alpha=.95f),18f,144f,false,Offset(w*.405f,h*.535f),Size(w*.19f,h*.105f),
            style=androidx.compose.ui.graphics.drawscope.Stroke(width=w*.014f,cap=androidx.compose.ui.graphics.StrokeCap.Round))
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2C9BC1),Color(0xFF0C426D))),Offset(w*.075f,h*.37f),Size(w*.16f,h*.28f),CornerRadius(w*.07f))
        drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF2C9BC1),Color(0xFF0C426D))),Offset(w*.765f,h*.37f),Size(w*.16f,h*.28f),CornerRadius(w*.07f))
        drawRoundRect(cyan.copy(alpha=.85f),Offset(w*.115f,h*.445f),Size(w*.035f,h*.13f),CornerRadius(w*.02f))
        drawRoundRect(cyan.copy(alpha=.85f),Offset(w*.85f,h*.445f),Size(w*.035f,h*.13f),CornerRadius(w*.02f))
        drawRoundRect(Color.White.copy(alpha=.35f),Offset(w*.34f,h*.205f),Size(w*.32f,h*.018f),CornerRadius(w*.01f))
        drawCircle(cyan.copy(alpha=.8f),w*.012f,Offset(w*.5f,h*.81f))
    }
}

@Composable private fun ChoiceCard(title:String, selected:String, options:List<String>, onSelect:(String)->Unit) {
    CardBox {
        Text(title, color=White, fontWeight=FontWeight.Bold)
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            options.forEach { option ->
                FilterChip(selected==option, onClick={onSelect(option)}, label={Text(option)}, colors=FilterChipDefaults.filterChipColors(selectedContainerColor=Blue.copy(.22f), selectedLabelColor=White))
            }
        }
    }
}

