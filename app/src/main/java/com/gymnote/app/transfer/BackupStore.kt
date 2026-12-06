package com.gymnote.app.transfer

import android.content.Context
import android.database.Cursor
import androidx.room.Room
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.reconcileCatalogDuplicates
import com.gymnote.app.data.resetUnfinishedTimedHolds
import java.io.File
import java.io.IOException
import java.util.UUID
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private val localSettings = setOf("_lastRestNotice", "notificationPermissionAsked")

internal val tables = listOf("Gym", "Exercise", "Workout", "WorkoutExercise", "WorkoutSet", "Note", "BodyRecord", "Goal", "CalcResult", "Setting")

internal data class Snapshot(val dir: File, val manifest: JSONObject, val entries: Map<String, File>) {
    val createdAt get() = manifest.getLong("createdAt")
    val description get() = listOf("Workout" to "운동·루틴", "WorkoutSet" to "세트", "BodyRecord" to "신체", "Note" to "메모").joinToString(" · ") { (table, label) ->
        "$label ${manifest.getJSONObject("counts").getInt(table)}"
    }
    fun close() { dir.deleteRecursively() }
}

internal class BackupStore(private val context: Context, private val db: GymDatabase) {
    companion object { private val lock = Mutex() }

    private fun directory(): File = Files.createTempDirectory(context.cacheDir.toPath(), "gym-transfer-").toFile()
    private fun version() = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "dev"
    private val assetRoot get() = File(context.filesDir, "attachments")
    private val recoveryDir get() = File(context.filesDir, "before-restore")
    fun recoveries() = listOf(recoveryDir, File(context.filesDir, "before-update"))
        .flatMap { folder -> folder.listFiles { file -> file.extension == "zip" }.orEmpty().toList() }
        .sortedByDescending { it.name }

