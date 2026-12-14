package com.gymnote.app.preferences

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.provider.OpenableColumns
import androidx.room.withTransaction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.MenuPage
import com.gymnote.app.ui.MenuCard
import com.gymnote.app.ui.MenuAction
import com.gymnote.app.ui.MenuIcon
import com.gymnote.app.ui.GymMotion
import com.gymnote.app.ui.GymDesign
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.EditText
import com.gymnote.app.metrics.DetailChoices
import com.gymnote.app.metrics.SimpleChoiceRows
import com.gymnote.app.training.EntryOptionSheet
import com.gymnote.app.training.rememberWrite
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume


@Composable
internal fun VoiceScreen(db: GymDatabase) {
    val context = LocalContext.current
    val options = LocalOptions.current
    val write = rememberWrite()
    val dao = db.dao()
    val voices = remember(options) { registeredVoices(options) }
    var chooser by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf(false) }
    var delete by remember { mutableStateOf<String?>(null) }
    var rename by remember { mutableStateOf<String?>(null) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var recording by remember { mutableStateOf<File?>(null) }
    fun start() = write {
        val output = voiceFile(context, "m4a")
        val active = newRecorder(context)
        try {
            active.setAudioSource(MediaRecorder.AudioSource.MIC)
            active.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            active.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            active.setMaxDuration(120_000)
            active.setOutputFile(output.absolutePath)
            active.prepare()
            active.start()
            recorder = active
            recording = output
        } catch (failure: Exception) {
            active.release()
            output.delete()
            throw failure
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it) start() }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) write {
            val (path, name) = withContext(Dispatchers.IO) {
                val extension = when (context.contentResolver.getType(uri)) {
                    "audio/mpeg", "audio/mp3" -> "mp3"
                    "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
                    "audio/mp4", "audio/x-m4a" -> "m4a"
                    else -> error("MP3, WAV, M4A 파일을 선택하세요.")
                }
                val name = runCatching {
                    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    }
                }.getOrNull()?.trim()?.takeIf { it.isNotBlank() } ?: "가져온 음성"
                val destination = voiceFile(context, extension)
                try {
                    requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        destination.outputStream().use { output ->
                            val buffer = ByteArray(8192)
                            var bytes = 0
                            while (true) {
                                val count = input.read(buffer)
                                if (count == -1) break
                                bytes += count
                                require(bytes <= 20 * 1024 * 1024) { "음성 파일은 20MB까지 가져올 수 있습니다." }
                                output.write(buffer, 0, count)
                            }
                            require(bytes > 0) { "빈 음성 파일입니다." }
                        }
                    }
                    destination.name to name
                } catch (e: Exception) { destination.delete(); throw e }
            }
            try {
                dao.save(Setting("voice:$path", name))
            } catch (failure: Exception) {
                withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
                    RestAudio.asset(context, path)?.delete()
                }
                throw failure
            }
        }
    }
    val liveRecorder by rememberUpdatedState(recorder)
    val liveFile by rememberUpdatedState(recording)
    DisposableEffect(Unit) { onDispose {
        liveRecorder?.release()
        liveFile?.delete()
    } }
    val soundOptions = linkedMapOf(
        "classic" to gymString(R.string.rest_alarm_classic),
        "midnight" to gymString(R.string.rest_alarm_midnight),
        "double_boxing" to gymString(R.string.rest_alarm_double_boxing),
        "silent" to gymString(R.string.count_voice_silent),
    )
    val storedAlarm = options["endVoice"]
    val alarm = registeredEndOption(storedAlarm, voices[storedAlarm])
    LaunchedEffect(storedAlarm) {
        if (storedAlarm in listOf("beep", "bell", "whistle", "spoken")) dao.save(Setting("endVoice", alarm))
    }
    val countdown = CountdownVoice.from(options["countVoice"], options["count3"] != "false")
    val countdownLabels = listOf(gymString(R.string.count_voice_ko), gymString(R.string.count_voice_en),
        gymString(R.string.count_voice_ja), "Deep Voice", gymString(R.string.count_voice_silent))
    val deep = countdown == CountdownVoice.Deep
    val deepStart = CountdownVoice.deepStart(options["deepCountStart"])
    val missingVoice = gymString(R.string.count_voice_unavailable)
    val volume = options["voiceVolume"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f
    var drag by remember(volume) { mutableFloatStateOf(volume) }
    val gain = voiceGainPercent(options[VOICE_GAIN_SETTING])
    var gainDrag by remember(gain) { mutableFloatStateOf(gain.toFloat()) }
    val previewScope = rememberCoroutineScope()
    val previewLock = remember { Mutex() }
    var previewJob by remember { mutableStateOf<Job?>(null) }
    fun preview(value: String, language: CountdownVoice? = null, start: Int = deepStart) {
        previewJob?.cancel()
        if (value == "silent") return
        val previewGain = gainDrag.toInt()
        previewJob = previewScope.launch {
            previewLock.withLock {
                try {
                    val duck = options["duckAudio"] != "false"
                    RestAudio.preview {
                        if (language == null) {
                            RestAudio.play(context, value, drag, duck, preview = true, gainPercent = previewGain)
                        } else if (language == CountdownVoice.Deep) {
                            RestAudio.deepCountdown(context, start, drag, duck, gainPercent = previewGain)
                        } else if (!RestAudio.countdown(context, language, drag, duck, gainPercent = previewGain)) {
                            write { error(missingVoice) }
                        }
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (failure: Exception) {
                    write { throw failure }
                }
            }
        }
    }
    MenuPage {
        MenuCard(icon = "bell") {
            PrefAction(gymString(R.string.end_sound), voices[alarm] ?: soundOptions.getValue(alarm)) { chooser = "endVoice" }
            PrefAction(gymString(R.string.countdown), countdownLabels[countdown.ordinal]) { chooser = "countVoice" }
            AnimatedVisibility(deep) {
                DeepStartChoices(deepStart) { seconds ->
                    write { dao.save(Setting("deepCountStart", seconds.toString())) }
                    preview(CountdownVoice.Deep.key, CountdownVoice.Deep, seconds)
                }
            }
            Column(Modifier.padding(horizontal = GymDesign.menuInset)) {
                Text("음량 ${(drag * 100).toInt()}%")
                Slider(drag, { drag = it }, onValueChangeFinished = {
                    write { dao.save(Setting("voiceVolume", drag.toString())) }
                })
                Text(gymString(R.string.voice_gain_percent, gainDrag.toInt()))
                Slider(gainDrag, { gainDrag = voiceGainPercent(it.toInt()).toFloat() },
                    valueRange = 100f..200f, steps = 9,
                    colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
                    onValueChangeFinished = {
                        val percent = gainDrag.toInt()
                        write { dao.save(Setting(VOICE_GAIN_SETTING, percent.toString())) }
                    })
                Text(gymString(R.string.voice_gain_description), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PrefToggle(gymString(R.string.duck_music), options["duckAudio"] != "false") {
                write { dao.save(Setting("duckAudio", it.toString())) }
            }
            TextButton(onClick = { preview(alarm) }) {
                Text(gymString(R.string.preview_sound))
            }
        }
        MenuCard(icon = "note") {
            PrefAction(gymString(R.string.import_audio), "MP3 · WAV · M4A") { open.launch(arrayOf("audio/*")) }
            PrefAction(gymString(R.string.generate_voice), "오프라인 TTS") { text = true }
            PrefAction(if (recorder == null) "녹음 시작" else "녹음 마치기", "") {
                val active = recorder
                if (active == null) {
                    if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) start()
                    else permission.launch(Manifest.permission.RECORD_AUDIO)
                } else write {
                    val file = requireNotNull(recording)
                    recorder = null
                    recording = null
                    try {
                        active.stop()
                        dao.save(Setting("voice:${file.name}", "녹음 음성"))
                    } catch (e: Exception) { file.delete(); error("녹음을 저장할 수 없습니다.") }
                    finally { active.release() }
                }
            }
        }
        if (voices.isNotEmpty()) MenuCard(gymString(R.string.voice), icon = "note") {
            voices.forEach { (file, name) ->
                Text(name, Modifier.padding(horizontal = GymDesign.menuInset, vertical = GymDesign.menuTitleGap))
                Row {
                    TextButton(onClick = { preview(file) }) {
                        Text(gymString(R.string.preview_audio))
                    }
                    TextButton(onClick = { rename = file }) { Text(gymString(R.string.rename_audio)) }
                    TextButton(onClick = { delete = file }) { Text(gymString(R.string.delete)) }
                }
            }
        }
    }
    fun selectAlarm(value: String) {
        chooser = ""
        write {
            db.withTransaction {
                if (!isVoiceAssetName(value) || !dao.setting("voice:$value").isNullOrBlank()) {
                    dao.save(Setting("endVoice", value))
                }
            }
        }
        preview(value)
    }
    val choosingAlarm = chooser == "endVoice"
    EntryOptionSheet(gymString(R.string.end_sound), { chooser = "" }, visible = choosingAlarm) {
        val builtIns = soundOptions.keys.toList()
        SimpleChoiceRows(soundOptions.values.toList(), builtIns.indexOf(alarm), highlightSelectedLabel = true,
            visible = choosingAlarm) { selectAlarm(builtIns[it]) }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(gymString(R.string.voice), Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        val files = voices.keys.toList()
        SimpleChoiceRows(voices.values.toList(), files.indexOf(alarm), highlightSelectedLabel = true,
            visible = choosingAlarm, trailing = { index ->
                val label = gymString(R.string.delete_audio)
                IconButton(onClick = { delete = files[index] }, enabled = choosingAlarm) {
                    MenuIcon("trash", MaterialTheme.colorScheme.onSurfaceVariant,
                        Modifier.size(18.dp).semantics { contentDescription = label })
                }
            }) { selectAlarm(files[it]) }
    }
    DetailChoices(gymString(R.string.countdown), countdownLabels, countdown.ordinal,
        close = { chooser = "" }, highlightSelectedLabel = true, visible = chooser == "countVoice") { index ->
        val voice = CountdownVoice.entries[index]
        chooser = ""
        write { dao.save(Setting("countVoice", voice.key)) }
        preview(voice.key, voice)
    }
    if (text) EditText(gymString(R.string.tts_phrase), "", { text = false }) { sentence ->
        write {
            require(sentence.length <= 150) { "문장은 150자 이내로 입력하세요." }
            val destination = voiceFile(context, "wav")
            try {
                require(synthesize(context, sentence, destination)) { "기기에 오프라인 한국어 TTS 음성을 설치해 주세요." }
                dao.save(Setting("voice:${destination.name}", sentence.take(36)))
                text = false
            } catch (e: Exception) { destination.delete(); throw e }
        }
    }
    rename?.let { file -> EditText(gymString(R.string.audio_name), voices[file].orEmpty(), { rename = null }) { name ->
        write { dao.save(Setting("voice:$file", name)); rename = null }
    } }
    delete?.let { file -> Confirm(gymString(R.string.delete_audio), "선택한 음성을 삭제하시겠습니까?", { delete = null }, {
        write {
            db.withTransaction {
                dao.deleteVoiceSetting("voice:$file")
                if (dao.setting("endVoice") == file) dao.save(Setting("endVoice", "classic"))
            }
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) { RestAudio.asset(context, file)?.delete() }
            delete = null
        }
    }, "삭제") }
}

internal fun registeredVoices(options: Map<String, String>): Map<String, String> = options.mapNotNull { (key, value) ->
    val file = key.removePrefix("voice:")
    if (file != key && isVoiceAssetName(file) && value.isNotBlank()) file to value else null
}.toMap()

@Composable
private fun DeepStartChoices(current: Int, select: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(GymDesign.menuInset),
        verticalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
        Text(gymString(R.string.deep_count_start), fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(GymDesign.menuTitleGap)) {
            for (seconds in listOf(3, 5, 10)) {
                val selected = current == seconds
                val background by animateColorAsState(if (selected) colors.primary else colors.surfaceVariant,
                    tween(GymMotion.tab), label = "Countdown setting")
                val ink by animateColorAsState(if (selected) Color.Black else Color.White,
                    tween(GymMotion.tab), label = "Countdown text")
                Box(Modifier.weight(1f).heightIn(min = GymDesign.menuRowHeight)
                    .clip(RoundedCornerShape(GymDesign.menuTitleGap)).background(background)
                    .selectable(selected, role = Role.RadioButton) { select(seconds) }, contentAlignment = Alignment.Center) {
                    Text(gymString(R.string.duration_seconds, seconds.toString()), color = ink, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun newRecorder(context: Context) =
    if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

private fun voiceFile(context: Context, ext: String) = File(File(context.filesDir, "attachments").apply { mkdirs() }, "voice-${UUID.randomUUID()}.$ext")

internal suspend fun synthesize(context: Context, sentence: String, output: File): Boolean = withTimeout(8_000) {
    withContext(Dispatchers.Main.immediate) {
        var tts: TextToSpeech? = null
        try {
            val ready = suspendCancellableCoroutine { result ->
                tts = TextToSpeech(context) { status -> if (result.isActive) result.resume(status == TextToSpeech.SUCCESS) }
            }
            val engine = tts
            if (!ready || engine == null) return@withContext false
            val voice = engine.voices?.firstOrNull { it.locale.language == Locale.KOREAN.language && !it.isNetworkConnectionRequired &&
                "notInstalled" !in it.features }
            if (voice == null || engine.setVoice(voice) != TextToSpeech.SUCCESS) return@withContext false
            suspendCancellableCoroutine { result ->
                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) { if (result.isActive) result.resume(true) }
                    @Deprecated("Legacy callback")
                    override fun onError(utteranceId: String?) { if (result.isActive) result.resume(false) }
                })
                if (engine.synthesizeToFile(sentence, null, output, UUID.randomUUID().toString()) != TextToSpeech.SUCCESS && result.isActive) {
                    result.resume(false)
                }
            }
        } finally { tts?.shutdown() }
    }
}
