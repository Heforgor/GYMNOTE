package com.gymnote.app.transfer

import com.gymnote.app.ui.gymString
import com.gymnote.app.ui.gymResources
import com.gymnote.app.R
import androidx.compose.runtime.Composable
import androidx.annotation.StringRes
import android.content.Context
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.provider.DocumentsContract
import androidx.room.withTransaction
import androidx.work.*
import com.gymnote.app.data.GymDao
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.ui.DeviceNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

internal const val FOLDER_URI = "_device:backupFolder"
private const val DAILY = "gymnote-daily-backup"
private const val AFTER_WORKOUT = "gymnote-after-workout-backup"
private const val DRIVE_DAILY = "gymnote-drive-daily"
private const val DRIVE_AFTER_WORKOUT = "gymnote-drive-after-workout"
private val backupFilename = Regex("GYMNOTE-[0-9]{8}-[0-9]{6}-[0-9a-f]{8}\\.zip")

internal data class LocalArchive(val name: String, val uri: Uri)

internal class LocalBackup(private val context: Context, private val db: GymDatabase) {
    suspend fun output(uri: Uri) = withContext(Dispatchers.IO) {
        val file = File.createTempFile("gym-export-", ".zip", context.cacheDir)
        try {
            BackupStore(context, db).create(file)
            writeAndVerify(file, uri)
        } finally { file.delete() }
    }

    suspend fun inTree(tree: Uri): Uri = withContext(Dispatchers.IO) {
        require(DocumentsContract.isTreeUri(tree)) { "백업 폴더를 다시 선택하세요." }
        val date = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(java.time.LocalDateTime.now())
        val name = "GYMNOTE-$date-${UUID.randomUUID().toString().take(8)}.zip"
        val resolver = context.contentResolver
        val file = File.createTempFile("gym-backup-", ".zip", context.cacheDir)
        try {
            BackupStore(context, db).create(file)
            val directory = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val uri = requireNotNull(DocumentsContract.createDocument(resolver, directory, "application/zip", name))
            try { writeAndVerify(file, uri) }
            catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw e
            }
            prune(tree)
            uri
        } finally { file.delete() }
    }

    private fun writeAndVerify(file: File, uri: Uri) {
        val resolver = context.contentResolver
        file.inputStream().buffered().use { source ->
            requireNotNull(resolver.openOutputStream(uri, "wt")) { "선택한 파일에 쓸 수 없습니다." }
                .buffered().use { output -> ArchiveFiles.copy(source, output, ArchiveFiles.MAX_BYTES) }
        }
        val check = File.createTempFile("gym-readback-", ".zip", context.cacheDir)
        try {
            requireNotNull(resolver.openInputStream(uri)) { "저장한 백업을 검증할 수 없습니다." }.use { input ->
                check.outputStream().use { output -> ArchiveFiles.copy(input, output, ArchiveFiles.MAX_BYTES) }
            }
            require(ArchiveFiles.hash(file) == ArchiveFiles.hash(check)) { "저장한 백업이 원본과 일치하지 않습니다." }
        } finally { check.delete() }
    }

    suspend fun read(uri: Uri): Snapshot = withContext(Dispatchers.IO) {
        val file = File.createTempFile("gym-import-", ".zip", context.cacheDir)
        try {
            download(uri, file)
            BackupStore(context, db).inspect(file)
        } finally { file.delete() }
    }

    suspend fun history(tree: Uri): List<LocalArchive> = withContext(Dispatchers.IO) {
        require(DocumentsContract.isTreeUri(tree)) { "백업 폴더를 다시 선택하세요." }
        val resolver = context.contentResolver
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        resolver.query(children, arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME
        ), null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1).orEmpty()
                    if (backupFilename.matches(name)) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, cursor.getString(0))
                        add(LocalArchive(name, uri))
                    }
                }
            }
        }.orEmpty().sortedByDescending(LocalArchive::name)
    }

    private fun download(from: Uri, to: File) {
        requireNotNull(context.contentResolver.openInputStream(from)) { "백업 파일을 읽을 수 없습니다." }.use { input ->
            to.outputStream().use { output -> ArchiveFiles.copy(input, output, ArchiveFiles.MAX_BYTES) }
        }
    }

    private suspend fun prune(tree: Uri) {
        val resolver = context.contentResolver
        val candidates = history(tree)
        if (candidates.size <= 10) return
        var good = 0
        for ((_, uri) in candidates) {
            val file = File.createTempFile("gym-retention-", ".zip", context.cacheDir)
            try {
                val valid = try {
                    download(uri, file)
                    BackupStore(context, db).verify(file)
                    true
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    false
                }
                if (valid) good++
                if (valid && good > 10) runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            } finally { file.delete() }
        }
    }
}