    suspend fun create(out: File) = withContext(Dispatchers.IO) {
        lock.withLock {
            val work = directory()
            try {
                val staged = db.withTransaction { stageSnapshot(db.openHelper.writableDatabase, work) }
                val pending = File.createTempFile(".gym-backup-", ".tmp", out.absoluteFile.parentFile)
                try {
                    writeArchive(staged, work, pending)
                    Files.move(pending.toPath(), out.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                } finally { pending.delete() }
            } finally { work.deleteRecursively() }
        }
    }

    private data class StagedSnapshot(val schema: Int, val files: Map<String, File>, val manifest: JSONObject)

    private fun stageSnapshot(sql: SupportSQLiteDatabase, work: File): StagedSnapshot {
        val files = linkedMapOf<String, File>()
        val counts = JSONObject()
        val attachments = linkedSetOf<String>()
        for (table in tables) {
            val file = File(work, "$table.jsonl")
            file.bufferedWriter().use { writer ->
                val filter = if (table == "Setting") " WHERE key NOT LIKE '_device:%' AND key NOT IN ('_lastRestNotice','notificationPermissionAsked')" else ""
                sql.query("SELECT * FROM `$table`$filter").use { cursor ->
                    val columns = cursor.columnNames.toList()
                    writer.appendLine(JSONArray(columns).toString())
                    var count = 0
                    while (cursor.moveToNext()) {
                        val values = columns.indices.map { i ->
                            when (cursor.getType(i)) {
                                Cursor.FIELD_TYPE_NULL -> null
                                Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(i)
                                Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(i)
                                Cursor.FIELD_TYPE_STRING -> cursor.getString(i)
                                else -> error("지원하지 않는 DB 값입니다.")
                            }
                        }
                        reference(table, columns, values)?.let(attachments::add)
                        writer.appendLine(JSONArray(values).toString())
                        count++
                    }
                    counts.put(table, count)
                }
            }
            require(file.length() <= ArchiveFiles.MAX_ROWS_BYTES) { "테이블 크기 제한을 초과했습니다." }
            files["data/$table.jsonl"] = file
        }
        val stagedAttachments = File(work, "assets")
        require(stagedAttachments.mkdir())
        var remaining = ArchiveFiles.MAX_BYTES - files.values.sumOf { it.length() }
        for (relative in attachments) {
            require(ArchiveFiles.safeName(relative) && !relative.contains('/')) { "첨부 경로가 유효하지 않습니다." }
            val source = File(assetRoot, relative)
            require(Files.isRegularFile(source.toPath(), LinkOption.NOFOLLOW_LINKS)) { "기록이 가리키는 첨부가 누락되었습니다." }
            require(source.length() <= remaining) { "백업 크기 제한을 초과했습니다." }
            val staged = File(stagedAttachments, relative)
            linkOrCopy(source, staged, remaining)
            remaining -= staged.length()
            files["attachments/$relative"] = staged
        }
        val manifest = JSONObject().put("formatVersion", 1).put("schemaVersion", sql.version)
            .put("createdAt", System.currentTimeMillis()).put("appVersion", version()).put("counts", counts)
        return StagedSnapshot(sql.version, files, manifest)
    }

    private fun linkOrCopy(source: File, staged: File, limit: Long) {
        try {
            // Editing an attachment writes a new file. The link retains the exact version selected by the transaction.
            Files.createLink(staged.toPath(), source.toPath())
            return
        } catch (_: IOException) {
            // Cache and files directories can be on different filesystems.
        } catch (_: UnsupportedOperationException) {
        }
        source.inputStream().buffered().use { input ->
            staged.outputStream().buffered().use { output -> ArchiveFiles.copy(input, output, limit) }
        }
    }

    private fun writeArchive(staged: StagedSnapshot, work: File, out: File) {
        staged.manifest.put("hashes", JSONObject().apply {
            staged.files.forEach { (name, file) -> put(name, ArchiveFiles.hash(file)) }
        })
        val metadata = File(work, "manifest.json").apply { writeText(staged.manifest.toString()) }
        ArchiveFiles.write(staged.files + ("manifest.json" to metadata), out)
        read(out, staged.schema).close()
    }

    private fun read(archive: File, schema: Int): Snapshot {
        val dir = directory()
        try {
            val allowed = tables.mapTo(mutableSetOf("manifest.json")) { "data/$it.jsonl" }
            val entries = ArchiveFiles.extract(archive, File(dir, "verified")) {
                it in allowed || it.startsWith("attachments/")
            }
            require(entries.keys.containsAll(allowed)) { "필수 항목이 누락되었습니다." }
            val manifest = JSONObject(entries.getValue("manifest.json").readText())
            require(manifest.getInt("formatVersion") == 1 && manifest.getInt("schemaVersion") in 1..schema) { "지원하지 않는 백업 버전입니다." }
            val hashes = manifest.getJSONObject("hashes")
            require(hashes.keys().asSequence().toSet() == entries.keys - "manifest.json")
            hashes.keys().forEach { key -> require(hashes.getString(key) == ArchiveFiles.hash(entries.getValue(key))) { "백업 해시가 일치하지 않습니다." } }
            val counts = manifest.getJSONObject("counts")
            require(counts.keys().asSequence().toSet() == tables.toSet() && manifest.getLong("createdAt") > 0)
            return Snapshot(dir, manifest, entries)
        } catch (e: Throwable) { dir.deleteRecursively(); throw e }
    }

    suspend fun verify(archive: File) = withContext(Dispatchers.IO) {
        read(archive, db.openHelper.writableDatabase.version).close()
    }

    suspend fun inspect(archive: File): Snapshot = withContext(Dispatchers.IO) {
        val snapshot = read(archive, db.openHelper.writableDatabase.version)
        try {
            val trial = Room.inMemoryDatabaseBuilder(context, GymDatabase::class.java).build()
            try { trial.withTransaction { load(trial.openHelper.writableDatabase, snapshot, false) } }
            finally { trial.close() }
            snapshot
        } catch (e: Throwable) { snapshot.close(); throw e }
    }

    private fun load(sql: SupportSQLiteDatabase, snapshot: Snapshot, merge: Boolean) {
        sql.execSQL("PRAGMA defer_foreign_keys = ON")
        if (!merge) tables.reversed().forEach {
            if (it == "Setting") sql.execSQL("DELETE FROM Setting WHERE key NOT LIKE '_device:%' AND key NOT IN ('_lastRestNotice','notificationPermissionAsked')")
            else sql.execSQL("DELETE FROM `$it`")
        }
        for (table in tables) {
            val file = snapshot.entries.getValue("data/$table.jsonl")
            file.bufferedReader().use { reader ->
                val header = JSONArray(reader.readLine() ?: error("빈 테이블입니다."))
                val fields = List(header.length()) { header.getString(it) }
                val local = sql.query("SELECT * FROM `$table` LIMIT 0").use { it.columnNames.toList() }
                val schema = snapshot.manifest.getInt("schemaVersion")
                val expected = when {
                    table == "Workout" && schema < 3 -> local.toSet() - setOf("timerMonotonicMs", "estimatedKcal")
                    table == "Workout" && schema < 5 -> local.toSet() - "estimatedKcal"
                    table == "WorkoutSet" && schema < 4 -> local.toSet() - setOf("startedAt", "actualRestMs")
                    else -> local.toSet()
                }
                require(fields.size == expected.size && fields.toSet() == expected) { "스키마 열이 다릅니다. 앱 버전을 확인하세요." }
                val columns = fields.joinToString(",") { "`$it`" }
                val markers = fields.joinToString(",") { "?" }
                var count = 0
                val idKey = if (table == "Setting") "key" else "id"
                sql.compileStatement("INSERT INTO `$table` ($columns) VALUES ($markers)").use { insert ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        require(line.length <= 256 * 1024)
                        val row = JSONArray(line)
                        require(row.length() == fields.size)
                        val values = fields.indices.map { i -> if (row.isNull(i)) null else row.get(i) }
                        val id = values[fields.indexOf(idKey)] as? String
                        require(!id.isNullOrBlank() && id.length <= 256)
                        validateReferences(table, fields, values, snapshot)
                        count++
                        if (table == "Setting") require(id !in localSettings && !id.startsWith("_device:")) {
                            "기기별 설정은 복원할 수 없습니다."
                        }
                        if (merge) {
                            val exists = sql.query("SELECT $columns FROM `$table` WHERE `$idKey`=?", arrayOf(id)).use { cursor ->
                                if (!cursor.moveToFirst()) false else {
                                    require(values.indices.all { i ->
                                        when (cursor.getType(i)) {
                                            Cursor.FIELD_TYPE_NULL -> values[i] == null
                                            Cursor.FIELD_TYPE_INTEGER -> (values[i] as? Number)?.toLong() == cursor.getLong(i)
                                            Cursor.FIELD_TYPE_FLOAT -> (values[i] as? Number)?.toDouble() == cursor.getDouble(i)
                                            else -> values[i] == cursor.getString(i)
                                        }
                                    }) { "동일 ID의 서로 다른 기록이 있습니다. 병합을 취소했습니다." }
                                    true
                                }
                            }
                            if (exists) continue
                        }
                        values.forEachIndexed { i, value ->
                            when (value) {
                                null -> insert.bindNull(i + 1)
                                is Int, is Long -> insert.bindLong(i + 1, (value as Number).toLong())
                                is Double -> { require(value.isFinite()); insert.bindDouble(i + 1, value) }
                                is String -> insert.bindString(i + 1, value)
                                else -> error("백업 값 형식이 잘못되었습니다.")
                            }
                        }
                        insert.executeInsert()
                    }
                }
                require(count == snapshot.manifest.getJSONObject("counts").getInt(table)) { "백업 개수가 일치하지 않습니다." }
            }
        }
        sql.query("PRAGMA foreign_key_check").use { require(!it.moveToFirst()) { "연결된 기록이 누락되었습니다." } }
        sql.query("PRAGMA integrity_check").use { require(it.moveToFirst() && it.getString(0) == "ok") }
        sql.query("SELECT COUNT(*) FROM Workout WHERE status NOT IN ('DRAFT','ACTIVE','PAUSED','ROUTINE','FINISHED','DISCARDED')").use {
            require(it.moveToFirst() && it.getLong(0) == 0L) { "알 수 없는 운동 상태가 포함되어 있습니다." }
        }
        sql.query("SELECT COUNT(*) FROM Workout WHERE (status IN ('DRAFT','ACTIVE','PAUSED') AND (activeSlot IS NULL OR activeSlot != 1 OR deletedAt IS NOT NULL)) OR (status NOT IN ('DRAFT','ACTIVE','PAUSED') AND activeSlot IS NOT NULL)").use {
            require(it.moveToFirst() && it.getLong(0) == 0L) { "운동 세션 상태가 일치하지 않습니다." }
        }
    }

