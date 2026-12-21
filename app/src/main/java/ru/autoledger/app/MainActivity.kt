package ru.autoledger.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.autoledger.app.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import java.text.ParsePosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Bg = Color(0xFF101318)
private val Surface = Color(0xFF1B2028)
private val Accent = Color(0xFF72D6B0)
private val Muted = Color(0xFF9AA5B4)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); val db = AppDatabase(this); setContent { AutoLedgerApp(db) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AutoLedgerApp(db: AppDatabase) {
    var cars by remember { mutableStateOf(db.cars()) }
    var selected by remember { mutableStateOf<Long?>(null) }
    var expenses by remember { mutableStateOf(emptyList<Expense>()) }
    var showCar by remember { mutableStateOf(false) }
    var editCar by remember { mutableStateOf<Car?>(null) }
    var showExpense by remember { mutableStateOf(false) }
    var expenseToEdit by remember { mutableStateOf<Expense?>(null) }
    var newExpenseType by remember { mutableStateOf("Заправка") }
    var categoryDetail by remember { mutableStateOf<String?>(null) }
    var expenseDetail by remember { mutableStateOf<Expense?>(null) }
    var tab by remember { mutableStateOf(0) }
    var reminders by remember { mutableStateOf(db.reminders()) }
    var showReminder by remember { mutableStateOf(false) }
    var reminderToEdit by remember { mutableStateOf<MaintenanceReminder?>(null) }
    fun refresh() { cars = db.cars(); selected = selected?.takeIf { id -> cars.any { it.id == id } } ?: cars.firstOrNull()?.id; expenses = selected?.let { db.expenses(it) } ?: emptyList(); reminders = db.reminders() }
    var showBackup by remember { mutableStateOf(false) }
    var updateCheckRequested by remember { mutableStateOf(false) }
    var pendingBackupUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var backupMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val scope = rememberCoroutineScope()
    val createBackup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { ReceiptBackupArchive.export(context, db, it) }
                        ?: error("Не удалось создать файл")
                }
            }
            backupMessage = if (result.isSuccess) "Резервная копия сохранена." else "Не удалось создать копию: ${result.exceptionOrNull()?.message ?: "ошибка"}"
        }
    }
    val chooseBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingBackupUri = uri
    }
    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(Unit) {
        ReminderNotificationWorker.schedule(context)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(selected) { expenses = selected?.let { db.expenses(it) } ?: emptyList() }
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Surface, onSurface = Color.White)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Surface) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.DirectionsCar, null) }, label = { Text("Автомобили") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("Расходы") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Analytics, null) }, label = { Text("Статистика") })
                NavigationBarItem(selected = tab == 3, onClick = { tab = 3 }, icon = { Icon(Icons.Default.EventNote, null) }, label = { Text("ТО и сроки") })
            }
        }, floatingActionButton = {
            if (tab == 0) FloatingActionButton(onClick = { editCar = null; showCar = true }, containerColor = Accent, contentColor = Bg) { Icon(Icons.Default.Add, "Добавить автомобиль") }
            else if (tab == 1 && selected != null) FloatingActionButton(onClick = { expenseToEdit = null; newExpenseType = "Заправка"; showExpense = true }, containerColor = Accent, contentColor = Bg) { Icon(Icons.Default.Add, "Добавить расход") }
            else if (tab == 3 && cars.isNotEmpty()) FloatingActionButton(onClick = { showReminder = true }, containerColor = Accent, contentColor = Bg) { Icon(Icons.Default.Add, "Добавить напоминание") }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp).then(if (tab == 2 || tab == 3) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("AUTOLEDGER", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { updateCheckRequested = true }) { Icon(Icons.Default.Refresh, contentDescription = "Проверить обновления", tint = Accent) }
                    IconButton(onClick = { showBackup = true }) { Icon(Icons.Default.Backup, contentDescription = "Резервная копия", tint = Accent) }
                }
                Text(when(tab) { 0 -> "Мои автомобили"; 1 -> "История расходов"; 2 -> "Аналитика"; else -> "ТО и напоминания" }, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
                when (tab) {
                    0 -> {
                        if (cars.isEmpty()) EmptyState("Пока нет автомобилей", "Нажми +, чтобы добавить первый автомобиль")
                        else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) { items(cars, key = { it.id }) { car -> CarCard(car, selected == car.id, { selected = car.id; tab = 1 }, { editCar = car; showCar = true }, { db.deleteCar(car.id); refresh() }) } }
                    }
                    1 -> {
                        if (cars.isEmpty()) EmptyState("Сначала добавь автомобиль", "Перейди во вкладку «Автомобили» и нажми +")
                        else {
                            var expanded by remember { mutableStateOf(false) }
                            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                                OutlinedTextField(value = cars.firstOrNull { it.id == selected }?.title ?: "Выбери автомобиль", onValueChange = {}, readOnly = true, label = { Text("Автомобиль") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { cars.forEach { car -> DropdownMenuItem(text = { Text(car.title) }, onClick = { selected = car.id; expanded = false }) } }
                            }
                            Spacer(Modifier.height(14.dp))
                            val total = expenses.sumOf { it.amount }
                            SummaryCard("Всего расходов", money(total), "${expenses.size} операций")
                            Spacer(Modifier.height(12.dp))
                            if (expenses.isEmpty()) EmptyState("Расходов пока нет", "Нажми +, чтобы добавить первую операцию")
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) { items(expenses, key = { it.id }) { e -> ExpenseCard(e, onClick = { expenseDetail = e }, onDelete = { db.deleteExpense(e.id); refresh() }) } }
                        }
                    }
                    2 -> {
                        if (cars.isEmpty()) EmptyState("Нет данных для анализа", "Добавь автомобиль и начни записывать расходы")
                        else {
                            val expensesByCar = cars.associate { it.id to db.expenses(it.id) }
                            AutoLedgerAnalytics(expensesByCar.values.flatten(), cars, expensesByCar) { categoryDetail = it }
                        }
                    }
                    3 -> {
                        if (cars.isEmpty()) EmptyState("Сначала добавь автомобиль", "Напоминания привязываются к конкретной машине")
                        else {
                            val activeReminders = reminders.filter { !it.completed }
                            val completedReminders = reminders.filter { it.completed }
                            val mileageByCar = cars.associate { car -> car.id to maxOf(car.mileage, db.expenses(car.id).maxOfOrNull { expense -> expense.mileage } ?: 0) }
                            val dueCount = activeReminders.count { reminderIsDue(it, mileageByCar[it.carId] ?: 0) }
                            SummaryCard("Требуют внимания", dueCount.toString(), "По всем автомобилям")
                            Spacer(Modifier.height(12.dp))
                            if (reminders.isEmpty()) EmptyState("Напоминаний пока нет", "Нажми +, чтобы добавить замену масла, страховку или другое обслуживание")
                            else {
                                Text("АКТУАЛЬНЫЕ", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(8.dp))
                                if (activeReminders.isEmpty()) Text("Активных напоминаний нет", color = Muted)
                                activeReminders.forEach { reminder ->
                                    val car = cars.firstOrNull { it.id == reminder.carId }
                                    ReminderCard(reminder, car, reminderIsDue(reminder, mileageByCar[reminder.carId] ?: 0), onEdit = { reminderToEdit = reminder; showReminder = true }, onDone = { db.completeReminder(reminder.id); refresh() }, onDelete = { db.deleteReminder(reminder.id); refresh() })
                                    Spacer(Modifier.height(8.dp))
                                }
                                if (completedReminders.isNotEmpty()) {
                                    Text("ВЫПОЛНЕНО", color = Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
                                    completedReminders.forEach { reminder ->
                                        ReminderCard(reminder, cars.firstOrNull { it.id == reminder.carId }, false, onEdit = {}, onDone = {}, onDelete = { db.deleteReminder(reminder.id); refresh() }, completed = true)
                                        Spacer(Modifier.height(8.dp))
                                    }
                                }
                            }
                            Text("Напоминание становится срочным, когда наступает указанная дата или текущий пробег достигает заданного значения. Проверка выполняется при открытии приложения.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                            Spacer(Modifier.height(18.dp))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("ОБЩАЯ ИСТОРИЯ ОПЕРАЦИЙ", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    if (selected == null || cars.none { it.id == selected }) selected = cars.firstOrNull()?.id
                                    expenseToEdit = null
                                    newExpenseType = "ТО"
                                    showExpense = true
                                }) { Icon(Icons.Default.Add, null); Text("Добавить") }
                            }
                            val serviceHistory = cars.flatMap { car -> db.expenses(car.id).map { expense -> car to expense } }.sortedByDescending { it.second.date }
                            if (serviceHistory.isEmpty()) {
                                Text("Здесь будут заправки, расходы, ТО и ремонты. Добавляй операции в разделе «Расходы».", color = Muted, fontSize = 12.sp)
                            } else {
                                serviceHistory.forEach { (car, expense) ->
                                    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable { expenseDetail = expense }) {
                                        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(expense.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                                Text("${car.title} • ${expense.type}", color = Muted, fontSize = 11.sp)
                                                Text("${SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(expense.date))}${if (expense.mileage > 0) " • ${expense.mileage} км" else ""}", color = Muted, fontSize = 11.sp)
                                            }
                                            Text(money(expense.amount), color = Accent, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Spacer(Modifier.height(7.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        if (showReminder) ReminderDialog(cars, selected, reminderToEdit, { showReminder = false; reminderToEdit = null }, { reminder -> db.saveReminder(reminder); if (reminder.id > 0) context.getSharedPreferences("reminder_notifications", android.content.Context.MODE_PRIVATE).edit().remove("reminder_${reminder.id}").apply(); ReminderNotificationWorker.schedule(context); showReminder = false; reminderToEdit = null; refresh() })
        if (showCar) CarDialog(editCar, { showCar = false }, { car -> db.saveCar(car); showCar = false; refresh() })
        if (showExpense && (expenseToEdit != null || selected != null)) ExpenseDialog(expenseToEdit?.carId ?: selected!!, expenseToEdit, newExpenseType, { showExpense = false; expenseToEdit = null }, { expense -> db.saveExpense(expense); showExpense = false; expenseToEdit = null; refresh() })
        categoryDetail?.let { type ->
            val itemsForCategory = cars.flatMap { db.expenses(it.id) }.filter { it.type == type }.sortedByDescending { it.date }
            CategoryExpensesDialog(type, itemsForCategory, { categoryDetail = null }, { expenseDetail = it })
        }
        expenseDetail?.let { expense -> ExpenseDetailsDialog(expense, { expenseDetail = null }, { expenseToEdit = expense; showExpense = true; expenseDetail = null; categoryDetail = null }) }
        if (showBackup) {
            AlertDialog(
                onDismissRequest = { showBackup = false },
                title = { Text("Резервная копия") },
                text = { Text("Сохрани автомобили, расходы, напоминания и фотографии чеков в ZIP-архив. Также можно восстановить старую JSON-копию. Восстановление заменит текущие данные.") },
                confirmButton = {
                    TextButton(onClick = {
                        showBackup = false
                        createBackup.launch("AutoLedger-backup-${SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())}.zip")
                    }) { Text("Сохранить копию") }
                },
                dismissButton = {
                    Row {
                        TextButton(onClick = { showBackup = false; chooseBackup.launch(arrayOf("application/zip", "application/json", "text/*", "application/octet-stream")) }) { Text("Восстановить") }
                        TextButton(onClick = { showBackup = false }) { Text("Закрыть") }
                    }
                }
            )
        }
        pendingBackupUri?.let { uri ->
            AlertDialog(
                onDismissRequest = { pendingBackupUri = null },
                title = { Text("Восстановить данные?") },
                text = { Text("Текущие автомобили, расходы и напоминания будут заменены данными из выбранной копии. Фотографии чеков из ZIP-архива также будут восстановлены. Перед продолжением убедись, что текущие данные сохранены.") },
                confirmButton = {
                    TextButton(onClick = {
                        pendingBackupUri = null
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) {
                                    context.contentResolver.openInputStream(uri)?.use { input ->
                                        val buffer = java.io.ByteArrayOutputStream()
                                        val chunk = ByteArray(8192)
                                        var totalBytes = 0
                                        while (true) {
                                            val count = input.read(chunk)
                                            if (count < 0) break
                                            totalBytes += count
                                            require(totalBytes <= 100 * 1024 * 1024) { "Размер резервной копии превышает 100 МБ" }
                                            buffer.write(chunk, 0, count)
                                        }
                                        val bytes = buffer.toByteArray()
                                        if (bytes.size >= 2 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
                                            ReceiptBackupArchive.import(context, db, bytes.inputStream())
                                        } else {
                                            db.importBackup(bytes.inputStream())
                                        }
                                    }
                                        ?: error("Не удалось открыть файл")
                                }
                            }
                            if (result.isSuccess) {
                                refresh()
                                tab = 0
                                backupMessage = "Данные успешно восстановлены."
                            } else {
                                backupMessage = "Восстановление не выполнено: ${result.exceptionOrNull()?.message ?: "неизвестная ошибка"}"
                            }
                        }
                    }) { Text("Восстановить") }
                },
                dismissButton = { TextButton(onClick = { pendingBackupUri = null }) { Text("Отмена") } }
            )
        }
        backupMessage?.let { message ->
            AlertDialog(onDismissRequest = { backupMessage = null }, title = { Text("AutoLedger") }, text = { Text(message) }, confirmButton = { TextButton(onClick = { backupMessage = null }) { Text("ОК") } })
        }
        AppUpdater(checkRequested = updateCheckRequested, onRequestConsumed = { updateCheckRequested = false })
    }
}

@Composable private fun CarCard(car: Car, selected: Boolean, onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.DirectionsCar, null, tint = Accent, modifier = Modifier.size(30.dp)); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(car.title, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("${car.year} • ${car.fuel}", color = Muted, fontSize = 13.sp) }; if (selected) Icon(Icons.Default.CheckCircle, null, tint = Accent) }
            Spacer(Modifier.height(12.dp)); Text("Пробег: ${car.mileage} км", color = Color.White); if (car.plate.isNotBlank()) Text("Госномер: ${car.plate}", color = Muted, fontSize = 13.sp); if (car.purchasePrice > 0.0) Text("Покупка: ${money(car.purchasePrice)}${if (car.purchaseDate > 0L) " • ${SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(car.purchaseDate))}" else ""}", color = Muted, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onEdit) { Text("Изменить") }; TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFFF8585)) } }
        }
    }
}
@Composable private fun SummaryCard(title: String, value: String, sub: String, onClick: (() -> Unit)? = null) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)) { Column(Modifier.padding(16.dp)) { Text(title, color = Muted, fontSize = 13.sp); Text(value, color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Bold); Text(sub, color = Muted, fontSize = 12.sp) } } }
@Composable private fun ExpenseCard(e: Expense, onClick: () -> Unit, onDelete: () -> Unit) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().clickable { onClick() }) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(e.title, color = Color.White, fontWeight = FontWeight.SemiBold); Text("${e.type} • ${SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(e.date))}", color = Muted, fontSize = 12.sp); if (e.mileage > 0) Text("${e.mileage} км", color = Muted, fontSize = 12.sp) }; Column(horizontalAlignment = Alignment.End) { Text(money(e.amount), color = Accent, fontWeight = FontWeight.Bold); IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Удалить", tint = Muted) } } } } }
@Composable private fun EmptyState(title: String, subtitle: String) { Column(Modifier.fillMaxWidth().padding(top = 55.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.DirectionsCar, null, tint = Muted, modifier = Modifier.size(54.dp)); Spacer(Modifier.height(14.dp)); Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(6.dp)); Text(subtitle, color = Muted, fontSize = 13.sp) } }

