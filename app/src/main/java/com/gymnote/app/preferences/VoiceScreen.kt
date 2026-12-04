package com.gymnote.app.preferences

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.EditText
import com.gymnote.app.training.Options
import com.gymnote.app.training.rememberWrite
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

private val soundNames = mapOf("beep" to "전자음", "bell" to "복싱벨", "whistle" to "휘슬", "spoken" to "기본 음성", "silent" to "무음")

@Composable
internal fun VoiceScreen(db: GymDatabase) {
    val context = LocalContext.current
    val options = LocalOptions.current
    val write = rememberWrite()
    val dao = db.dao()
    val voices = options.filterKeys { it.startsWith("voice:") }.mapKeys { it.key.removePrefix("voice:") }.filterValues { it.isNotBlank() }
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
            val path = withContext(Dispatchers.IO) {
                val extension = when (context.contentResolver.getType(uri)) {
                    "audio/mpeg", "audio/mp3" -> "mp3"
                    "audio/wav", "audio/x-wav", "audio/wave" -> "wav"
                    "audio/mp4", "audio/x-m4a" -> "m4a"
                    else -> error("MP3, WAV, M4A 파일을 선택하세요.")
                }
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
                    destination.name
                } catch (e: Exception) { destination.delete(); throw e }
            }
            dao.save(Setting("voice:$path", "가져온 음성"))
        }
    }
    val liveRecorder by rememberUpdatedState(recorder)
    val liveFile by rememberUpdatedState(recording)
    DisposableEffect(Unit) { onDispose {
        liveRecorder?.release()
        liveFile?.delete()
    } }
    val soundOptions = soundNames + voices
    val alarm = options["endVoice"] ?: "beep"
    val countdown = options["countVoice"] ?: "spoken"
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        PrefAction(gymString(R.string.end_sound), soundOptions[alarm] ?: "전자음") { chooser = "endVoice" }
        PrefAction(gymString(R.string.countdown), soundOptions[countdown] ?: "기본 음성") { chooser = "countVoice" }
        val volume = options["voiceVolume"]?.toFloatOrNull()?.coerceIn(0f, 1f) ?: .7f
        var drag by remember(volume) { mutableFloatStateOf(volume) }
        Text("음량 ${(drag * 100).toInt()}%")
        Slider(drag, { drag = it }, onValueChangeFinished = { write { dao.save(Setting("voiceVolume", drag.toString())) } })
        PrefToggle(gymString(R.string.duck_music), options["duckAudio"] != "false", { write { dao.save(Setting("duckAudio", it.toString())) } })
        TextButton(onClick = { write { RestAudio.play(context, alarm, volume, false, null, true) } }) { Text(gymString(R.string.preview_sound)) }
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
        if (voices.isNotEmpty()) Text(gymString(R.string.voice), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleMedium)
        voices.forEach { (file, name) ->
            Text(name, Modifier.padding(top = 4.dp))
            Row {
                TextButton(onClick = { write { RestAudio.play(context, file, volume, false, null, true) } }) { Text(gymString(R.string.preview_audio)) }
                TextButton(onClick = { rename = file }) { Text(gymString(R.string.rename_audio)) }
                TextButton(onClick = { delete = file }) { Text(gymString(R.string.delete)) }
            }
        }
    }
    if (chooser.isNotBlank()) Options(if (chooser == "endVoice") "종료음" else "카운트다운 음성", { chooser = "" }) {
        soundOptions.forEach { (value, label) ->
            PrefAction(label, "") { val key = chooser; chooser = ""; write { dao.save(Setting(key, value)) } }
        }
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
            dao.save(Setting("voice:$file", ""))
            if (alarm == file) dao.save(Setting("endVoice", "beep"))
            if (countdown == file) dao.save(Setting("countVoice", "spoken"))
            withContext(Dispatchers.IO) { RestAudio.asset(context, file)?.delete() }
            delete = null
        }
    }, "삭제") }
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