    private fun reference(table: String, fields: List<String>, values: List<Any?>): String? {
        fun field(name: String) = values[fields.indexOf(name)] as? String
        return when (table) {
            "BodyRecord" -> field("photo")
            "Note" -> field("attachment")
            "Setting" -> {
                val key = field("key").orEmpty()
                val value = field("value").orEmpty()
                when {
                    key in listOf("profilePhoto", "fontPath") -> value
                    key.startsWith("voice:") && value.isNotBlank() -> key.removePrefix("voice:")
                    key.startsWith("exercise-merge:media:") -> value
                    else -> null
                }
            }
            else -> null
        }?.takeIf(String::isNotBlank)
    }

    private fun validateReferences(table: String, fields: List<String>, values: List<Any?>, snapshot: Snapshot) {
        val path = reference(table, fields, values) ?: return
        require(ArchiveFiles.safeName(path) && !path.contains('/') && "attachments/$path" in snapshot.entries) {
            "첨부 경로가 유효하지 않습니다."
        }
    }

    suspend fun restore(snapshot: Snapshot, merge: Boolean): File = withContext(Dispatchers.IO) {
        lock.withLock {
            val pre = File(recoveryDir, "${System.currentTimeMillis()}-${UUID.randomUUID()}.zip")
            recoveryDir.mkdirs()
            val pending = File(pre.parentFile, ".${pre.name}.tmp")
            try {
                db.withTransaction {
                    val sql = db.openHelper.writableDatabase
                    sql.query("SELECT 1 FROM Workout WHERE activeSlot=1 LIMIT 1").use {
                        require(!it.moveToFirst()) { "진행 중인 운동을 완료하거나 보존한 뒤 복원하세요." }
                    }
                    val work = directory()
                    try {
                        writeArchive(stageSnapshot(sql, work), work, pending)
                    } finally { work.deleteRecursively() }
                    check(pending.renameTo(pre)) { "복원 전 보관본을 확정할 수 없습니다." }
                    // Immutable files are staged first. A crash can only leave an unreferenced file.
                    snapshot.entries.filterKeys { it.startsWith("attachments/") }.forEach { (name, incoming) ->
                        val destination = File(context.filesDir, name)
                        require(destination.canonicalPath.startsWith(assetRoot.canonicalPath + File.separator))
                        destination.parentFile?.mkdirs()
                        if (destination.exists()) {
                            require(Files.isRegularFile(destination.toPath(), LinkOption.NOFOLLOW_LINKS))
                            require(ArchiveFiles.hash(incoming) == ArchiveFiles.hash(destination)) { "서로 다른 첨부 파일의 경로가 겹칩니다." }
                        } else {
                            val temp = File.createTempFile(".restore-", ".tmp", destination.parentFile)
                            try {
                                temp.outputStream().use { output ->
                                    incoming.inputStream().use { it.copyTo(output) }; output.fd.sync()
                                }
                                Files.move(temp.toPath(), destination.toPath())
                            } finally { temp.delete() }
                        }
                    }
                    load(sql, snapshot, merge)
                    db.reconcileCatalogDuplicates()
                    val activeIds = sql.query("SELECT id FROM Workout WHERE status='ACTIVE'").use { cursor ->
                        buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                    }
                    for (id in activeIds) db.dao().resetUnfinishedTimedHolds(id)
                    sql.execSQL("""UPDATE Workout SET status='PAUSED',
                        elapsedMs=elapsedMs + MAX(0, ? - COALESCE(activeSince, ?)),
                        timerRemainingMs=CASE WHEN timerEndsAt IS NOT NULL THEN MAX(0, timerEndsAt - ?) ELSE timerRemainingMs END,
                        activeSince=NULL,activeMonotonicMs=NULL,bootCount=NULL,timerEndsAt=NULL,timerMonotonicMs=NULL
                        WHERE status='ACTIVE'""".trimIndent(),
                        arrayOf(snapshot.createdAt, snapshot.createdAt, snapshot.createdAt))
                }
                db.invalidationTracker.refreshAsync()
                pre
            } finally { pending.delete() }
        }
    }
}