@Composable private fun FuelAnalyticsCard(car: Car, expenses: List<Expense>) {
    val fuel = expenses.filter { it.type == "Заправка" }
    val fullFills = fuel.filter { it.fullTank && it.liters > 0.0 && it.mileage > 0 }.sortedBy { it.date }
    val validIntervals = fullFills.zipWithNext().mapNotNull { (start, end) ->
        val distance = end.mileage - start.mileage
        if (distance <= 0 || end.date <= start.date) null
        else {
            val fills = fuel.filter { it.date > start.date && it.date <= end.date }
            val liters = fills.sumOf { it.liters }
            val cost = fills.sumOf { it.amount }
            if (fills.isEmpty() || fills.any { it.liters <= 0.0 } || liters <= 0.0) null else Triple(distance, liters, cost)
        }
    }
    val totalKm = validIntervals.sumOf { it.first }
    val totalLiters = validIntervals.sumOf { it.second }
    val totalCost = validIntervals.sumOf { it.third }
    val average = if (totalKm > 0) totalLiters * 100.0 / totalKm else null
    val costPer100 = if (totalKm > 0) totalCost * 100.0 / totalKm else null
    val monthGroups = fuel.groupBy {
        val calendar = Calendar.getInstance().apply { timeInMillis = it.date }
        calendar.get(Calendar.YEAR) * 100 + calendar.get(Calendar.MONTH)
    }.toList().sortedByDescending { it.first }.take(6).sortedBy { it.first }
    val maxMonthCost = monthGroups.maxOfOrNull { group -> group.second.sumOf { it.amount } }?.coerceAtLeast(1.0) ?: 1.0
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(car.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text("Заправки: ${fuel.size} • потрачено: ${money(fuel.sumOf { it.amount })}", color = Muted, fontSize = 12.sp)
            if (average != null && costPer100 != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Средний расход", color = Muted, fontSize = 11.sp)
                        Text(String.format(Locale("ru", "RU"), "%.1f л/100 км", average), color = Accent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Топливо на 100 км", color = Muted, fontSize = 11.sp)
                        Text(money(costPer100), color = Accent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text("Учтено ${totalKm} км и ${String.format(Locale("ru"), "%.1f", totalLiters)} л • ${validIntervals.size} интервалов между полными баками", color = Muted, fontSize = 11.sp)
                FuelConsumptionChart(fuelConsumptionPoints(fuel))
            } else {
                Text("Для расчёта среднего расхода отметь минимум две заправки как «до полного бака» и укажи пробег при каждой.", color = Muted, fontSize = 12.sp)
            }
            if (monthGroups.isNotEmpty()) {
                Divider(color = Color(0xFF343B46))
                Text("Расходы на топливо по месяцам", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                monthGroups.forEach { (month, entries) ->
                    val calendar = Calendar.getInstance().apply {
                        set(Calendar.YEAR, month / 100)
                        set(Calendar.MONTH, month % 100)
                        set(Calendar.DAY_OF_MONTH, 1)
                    }
                    val label = SimpleDateFormat("LLLL yyyy", Locale("ru")).format(calendar.time).replaceFirstChar { it.uppercase(Locale("ru")) }
                    val amount = entries.sumOf { it.amount }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, color = Muted, fontSize = 11.sp, modifier = Modifier.width(92.dp))
                        Column(Modifier.weight(1f)) {
                            LinearProgressIndicator(progress = (amount / maxMonthCost).toFloat().coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Color(0xFF343B46))
                        }
                        Text(money(amount), color = Color.White, fontSize = 11.sp, modifier = Modifier.width(78.dp))
                    }
                }
            }
        }
    }
}


