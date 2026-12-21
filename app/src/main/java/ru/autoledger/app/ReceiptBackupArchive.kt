package ru.autoledger.app

import android.content.Context
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Portable ZIP backup. Legacy JSON import remains supported by AppDatabase.importBackup().
 * Archive entries are bounded and checksummed before any database replacement occurs.
 */
object ReceiptBackupArchive {
    private const val MAX_ARCHIVE_BYTES = 100L * 1024L * 1024L
    private const val MAX_ENTRY_BYTES = 25L * 1024L * 1024L

    fun export(context: Context, db: ru.autoledger.app.data.AppDatabase, output: OutputStream) {
        val jsonBuffer = ByteArrayOutputStream()
        db.exportBackup(jsonBuffer)
        val root = JSONObject(jsonBuffer.toString(Charsets.UTF_8.name()))
        val expenses = root.getJSONArray("expenses")
        val photoEntries = linkedMapOf<String, ByteArray>()
        for (i in 0 until expenses.length()) {
            val expense = expenses.getJSONObject(i)
            val path = expense.optString("receiptPath", "")
            expense.remove("receiptPath")
            if (path.isBlank()) continue
            val file = java.io.File(path)
            if (!file.isFile || !file.canRead()) continue
            require(file.length() in 1..MAX_ENTRY_BYTES) { "Фотография чека слишком большая или пустая для копии" }
            val bytes = file.readBytes()
            require(bytes.size.toLong() <= MAX_ENTRY_BYTES) { "Фотография чека слишком большая для копии" }
            val entry = "receipts/expense-${expense.getLong("id")}.jpg"
            expense.put("receiptEntry", entry)
            photoEntries[entry] = bytes
        }
        val jsonBytes = root.toString(2).toByteArray(Charsets.UTF_8)
        require(jsonBytes.isNotEmpty() && jsonBytes.size.toLong() <= MAX_ENTRY_BYTES) {
            "Данные резервной копии превышают допустимый размер 25 МБ"
        }
        val totalArchivePayload = jsonBytes.size.toLong() + photoEntries.values.sumOf { it.size.toLong() }
        require(totalArchivePayload <= MAX_ARCHIVE_BYTES) {
            "Общий размер резервной копии превышает допустимый предел 100 МБ"
        }
        val checksums = JSONObject().put("backup.json", sha256(jsonBytes))
        photoEntries.forEach { (name, bytes) -> checksums.put(name, sha256(bytes)) }
        val manifest = JSONObject()
            .put("format", "AutoLedgerArchive")
            .put("version", 1)
            .put("createdAt", System.currentTimeMillis())
            .put("sha256", checksums)
            .toString(2).toByteArray(Charsets.UTF_8)

        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("manifest.json")); zip.write(manifest); zip.closeEntry()
            zip.putNextEntry(ZipEntry("backup.json")); zip.write(jsonBytes); zip.closeEntry()
            photoEntries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            zip.finish()
        }
    }

    fun import(context: Context, db: ru.autoledger.app.data.AppDatabase, input: InputStream) {
        val entries = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                require(!entry.isDirectory && !entry.name.startsWith("/") && !entry.name.contains("..") && !entry.name.contains("\\")) {
                    "В архиве обнаружен недопустимый путь"
                }
                require(entry.name == "manifest.json" || entry.name == "backup.json" || entry.name.matches(Regex("receipts/expense-[0-9]+\\.jpg"))) {
                    "В архиве обнаружен неизвестный файл"
                }
                require(!entries.containsKey(entry.name)) { "В архиве есть повторяющиеся файлы" }
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var entrySize = 0L
                while (true) {
                    val count = zip.read(buffer)
                    if (count < 0) break
                    entrySize += count
                    total += count
                    require(entrySize <= MAX_ENTRY_BYTES && total <= MAX_ARCHIVE_BYTES) { "Размер архива превышает допустимый предел" }
                    bytes.write(buffer, 0, count)
                }
                entries[entry.name] = bytes.toByteArray()
                zip.closeEntry()
            }
        }
        val manifestBytes = requireNotNull(entries["manifest.json"]) { "В архиве отсутствует манифест" }
        val jsonBytes = requireNotNull(entries["backup.json"]) { "В архиве отсутствуют данные" }
        val manifest = JSONObject(String(manifestBytes, Charsets.UTF_8))
        require(manifest.optString("format") == "AutoLedgerArchive" && manifest.optInt("version") == 1) { "Неподдерживаемый формат архива" }
        val checksums = manifest.getJSONObject("sha256")
        require(checksums.length() == entries.size - 1) { "Состав архива не совпадает с манифестом" }
        entries.filterKeys { it != "manifest.json" }.forEach { (name, bytes) ->
            require(checksums.optString(name) == sha256(bytes)) { "Контрольная сумма файла $name не совпадает" }
        }

        val root = JSONObject(String(jsonBytes, Charsets.UTF_8))
        require(root.optString("format") == "AutoLedgerBackup") { "Это не резервная копия AutoLedger" }
        val expenses = root.getJSONArray("expenses")
        val receiptDir = java.io.File(context.filesDir, "receipts").apply { mkdirs() }
        val created = mutableListOf<java.io.File>()
        try {
            for (i in 0 until expenses.length()) {
                val expense = expenses.getJSONObject(i)
                val entry = expense.optString("receiptEntry", "")
                if (entry.isBlank()) continue
                require(entry.matches(Regex("receipts/expense-[0-9]+\\.jpg"))) { "Недопустимая ссылка на фотографию" }
                val bytes = requireNotNull(entries[entry]) { "В архиве отсутствует фотография $entry" }
                val file = java.io.File(receiptDir, "receipt_restore_${System.currentTimeMillis()}_${expense.getLong("id")}.jpg")
                file.writeBytes(bytes)
                created += file
                expense.put("receiptPath", file.absolutePath)
                expense.remove("receiptEntry")
            }
            db.importBackup(ByteArrayInputStream(root.toString().toByteArray(Charsets.UTF_8)))
        } catch (error: Throwable) {
            created.forEach { it.delete() }
            throw error
        }
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
