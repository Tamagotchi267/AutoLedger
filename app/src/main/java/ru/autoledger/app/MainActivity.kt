package ru.autoledger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.QueryStats
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.room.Room
import ru.autoledger.app.data.AppDatabase
import ru.autoledger.app.data.Expense
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Bg = Color(0xFF0B0D12)
private val Surface = Color(0xFF151922)
private val Surface2 = Color(0xFF1D2330)
private val Accent = Color(0xFFB7F36B)
private val Muted = Color(0xFF929AAA)
private val White = Color(0xFFF4F6FA)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).expenseDao()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, onPrimary = Bg, background = Bg, surface = Surface, onSurface = White)) {
                AutoLedgerApp(dao)
            }
        }
    }
}

@Composable
private fun AutoLedgerApp(dao: ru.autoledger.app.data.ExpenseDao) {
    val expenses by dao.observeAll().collectAsStateWithLifecycle(initialValue = emptyList())
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    val total = expenses.sumOf { it.amount }
    val monthStart = remember { java.util.Calendar.getInstance().apply { set(java.util.Calendar.DAY_OF_MONTH, 1); set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis }
    val monthTotal = expenses.filter { it.dateMillis >= monthStart }.sumOf { it.amount }

    Scaffold(containerColor = Bg, bottomBar = {
        NavigationBar(containerColor = Surface, contentColor = Muted) {
            NavigationBarItem(selected = tab == 0, onClick = { tab = 0 }, icon = { Icon(Icons.Default.Home, null) }, label = { Text("Обзор") })
            NavigationBarItem(selected = tab == 1, onClick = { tab = 1 }, icon = { Icon(Icons.Default.ReceiptLong, null) }, label = { Text("История") })
            NavigationBarItem(selected = tab == 2, onClick = { tab = 2 }, icon = { Icon(Icons.Default.QueryStats, null) }, label = { Text("Аналитика") })
        }
    }, floatingActionButton = {
        FloatingActionButton(onClick = { showAdd = true }, containerColor = Accent, contentColor = Bg, shape = CircleShape) { Icon(Icons.Default.Add, "Добавить расход") }
    }) { padding ->
        when (tab) {
            0 -> Dashboard(expenses, total, monthTotal, Modifier.padding(padding))
            1 -> History(expenses, dao, Modifier.padding(padding))
            else -> Analytics(expenses, total, monthTotal, Modifier.padding(padding))
        }
    }
    if (showAdd) AddExpenseDialog(onDismiss = { showAdd = false }, onSave = { expense ->
        // Insert is launched by the caller's coroutine scope supplied below.
        pendingInsert(expense, dao)
        showAdd = false
    })
}

@Composable
private fun Dashboard(expenses: List<Expense>, total: Double, monthTotal: Double, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Bg).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("AUTOLEDGER", color = Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                Text("Твои расходы под контролем", color = White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
            }
            Box(Modifier.size(44.dp).background(Surface2, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.DirectionsCar, null, tint = Accent) }
        }
        Spacer(Modifier.height(22.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp)) {
                Text("РАСХОДЫ В ЭТОМ МЕСЯЦЕ", color = Muted, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Spacer(Modifier.height(8.dp))
                Text(money(monthTotal), color = White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Metric("Всего учтено", money(total))
                    Metric("Операций", expenses.size.toString())
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Последние операции", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${expenses.size} записей", color = Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(10.dp))
        if (expenses.isEmpty()) EmptyState() else LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(expenses.take(5), key = { it.id }) { ExpenseRow(it) }
        }
    }
}

@Composable
private fun History(expenses: List<Expense>, dao: ru.autoledger.app.data.ExpenseDao, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Bg).padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(26.dp)); Text("История", color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Все расходы на автомобиль", color = Muted)
        Spacer(Modifier.height(18.dp))
        if (expenses.isEmpty()) EmptyState() else LazyColumn(contentPadding = PaddingValues(bottom = 90.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            items(expenses, key = { it.id }) { expense ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { ExpenseRow(expense) }
                    Text("Удалить", color = Color(0xFFFF7777), modifier = Modifier.clickable { pendingDelete(expense.id, dao) }.padding(start = 8.dp))
                }
            }
        }
    }
}