private fun reminderIsDue(reminder: MaintenanceReminder, mileage: Int): Boolean =
    !reminder.completed && ((reminder.dueDate > 0L && reminder.dueDate <= System.currentTimeMillis()) ||
        (reminder.dueMileage > 0 && mileage >= reminder.dueMileage))

@Composable private fun ReminderCard(reminder: MaintenanceReminder, car: Car?, due: Boolean, onEdit: () -> Unit, onDone: () -> Unit, onDelete: () -> Unit, completed: Boolean = false) {
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(reminder.title, color = Color.White, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                if (completed) Text("Выполнено", color = Muted, fontSize = 11.sp)
                else if (due) Text("СРОЧНО", color = Color(0xFFFF8585), fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Text(car?.title ?: "Автомобиль удалён", color = Muted, fontSize = 12.sp)
            if (reminder.dueDate > 0L) Text("Срок: ${SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(reminder.dueDate))}", color = if (due && reminder.dueDate <= System.currentTimeMillis()) Color(0xFFFF8585) else Muted, fontSize = 12.sp)
            if (reminder.dueMileage > 0) Text("Пробег: ${reminder.dueMileage} км", color = if (due && (car?.mileage ?: 0) >= reminder.dueMileage) Color(0xFFFF8585) else Muted, fontSize = 12.sp)
            if (reminder.intervalMonths > 0 || reminder.intervalKm > 0) Text("Повтор: ${listOfNotNull(reminder.intervalMonths.takeIf { it > 0 }?.let { "каждые $it мес." }, reminder.intervalKm.takeIf { it > 0 }?.let { "каждые $it км" }).joinToString(" • ")}", color = Accent, fontSize = 11.sp)
            if (reminder.notes.isNotBlank()) Text(reminder.notes, color = Muted, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (!completed) {
                    TextButton(onClick = onEdit) { Text("Изменить") }
                    TextButton(onClick = onDone) { Text("Выполнено") }
                }
                TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFFF8585)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ReminderDialog(cars: List<Car>, selectedCarId: Long?, reminder: MaintenanceReminder?, onDismiss: () -> Unit, onSave: (MaintenanceReminder) -> Unit) {
    var carId by remember(reminder) { mutableStateOf(reminder?.carId ?: selectedCarId ?: cars.first().id) }
    var title by remember(reminder) { mutableStateOf(reminder?.title ?: "Замена масла") }
    var dateText by remember(reminder) { mutableStateOf(if (reminder != null && reminder.dueDate > 0L) SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(reminder.dueDate)) else "") }
    var mileageText by remember(reminder) { mutableStateOf(reminder?.dueMileage?.takeIf { it > 0 }?.toString() ?: "") }
    var intervalMonthsText by remember(reminder) { mutableStateOf(reminder?.intervalMonths?.takeIf { it > 0 }?.toString() ?: "") }
    var intervalKmText by remember(reminder) { mutableStateOf(reminder?.intervalKm?.takeIf { it > 0 }?.toString() ?: "") }
    var notes by remember(reminder) { mutableStateOf(reminder?.notes ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (reminder == null) "Новое напоминание" else "Изменить напоминание") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                    OutlinedTextField(cars.firstOrNull { it.id == carId }?.title ?: "", {}, readOnly = true, label = { Text("Автомобиль") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(expanded, { expanded = false }) {
                        cars.forEach { car -> DropdownMenuItem(text = { Text(car.title) }, onClick = { carId = car.id; expanded = false }) }
                    }
                }
                Field("Что нужно сделать?", title) { title = it }
                Field("Ближайшая дата (ДД.ММ.ГГГГ)", dateText) { dateText = it }
                Field("Ближайший пробег, км", mileageText, KeyboardType.Number) { mileageText = it }
                Divider(color = Muted.copy(alpha = 0.25f))
                Text("ПОВТОРЯТЬ ПОСЛЕ ВЫПОЛНЕНИЯ", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Field("Каждые N месяцев (необязательно)", intervalMonthsText, KeyboardType.Number) { intervalMonthsText = it }
                Field("Каждые N километров (необязательно)", intervalKmText, KeyboardType.Number) { intervalKmText = it }
                Field("Комментарий", notes) { notes = it }
                error?.let { Text(it, color = Color(0xFFFF8585), fontSize = 12.sp) }
                Text("После отметки «Выполнено» следующий срок автоматически сдвинется на заданный интервал. Оставь оба интервала пустыми для одноразового напоминания.", color = Muted, fontSize = 11.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedDate = if (dateText.isBlank()) 0L else {
                    val format = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).apply { isLenient = false }
                    val position = ParsePosition(0)
                    val parsed = format.parse(dateText.trim(), position)
                    if (parsed != null && position.index == dateText.trim().length) parsed.time else null
                }
                val dueMileage = mileageText.toIntOrNull() ?: 0
                val intervalMonths = if (intervalMonthsText.isBlank()) 0 else intervalMonthsText.toIntOrNull() ?: -1
                val intervalKm = if (intervalKmText.isBlank()) 0 else intervalKmText.toIntOrNull() ?: -1
                if (title.isBlank()) error = "Укажи название обслуживания."
                else if (parsedDate == null) error = "Проверь дату. Формат: ДД.ММ.ГГГГ."
                else if (dueMileage < 0 || intervalMonths < 0 || intervalKm < 0) error = "Проверь пробег и интервалы повторения."
                else if (parsedDate == 0L && dueMileage == 0) error = "Укажи дату или пробег."
                else if (intervalMonths == 0 && intervalKm == 0 && (intervalMonthsText.isNotBlank() || intervalKmText.isNotBlank())) error = "Проверь интервалы повторения."
                else onSave(MaintenanceReminder(id = reminder?.id ?: 0L, carId = carId, title = title.trim(), dueDate = parsedDate, dueMileage = dueMileage, notes = notes.trim(), completed = reminder?.completed ?: false, intervalMonths = intervalMonths, intervalKm = intervalKm))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable private fun AutoLedgerAnalytics(
    expenses: List<Expense>,
    cars: List<Car>,
    expensesByCar: Map<Long, List<Expense>>,
    onCategoryClick: (String) -> Unit
) {
    var periodMonths by remember { mutableIntStateOf(1) }
    val monthStart = Calendar.getInstance().apply {
        set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }
    val periodStart = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, -(periodMonths - 1)) }.timeInMillis
    val periodEnd = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, 1) }.timeInMillis
    val previousStart = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, -(periodMonths * 2 - 1)) }.timeInMillis
    val current = expenses.filter { it.date >= periodStart && it.date < periodEnd }
    val previous = expenses.filter { it.date >= previousStart && it.date < periodStart }
    val currentTotal = current.sumOf { it.amount }
    val previousTotal = previous.sumOf { it.amount }
    val delta = currentTotal - previousTotal
    val categories = current.groupBy { it.type }.mapValues { it.value.sumOf { item -> item.amount } }.toList().sortedByDescending { it.second }
    val maxCategory = (categories.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
    val palette = listOf(Accent, Color(0xFF5DADE2), Color(0xFFE6A15C), Color(0xFFB77ACB), Color(0xFF91BD70), Color(0xFFE0CF62))
    val distance = cars.sumOf { car -> reliableDistance(car, expensesByCar[car.id].orEmpty())?.coerceAtLeast(0) ?: 0 }
    val includedLifetime = expenses.filter { it.includeInCostPerKm }
    val lifetimeIncludedTotal = includedLifetime.sumOf { it.amount }
    val purchaseTotal = cars.sumOf { it.purchasePrice.coerceAtLeast(0.0) }
    val costPerKm = if (distance > 0) lifetimeIncludedTotal / distance else null
    val monthlyBuckets = (periodMonths - 1 downTo 0).map { offset ->
        val from = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, -offset) }
        val to = (from.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        val prevFrom = (from.clone() as Calendar).apply { add(Calendar.MONTH, -periodMonths) }
        val prevTo = (to.clone() as Calendar).apply { add(Calendar.MONTH, -periodMonths) }
        Triple(
            SimpleDateFormat("LLL", Locale("ru")).format(from.time).replaceFirstChar { it.uppercase() },
            expenses.filter { it.date >= from.timeInMillis && it.date < to.timeInMillis }.sumOf { it.amount },
            expenses.filter { it.date >= prevFrom.timeInMillis && it.date < prevTo.timeInMillis }.sumOf { it.amount }
        )
    }
    val maxMonthly = (monthlyBuckets.maxOfOrNull { maxOf(it.second, it.third) } ?: 0.0).coerceAtLeast(1.0)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1, 3, 6, 12).forEach { value ->
                FilterChip(selected = periodMonths == value, onClick = { periodMonths = value }, label = { Text(if (value == 12) "Год" else value.toString() + " мес.") })
            }
        }
        SummaryCard(
            if (periodMonths == 1) "Расходы за текущий месяц" else if (periodMonths == 12) "Расходы за последние 12 месяцев" else "Расходы за " + periodMonths + " мес.",
            money(currentTotal),
            "В среднем " + money(currentTotal / periodMonths) + " в месяц"
        )
        SummaryCard(
            "Сравнение с предыдущим периодом",
            if (previousTotal > 0) (if (delta > 0) "+" else "−") + money(kotlin.math.abs(delta)) else "Нет данных",
            if (previousTotal > 0) String.format(Locale("ru"), "%+.1f%% • предыдущий период: ", delta / previousTotal * 100.0) + money(previousTotal) else "Для сравнения нужны расходы за предыдущий период"
        )
        Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Динамика расходов по месяцам", color = Color.White, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("■ Текущий", color = Accent, fontSize = 11.sp)
                    Text("■ Предыдущий", color = Color(0xFFE6A15C), fontSize = 11.sp)
                }
                monthlyBuckets.forEach { bucket ->
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(bucket.first, color = Muted, fontSize = 11.sp)
                            Text(money(bucket.second), color = Color.White, fontSize = 11.sp)
                        }
                        LinearProgressIndicator(progress = (bucket.second / maxMonthly).toFloat().coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = Color(0xFF343B46))
                        LinearProgressIndicator(progress = (bucket.third / maxMonthly).toFloat().coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = Color(0xFFE6A15C), trackColor = Color(0xFF343B46))
                    }
                }
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Расходы по категориям", color = Color.White, fontWeight = FontWeight.SemiBold)
                if (categories.isEmpty()) Text("За выбранный период расходов нет.", color = Muted, fontSize = 12.sp)
                categories.forEachIndexed { index, item ->
                    Column(Modifier.fillMaxWidth().clickable { onCategoryClick(item.first) }, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.first, color = Color.White, fontSize = 13.sp)
                            Text(money(item.second), color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        LinearProgressIndicator(progress = (item.second / maxCategory).toFloat().coerceIn(0f, 1f), modifier = Modifier.fillMaxWidth(), color = palette[index % palette.size], trackColor = Color(0xFF343B46))
                        Text(String.format(Locale("ru"), "%.1f%% • %d операций", item.second / currentTotal.coerceAtLeast(1.0) * 100.0, current.count { it.type == item.first }), color = Muted, fontSize = 10.sp)
                    }
                }
            }
        }
        SummaryCard("Стоимость покупки автомобилей", money(purchaseTotal), "${cars.count { it.purchasePrice > 0.0 }} из ${cars.size} автомобилей с указанной ценой покупки")
        SummaryCard("Учтённые расходы на 1 км", costPerKm?.let { money(it) } ?: "Недостаточно данных", "За всю историю • ${money(lifetimeIncludedTotal)} учтённых расходов • подтверждённый пробег: $distance км")
        val fuel = current.filter { it.type == "Заправка" }
        SummaryCard("Топливо за период", money(fuel.sumOf { it.amount }), fuel.size.toString() + " заправок • " + String.format(Locale("ru"), "%.1f", fuel.sumOf { it.liters }) + " л")
        cars.forEach { car ->
            FuelAnalyticsCard(car, expensesByCar[car.id].orEmpty())
            Spacer(Modifier.height(2.dp))
        }
        Text("Сравнение проводится с предыдущим календарным периодом той же длительности. Статистика учитывает все автомобили.", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 8.dp))
    }
}

