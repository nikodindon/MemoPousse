package com.nikodindon.memopousse.ui

import com.nikodindon.memopousse.audio.AudioScreen
import com.nikodindon.memopousse.backup.BackupScreen
import com.nikodindon.memopousse.backup.BackupViewModel
import com.nikodindon.memopousse.review.ReviewArea
import com.nikodindon.memopousse.review.ReviewViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nikodindon.memopousse.R
import com.nikodindon.memopousse.knowledge.AiSettingsScreen
import com.nikodindon.memopousse.knowledge.CaptureAnalysisScreen
import com.nikodindon.memopousse.data.CaptureExport
import com.nikodindon.memopousse.data.RawCapture
import com.nikodindon.memopousse.domain.CaptureRules
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemoPousseApp(model: CaptureViewModel, app: com.nikodindon.memopousse.MemoPousseApplication, reminderOpen: Int = 0) {
    val reminderModel: com.nikodindon.memopousse.reminders.ReminderViewModel = viewModel(factory = viewModelFactory {
        initializer { com.nikodindon.memopousse.reminders.ReminderViewModel(app.reminderPreferences, onChanged = app.reminderDelivery::preferencesChanged, onRevoked = app.reminderDelivery::revoke) }
    })
    val dailyModel: com.nikodindon.memopousse.review.daily.DailyViewModel = viewModel(factory = viewModelFactory {
        initializer { com.nikodindon.memopousse.review.daily.DailyViewModel(com.nikodindon.memopousse.review.daily.DailyRepository(app.database,app.schedules)) }
    })
    val reviewModel: ReviewViewModel = viewModel(factory = viewModelFactory {
        initializer { ReviewViewModel(app.reviews, createSavedStateHandle()) }
    })
    val backupModel: BackupViewModel = viewModel(factory = viewModelFactory {
        initializer { BackupViewModel(app.backups, app.cacheDir, app::disposeBackup) }
    })
    val backupState by backupModel.state.collectAsStateWithLifecycle()
    val server by app.captures.config.collectAsStateWithLifecycle(initialValue = null)
    val notes by model.notes.collectAsStateWithLifecycle()
    val draft by model.draft.collectAsStateWithLifecycle()
    val saving by model.saving.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val loading by model.loading.collectAsStateWithLifecycle()
    val loadFailed by model.loadFailed.collectAsStateWithLifecycle()
    val savedId by model.savedId.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf("home") }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var audioFocus by rememberSaveable { mutableStateOf<String?>(null) }
    val audios by app.audios.all.collectAsStateWithLifecycle(initialValue = emptyList())
    var showAnalysis by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(reminderOpen) {
        if (reminderOpen > 0) {
            selectedId = null; showAnalysis = false
            reviewModel.daily(); screen = "review"
        }
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    val selected = notes.find { it.id == selectedId }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val savedMessage = stringResource(R.string.saved)
    val errorMessage = stringResource(R.string.error)
    // Export can finish after a recomposition: read the latest translated messages.
    val exportedMessage by rememberUpdatedState(stringResource(R.string.exported))
    val exportErrorMessage by rememberUpdatedState(stringResource(R.string.export_error))
    val locale = LocalConfiguration.current.locales[0].language.takeIf { it == "en" } ?: "fr"
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val snapshot = notes.toList()
            scope.launch {
                val success = withContext(Dispatchers.IO) {
                    try {
                        val json = CaptureExport.toJson(snapshot)
                        val output = context.contentResolver.openOutputStream(uri, "wt")
                            ?: throw java.io.IOException("Cannot open export destination")
                        output.bufferedWriter(Charsets.UTF_8).use { it.write(json) }
                        true
                    } catch (_: java.io.IOException) { false }
                    catch (_: SecurityException) { false }
                }
                snackbar.showSnackbar(if (success) exportedMessage else exportErrorMessage)
            }
        }
    }
    LaunchedEffect(savedId, savedMessage) {
        if (savedId != null) {
            selectedId = null
            screen = "home"
            snackbar.showSnackbar(savedMessage)
            // Consuming earlier changes this effect's key and cancels the snackbar.
            model.consumeSaved()
        }
    }
    LaunchedEffect(error, errorMessage) {
        if (error) {
            snackbar.showSnackbar(errorMessage)
            model.clearError()
        }
    }
    fun goBack() {
        if (screen == "backup") { if (!backupModel.state.value.busy) { backupModel.cancel(); screen = "settings" }; return }
        if (!saving) {
            if (showAnalysis) showAnalysis = false
            else if (screen == "ai_settings" || screen == "reminders") screen = "settings"
            else { selectedId = null; screen = "home" }
        }
    }
    BackHandler(enabled = selectedId != null || screen != "home", onBack = ::goBack)
    val keyboardVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFA5D6A7), background = Color(0xFF121A15), surface = Color(0xFF18221B),
    ) else lightColorScheme(
        primary = Color(0xFF356A44), background = Color(0xFFF7FAF4), surface = Color(0xFFF7FAF4),
        secondaryContainer = Color(0xFFE4F2DF),
    )
    MaterialTheme(colorScheme = colors) {
        Scaffold(
            topBar = {
                TopAppBar(title = { Text(stringResource(if (screen == "capture") R.string.capture else R.string.app_name)) },
                    navigationIcon = {
                        if (selectedId != null || screen in listOf("capture", "ai_settings", "audio", "review", "backup", "reminders")) {
                            TextButton(enabled = !saving && !(screen == "backup" && backupState.busy), onClick = ::goBack) {
                                Text(stringResource(R.string.back))
                            }
                        }
                    })
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (screen in listOf("home", "memory", "settings") && selectedId == null && !keyboardVisible) {
                    NavigationBar {
                        listOf("home" to R.string.home, "memory" to R.string.memory, "settings" to R.string.settings)
                            .forEach { (route, label) ->
                                NavigationBarItem(selected = screen == route,
                                    onClick = { screen = route },
                                    icon = { Text(when (route) { "home" -> "⌂"; "memory" -> "☘"; else -> "⚙" }) },
                                    label = { Text(stringResource(label)) })
                            }
                    }
                }
            },
        ) { padding ->
            val contentModifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()
            when {
                selected != null && showAnalysis -> CaptureAnalysisScreen(app, selected, { showAnalysis = false }, contentModifier)
                screen == "reminders" -> com.nikodindon.memopousse.reminders.ReminderScreen(reminderModel, { screen = "settings" }, contentModifier, app.reminderDelivery)
                screen == "backup" -> BackupScreen(backupModel, { screen = "settings" }, contentModifier)
                screen == "review" -> ReviewArea(reviewModel, notes, { id -> selectedId = id; showAnalysis = false; screen = "memory" }, contentModifier,daily=dailyModel)
                screen == "audio" -> AudioScreen(app, locale, audioFocus, { id -> selectedId = id; showAnalysis = false; screen = "memory" }, contentModifier)
                screen == "ai_settings" -> AiSettingsScreen(app, contentModifier)
                selected != null -> {
                    LazyColumn(modifier = contentModifier, contentPadding = PaddingValues(24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        item { Text(stringResource(R.string.original), style = MaterialTheme.typography.headlineSmall) }
                        item { Text(dateLabel(selected), style = MaterialTheme.typography.labelLarge) }
                        item { Text(selected.originalText, style = MaterialTheme.typography.bodyLarge) }
                        if (audios.any { it.captureId == selected.id && it.state == "APPROVED" }) item {
                            OutlinedButton(onClick = { audioFocus = selected.id; selectedId = null; screen = "audio" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_source)) }
                        }
                        item { OutlinedButton(onClick = {
                            reviewModel.beginEditor(selected.id); selectedId = null; screen = "review"
                        }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.review_create)) } }
                        val canAnalyse = selected.syncState == "SYNCED" && selected.serverUrl == server?.url && server?.enabled == true
                        item { OutlinedButton(enabled = canAnalyse, onClick = { showAnalysis = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.ai_results_title))
                        } }
                        if (!canAnalyse) item { Text(stringResource(R.string.ai_requires_sync)) }
                        item { OutlinedButton(onClick = { confirmDelete = true }) { Text(stringResource(R.string.delete)) } }
                    }
                }
                screen == "capture" -> {
                    LazyColumn(modifier = contentModifier, contentPadding = PaddingValues(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        item { OutlinedButton(onClick = { audioFocus = null; screen = "audio" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_title)) } }
                        item { Text(stringResource(R.string.capture_help), style = MaterialTheme.typography.bodyLarge) }
                        item {
                            OutlinedTextField(value = draft, onValueChange = model::updateDraft,
                                modifier = Modifier.fillMaxWidth(), enabled = !saving,
                                label = { Text(stringResource(R.string.capture_hint)) }, minLines = 7,
                                isError = draft.length > CaptureRules.MAX_LENGTH,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                supportingText = { Text(stringResource(if (draft.length > CaptureRules.MAX_LENGTH) R.string.too_long else R.string.length, draft.length)) })
                        }
                        item {
                            Button(onClick = { model.save(locale) }, enabled = CaptureRules.isValid(draft) && !saving,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                                Text(stringResource(if (saving) R.string.saving else R.string.save))
                            }
                        }
                        item { Text(stringResource(R.string.local_only), style = MaterialTheme.typography.labelMedium) }
                    }
                }
                screen == "settings" -> {
                    LazyColumn(modifier = contentModifier, contentPadding = PaddingValues(24.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        item { Text(stringResource(R.string.privacy_title), style = MaterialTheme.typography.headlineSmall) }
                        item { Text(stringResource(R.string.privacy_help)) }
                        item { OutlinedButton(enabled = !loading && !loadFailed, onClick = { export.launch("memopousse-export.json") }) { Text(stringResource(R.string.export)) } }
                        item { OutlinedButton(onClick = { screen = "backup" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.backup_title)) } }
                        item { OutlinedButton(onClick = { screen = "reminders" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.reminder_title)) } }
                        item { ServerSettings(app) }
                        item { OutlinedButton(enabled = server?.enabled == true, onClick = { screen = "ai_settings" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.ai_settings_title))
                        } }
                        if (server?.enabled != true) item { Text(stringResource(R.string.ai_requires_server)) }
                        item { Text(stringResource(R.string.roadmap_title), style = MaterialTheme.typography.titleLarge) }
                        item { Text(stringResource(R.string.roadmap_help)) }
                    }
                }
                else -> {
                    val visible = if (screen == "home") notes.take(10) else notes.filter {
                        it.originalText.contains(search, ignoreCase = true)
                    }
                    LazyColumn(modifier = contentModifier, contentPadding = PaddingValues(24.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        if (screen == "home") {
                            item {
                                Text(stringResource(R.string.tagline), style = MaterialTheme.typography.headlineMedium)
                                Spacer(Modifier.height(8.dp))
                                Text(stringResource(R.string.offline))
                            }
                            item { Button(onClick = { screen = "capture" }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) { Text(stringResource(R.string.add)) } }
                            item { OutlinedButton(onClick = { audioFocus = null; screen = "audio" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.audio_title)) } }
                            item { OutlinedButton(onClick = { reviewModel.daily(); screen = "review" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.daily_title)) } }
                            item { Text(stringResource(R.string.recent), style = MaterialTheme.typography.titleLarge) }
                        } else {
                            item { OutlinedButton(onClick = { reviewModel.list(); screen = "review" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.review_cards)) } }
                            item { OutlinedTextField(value = search, onValueChange = { search = it },
                                modifier = Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.search)) }, singleLine = true) }
                        }
                        if (loading) {
                            item { CircularProgressIndicator() }
                        } else if (loadFailed) {
                            item { Text(stringResource(R.string.load_error)) }
                        } else if (notes.isEmpty()) {
                            item {
                                Text(stringResource(R.string.empty_title), style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.empty_help))
                            }
                        } else if (visible.isEmpty()) {
                            item { Text(stringResource(R.string.no_results)) }
                        }
                        items(visible, key = { it.id }) { note ->
                            Card(onClick = { selectedId = note.id; showAnalysis = false }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(note.originalText, maxLines = 4, overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyLarge)
                                    Text(dateLabel(note), style = MaterialTheme.typography.labelSmall)
                                    if (screen == "memory") Text(stringResource(when {
                                        note.syncState == "LOCAL_ONLY" -> R.string.sync_local
                                        note.syncState == "SYNCED" && note.serverUrl != server?.url -> R.string.sync_done_other
                                        note.syncState == "SYNCED" -> R.string.sync_done
                                        note.serverUrl != server?.url -> R.string.sync_other
                                        note.syncState in listOf("AUTH_REQUIRED", "CONFLICT", "ERROR") -> R.string.sync_action
                                        else -> R.string.sync_pending
                                    }), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (!loading && !loadFailed) {
                            item { Text(pluralStringResource(R.plurals.count, notes.size, notes.size), style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                }
            }
        }
        if (confirmDelete && selected != null) {
            AlertDialog(onDismissRequest = { confirmDelete = false },
                title = { Text(stringResource(R.string.delete_title)) },
                text = { Text(stringResource(R.string.delete_help)) },
                confirmButton = { TextButton(onClick = {
                    model.delete(selected.id) { selectedId = null }
                    confirmDelete = false
                }) { Text(stringResource(R.string.delete)) } },
                dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.cancel)) } })
        }
    }
}

@Composable
private fun dateLabel(note: RawCapture): String = stringResource(
    R.string.source_date, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.createdAt)),
)
