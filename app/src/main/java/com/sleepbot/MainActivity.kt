package com.sleepbot

import android.Manifest
import android.app.DatePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val Night = Color(0xFF101322)
private val Panel = Color(0xFF1A1F33)
private val Lavender = Color(0xFFB7A7FF)
private val Mint = Color(0xFF8BE0C2)
private val Muted = Color(0xFF9BA2BA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SleepbotApp() }
    }
}

@Composable
private fun SleepbotApp() {
    val context = LocalContext.current
    val store = remember { SleepStore.get(context) }
    var sessions by remember { mutableStateOf(store.sessions()) }
    var selectedTab by remember { mutableStateOf("Tonight") }
    var selectedSessionId by remember { mutableStateOf<Long?>(null) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var dreamTitle by remember { mutableStateOf("") }
    var dreamBody by remember { mutableStateOf("") }
    var trackingMessage by remember { mutableStateOf<String?>(null) }
    var recordSound by remember { mutableStateOf(false) }
    var pendingSoundRecording by remember { mutableStateOf(false) }
    var dreamRevision by remember { mutableStateOf(0) }
    val latestSession = sessions.firstOrNull()
    val isTracking = latestSession != null && latestSession.endedAt == null
    val latestDream = remember(selectedDate, dreamRevision) { store.dream(selectedDate.toString()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            sessions = store.sessions()
            delay(2_000)
        }
    }
    LaunchedEffect(selectedDate) {
        val entry = store.dream(selectedDate.toString())
        dreamTitle = entry?.title.orEmpty()
        dreamBody = entry?.body.orEmpty()
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        if (results.values.all { it }) {
            context.startServiceIntent(SleepTrackerService.ACTION_START, pendingSoundRecording)
            trackingMessage = null
        } else {
            trackingMessage = if (pendingSoundRecording && Manifest.permission.RECORD_AUDIO in results.keys) {
                "Microphone and notification access are needed for sound recording."
            } else {
                "Allow notifications so the active sleep session stays visible."
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Lavender,
            secondary = Mint,
            background = Night,
            surface = Panel,
        ),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Night) {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(24.dp))
                Text("Sleepbot", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("A little more insight into your nights", color = Muted, fontSize = 14.sp)
                Spacer(Modifier.height(20.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Tonight", "History", "Trends", "Dreams").forEach { tab ->
                        val active = tab == selectedTab
                        Text(
                            tab,
                            textAlign = TextAlign.Center,
                            color = if (active) Night else Muted,
                            modifier = Modifier
                                .weight(1f)
                                .background(if (active) Lavender else Panel, RoundedCornerShape(18.dp))
                                .clickable {
                                    selectedTab = tab
                                    selectedSessionId = null
                                }
                                .padding(horizontal = 2.dp, vertical = 10.dp),
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (selectedTab) {
                        "Tonight" -> TonightScreen(
                            isTracking = isTracking,
                            recordSound = recordSound,
                            message = trackingMessage,
                            latestSession = latestSession,
                            movement = latestSession?.let { store.movement(it.id) }.orEmpty(),
                            sound = latestSession?.let { store.sound(it.id) }.orEmpty(),
                            onRecordSoundChange = { recordSound = it },
                            onStart = { shouldRecordSound ->
                                pendingSoundRecording = shouldRecordSound
                                val permissions = buildList {
                                    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                                    if (shouldRecordSound) add(Manifest.permission.RECORD_AUDIO)
                                }.filter {
                                    context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                                }
                                if (permissions.isEmpty()) {
                                    context.startServiceIntent(SleepTrackerService.ACTION_START, shouldRecordSound)
                                } else {
                                    permissionLauncher.launch(permissions.toTypedArray())
                                }
                            },
                            onStop = { context.startServiceIntent(SleepTrackerService.ACTION_STOP) },
                        )
                        "History" -> {
                            val selectedSession = sessions.firstOrNull { it.id == selectedSessionId }
                            if (selectedSession == null) {
                                HistoryScreen(
                                    sessions = sessions,
                                    selectedDate = selectedDate,
                                    dreamDates = remember(dreamRevision) { store.dreamDates() },
                                    onDateChange = { selectedDate = it },
                                    onSelect = { selectedSessionId = it.id },
                                    onOpenDream = { selectedTab = "Dreams" },
                                )
                            } else {
                                SessionDetailScreen(
                                    session = selectedSession,
                                    store = store,
                                    onBack = { selectedSessionId = null },
                                    onEditDream = {
                                        selectedDate = sessionLocalDate(selectedSession.startedAt)
                                        selectedTab = "Dreams"
                                        selectedSessionId = null
                                    },
                                )
                            }
                        }
                        "Trends" -> TrendsScreen(sessions)
                        else -> DreamsScreen(
                            store = store,
                            selectedDate = selectedDate,
                            title = dreamTitle,
                            body = dreamBody,
                            onDateChange = { selectedDate = it },
                            onTitleChange = { dreamTitle = it },
                            onBodyChange = { dreamBody = it },
                            onSave = {
                                store.saveDream(DreamEntry(selectedDate.toString(), dreamTitle.trim(), dreamBody.trim()))
                                dreamRevision++
                                trackingMessage = "Dream saved for ${selectedDate.format(DATE_FORMAT)}."
                            },
                            message = trackingMessage,
                        )
                    }
                }
                if (latestDream != null && selectedTab == "Tonight") {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Dream saved for today: ${latestDream.title.ifBlank { "Untitled dream" }}",
                        color = Muted,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun TonightScreen(
    isTracking: Boolean,
    recordSound: Boolean,
    message: String?,
    latestSession: SleepSession?,
    movement: List<MovementSample>,
    sound: List<SoundSample>,
    onRecordSoundChange: (Boolean) -> Unit,
    onStart: (Boolean) -> Unit,
    onStop: () -> Unit,
) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(isTracking) {
        while (isTracking) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        PanelCard {
            Text(if (isTracking) "Sleep session in progress" else "Ready when you are", color = Muted)
            Spacer(Modifier.height(8.dp))
            Text(
                if (isTracking) "Good night." else "Track your night",
                fontSize = 26.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            if (isTracking && latestSession != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    durationLabel(latestSession.startedAt, now),
                    color = Lavender,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Light,
                )
                Text("Tracking since ${timeLabel(latestSession.startedAt)}", color = Muted)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Record sound (optional)", color = Color.White, fontWeight = FontWeight.Medium)
                    Text("Audio stays in this app on your device.", color = Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = recordSound,
                    onCheckedChange = onRecordSoundChange,
                    enabled = !isTracking,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { if (isTracking) onStop() else onStart(recordSound) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isTracking) Color(0xFFDF8B9B) else Lavender,
                    contentColor = Night,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isTracking) "End sleep session" else "Start sleep tracking")
            }
            if (message != null) {
                Spacer(Modifier.height(8.dp))
                Text(message, color = Mint, fontSize = 13.sp)
            }
        }

        PanelCard {
            Text("MOVEMENT", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            MovementGraph(movement, Modifier.fillMaxWidth().height(150.dp))
            GraphTimeLabels(movement.firstOrNull()?.time, movement.lastOrNull()?.time)
            Text(
                if (movement.isEmpty()) "Your movement graph will build as you sleep."
                else "${movement.size} movement samples",
                color = Muted,
                fontSize = 12.sp,
            )
        }
        if (latestSession?.soundFile != null) {
            SoundAnalysisPanel(latestSession, sound)
        }
        PanelCard {
            Text("RECENT SLEEP", color = Lavender, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (latestSession == null) {
                Text("Your first night starts here.", color = Muted)
            } else {
                Text(sessionDate(latestSession.startedAt), color = Color.White, fontSize = 18.sp)
                Text(
                    if (latestSession.endedAt == null) "In progress"
                    else durationLabel(latestSession.startedAt, latestSession.endedAt),
                    color = Muted,
                )
            }
        }
    }
}

@Composable
private fun HistoryScreen(
    sessions: List<SleepSession>,
    selectedDate: LocalDate,
    dreamDates: Set<String>,
    onDateChange: (LocalDate) -> Unit,
    onSelect: (SleepSession) -> Unit,
    onOpenDream: () -> Unit,
) {
    val sessionDates = remember(sessions) { sessions.map { sessionLocalDate(it.startedAt) }.toSet() }
    val selectedSessions = sessions.filter { sessionLocalDate(it.startedAt) == selectedDate }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            PanelCard {
                SleepCalendar(
                    selectedDate = selectedDate,
                    markedDates = sessionDates + dreamDates.map(LocalDate::parse),
                    onDateChange = onDateChange,
                )
            }
        }
        item {
            DayNavigation(selectedDate, onDateChange)
        }
        if (selectedSessions.isEmpty()) {
            item {
                PanelCard { Text("No sleep sessions for this day.", color = Muted) }
            }
        } else {
            items(selectedSessions, key = { it.id }) { session ->
                PanelCard(modifier = Modifier.clickable { onSelect(session) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${timeLabel(session.startedAt)} – " +
                                    (session.endedAt?.let(::timeLabel) ?: "in progress"),
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                if (session.endedAt == null) "In progress"
                                else durationLabel(session.startedAt, session.endedAt),
                                color = Muted,
                            )
                        }
                        Text("View night ›", color = Lavender, fontSize = 13.sp)
                    }
                }
            }
        }
        item {
            Button(onClick = onOpenDream, modifier = Modifier.fillMaxWidth()) {
                Text(if (selectedDate.toString() in dreamDates) "View dream for this day" else "Write a dream for this day")
            }
        }
    }
}

@Composable
private fun SleepCalendar(
    selectedDate: LocalDate,
    markedDates: Set<LocalDate>,
    onDateChange: (LocalDate) -> Unit,
) {
    val month = YearMonth.from(selectedDate)
    val firstDayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek
    val offset = (month.atDay(1).dayOfWeek.value - firstDayOfWeek.value + 7) % 7
    val rowCount = (offset + month.lengthOfMonth() + 6) / 7
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onDateChange(selectedDate.minusMonths(1)) }) { Text("‹") }
        Text(
            month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())),
            modifier = Modifier.weight(1f),
            color = Color.White,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
        )
        TextButton(onClick = { onDateChange(selectedDate.plusMonths(1)) }) { Text("›") }
    }
    Row(Modifier.fillMaxWidth()) {
        repeat(7) { index ->
            val day = firstDayOfWeek.plus(index.toLong())
            Text(
                day.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                color = Muted,
                fontSize = 12.sp,
            )
        }
    }
    repeat(rowCount) { row ->
        Row(Modifier.fillMaxWidth()) {
            repeat(7) { column ->
                val day = row * 7 + column - offset + 1
                Box(
                    modifier = Modifier.weight(1f).height(48.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (day in 1..month.lengthOfMonth()) {
                        val date = month.atDay(day)
                        Column(
                            modifier = Modifier
                                .background(
                                    if (date == selectedDate) Lavender else Color.Transparent,
                                    RoundedCornerShape(12.dp),
                                )
                                .clickable { onDateChange(date) }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                day.toString(),
                                color = if (date == selectedDate) Night else Color.White,
                                fontSize = 14.sp,
                            )
                            Box(
                                Modifier.size(4.dp).background(
                                    if (date in markedDates) {
                                        if (date == selectedDate) Night else Mint
                                    } else {
                                        Color.Transparent
                                    },
                                    RoundedCornerShape(50),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
    Text("Dots mark days with sleep or dreams. Sleep is filed by its start date.", color = Muted, fontSize = 11.sp)
}

@Composable
private fun DayNavigation(date: LocalDate, onDateChange: (LocalDate) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { onDateChange(date.minusDays(1)) }) { Text("‹ Previous") }
        Text(
            date.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault())),
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            color = Color.White,
            fontWeight = FontWeight.Medium,
        )
        TextButton(onClick = { onDateChange(date.plusDays(1)) }) { Text("Next ›") }
    }
}

@Composable
private fun SessionDetailScreen(
    session: SleepSession,
    store: SleepStore,
    onBack: () -> Unit,
    onEditDream: () -> Unit,
) {
    val movement = remember(session) { store.movement(session.id) }
    val sound = remember(session) { store.sound(session.id) }
    val dream = remember(session.id) { store.dream(sessionLocalDate(session.startedAt).toString()) }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onBack) { Text("‹ Calendar") }
        PanelCard {
            Text(sessionDate(session.startedAt), color = Color.White, fontSize = 22.sp)
            Text(
                "${timeLabel(session.startedAt)} – ${session.endedAt?.let(::timeLabel) ?: "in progress"}",
                color = Muted,
            )
            Text(
                if (session.endedAt == null) "In progress" else durationLabel(session.startedAt, session.endedAt),
                color = Lavender,
                fontSize = 28.sp,
            )
        }
        PanelCard {
            Text("MOVEMENT", color = Mint, fontWeight = FontWeight.Bold)
            MovementGraph(movement, Modifier.fillMaxWidth().height(150.dp))
            GraphTimeLabels(movement.firstOrNull()?.time, movement.lastOrNull()?.time)
            if (movement.isEmpty()) Text("No movement samples recorded.", color = Muted, fontSize = 12.sp)
        }
        if (session.soundFile != null) SoundAnalysisPanel(session, sound)
        PanelCard {
            Text("DREAM", color = Lavender, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            if (dream == null) {
                Text("No dream saved for this day.", color = Muted)
            } else {
                if (dream.title.isNotBlank()) Text(dream.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                if (dream.body.isNotBlank()) Text(dream.body, color = Color.White)
            }
            TextButton(onClick = onEditDream) { Text(if (dream == null) "Write a dream" else "Edit dream") }
        }
    }
}

@Composable
private fun TrendsScreen(sessions: List<SleepSession>) {
    val completed = sessions.filter { it.endedAt != null }.sortedBy { it.startedAt }
    val recent = completed.takeLast(30)
    val average = completed.map { (it.endedAt!! - it.startedAt) / 3_600_000.0 }.average()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PanelCard {
            Text("SLEEP DURATION", color = Lavender, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            if (recent.isEmpty()) {
                Text("Complete a sleep session to see your trend.", color = Muted)
            } else {
                MovementGraph(
                    recent.map { MovementSample(it.startedAt, ((it.endedAt!! - it.startedAt) / 3_600_000f / 12f * 100f)) },
                    Modifier.fillMaxWidth().height(180.dp),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(sessionDate(recent.first().startedAt), color = Muted, fontSize = 11.sp)
                    Text(sessionDate(recent.last().startedAt), color = Muted, fontSize = 11.sp)
                }
                Text("Last ${recent.size} sessions · graph scale 0–12 hours", color = Muted, fontSize = 12.sp)
            }
        }
        PanelCard {
            Text("ALL-TIME AVERAGE", color = Mint, fontWeight = FontWeight.Bold)
            Text(
                if (average.isFinite()) String.format(Locale.getDefault(), "%.1f hours", average) else "No sessions yet",
                color = Color.White,
                fontSize = 24.sp,
            )
            Text("${completed.size} completed sessions · duration is start to stop", color = Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun DreamsScreen(
    store: SleepStore,
    selectedDate: LocalDate,
    title: String,
    body: String,
    onDateChange: (LocalDate) -> Unit,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onSave: () -> Unit,
    message: String?,
) {
    val context = LocalContext.current
    val dateKey = selectedDate.toString()
    val savedDream = store.dream(dateKey)
    var pendingDate by remember { mutableStateOf<LocalDate?>(null) }
    val changeDate: (LocalDate) -> Unit = { date ->
        if (date != selectedDate &&
            (title != savedDream?.title.orEmpty() || body != savedDream?.body.orEmpty())
        ) {
            pendingDate = date
        } else {
            onDateChange(date)
        }
    }
    if (pendingDate != null) {
        AlertDialog(
            onDismissRequest = { pendingDate = null },
            title = { Text("Discard unsaved changes?") },
            text = { Text("Save this dream before changing days if you want to keep it.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingDate?.let(onDateChange)
                    pendingDate = null
                }) { Text("Discard") }
            },
            dismissButton = { TextButton(onClick = { pendingDate = null }) { Text("Keep editing") } },
        )
    }
    val matchingSession = store.sessions().firstOrNull {
        sessionLocalDate(it.startedAt).toString() == dateKey
    }
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DayNavigation(selectedDate, changeDate)
        PanelCard {
            Text("DREAM JOURNAL", color = Lavender, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(
                selectedDate.format(DATE_FORMAT),
                color = Color.White,
                fontSize = 20.sp,
                modifier = Modifier
                    .clickable {
                        DatePickerDialog(
                            context,
                            { _, year, month, day -> changeDate(LocalDate.of(year, month + 1, day)) },
                            selectedDate.year,
                            selectedDate.monthValue - 1,
                            selectedDate.dayOfMonth,
                        ).show()
                    }
                    .padding(vertical = 4.dp),
            )
            Text("Tap the date to choose a night.", color = Muted, fontSize = 12.sp)
        }
        PanelCard {
            Text("THAT NIGHT'S MOVEMENT", color = Mint, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            if (matchingSession == null) {
                Text("No movement session saved for this date.", color = Muted, fontSize = 13.sp)
            } else {
                MovementGraph(store.movement(matchingSession.id), Modifier.fillMaxWidth().height(100.dp))
                GraphTimeLabels(
                    store.movement(matchingSession.id).firstOrNull()?.time,
                    store.movement(matchingSession.id).lastOrNull()?.time,
                )
                Text(
                    if (matchingSession.endedAt == null) "Session in progress"
                    else durationLabel(matchingSession.startedAt, matchingSession.endedAt),
                    color = Muted,
                    fontSize = 12.sp,
                )
                matchingSession.soundFile?.let {
                    Spacer(Modifier.height(12.dp))
                    SoundAnalysisPanel(matchingSession, store.sound(matchingSession.id))
                }
            }
        }
        PanelCard {
            TextFieldLabel("Dream title")
            SimpleInput(title, onTitleChange, "A short name for this dream")
            Spacer(Modifier.height(12.dp))
            TextFieldLabel("What do you remember?")
            SimpleInput(body, onBodyChange, "Write it down before it fades…", minHeight = 120.dp)
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onSave,
                enabled = title.isNotBlank() || body.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = Lavender, contentColor = Night),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save dream") }
            if (message != null) {
                Spacer(Modifier.height(8.dp))
                Text(message, color = Mint, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun SoundAnalysisPanel(session: SleepSession, samples: List<SoundSample>) {
    PanelCard {
        Text("SOUND LEVEL", color = Mint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        MovementGraph(
            samples.map { MovementSample(it.time, it.level) },
            Modifier.fillMaxWidth().height(100.dp),
        )
        Text(
            if (samples.isEmpty()) "Sound levels will appear during this session."
            else "${samples.size} one-second sound-level samples",
            color = Muted,
            fontSize = 12.sp,
        )
        if (session.endedAt != null && session.soundFile != null) {
            Spacer(Modifier.height(10.dp))
            AudioPlaybackButton(session.soundFile)
        }
    }
}

@Composable
private fun AudioPlaybackButton(path: String) {
    var player by remember(path) { mutableStateOf<MediaPlayer?>(null) }
    val currentPlayer by rememberUpdatedState(player)
    var isPlaying by remember(path) { mutableStateOf(false) }
    var isPreparing by remember(path) { mutableStateOf(false) }
    var errorMessage by remember(path) { mutableStateOf<String?>(null) }
    DisposableEffect(path) {
        onDispose { currentPlayer?.release() }
    }
    Button(
        onClick = {
            errorMessage = null
            val existing = player
            if (existing != null && isPlaying) {
                existing.pause()
                isPlaying = false
            } else if (existing != null) {
                existing.start()
                isPlaying = true
            } else {
                val newPlayer = MediaPlayer()
                try {
                    newPlayer.setDataSource(path)
                    newPlayer.setOnPreparedListener {
                        isPreparing = false
                        it.start()
                        isPlaying = true
                    }
                    newPlayer.setOnCompletionListener {
                        isPlaying = false
                        it.seekTo(0)
                    }
                    player = newPlayer
                    isPreparing = true
                    newPlayer.prepareAsync()
                } catch (error: IOException) {
                    newPlayer.release()
                    player = null
                    isPreparing = false
                    errorMessage = "The audio file could not be opened."
                } catch (error: IllegalStateException) {
                    newPlayer.release()
                    player = null
                    isPreparing = false
                    errorMessage = "The audio file could not be played."
                }
            }
        },
        enabled = !isPreparing,
        colors = ButtonDefaults.buttonColors(containerColor = Lavender, contentColor = Night),
    ) {
        Text(if (isPreparing) "Loading recording…" else if (isPlaying) "Pause recording" else "Play recording")
    }
    if (errorMessage != null) Text(errorMessage!!, color = Muted, fontSize = 12.sp)
}

@Composable
private fun SimpleInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    minHeight: androidx.compose.ui.unit.Dp = 44.dp,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(minHeight)
            .background(Night, RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        if (value.isEmpty()) Text(placeholder, color = Muted, fontSize = 14.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
private fun TextFieldLabel(label: String) {
    Text(label, color = Color.White, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun GraphTimeLabels(start: Long?, end: Long?) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(start?.let(::timeLabel) ?: "Start", color = Muted, fontSize = 11.sp)
        Text(end?.let(::timeLabel) ?: "Now", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun PanelCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Panel, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun MovementGraph(samples: List<MovementSample>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val left = 2.dp.toPx()
        val right = size.width - 2.dp.toPx()
        val top = 8.dp.toPx()
        val bottom = size.height - 8.dp.toPx()
        val graphHeight = bottom - top
        val gridColor = Color(0xFF343A50)
        for (line in 0..3) {
            val y = top + graphHeight * line / 3
            drawLine(gridColor, Offset(left, y), Offset(right, y), strokeWidth = 1.dp.toPx())
        }
        if (samples.isEmpty()) return@Canvas
        val firstTime = samples.first().time
        val duration = (samples.last().time - firstTime).coerceAtLeast(1L)
        val path = Path()
        samples.forEachIndexed { index, sample ->
            val fraction = ((sample.time - firstTime).toDouble() / duration).toFloat().coerceIn(0f, 1f)
            val x = left + (right - left) * fraction
            val y = bottom - graphHeight * (sample.level.coerceIn(0f, 100f) / 100f)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        if (samples.size == 1) {
            val y = bottom - graphHeight * (samples[0].level.coerceIn(0f, 100f) / 100f)
            drawCircle(Lavender, radius = 2.dp.toPx(), center = Offset(left, y))
        } else {
            drawPath(path, Lavender, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

private fun android.content.Context.startServiceIntent(action: String, recordSound: Boolean = false) {
    val intent = Intent(this, SleepTrackerService::class.java)
        .setAction(action)
        .putExtra(SleepTrackerService.EXTRA_RECORD_SOUND, recordSound)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, MMM d, yyyy", Locale.getDefault())
private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

private fun sessionDate(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(DATE_FORMAT)

private fun sessionLocalDate(timestamp: Long): LocalDate =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).toLocalDate()

private fun timeLabel(timestamp: Long): String =
    Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()).format(TIME_FORMAT)

private fun durationLabel(start: Long, end: Long?): String {
    if (end == null) return "In progress"
    val minutes = ((end - start).coerceAtLeast(0) / 60_000).toInt()
    return "${minutes / 60}h ${minutes % 60}m"
}