private data class FuelPoint(val date: Long, val consumption: Double)

private fun fuelConsumptionPoints(fuel: List<Expense>): List<FuelPoint> {
    val fullFills = fuel.filter { it.fullTank && it.liters > 0.0 && it.mileage > 0 }.sortedBy { it.date }
    return fullFills.zipWithNext().mapNotNull { (start, end) ->
        val distance = end.mileage - start.mileage
        if (distance <= 0 || end.date <= start.date) null
        else {
            val fills = fuel.filter { it.date > start.date && it.date <= end.date }
            if (fills.isEmpty() || fills.any { it.liters <= 0.0 }) null
            else FuelPoint(end.date, fills.sumOf { it.liters } * 100.0 / distance)
        }
    }.takeLast(8)
}

@Composable private fun FuelConsumptionChart(points: List<FuelPoint>) {
    if (points.size < 2) {
        Text("График появится после двух и более интервалов между полными заправками.", color = Muted, fontSize = 11.sp)
        return
    }
    val minValue = (points.minOf { it.consumption } - 1.0).coerceAtLeast(0.0)
    val maxValue = (points.maxOf { it.consumption } + 1.0).coerceAtLeast(minValue + 1.0)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("ДИНАМИКА РАСХОДА, л/100 км", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Canvas(Modifier.fillMaxWidth().height(116.dp)) {
            val left = 12.dp.toPx()
            val right = size.width - 12.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 8.dp.toPx()
            val xStep = (right - left) / (points.size - 1)
            val coords = points.mapIndexed { index, point ->
                val normalized = ((point.consumption - minValue) / (maxValue - minValue)).toFloat().coerceIn(0f, 1f)
                Offset(left + index * xStep, bottom - normalized * (bottom - top))
            }
            drawLine(Color(0xFF46515F), Offset(left, bottom), Offset(right, bottom), strokeWidth = 1.dp.toPx())
            coords.zipWithNext().forEach { (a, b) -> drawLine(Accent, a, b, strokeWidth = 3.dp.toPx()) }
            coords.forEach { drawCircle(Accent, radius = 4.dp.toPx(), center = it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(SimpleDateFormat("dd.MM.yy", Locale("ru")).format(Date(points.first().date)), color = Muted, fontSize = 10.sp)
            Text(SimpleDateFormat("dd.MM.yy", Locale("ru")).format(Date(points.last().date)), color = Muted, fontSize = 10.sp)
        }
        Text("Последнее значение: ${String.format(Locale("ru"), "%.1f", points.last().consumption)} л/100 км", color = Accent, fontSize = 11.sp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CarDialog(car: Car?, onDismiss: () -> Unit, onSave: (Car) -> Unit) {
    var brand by remember(car) { mutableStateOf(car?.brand ?: "") }
    var model by remember(car) { mutableStateOf(car?.model ?: "") }
    var year by remember(car) { mutableStateOf((car?.year ?: 2020).toString()) }
    var plate by remember(car) { mutableStateOf(car?.plate ?: "") }
    var vin by remember(car) { mutableStateOf(car?.vin ?: "") }
    var fuel by remember(car) { mutableStateOf(car?.fuel ?: "Бензин") }
    var mileage by remember(car) { mutableStateOf((car?.mileage ?: 0).toString()) }
    var purchaseDate by remember(car) { mutableStateOf(if ((car?.purchaseDate ?: 0L) > 0L) SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(car!!.purchaseDate)) else "") }
    var purchasePrice by remember(car) { mutableStateOf(if ((car?.purchasePrice ?: 0.0) > 0.0) car!!.purchasePrice.toString() else "") }
    var error by remember(car) { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (car == null) "Новый автомобиль" else "Профиль автомобиля") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field("Марка", brand) { brand = it }
                Field("Модель", model) { model = it }
                Field("Год выпуска", year, KeyboardType.Number) { year = it }
                Field("Госномер", plate) { plate = it }
                Field("VIN", vin) { vin = it }
                Field("Пробег, км", mileage, KeyboardType.Number) { mileage = it }
                var open by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = !open }) {
                    OutlinedTextField(fuel, {}, readOnly = true, label = { Text("Топливо") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(open, { open = false }) {
                        listOf("Бензин","Дизель","Газ","Гибрид","Электро").forEach { DropdownMenuItem(text = { Text(it) }, onClick = { fuel = it; open = false }) }
                    }
                }
                Divider(color = Muted.copy(alpha = 0.25f))
                Text("ИСТОРИЯ ВЛАДЕНИЯ", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Field("Дата покупки (ДД.ММ.ГГГГ)", purchaseDate) { purchaseDate = it }
                Field("Цена покупки, ₽", purchasePrice, KeyboardType.Decimal) { purchasePrice = it }
                error?.let { Text(it, color = Color(0xFFFF8585), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedDate = if (purchaseDate.isBlank()) 0L else {
                    val format = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).apply { isLenient = false }
                    val position = ParsePosition(0)
                    format.parse(purchaseDate.trim(), position)?.time?.takeIf { position.index == purchaseDate.trim().length }
                }
                val price = if (purchasePrice.isBlank()) 0.0 else purchasePrice.replace(',', '.').toDoubleOrNull()
                if (brand.isBlank() || model.isBlank()) error = "Укажи марку и модель."
                else if (year.toIntOrNull() == null || year.toInt() !in 1886..2100) error = "Проверь год выпуска."
                else if (mileage.toIntOrNull() == null || mileage.toInt() < 0) error = "Пробег должен быть неотрицательным числом."
                else if (purchaseDate.isNotBlank() && parsedDate == null) error = "Проверь дату покупки."
                else if (price == null || price < 0.0) error = "Проверь цену покупки."
                else onSave(Car(car?.id ?: 0, brand.trim(), model.trim(), year.toInt(), plate.trim(), vin.trim(), fuel, mileage.toInt(), parsedDate ?: 0L, price ?: 0.0))
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ExpenseDialog(carId: Long, expense: Expense?, initialType: String, onDismiss: () -> Unit, onSave: (Expense) -> Unit) {
    val types = listOf("Заправка","ТО","Ремонт","Страховка","Мойка","Парковка","Шины","Налог","Штраф","Покупка автомобиля","Другое")
    var type by remember(expense, initialType) { mutableStateOf(expense?.type ?: initialType) }
    var title by remember(expense) { mutableStateOf(if (expense?.type == "Заправка") "" else expense?.title ?: "") }
    var station by remember(expense) { mutableStateOf(expense?.title?.removePrefix("Заправка — ")?.takeIf { expense.type == "Заправка" && it != "Заправка" } ?: "") }
    var amount by remember(expense) { mutableStateOf(expense?.amount?.toString() ?: "") }
    var dateText by remember(expense) { mutableStateOf(SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(expense?.date ?: System.currentTimeMillis()))) }
    var mileage by remember(expense) { mutableStateOf(expense?.mileage?.takeIf { it > 0 }?.toString() ?: "") }
    var liters by remember(expense) { mutableStateOf(expense?.liters?.takeIf { it > 0.0 }?.toString() ?: "") }
    var fullTank by remember(expense) { mutableStateOf(expense?.fullTank ?: false) }
    var details by remember(expense) { mutableStateOf(expense?.details ?: "") }
    var validationError by remember(expense) { mutableStateOf<String?>(null) }
    var includeInCostPerKm by remember(expense) { mutableStateOf(expense?.includeInCostPerKm ?: (types[0] != "Штраф")) }
    var receiptPath by remember(expense) { mutableStateOf(expense?.receiptPath ?: "") }
    var receiptLoading by remember { mutableStateOf(false) }
    var receiptMessage by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var cameraUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val processReceipt: (android.net.Uri) -> Unit = { uri ->
        receiptLoading = true
        receiptMessage = "Распознаю чек…"
        scope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { ReceiptOcr.scan(context, uri) } }
            receiptLoading = false
            result.onSuccess { (path, parsed) ->
                receiptPath = path
                parsed.dateMillis?.let { dateText = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(it)) }
                parsed.amount?.let { amount = it.toString() }
                if (parsed.looksLikeFuel) {
                    type = "Заправка"
                    parsed.liters?.let { liters = it.toString() }
                    parsed.station?.let { station = it }
                } else if (parsed.serviceDescription != null) {
                    type = "ТО"
                    title = parsed.serviceDescription
                }
                receiptMessage = buildString {
                    append("Чек прикреплён. ")
                    append(if (parsed.looksLikeFuel) "Похоже на заправку." else "Похоже на обслуживание или расход.")
                    if (parsed.dateMillis == null) append(" Дату проверь вручную.")
                    if (parsed.amount == null) append(" Сумму проверь вручную.")
                    if (parsed.looksLikeFuel && parsed.liters == null) append(" Литры не найдены — введи вручную.")
                }
            }.onFailure { receiptMessage = "Не удалось распознать чек: ${it.message ?: "ошибка"}" }
        }
    }
    val receiptPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) processReceipt(uri)
    }
    val cameraCapture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) cameraUri?.let { processReceipt(it) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (expense == null) "Новый расход" else "Изменить расход") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                var open by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = !open }) {
                    OutlinedTextField(type, {}, readOnly = true, label = { Text("Категория") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                    ExposedDropdownMenu(open, { open = false }) {
                        types.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { type = option; if (expense == null) includeInCostPerKm = option != "Штраф" && option != "Покупка автомобиля"; open = false }) }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        val dir = java.io.File(context.cacheDir, "receipts").apply { mkdirs() }
                        val photo = java.io.File.createTempFile("receipt_", ".jpg", dir)
                        cameraUri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photo)
                        cameraUri?.let { cameraCapture.launch(it) }
                    }, enabled = !receiptLoading, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PhotoCamera, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text("Камера")
                    }
                    OutlinedButton(onClick = { receiptPicker.launch("image/*") }, enabled = !receiptLoading, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                        Spacer(Modifier.width(5.dp))
                        Text("Галерея")
                    }
                }
                if (receiptLoading) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                receiptMessage?.let { Text(it, color = if (receiptPath.isNotBlank()) Accent else Color(0xFFFF8585), fontSize = 12.sp) }
                if (receiptPath.isNotBlank()) Text("Фото чека сохранено в приложении", color = Muted, fontSize = 11.sp)
                if (type == "Заправка") Field("АЗС (необязательно)", station) { station = it }
                else Field(if (type == "ТО" || type == "Ремонт") "Какая работа выполнена?" else "Название / описание", title) { title = it }
                Field("Дата (ДД.ММ.ГГГГ)", dateText) { dateText = it }
                Field("Сумма, ₽", amount, KeyboardType.Decimal) { amount = it }
                Field("Пробег, км", mileage, KeyboardType.Number) { mileage = it }
                if (type == "Заправка") {
                    Field("Литры", liters, KeyboardType.Decimal) { liters = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = fullTank, onCheckedChange = { fullTank = it })
                        Text("Заправка до полного бака", color = Color.White, fontSize = 13.sp)
                    }
                }
                Field("Дополнительно", details) { details = it }
                validationError?.let { Text(it, color = Color(0xFFFF8585), fontSize = 12.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = includeInCostPerKm, onCheckedChange = { includeInCostPerKm = it })
                    Text("Учитывать в стоимости километра", color = Color.White, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val sum = amount.replace(',', '.').toDoubleOrNull()
                val dateFormat = SimpleDateFormat("dd.MM.yyyy", Locale("ru")).apply { isLenient = false }
                val datePosition = ParsePosition(0)
                val parsedDate = dateFormat.parse(dateText.trim(), datePosition)?.time?.takeIf { datePosition.index == dateText.trim().length }
                val volume = liters.replace(',', '.').toDoubleOrNull() ?: 0.0
                val odometer = mileage.toIntOrNull() ?: 0
                val validTitle = type == "Заправка" || title.isNotBlank()
                val validFuel = type != "Заправка" || (volume > 0.0 && odometer > 0)
                if (validTitle && sum != null && sum >= 0 && validFuel && parsedDate != null) {
                    validationError = null
                    val expenseTitle = if (type == "Заправка") {
                        if (station.isBlank()) "Заправка" else "Заправка — ${station.trim()}"
                    } else title.trim()
                    onSave(Expense(
                        id = expense?.id ?: 0L, carId = carId, type = type, title = expenseTitle, amount = sum,
                        date = parsedDate, mileage = odometer, details = details,
                        liters = volume,
                        includeInCostPerKm = includeInCostPerKm,
                        fullTank = type == "Заправка" && fullTank, receiptPath = receiptPath
                    ))
                } else {
                    validationError = when {
                        sum == null || sum < 0 -> "Укажи корректную сумму."
                        parsedDate == null -> "Проверь дату. Формат: ДД.ММ.ГГГГ."
                        !validTitle -> "Укажи название расхода."
                        !validFuel -> "Для заправки укажи количество литров и текущий пробег."
                        else -> "Проверь введённые данные."
                    }
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } }
    )
}

