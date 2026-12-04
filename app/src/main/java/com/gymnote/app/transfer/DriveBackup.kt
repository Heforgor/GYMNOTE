package com.gymnote.app.transfer

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.gymnote.app.ui.gymString
import com.gymnote.app.R
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.preferences.PrefAction
import com.gymnote.app.preferences.PrefToggle
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.Options
import com.gymnote.app.training.rememberWrite
import com.gymnote.app.ui.DeviceNotice
import com.gymnote.app.ui.LocalOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.file"
internal const val DRIVE_FOLDER = "_device:driveFolder"

@Composable
internal fun DriveBackup(
    db: GymDatabase, disabled: Boolean, openRestore: (Snapshot) -> Unit, status: (String) -> Unit
) {
    val context = LocalContext.current
    val options = LocalOptions.current
    val write = rememberWrite()
    val auth = remember(context) { Identity.getAuthorizationClient(context) }
    val backup = remember(context, db) { BackupStore(context, db) }
    var client by remember { mutableStateOf<DriveFiles?>(null) }
    var files by remember { mutableStateOf<List<DriveFile>>(emptyList()) }
    var chooseFile by remember { mutableStateOf(false) }
    var upload by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun authorized(result: AuthorizationResult) {
        client = result.accessToken?.takeIf(String::isNotBlank)?.let(::DriveFiles)
        require(client != null && DRIVE_SCOPE in result.grantedScopes) {
            "Google Drive 백업 권한이 필요합니다."
        }
        status("이 세션에서 Google Drive가 연결되었습니다.")
    }
    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { response ->
        if (response.resultCode == Activity.RESULT_OK) write {
            authorized(auth.getAuthorizationResultFromIntent(response.data))
        } else {
            client = null
            status("Google Drive 연결을 취소했습니다.")
        }
    }
    if (client == null) PrefAction(gymString(R.string.drive_connect), "", if (disabled || busy) null else { {
        write {
            busy = true
            try {
                val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE))).build()
                val result = auth.authorize(request).resultAwait()
                val pending = result.pendingIntent
                if (pending != null) consent.launch(IntentSenderRequest.Builder(pending.intentSender).build()) else authorized(result)
            } finally { busy = false }
        }
    } }) else {
        PrefAction(gymString(R.string.backup_to_drive_folder), "", if (disabled || busy) null else { { upload = true } })
        PrefAction(gymString(R.string.drive_archive_history), "", if (disabled || busy) null else { {
            write {
                busy = true
                try { files = requireNotNull(client).listBackups(); chooseFile = true }
                finally { busy = false }
            }
        } })
        PrefAction(gymString(R.string.drive_disconnect), "", if (busy) null else { { client = null; files = emptyList() } })
    }
    if (!options[DRIVE_FOLDER].isNullOrBlank()) {
        PrefToggle(gymString(R.string.drive_auto), options["_device:driveAuto"] == "true") { enabled ->
            write { db.dao().save(Setting("_device:driveAuto", enabled.toString())) }
        }
        if (options["_device:driveAuto"] == "true") PrefToggle(gymString(R.string.wifi_only), options["_device:driveWifiOnly"] != "false") { enabled ->
            write { db.dao().save(Setting("_device:driveWifiOnly", enabled.toString())) }
        }
    }
    options["_device:driveResult"]?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    if (upload) Confirm(gymString(R.string.backup_to_drive), "운동·신체 기록과 사진, 사용자 음성이 포함된 ZIP을 Drive의 GYMNOTE 폴더에 저장하시겠습니까?",
        { upload = false }, {
            upload = false
            write {
                val destination = requireNotNull(client)
                busy = true
                val temp = File.createTempFile("gym-drive-", ".zip", context.cacheDir)
                try {
                    backup.create(temp)
                    val folder = destination.upload(temp)
                    if (db.dao().setting(DRIVE_FOLDER) != folder) {
                        db.dao().save(Setting("_device:driveAuto", "false"))
                        db.dao().save(Setting(DRIVE_FOLDER, folder))
                    }
                    status("Google Drive에 백업을 저장하고 체크섬을 확인했습니다.")
                } finally { temp.delete(); busy = false }
            }
        }, "Drive에 저장")
    if (chooseFile) Options(gymString(R.string.drive_backup), { if (!busy) chooseFile = false }) {
        if (files.isEmpty()) Text(gymString(R.string.no_drive_backups), Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall)
        files.forEach { item -> PrefAction(item.name, "${item.size / 1024} KB", if (busy) null else { {
            write {
                val source = requireNotNull(client)
                busy = true
                val temp = File.createTempFile("gym-drive-restore-", ".zip", context.cacheDir)
                try {
                    source.download(item, temp)
                    openRestore(backup.inspect(temp))
                    chooseFile = false
                } finally { temp.delete(); busy = false }
            }
        } }) }
    }
}

