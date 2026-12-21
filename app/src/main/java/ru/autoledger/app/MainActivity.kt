package ru.autoledger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ru.autoledger.app.data.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    var tab by remember { mutableStateOf(0) }
    fun refresh() { cars = db.cars(); selected = selected?.takeIf { id -> cars.any { it.id == id } } ?: cars.firstOrNull()?.id; expenses = selected?.let { db.expenses(it) } ?: emptyList() }
    LaunchedEffect(Unit) { refresh() }
    LaunchedEffect(selected) { expenses = selected?.let { db.expenses(it) } ?: emptyList() }
    MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Bg, surface = Surface, onSurface = Color.White)) {
        Scaffold(containerColor = Bg, bottomBar = {
            NavigationBar(containerColor = Surface) {
                NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.DirectionsCar, null) }, label = { Text("Автомобили") })
                NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("Расходы") })
                NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.Analytics, null) }, label = { Text("Статистика") })
            }
        }, floatingActionButton = {
            if (tab == 0) FloatingActionButton(onClick = { editCar = null; showCar = true }, containerColor = Accent, contentColor = Bg) { Icon(Icons.Default.Add, "Добавить автомобиль") }
            else if (tab == 1 && selected != null) FloatingActionButton(onClick = { showExpense = true }, containerColor = Accent, contentColor = Bg) { Icon(Icons.Default.Add, "Добавить расход") }
        }) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Text("AUTOLEDGER", color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                Text(when(tab) { 0 -> "Мои автомобили"; 1 -> "История расходов"; else -> "Аналитика" }, color = Color.White, fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp, bottom = 16.dp))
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
                            else LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) { items(expenses, key = { it.id }) { e -> ExpenseCard(e) { db.deleteExpense(e.id); refresh() } } }
                        }
                    }
                    else -> {
                        if (cars.isEmpty()) EmptyState("Нет данных для анализа", "Добавь автомобиль и начни записывать расходы")
                        else {
                            val all = cars.flatMap { db.expenses(it.id) }
                            SummaryCard("Все расходы", money(all.sumOf { it.amount }), "По ${cars.size} автомобилям")
                            Spacer(Modifier.height(12.dp))
                            all.groupBy { it.type }.forEach { (type, list) -> SummaryCard(type, money(list.sumOf { it.amount }), "${list.size} операций") ; Spacer(Modifier.height(8.dp)) }
                            Text("Данные сохраняются на этом устройстве.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                        }
                    }
                }
            }
        }
        if (showCar) CarDialog(editCar, { showCar = false }, { car -> db.saveCar(car); showCar = false; refresh() })
        if (showExpense && selected != null) ExpenseDialog(selected!!, { showExpense = false }, { expense -> db.saveExpense(expense); showExpense = false; refresh() })
    }
}