internal object BackupSchedule {
    suspend fun observe(context: Context, db: GymDatabase) {
        val jobs = WorkManager.getInstance(context)
        val dao = db.dao()
        val keys = setOf(FOLDER_URI, DRIVE_FOLDER, "backupDaily", "backupAfterWorkout",
            "_device:lastScheduledFinish", "_device:driveAuto", "_device:driveWifiOnly")
        combine(dao.settings(), dao.latestFinished()) { settings, mostRecent ->
            settings.filter { it.key in keys }.associate { it.key to it.value } to mostRecent
        }.distinctUntilChanged().collect { (options, recent) ->
            val folder = options[FOLDER_URI].orEmpty()
            val configured = folder.isNotBlank()
            val drive = !options[DRIVE_FOLDER].isNullOrBlank() && options["_device:driveAuto"] == "true"
            val driveConstraints = driveBackupConstraints(options["_device:driveWifiOnly"] != "false")
            if (configured && options["backupDaily"] == "true") {
                val request = PeriodicWorkRequestBuilder<LocalBackupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()
                jobs.enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.KEEP, request)
            } else jobs.cancelUniqueWork(DAILY)
            if (drive && options["backupDaily"] == "true") {
                val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
                    .setConstraints(driveConstraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .build()
                jobs.enqueueUniquePeriodicWork(DRIVE_DAILY, ExistingPeriodicWorkPolicy.UPDATE, request)
            } else jobs.cancelUniqueWork(DRIVE_DAILY)
            val prior = options["_device:lastScheduledFinish"]?.toLongOrNull()
            if (recent != null && (prior == null || recent > prior)) {
                if (configured && options["backupAfterWorkout"] == "true") {
                    val request = OneTimeWorkRequestBuilder<LocalBackupWorker>()
                        .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                        .build()
                    jobs.enqueueUniqueWork(AFTER_WORKOUT, ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
                }
                if (drive && options["backupAfterWorkout"] == "true") {
                    val request = OneTimeWorkRequestBuilder<DriveBackupWorker>()
                        .setConstraints(driveConstraints)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                        .build()
                    jobs.enqueueUniqueWork(DRIVE_AFTER_WORKOUT, ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
                }
                dao.save(Setting("_device:lastScheduledFinish", recent.toString()))
            }
        }
    }
}

class LocalBackupWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val db = GymDatabase.open(applicationContext)
        val dao = db.dao()
        val folder = dao.setting(FOLDER_URI)?.takeIf(String::isNotBlank) ?: return Result.success()
        return try {
            LocalBackup(applicationContext, db).inTree(Uri.parse(folder))
            val status = BackupStatus.LocalSuccess
            db.withTransaction {
                dao.save(Setting("_device:backupResult", status.savedValue))
                dao.save(Setting("_device:lastBackup", System.currentTimeMillis().toString()))
            }
            DeviceNotice.LOCAL_BACKUP.postBackup(applicationContext, dao, status)
            Result.success()
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: SecurityException) {
            val status = BackupStatus.FolderExpired
            dao.save(Setting("_device:backupResult", status.savedValue))
            DeviceNotice.LOCAL_BACKUP.postBackup(applicationContext, dao, status)
            Result.failure()
        } catch (_: Exception) {
            val status = BackupStatus.LocalFailure
            dao.save(Setting("_device:backupResult", status.savedValue))
            if (runAttemptCount < 3) return Result.retry()
            DeviceNotice.LOCAL_BACKUP.postBackup(applicationContext, dao, status)
            Result.failure()
        }
    }
}

internal fun driveBackupConstraints(wifiOnly: Boolean): Constraints {
    val builder = Constraints.Builder().setRequiresStorageNotLow(true)
    if (wifiOnly) {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        builder.setRequiredNetworkRequest(request, NetworkType.CONNECTED)
    } else builder.setRequiredNetworkType(NetworkType.CONNECTED)
    return builder.build()
}

internal const val BACKUP_SUCCESS_NOTICE = "backupSuccessNotice"
internal const val BACKUP_FAILURE_NOTICE = "backupFailureNotice"

internal enum class BackupStatus(val savedValue: String, @StringRes val message: Int, val successful: Boolean = false) {
    LocalSuccess("백업 성공", R.string.notice_backup_ok, true),
    FolderExpired("폴더 권한이 만료되었습니다. 폴더를 다시 선택하세요.", R.string.notice_folder_expired),
    LocalFailure("백업 실패. 백업 폴더 또는 저장 공간을 확인하세요.", R.string.notice_backup_failed),
    DriveReconnect("Drive 자동 백업을 계속하려면 다시 연결하세요.", R.string.notice_drive_reconnect),
    DriveSuccess("Drive 자동 백업 성공", R.string.notice_drive_ok, true),
    DriveFailure("Drive 자동 백업 실패. 네트워크 또는 권한을 확인하세요.", R.string.notice_drive_failed);
}

@Composable
internal fun backupStatusLabel(saved: String): String =
    BackupStatus.entries.firstOrNull { it.savedValue == saved }?.let { gymString(it.message) } ?: saved

internal suspend fun DeviceNotice.postBackup(context: Context, dao: GymDao, status: BackupStatus) {
    val allowed = if (status.successful) dao.setting(BACKUP_SUCCESS_NOTICE) == "true"
    else dao.setting(BACKUP_FAILURE_NOTICE) != "false"
    if (allowed) {
        val resources = gymResources(context, dao.setting("language"))
        post(context, resources, resources.getString(status.message))
    }
}
