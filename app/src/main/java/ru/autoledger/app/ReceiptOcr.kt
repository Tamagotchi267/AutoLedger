package ru.autoledger.app

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

data class ReceiptScanResult(
    val text: String,
    val dateMillis: Long?,
    val amount: Double?,
    val liters: Double?,
    val station: String?,
    val serviceDescription: String?,
    val looksLikeFuel: Boolean
)

object ReceiptOcr {
    fun scan(context: Context, uri: Uri): Pair<String, ReceiptScanResult> {
        val receiptsDir = File(context.filesDir, "receipts").apply { mkdirs() }
        val saved = File(receiptsDir, "receipt_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Не удалось открыть фотографию" }.use { source ->
                saved.outputStream().use { output -> source.copyTo(output) }
            }
        }

        val tessdata = File(context.filesDir, "tesseract/tessdata").apply { mkdirs() }
        val trainedData = File(tessdata, "rus.traineddata")
        if (!trainedData.exists()) {
            context.assets.open("tessdata/rus.traineddata").use { input ->
                trainedData.outputStream().use { output -> input.copyTo(output) }
            }
        }

        val bitmap = BitmapFactory.decodeFile(saved.absolutePath)
            ?: error("Не удалось прочитать изображение. Выбери другое фото.")
        val api = TessBaseAPI()
        try {
            check(api.init(File(context.filesDir, "tesseract").absolutePath, "rus")) {
                "Не удалось запустить русскую модель распознавания"
            }
            api.setImage(bitmap)
            val text = api.utF8Text.orEmpty()
            require(text.isNotBlank()) { "На фото не удалось распознать текст. Попробуй более чёткий снимок." }
            return saved.absolutePath to parse(text)
        } finally {
            api.clear()
            api.end()
            bitmap.recycle()
        }
    }

    private fun parse(raw: String): ReceiptScanResult {
        val normalized = raw.replace('Ё', 'Е').replace('ё', 'е')
        val lines = normalized.lines().map { it.trim() }.filter { it.isNotBlank() }
        val dateRegex = Regex("""(?<!\\d)(\\d{1,2})[./-](\\d{1,2})[./-](\\d{2,4})(?!\\d)""")
        val date = dateRegex.find(normalized)?.let { match ->
            val day = match.groupValues[1].padStart(2, '0')
            val month = match.groupValues[2].padStart(2, '0')
            var year = match.groupValues[3]
            if (year.length == 2) year = if (year.toInt() >= 70) "19$year" else "20$year"
            runCatching { SimpleDateFormat("dd.MM.yyyy", Locale("ru")).apply { isLenient = false }.parse("$day.$month.$year")?.time }.getOrNull()
        }

        fun numbers(line: String): List<Double> = Regex("""\\d[\\d\\s]*(?:[.,]\\d{1,3})?""")
            .findAll(line).mapNotNull { it.value.replace(" ", "").replace(',', '.').toDoubleOrNull() }.toList()

        val amountLine = lines.firstOrNull { line ->
            val l = line.lowercase()
            (listOf("итого", "к оплате", "сумма", "всего", "total", "оплачено").any { it in l }) &&
                numbers(line).isNotEmpty()
        }
        val amount = amountLine?.let { numbers(it).lastOrNull() }
            ?: lines.asReversed().firstNotNullOfOrNull { line ->
                val l = line.lowercase()
                if ((l.contains("руб") || l.contains("р.")) && numbers(line).isNotEmpty()) numbers(line).last() else null
            }

        val fuelLine = lines.firstOrNull { line ->
            val l = line.lowercase()
            (l.contains("литр") || Regex("""\\bл\\.?\\b""").containsMatchIn(l) ||
                Regex("""\\d+[.,]\\d{2,3}\\s*л""").containsMatchIn(l)) &&
                numbers(line).any { it in 0.5..200.0 }
        }
        val liters = fuelLine?.let { line ->
            val matches = numbers(line).filter { it in 0.5..200.0 }
            matches.firstOrNull()
        }

        val looksFuel = normalized.lowercase().let { text ->
            listOf("азс", "бензин", "дизель", "аи-92", "аи-95", "аи-98", "топливо", "литр", "заправ").any { it in text }
        } || liters != null
        val station = lines.firstOrNull { line ->
            val l = line.lowercase()
            listOf("лукойл", "газпром", "роснефть", "тнк", "татнефть", "shell", "bp", "нефтьмагистраль").any { it in l }
        }
        val serviceLines = lines.filter { line ->
            val l = line.lowercase()
            listOf("замена", "диагност", "ремонт", "обслужив", "масл", "фильтр", "колод", "шиномонтаж", "работ").any { it in l } &&
                numbers(line).isEmpty()
        }
        return ReceiptScanResult(
            text = normalized,
            dateMillis = date,
            amount = amount?.takeIf { it > 0.0 && it < 10_000_000.0 },
            liters = liters,
            station = station,
            serviceDescription = serviceLines.take(4).joinToString("; ").takeIf { it.isNotBlank() },
            looksLikeFuel = looksFuel
        )
    }
}