@Composable private fun CategoryExpensesDialog(type: String, expenses: List<Expense>, onDismiss: () -> Unit, onOpenExpense: (Expense) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(type) },
        text = {
            if (expenses.isEmpty()) Text("Операций пока нет", color = Muted)
            else LazyColumn(modifier = Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(expenses, key = { it.id }) { expense ->
                    Card(colors = CardDefaults.cardColors(containerColor = Surface), modifier = Modifier.fillMaxWidth().clickable { onOpenExpense(expense) }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(expense.title, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(expense.date)), color = Muted, fontSize = 12.sp)
                            }
                            Text(money(expense.amount), color = Accent, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

@Composable private fun ExpenseDetailsDialog(expense: Expense, onDismiss: () -> Unit, onEdit: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(expense.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Категория: ${expense.type}", color = Muted)
                Text("Дата: ${SimpleDateFormat("dd.MM.yyyy HH:mm", Locale("ru")).format(Date(expense.date))}", color = Muted)
                Text("Сумма: ${money(expense.amount)}", color = Accent, fontWeight = FontWeight.Bold)
                if (expense.mileage > 0) Text("Пробег: ${expense.mileage} км", color = Muted)
                if (expense.liters > 0) Text("Объём: ${String.format(Locale("ru"), "%.2f", expense.liters)} л", color = Muted)
                if (expense.type == "Заправка") Text(if (expense.fullTank) "Заправка до полного бака" else "Частичная заправка", color = if (expense.fullTank) Accent else Muted)
                if (expense.details.isNotBlank()) Text("Дополнительно: ${expense.details}", color = Muted)
                if (expense.receiptPath.isNotBlank()) Text("Фото чека прикреплено", color = Accent)
                Text(if (expense.includeInCostPerKm) "Учитывается в стоимости километра" else "Не учитывается в стоимости километра", color = if (expense.includeInCostPerKm) Accent else Muted)
            }
        },
        confirmButton = { TextButton(onClick = onEdit) { Text("Изменить") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть") } }
    )
}

private fun reliableDistance(car: Car, expenses: List<Expense>): Int? {
    val readings = expenses.filter { it.mileage > 0 }.sortedBy { it.date }.map { it.mileage }
    if (readings.zipWithNext().any { (a, b) -> b < a }) return null
    val current = car.mileage.takeIf { it > 0 }
    if (readings.isEmpty()) return null
    if (readings.size >= 2) {
        val first = readings.first()
        val last = readings.last()
        if (current != null && current < last) return null
        val end = current ?: last
        return (end - first).takeIf { it > 0 }
    }
    val only = readings.first()
    return if (current != null && current > only) current - only else null
}

@Composable private fun Field(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) { OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth()) }
private fun money(v: Double): String = String.format(Locale("ru", "RU"), "%,.0f ₽", v)
