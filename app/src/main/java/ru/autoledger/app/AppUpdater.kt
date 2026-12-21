package ru.autoledger.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private data class AppRelease(val version: String, val apkUrl: String, val sha256: String)

@Composable
fun AppUpdater(checkRequested: Boolean, onRequestConsumed: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var currentRelease by remember { mutableStateOf<AppRelease?>(null) }
    var downloadedApk by remember { mutableStateOf<File?>(null) }
    var dialogVisible by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    fun installedVersionCode(): Int = context.packageManager.getPackageInfo(context.packageName, 0).versionCode

    suspend fun checkForUpdate(manual: Boolean) {
        checking = true
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val connection = (URL("https://api.github.com/repos/Tamagotchi267/AutoLedger/releases/latest").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12000
                    readTimeout = 12000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "AutoLedger-Android")
                }
                try {
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) error("GitHub вернул HTTP ${connection.responseCode}")
                    val json = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val tag = json.optString("tag_name").removePrefix("v")
                    val assets = json.optJSONArray("assets") ?: error("В релизе нет APK")
                    var apkUrl: String? = null
                    var expectedSha256: String? = null
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        if (asset.optString("name").endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url")
                            expectedSha256 = asset.optString("digest").removePrefix("sha256:").takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
                            break
                        }
                    }
                    val url = apkUrl?.takeIf { it.startsWith("https://github.com/") } ?: error("APK в релизе не найден")
                    val installedVersion = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"
                    if (compareVersions(tag, installedVersion) > 0) AppRelease(tag, url, expectedSha256 ?: error("В релизе отсутствует SHA-256 APK")) else null
                } finally {
                    connection.disconnect()
                }
            }
        }
        checking = false
        if (result.isSuccess) {
            currentRelease = result.getOrNull()
            if (manual || currentRelease != null) {
                message = if (currentRelease != null) "Доступна новая версия AutoLedger ${currentRelease!!.version}." else "Установлена последняя версия AutoLedger."
                dialogVisible = true
            }
        } else if (manual) {
            message = "Не удалось проверить обновления. Проверь подключение к интернету и попробуй ещё раз."
            dialogVisible = true
        }
    }

    fun installDownloadedApk() {
        val apk = downloadedApk ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                message = "Разреши установку приложений для AutoLedger в настройках Android, затем вернись сюда и нажми «Установить»."
                dialogVisible = true
                return
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            message = "Не удалось открыть установщик: ${e.message ?: "ошибка"}"
            dialogVisible = true
        }
    }

    LaunchedEffect(Unit) { checkForUpdate(manual = false) }
    LaunchedEffect(checkRequested) {
        if (checkRequested) {
            checkForUpdate(manual = true)
            onRequestConsumed()
        }
    }

    if (dialogVisible) {
        AlertDialog(
            onDismissRequest = { dialogVisible = false },
            title = { Text("Обновление AutoLedger") },
            text = {
                Column {
                    Text(message ?: "Проверка обновлений.")
                    if (checking || downloading) {
                        Spacer(Modifier.height(10.dp))
                        CircularProgressIndicator()
                    }
                    if (downloadedApk != null) Text("APK загружен. Можно перейти к установке.")
                }
            },
            confirmButton = {
                if (downloadedApk != null) {
                    TextButton(onClick = { installDownloadedApk() }) { Text("Установить") }
                } else if (currentRelease != null && !downloading) {
                    TextButton(onClick = {
                        val release = currentRelease ?: return@TextButton
                        downloading = true
                        scope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    val folder = File(context.filesDir, "updates").apply { mkdirs() }
                                    val target = File(folder, "AutoLedger-${release.version}.apk")
                                    val connection = (URL(release.apkUrl).openConnection() as HttpURLConnection).apply {
                                        connectTimeout = 15000
                                        readTimeout = 60000
                                        instanceFollowRedirects = true
                                    }
                                    try {
                                        if (connection.responseCode != HttpURLConnection.HTTP_OK) error("Не удалось скачать APK")
                                        connection.inputStream.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
                                    } finally {
                                        connection.disconnect()
                                    }
                                    val actualSha256 = java.security.MessageDigest.getInstance("SHA-256")
                                        .digest(target.readBytes())
                                        .joinToString("") { "%02x".format(it) }
                                    if (!actualSha256.equals(release.sha256, ignoreCase = true)) error("Контрольная сумма APK не совпала")
                                    val archive = context.packageManager.getPackageArchiveInfo(target.absolutePath, 0)
                                        ?: error("Файл APK повреждён")
                                    if (archive.packageName != context.packageName) error("Это APK другого приложения")
                                    if (archive.versionCode <= installedVersionCode()) error("В APK нет более новой версии")
                                    target
                                }
                            }
                            downloading = false
                            if (result.isSuccess) {
                                downloadedApk = result.getOrNull()
                                message = "Версия ${release.version} загружена. Нажми «Установить»."
                            } else {
                                message = "Ошибка загрузки: ${result.exceptionOrNull()?.message ?: "неизвестная ошибка"}"
                                currentRelease = null
                            }
                        }
                    }) { Text("Скачать") }
                } else {
                    TextButton(onClick = { dialogVisible = false }) { Text("ОК") }
                }
            },
            dismissButton = { TextButton(onClick = { dialogVisible = false }) { Text("Закрыть") } }
        )
    }
}

private fun compareVersions(first: String, second: String): Int {
    val a = first.split('.').map { it.toIntOrNull() ?: 0 }
    val b = second.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(a.size, b.size)) {
        val left = a.getOrElse(i) { 0 }
        val right = b.getOrElse(i) { 0 }
        if (left != right) return left.compareTo(right)
    }
    return 0
}