@Composable private fun CarCard(car: Car, selected: Boolean, onOpen: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().clickable { onOpen() }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.DirectionsCar, null, tint = Accent, modifier = Modifier.size(30.dp)); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(car.title, fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("${car.year} • ${car.fuel}", color = Muted, fontSize = 13.sp) }; if (selected) Icon(Icons.Default.CheckCircle, null, tint = Accent) }
            Spacer(Modifier.height(12.dp)); Text("Пробег: ${car.mileage} км", color = Color.White); if (car.plate.isNotBlank()) Text("Госномер: ${car.plate}", color = Muted, fontSize = 13.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { TextButton(onClick = onEdit) { Text("Изменить") }; TextButton(onClick = onDelete) { Text("Удалить", color = Color(0xFFFF8585)) } }
        }
    }
}
@Composable private fun SummaryCard(title: String, value: String, sub: String) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { Text(title, color = Muted, fontSize = 13.sp); Text(value, color = Accent, fontSize = 25.sp, fontWeight = FontWeight.Bold); Text(sub, color = Muted, fontSize = 12.sp) } } }
@Composable private fun ExpenseCard(e: Expense, onDelete: () -> Unit) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) { Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(e.title, color = Color.White, fontWeight = FontWeight.SemiBold); Text("${e.type} • ${SimpleDateFormat("dd.MM.yyyy", Locale("ru")).format(Date(e.date))}", color = Muted, fontSize = 12.sp); if (e.mileage > 0) Text("${e.mileage} км", color = Muted, fontSize = 12.sp) }; Column(horizontalAlignment = Alignment.End) { Text(money(e.amount), color = Accent, fontWeight = FontWeight.Bold); IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Удалить", tint = Muted) } } } } }
@Composable private fun EmptyState(title: String, subtitle: String) { Column(Modifier.fillMaxWidth().padding(top = 55.dp), horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.DirectionsCar, null, tint = Muted, modifier = Modifier.size(54.dp)); Spacer(Modifier.height(14.dp)); Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold); Spacer(Modifier.height(6.dp)); Text(subtitle, color = Muted, fontSize = 13.sp) } }

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun CarDialog(car: Car?, onDismiss: () -> Unit, onSave: (Car) -> Unit) {
    var brand by remember(car) { mutableStateOf(car?.brand ?: "") }; var model by remember(car) { mutableStateOf(car?.model ?: "") }; var year by remember(car) { mutableStateOf((car?.year ?: 2020).toString()) }; var plate by remember(car) { mutableStateOf(car?.plate ?: "") }; var vin by remember(car) { mutableStateOf(car?.vin ?: "") }; var fuel by remember(car) { mutableStateOf(car?.fuel ?: "Бензин") }; var mileage by remember(car) { mutableStateOf((car?.mileage ?: 0).toString()) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (car == null) "Новый автомобиль" else "Изменить автомобиль") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Field("Марка", brand) { brand = it }; Field("Модель", model) { model = it }; Field("Год выпуска", year, KeyboardType.Number) { year = it }; Field("Госномер", plate) { plate = it }; Field("VIN", vin) { vin = it }; Field("Пробег, км", mileage, KeyboardType.Number) { mileage = it }; var open by remember { mutableStateOf(false) }; ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = !open }) { OutlinedTextField(fuel, {}, readOnly = true, label = { Text("Топливо") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, modifier = Modifier.menuAnchor().fillMaxWidth()); ExposedDropdownMenu(open, { open = false }) { listOf("Бензин","Дизель","Газ","Гибрид","Электро").forEach { DropdownMenuItem(text = { Text(it) }, onClick = { fuel = it; open = false }) } } } } }, confirmButton = { TextButton(onClick = { if (brand.isNotBlank() && model.isNotBlank()) onSave(Car(car?.id ?: 0, brand.trim(), model.trim(), year.toIntOrNull() ?: 2020, plate.trim(), vin.trim(), fuel, mileage.toIntOrNull() ?: 0)) }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun ExpenseDialog(carId: Long, onDismiss: () -> Unit, onSave: (Expense) -> Unit) {
    val types = listOf("Заправка","ТО","Ремонт","Страховка","Мойка","Парковка","Шины","Налог","Другое")
    var type by remember { mutableStateOf(types[0]) }; var title by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var mileage by remember { mutableStateOf("") }; var liters by remember { mutableStateOf("") }; var details by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Новый расход") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { var open by remember { mutableStateOf(false) }; ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = !open }) { OutlinedTextField(type, {}, readOnly = true, label = { Text("Категория") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) }, modifier = Modifier.menuAnchor().fillMaxWidth()); ExposedDropdownMenu(open, { open = false }) { types.forEach { DropdownMenuItem(text = { Text(it) }, onClick = { type = it; open = false }) } } }; Field("Название / описание", title) { title = it }; Field("Сумма, ₽", amount, KeyboardType.Decimal) { amount = it }; Field("Пробег, км", mileage, KeyboardType.Number) { mileage = it }; if (type == "Заправка") Field("Литры", liters, KeyboardType.Decimal) { liters = it }; Field("Дополнительно", details) { details = it } } }, confirmButton = { TextButton(onClick = { val sum = amount.replace(',', '.').toDoubleOrNull(); if (title.isNotBlank() && sum != null && sum >= 0) onSave(Expense(carId = carId, type = type, title = title.trim(), amount = sum, mileage = mileage.toIntOrNull() ?: 0, details = details, liters = liters.replace(',', '.').toDoubleOrNull() ?: 0.0)) }) { Text("Сохранить") } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } })
}
@Composable private fun Field(label: String, value: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) { OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = keyboard), modifier = Modifier.fillMaxWidth()) }
private fun money(v: Double): String = String.format(Locale("ru", "RU"), "%,.0f ₽", v)
