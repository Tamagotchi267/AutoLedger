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
            val text = api.getUTF8Text().orEmpty()
            require(text.isNotBlank()) { "На фото не удалось распознать текст. Попробуй более чёткий снимок." }
            return saved.absolutePath to parse(text)
        } finally {
            api.recycle()
            bitmap.recycle()
        }
    }

    private fun parse(raw: String): ReceiptScanResult {
        val normalized = raw.replace('Ё', 'Е').replace('ё', 'е')
        val lines = normalized.lines().map { it.trim().replace(Regex("""\s+"""), " ") }.filter { it.isNotBlank() }

        val dateRegex = Regex("""(?<!\d)(\d{1,2})[./-](\d{1,2})[./-](\d{2,4})(?!\d)""")
        val date = dateRegex.find(normalized)?.let { match ->
            val day = match.groupValues[1].padStart(2, '0')
            val month = match.groupValues[2].padStart(2, '0')
            var year = match.groupValues[3]
            if (year.length == 2) year = if (year.toInt() >= 70) "19$year" else "20$year"
            runCatching {
                SimpleDateFormat("dd.MM.yyyy", Locale("ru")).apply { isLenient = false }
                    .parse("$day.$month.$year")?.time
            }.getOrNull()
        }

        // Keep decimal precision: fuel receipts commonly print quantity as 21.240.
        fun tokens(line: String): List<String> =
            Regex("""(?<!\d)\d+(?:[.,]\d{1,3})?(?!\d)""").findAll(line).map { it.value }.toList()

        fun number(token: String): Double? = token.replace(',', '.').toDoubleOrNull()
        fun numbers(line: String): List<Double> = tokens(line).mapNotNull(::number)

        val totalLine = lines.firstOrNull { line ->
            val l = line.lowercase()
            listOf("итого", "к оплате", "всего", "total", "итог").any { it in l } &&
                numbers(line).isNotEmpty()
        }
        val amount = totalLine?.let { numbers(it).lastOrNull() }
            ?: lines.asReversed().firstNotNullOfOrNull { line ->
                val l = line.lowercase()
                if ((l.contains("руб") || l.contains("р.")) && numbers(line).isNotEmpty()) numbers(line).last() else null
            }

        val fuelItemLine = lines.firstOrNull { line ->
            val l = line.lowercase()
            listOf("оплата топлива", "топливо", "бензин", "дизель", "аи-92", "аи-95", "аи-98").any { it in l }
        }

        // On item rows the usual order is unit price, quantity, VAT, line total.
        // Select the last plausible decimal quantity before the total, not the unit price.
        val itemLiters = fuelItemLine?.let { line ->
            tokens(line).mapNotNull(::number).filter { it in 0.5..200.0 && it % 1.0 != 0.0 }.lastOrNull()
        }
        val quantityLine = lines.firstOrNull { line ->
            val l = line.lowercase()
            (l.contains("колич") || l.contains("объем") || l.contains("объём") || l.contains("литр")) &&
                numbers(line).any { it in 0.5..200.0 }
        }
        val quantityLiters = quantityLine?.let { line ->
            numbers(line).lastOrNull { it in 0.5..200.0 }
        }
        val explicitLiters = lines.firstNotNullOfOrNull { line ->
            val match = Regex("""(\d{1,3}(?:[.,]\d{1,3})?)\s*(?:л|литр)""", RegexOption.IGNORE_CASE).find(line)
            match?.groupValues?.get(1)?.let(::number)?.takeIf { it in 0.5..200.0 }
        }
        val liters = explicitLiters ?: quantityLiters ?: itemLiters

        val lower = normalized.lowercase()
        val looksFuel = listOf("азс", "бензин", "дизель", "аи-92", "аи-95", "аи-98", "топливо", "литр", "заправ").any { it in lower } || liters != null
        val station = lines.firstOrNull { line ->
            val l = line.lowercase()
            listOf("лукойл", "газпром", "роснефть", "тнк", "татнефть", "shell", "bp", "нефтьмагистраль").any { it in l }
        }?.let { it.take(100) }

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
