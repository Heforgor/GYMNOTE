package com.gymnote.app.transfer

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.preferences.PrefAction
import com.gymnote.app.training.Confirm
import com.gymnote.app.training.rememberWrite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun UpdateScreen(db: GymDatabase) {
    val context = LocalContext.current
    val write = rememberWrite()
    var candidate by remember { mutableStateOf<Candidate?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) write {
            busy = true
            try {
                candidate?.file?.delete()
                candidate = null
                candidate = checkUpdate(context, uri)
            } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        val installed = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
        PrefAction("설치된 버전", installed.versionName ?: "", null)
        PrefAction("비공개 배포 페이지", "GitHub") {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Heforgor/GYMNOTE/actions/workflows/android.yml")))
        }
        PrefAction("업데이트 APK 선택", "", if (busy) null else { {
            pick.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream"))
        } })
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        candidate?.let { ready ->
            PrefAction("검증한 버전", ready.version, null)
            Text("같은 패키지와 서명으로 만들어진 상위 버전입니다.", style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { confirm = true }, enabled = !busy) { Text("업데이트 전 백업 후 설치 열기") }
        }
    }
    if (confirm) Confirm("업데이트 준비", "현재 데이터를 앱 내부에 백업한 뒤 Android 설치 화면을 열까요?", { confirm = false }, {
        confirm = false
        val ready = candidate
        if (ready != null) write {
            if (!context.packageManager.canRequestPackageInstalls()) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
            } else {
                busy = true
                try {
                    val dir = File(context.filesDir, "before-update").apply { mkdirs() }
                    val archive = File(dir, "${System.currentTimeMillis()}-before-update.zip")
                    try {
                        BackupStore(context, db).create(archive)
                    } catch (e: Exception) { archive.delete(); throw e }
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", ready.file)
                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                } finally { busy = false }
            }
        }
    }, "계속")
}

private data class Candidate(val version: String, val file: File)

@Suppress("DEPRECATION")
private suspend fun checkUpdate(context: Context, uri: Uri): Candidate = withContext(Dispatchers.IO) {
    val root = File(context.cacheDir, "updates").apply { mkdirs() }
    val apk = File.createTempFile("gymnote-update-", ".apk", root)
    try {
        requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
            apk.outputStream().use { output -> ArchiveFiles.copy(input, output, 100L * 1024 * 1024) }
        }
        val pm = context.packageManager
        val flag = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val installed = pm.getPackageInfo(context.packageName, flag)
        val incoming = requireNotNull(pm.getPackageArchiveInfo(apk.absolutePath, flag)) { "유효한 APK 파일을 선택하세요." }
        fun version(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        fun signers(info: PackageInfo) =
            (if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures)
                .orEmpty().map { it.toCharsString() }.toSet()
        require(incoming.packageName == installed.packageName) { "패키지명이 설치된 앱과 다릅니다." }
        require(version(incoming) > version(installed)) { "설치된 앱보다 높은 버전을 선택하세요." }
        val signed = signers(incoming)
        require(signed.isNotEmpty() && signed == signers(installed)) { "설치된 앱과 APK 서명이 다릅니다." }
        Candidate(incoming.versionName ?: version(incoming).toString(), apk)
    } catch (e: Exception) { apk.delete(); throw e }
}