@Composable
private fun Analytics(expenses: List<Expense>, total: Double, monthTotal: Double, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().background(Bg).padding(20.dp)) {
        Spacer(Modifier.height(10.dp)); Text("Аналитика", color = White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Text("Структура расходов", color = Muted)
        Spacer(Modifier.height(22.dp))
        MetricCard("За всё время", money(total), "Сумма всех сохранённых операций")
        Spacer(Modifier.height(12.dp)); MetricCard("За текущий месяц", money(monthTotal), "Расходы с начала месяца")
        Spacer(Modifier.height(22.dp)); Text("По категориям", color = White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        val grouped = expenses.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.amount } }.toList().sortedByDescending { it.second }
        if (grouped.isEmpty()) Text("Добавь первую операцию — здесь появится статистика.", color = Muted)
        grouped.forEach { (category, amount) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(category, color = White); Text(money(amount), color = Accent, fontWeight = FontWeight.SemiBold) }
                Spacer(Modifier.height(6.dp)); LinearProgressIndicator(progress = { if (total > 0) (amount / total).toFloat().coerceIn(0f, 1f) else 0f }, modifier = Modifier.fillMaxWidth().height(5.dp), color = Accent, trackColor = Surface2)
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) { Column { Text(label, color = Muted, fontSize = 12.sp); Text(value, color = White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) } }
@Composable
private fun MetricCard(title: String, value: String, subtitle: String) { Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(18.dp)) { Text(title, color = Muted); Text(value, color = White, fontSize = 25.sp, fontWeight = FontWeight.Bold); Text(subtitle, color = Muted, fontSize = 12.sp) } } }
@Composable
private fun ExpenseRow(expense: Expense) {
    Card(colors = CardDefaults.cardColors(containerColor = Surface), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(Surface2, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.DirectionsCar, null, tint = Accent, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(expense.title, color = White, fontWeight = FontWeight.SemiBold); Text("${expense.category} · ${date(expense.dateMillis)}", color = Muted, fontSize = 11.sp) }
            Text(money(expense.amount), color = Accent, fontWeight = FontWeight.Bold)
        }
    }
}
@Composable
private fun EmptyState() { Column(Modifier.fillMaxWidth().padding(top = 35.dp), horizontalAlignment = Alignment.CenterHorizontally) { Box(Modifier.size(62.dp).background(Surface, CircleShape), contentAlignment = Alignment.Center) { Icon(Icons.Default.ReceiptLong, null, tint = Accent, modifier = Modifier.size(27.dp)) }; Spacer(Modifier.height(12.dp)); Text("Пока нет расходов", color = White, fontWeight = FontWeight.SemiBold); Text("Нажми +, чтобы добавить первую запись", color = Muted, fontSize = 12.sp) } }

@Composable
private fun AddExpenseDialog(onDismiss: () -> Unit, onSave: (Expense) -> Unit) {
    var title by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var odometer by remember { mutableStateOf("") }; var category by remember { mutableStateOf("Топливо") }; var note by remember { mutableStateOf("") }
    val categories = listOf("Топливо", "Обслуживание", "Ремонт", "Страховка", "Мойка", "Парковка", "Налоги", "Другое")
    AlertDialog(onDismissRequest = onDismiss, containerColor = Surface, title = { Text("Новый расход", color = White, fontWeight = FontWeight.Bold) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, label = { Text("Название") }, placeholder = { Text("Например, АИ-95") }, singleLine = true)
            OutlinedTextField(amount, { amount = it }, label = { Text("Сумма, ₽") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            OutlinedTextField(odometer, { odometer = it }, label = { Text("Пробег, км (необязательно)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
            var expanded by remember { mutableStateOf(false) }
            Box { OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(category, color = White) }; DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { categories.forEach { item -> DropdownMenuItem(text = { Text(item) }, onClick = { category = item; expanded = false }) } } }
            OutlinedTextField(note, { note = it }, label = { Text("Комментарий (необязательно)") }, minLines = 1, maxLines = 2)
        }
    }, confirmButton = { TextButton(onClick = { val parsed = amount.replace(',', '.').toDoubleOrNull(); if (title.isNotBlank() && parsed != null && parsed > 0) onSave(Expense(title = title.trim(), category = category, amount = parsed, odometer = odometer.toIntOrNull() ?: 0, note = note.trim())) }, enabled = title.isNotBlank() && (amount.replace(',', '.').toDoubleOrNull() ?: 0.0) > 0) { Text("Сохранить", color = Accent) } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = Muted) } })
}

private fun money(value: Double): String = NumberFormat.getNumberInstance(Locale("ru", "RU")).apply { maximumFractionDigits = 0 }.format(value) + " ₽"
private fun date(value: Long): String = SimpleDateFormat("d MMM", Locale("ru")).format(Date(value))

// A small process-wide scope keeps DAO writes independent of composable recomposition.
private val writeScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
private fun pendingInsert(expense: Expense, dao: ru.autoledger.app.data.ExpenseDao) { writeScope.launch { dao.insert(expense) } }
private fun pendingDelete(id: Long, dao: ru.autoledger.app.data.ExpenseDao) { writeScope.launch { dao.delete(id) } }