private suspend fun <T> Task<T>.resultAwait(): T = suspendCancellableCoroutine { result ->
    addOnSuccessListener { if (result.isActive) result.resume(it) }
    addOnFailureListener { if (result.isActive) result.resumeWithException(it) }
    addOnCanceledListener { result.cancel() }
}

private data class DriveFile(val id: String, val name: String, val size: Long, val md5: String)

private class DriveFiles(private val token: String, private val network: Network? = null) {
    private val endpoint = "https://www.googleapis.com/drive/v3"
    private val uploadEndpoint = "https://www.googleapis.com/upload/drive/v3"
    private val folderQuery = "trashed = false and mimeType = 'application/vnd.google-apps.folder' and " +
        "appProperties has { key='gymnote-kind' and value='backup-root' }"

    suspend fun listBackups(): List<DriveFile> = withContext(Dispatchers.IO) {
        root()?.let(::backups).orEmpty()
    }

    suspend fun upload(file: File, expectedFolder: String? = null): String = withContext(Dispatchers.IO) {
        val roots = roots()
        val folder = if (expectedFolder != null) {
            check(expectedFolder in roots) { "계정 또는 Drive 폴더가 변경되었습니다. 다시 연결하세요." }
            expectedFolder
        } else roots.firstOrNull() ?: json("POST", "$endpoint/files?fields=id", JSONObject()
            .put("name", "GYMNOTE").put("mimeType", "application/vnd.google-apps.folder")
            .put("appProperties", JSONObject().put("gymnote-kind", "backup-root"))).getString("id")
        require(folder.matches(Regex("[A-Za-z0-9_-]+")))
        val name = "GYMNOTE-${java.time.Instant.now().toString().replace(':', '-')}-${UUID.randomUUID().toString().take(8)}.zip"
        val metadata = JSONObject().put("name", name).put("mimeType", "application/zip")
            .put("parents", org.json.JSONArray(listOf(folder)))
            .put("appProperties", JSONObject().put("gymnote-kind", "pending"))
        val boundary = "gymnote-${UUID.randomUUID()}"
        val header = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$metadata\r\n" +
            "--$boundary\r\nContent-Type: application/zip\r\n\r\n"
        val end = "\r\n--$boundary--\r\n".toByteArray()
        val prefix = header.toByteArray()
        val connection = open("POST", "$uploadEndpoint/files?uploadType=multipart&fields=id,size,md5Checksum")
        try {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "multipart/related; boundary=$boundary")
            connection.setFixedLengthStreamingMode(prefix.size + file.length() + end.size)
            connection.outputStream.buffered().use { output ->
                output.write(prefix)
                file.inputStream().use { ArchiveFiles.copy(it, output, ArchiveFiles.MAX_BYTES) }
                output.write(end)
            }
            val response = response(connection)
            require(response.optLong("size") == file.length() && response.optString("md5Checksum") == md5(file)) {
                "Google Drive에서 파일 체크섬을 확인할 수 없습니다."
            }
            json("PATCH", "$endpoint/files/${encodedId(response.getString("id"))}",
                JSONObject().put("appProperties", JSONObject().put("gymnote-kind", "backup")))
        } finally { connection.disconnect() }
        val older = backups(folder).drop(10)
        for (entry in older) runCatching {
            json("PATCH", "$endpoint/files/${encodedId(entry.id)}", JSONObject().put("trashed", true))
        }
        folder
    }

    suspend fun download(file: DriveFile, destination: File) = withContext(Dispatchers.IO) {
        require(file.size in 1..ArchiveFiles.MAX_BYTES)
        val connection = open("GET", "$endpoint/files/${encodedId(file.id)}?alt=media")
        try {
            checkCode(connection)
            connection.inputStream.use { input -> destination.outputStream().use { ArchiveFiles.copy(input, it, ArchiveFiles.MAX_BYTES) } }
            require(destination.length() == file.size && md5(destination) == file.md5) { "Drive 백업의 체크섬이 일치하지 않습니다." }
        } finally { connection.disconnect() }
    }

    private fun roots(): List<String> {
        val result = json("GET", "$endpoint/files?q=${Uri.encode(folderQuery)}&fields=files(id)&pageSize=50").getJSONArray("files")
        return List(result.length()) { result.getJSONObject(it).getString("id") }
    }

    private fun root(): String? = roots().firstOrNull()

    private fun backups(folder: String): List<DriveFile> {
        require(folder.matches(Regex("[A-Za-z0-9_-]+")))
        val query = "trashed = false and '$folder' in parents and appProperties has { key='gymnote-kind' and value='backup' }"
        val parameters = "q=${Uri.encode(query)}&orderBy=createdTime%20desc&pageSize=100&fields=files(id,name,size,md5Checksum)"
        val array = json("GET", "$endpoint/files?$parameters").getJSONArray("files")
        return List(array.length()) { array.getJSONObject(it) }.mapNotNull {
            val checksum = it.optString("md5Checksum")
            val size = it.optLong("size")
            if (checksum.length != 32 || size !in 1..ArchiveFiles.MAX_BYTES) null
            else DriveFile(it.getString("id"), it.getString("name"), size, checksum)
        }
    }
    private fun json(method: String, location: String, body: JSONObject? = null): JSONObject {
        val connection = open(method, location)
        try {
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                connection.outputStream.writer().use { it.write(body.toString()) }
            }
            return response(connection)
        } finally { connection.disconnect() }
    }

    private fun response(connection: HttpURLConnection): JSONObject {
        checkCode(connection)
        return connection.inputStream.bufferedReader().use { reader ->
            val output = StringBuilder()
            val chunk = CharArray(2048)
            while (true) {
                val size = reader.read(chunk)
                if (size == -1) break
                require(output.length + size <= 1024 * 1024)
                output.append(chunk, 0, size)
            }
            JSONObject(output.toString())
        }
    }

    private fun open(method: String, location: String): HttpURLConnection {
        val url = URL(location)
        val connection = if (network == null) url.openConnection() else network.openConnection(url)
        return (connection as HttpURLConnection).apply {
            requestMethod = method
            instanceFollowRedirects = false
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("Authorization", "Bearer $token")
        }
    }

    private fun checkCode(connection: HttpURLConnection) {
        val code = connection.responseCode
        check(code in 200..299) {
            when (code) {
                401, 403 -> "Google Drive에 다시 연결하거나 OAuth 설정을 확인하세요."
                429 -> "Google Drive가 요청을 제한했습니다. 잠시 후 재시도하세요."
                else -> "Google Drive 요청에 실패했습니다 (HTTP $code)."
            }
        }
    }

    private fun encodedId(id: String): String {
        require(id.matches(Regex("[A-Za-z0-9_-]+")))
        return id
    }

    private fun md5(file: File): String {
        val digest = MessageDigest.getInstance("MD5")
        file.inputStream().use { input ->
            val buffer = ByteArray(32768)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

class DriveBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = GymDatabase.open(applicationContext)
        val dao = db.dao()
        val folder = dao.setting(DRIVE_FOLDER)?.takeIf { it.isNotBlank() && dao.setting("_device:driveAuto") == "true" }
            ?: return Result.success()
        suspend fun report(message: String, successful: Boolean, notify: Boolean = true) {
            dao.save(Setting("_device:driveResult", message))
            if (notify) DeviceNotice.DRIVE_BACKUP.postBackup(applicationContext, dao, message, successful)
        }

        val wifi = if (dao.setting("_device:driveWifiOnly") != "false") {
            val connections = applicationContext.getSystemService(ConnectivityManager::class.java)
            val scheduled = if (Build.VERSION.SDK_INT >= 28) network else null
            sequenceOf(scheduled, connections.activeNetwork).filterNotNull().firstOrNull {
                connections.getNetworkCapabilities(it)?.usesWifi() == true
            } ?: return Result.retry()
        } else null
        return try {
            val request = AuthorizationRequest.builder().setRequestedScopes(listOf(Scope(DRIVE_SCOPE))).build()
            val approval = Identity.getAuthorizationClient(applicationContext).authorize(request).resultAwait()
            if (approval.pendingIntent != null || DRIVE_SCOPE !in approval.grantedScopes || approval.accessToken.isNullOrBlank()) {
                report("Drive 자동 백업을 계속하려면 다시 연결하세요.", successful = false)
                return Result.failure()
            }
            val file = File.createTempFile("gym-drive-worker-", ".zip", applicationContext.cacheDir)
            try {
                BackupStore(applicationContext, db).create(file)
                DriveFiles(requireNotNull(approval.accessToken), wifi).upload(file, folder)
            } finally { file.delete() }
            report("Drive 자동 백업 성공", successful = true)
            Result.success()
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) {
            val retry = runAttemptCount < 3
            report("Drive 자동 백업 실패. 네트워크 또는 권한을 확인하세요.", successful = false, notify = !retry)
            if (retry) Result.retry() else Result.failure()
        }
    }
}

private fun NetworkCapabilities.usesWifi() =
    hasTransport(NetworkCapabilities.TRANSPORT_WIFI) && hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
