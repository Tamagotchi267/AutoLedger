package ru.autoledger.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "autoledger.db", null, 6) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE cars (id INTEGER PRIMARY KEY AUTOINCREMENT, brand TEXT NOT NULL, model TEXT NOT NULL, year INTEGER NOT NULL, plate TEXT, vin TEXT, fuel TEXT, mileage INTEGER NOT NULL DEFAULT 0, purchaseDate INTEGER NOT NULL DEFAULT 0, purchasePrice REAL NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, mileage INTEGER NOT NULL DEFAULT 0, details TEXT, liters REAL NOT NULL DEFAULT 0, includeInCostPerKm INTEGER NOT NULL DEFAULT 1, fullTank INTEGER NOT NULL DEFAULT 0, receiptPath TEXT NOT NULL DEFAULT '', FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE)")
        db.execSQL("CREATE TABLE maintenance_reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER NOT NULL, title TEXT NOT NULL, dueDate INTEGER NOT NULL DEFAULT 0, dueMileage INTEGER NOT NULL DEFAULT 0, notes TEXT, completed INTEGER NOT NULL DEFAULT 0, intervalMonths INTEGER NOT NULL DEFAULT 0, intervalKm INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE expenses ADD COLUMN includeInCostPerKm INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 3) db.execSQL("ALTER TABLE expenses ADD COLUMN fullTank INTEGER NOT NULL DEFAULT 0")
        if (oldVersion < 4) db.execSQL("CREATE TABLE maintenance_reminders (id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER NOT NULL, title TEXT NOT NULL, dueDate INTEGER NOT NULL DEFAULT 0, dueMileage INTEGER NOT NULL DEFAULT 0, notes TEXT, completed INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE)")
        if (oldVersion < 5) {
            db.execSQL("ALTER TABLE cars ADD COLUMN purchaseDate INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE cars ADD COLUMN purchasePrice REAL NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE maintenance_reminders ADD COLUMN intervalMonths INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE maintenance_reminders ADD COLUMN intervalKm INTEGER NOT NULL DEFAULT 0")
        }
        if (oldVersion < 6) db.execSQL("ALTER TABLE expenses ADD COLUMN receiptPath TEXT NOT NULL DEFAULT ''")
    }

    fun cars(): List<Car> {
        val result = mutableListOf<Car>()
        readableDatabase.rawQuery("SELECT id,brand,model,year,plate,vin,fuel,mileage,purchaseDate,purchasePrice FROM cars ORDER BY id DESC", null).use { c ->
            while (c.moveToNext()) result += Car(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getString(4) ?: "", c.getString(5) ?: "", c.getString(6) ?: "Бензин", c.getInt(7), c.getLong(8), c.getDouble(9))
        }
        return result
    }
    fun saveCar(car: Car) {
        val v = android.content.ContentValues().apply { put("brand",car.brand); put("model",car.model); put("year",car.year); put("plate",car.plate); put("vin",car.vin); put("fuel",car.fuel); put("mileage",car.mileage); put("purchaseDate",car.purchaseDate); put("purchasePrice",car.purchasePrice) }
        if (car.id == 0L) writableDatabase.insert("cars", null, v) else writableDatabase.update("cars", v, "id=?", arrayOf(car.id.toString()))
    }
    fun deleteCar(id: Long) { writableDatabase.delete("maintenance_reminders", "carId=?", arrayOf(id.toString())); writableDatabase.delete("expenses", "carId=?", arrayOf(id.toString())); writableDatabase.delete("cars", "id=?", arrayOf(id.toString())) }
    fun expenses(carId: Long): List<Expense> {
        val result = mutableListOf<Expense>()
        readableDatabase.rawQuery("SELECT id,carId,type,title,amount,date,mileage,details,liters,includeInCostPerKm,fullTank,receiptPath FROM expenses WHERE carId=? ORDER BY date DESC,id DESC", arrayOf(carId.toString())).use { c ->
            while (c.moveToNext()) result += Expense(c.getLong(0),c.getLong(1),c.getString(2),c.getString(3),c.getDouble(4),c.getLong(5),c.getInt(6),c.getString(7) ?: "",c.getDouble(8),c.getInt(9) != 0,c.getInt(10) != 0,c.getString(11) ?: "")
        }
        return result
    }
    fun saveExpense(e: Expense) {
        val v = android.content.ContentValues().apply { put("carId",e.carId); put("type",e.type); put("title",e.title); put("amount",e.amount); put("date",e.date); put("mileage",e.mileage); put("details",e.details); put("liters",e.liters); put("includeInCostPerKm", if (e.includeInCostPerKm) 1 else 0); put("fullTank", if (e.fullTank) 1 else 0); put("receiptPath", e.receiptPath) }
        if (e.id == 0L) writableDatabase.insert("expenses", null, v) else writableDatabase.update("expenses", v, "id=?", arrayOf(e.id.toString()))
    }
    fun deleteExpense(id: Long) { writableDatabase.delete("expenses", "id=?", arrayOf(id.toString())) }

    fun reminders(): List<MaintenanceReminder> {
        val result = mutableListOf<MaintenanceReminder>()
        readableDatabase.rawQuery("SELECT id,carId,title,dueDate,dueMileage,notes,completed,intervalMonths,intervalKm FROM maintenance_reminders ORDER BY completed ASC,dueDate ASC,dueMileage ASC,id DESC", null).use { c ->
            while (c.moveToNext()) result += MaintenanceReminder(c.getLong(0), c.getLong(1), c.getString(2), c.getLong(3), c.getInt(4), c.getString(5) ?: "", c.getInt(6) != 0, c.getInt(7), c.getInt(8))
        }
        return result
    }
    fun saveReminder(reminder: MaintenanceReminder) {
        val values = android.content.ContentValues().apply {
            put("carId", reminder.carId); put("title", reminder.title); put("dueDate", reminder.dueDate)
            put("dueMileage", reminder.dueMileage); put("notes", reminder.notes); put("completed", if (reminder.completed) 1 else 0); put("intervalMonths", reminder.intervalMonths); put("intervalKm", reminder.intervalKm)
        }
        if (reminder.id == 0L) writableDatabase.insert("maintenance_reminders", null, values)
        else writableDatabase.update("maintenance_reminders", values, "id=?", arrayOf(reminder.id.toString()))
    }
    fun completeReminder(id: Long) {
        val db = writableDatabase
        val reminder = reminders().firstOrNull { it.id == id } ?: return
        if (reminder.intervalMonths > 0 || reminder.intervalKm > 0) {
            val nextDate = if (reminder.dueDate > 0L && reminder.intervalMonths > 0) {
                java.util.Calendar.getInstance().apply { timeInMillis = reminder.dueDate; add(java.util.Calendar.MONTH, reminder.intervalMonths) }.timeInMillis
            } else reminder.dueDate
            val currentMileage = cars().firstOrNull { it.id == reminder.carId }?.mileage ?: 0
            val latestRecordedMileage = expenses(reminder.carId).maxOfOrNull { it.mileage } ?: 0
            val mileageBase = maxOf(reminder.dueMileage, currentMileage, latestRecordedMileage)
            val nextMileage = if (reminder.intervalKm > 0) mileageBase + reminder.intervalKm else reminder.dueMileage
            db.execSQL("UPDATE maintenance_reminders SET dueDate=?, dueMileage=?, completed=0 WHERE id=?", arrayOf(nextDate, nextMileage, id))
        } else db.execSQL("UPDATE maintenance_reminders SET completed=1 WHERE id=?", arrayOf(id))
    }
    fun deleteReminder(id: Long) { writableDatabase.delete("maintenance_reminders", "id=?", arrayOf(id.toString())) }


    fun exportBackup(output: OutputStream) {
        val root = JSONObject().put("format", "AutoLedgerBackup").put("version", 2).put("createdAt", System.currentTimeMillis())
        val carArray = JSONArray()
        val expenseArray = JSONArray()
        cars().forEach { car ->
            carArray.put(JSONObject().put("id", car.id).put("brand", car.brand).put("model", car.model).put("year", car.year).put("plate", car.plate).put("vin", car.vin).put("fuel", car.fuel).put("mileage", car.mileage).put("purchaseDate", car.purchaseDate).put("purchasePrice", car.purchasePrice))
            expenses(car.id).forEach { expense ->
                expenseArray.put(JSONObject().put("id", expense.id).put("carId", expense.carId).put("type", expense.type).put("title", expense.title).put("amount", expense.amount).put("date", expense.date).put("mileage", expense.mileage).put("details", expense.details).put("liters", expense.liters).put("includeInCostPerKm", expense.includeInCostPerKm).put("fullTank", expense.fullTank).put("receiptPath", expense.receiptPath))
            }
        }
        val reminderArray = JSONArray()
        reminders().forEach { reminder -> reminderArray.put(JSONObject().put("id", reminder.id).put("carId", reminder.carId).put("title", reminder.title).put("dueDate", reminder.dueDate).put("dueMileage", reminder.dueMileage).put("notes", reminder.notes).put("completed", reminder.completed).put("intervalMonths", reminder.intervalMonths).put("intervalKm", reminder.intervalKm)) }
        root.put("cars", carArray).put("expenses", expenseArray).put("reminders", reminderArray)
        output.write(root.toString(2).toByteArray(Charsets.UTF_8))
        output.flush()
    }

    fun importBackup(input: InputStream) {
        val bytes = input.readBytes()
        require(bytes.isNotEmpty() && bytes.size <= 20 * 1024 * 1024) { "Размер файла должен быть от 1 байта до 20 МБ" }
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        require(root.getString("format") == "AutoLedgerBackup") { "Это не резервная копия AutoLedger" }
        val backupVersion = root.getInt("version")
        require(backupVersion in 1..2) { "Версия резервной копии не поддерживается" }
        val carArray = root.getJSONArray("cars")
        val expenseArray = root.getJSONArray("expenses")
        val reminderArray = root.optJSONArray("reminders") ?: JSONArray()
        val carIds = mutableSetOf<Long>()
        val expenseIds = mutableSetOf<Long>()
        val reminderIds = mutableSetOf<Long>()
        for (i in 0 until carArray.length()) {
            val car = carArray.getJSONObject(i)
            require(car.getLong("id") > 0 && carIds.add(car.getLong("id"))) { "Некорректные или повторяющиеся ID автомобилей" }
            require(car.getString("brand").isNotBlank() && car.getString("model").isNotBlank()) { "В копии найден автомобиль без марки или модели" }
        }
        for (i in 0 until expenseArray.length()) {
            val expense = expenseArray.getJSONObject(i)
            require(expense.getLong("id") > 0 && expenseIds.add(expense.getLong("id"))) { "Некорректные или повторяющиеся ID расходов" }
            require(carIds.contains(expense.getLong("carId"))) { "Расход ссылается на отсутствующий автомобиль" }
            require(expense.getDouble("amount") >= 0 && expense.optDouble("liters", 0.0) >= 0) { "В копии найдена некорректная сумма или объём" }
        }
        for (i in 0 until reminderArray.length()) {
            val reminder = reminderArray.getJSONObject(i)
            require(reminder.getLong("id") > 0 && reminderIds.add(reminder.getLong("id"))) { "Некорректные или повторяющиеся ID напоминаний" }
            require(carIds.contains(reminder.getLong("carId")) && reminder.getString("title").isNotBlank()) { "Напоминание ссылается на отсутствующий автомобиль или не имеет названия" }
            require(reminder.optLong("dueDate", 0L) >= 0 && reminder.optInt("dueMileage", 0) >= 0) { "Некорректный срок напоминания" }
        }
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("maintenance_reminders", null, null)
            db.delete("expenses", null, null)
            db.delete("cars", null, null)
            for (i in 0 until carArray.length()) {
                val car = carArray.getJSONObject(i)
                val values = android.content.ContentValues().apply {
                    put("id", car.getLong("id")); put("brand", car.getString("brand")); put("model", car.getString("model"))
                    put("year", car.getInt("year")); put("plate", car.optString("plate", "")); put("vin", car.optString("vin", ""))
                    put("fuel", car.optString("fuel", "Бензин")); put("mileage", car.optInt("mileage", 0)); put("purchaseDate", car.optLong("purchaseDate", 0L)); put("purchasePrice", car.optDouble("purchasePrice", 0.0))
                }
                db.insertOrThrow("cars", null, values)
            }
            for (i in 0 until expenseArray.length()) {
                val expense = expenseArray.getJSONObject(i)
                val values = android.content.ContentValues().apply {
                    put("id", expense.getLong("id")); put("carId", expense.getLong("carId")); put("type", expense.getString("type"))
                    put("title", expense.getString("title")); put("amount", expense.getDouble("amount")); put("date", expense.getLong("date"))
                    put("mileage", expense.optInt("mileage", 0)); put("details", expense.optString("details", ""))
                    put("liters", expense.optDouble("liters", 0.0)); put("includeInCostPerKm", if (expense.optBoolean("includeInCostPerKm", true)) 1 else 0); put("fullTank", if (expense.optBoolean("fullTank", false)) 1 else 0); put("receiptPath", expense.optString("receiptPath", ""))
                }
                db.insertOrThrow("expenses", null, values)
            }
            for (i in 0 until reminderArray.length()) {
                val reminder = reminderArray.getJSONObject(i)
                val values = android.content.ContentValues().apply {
                    put("id", reminder.getLong("id")); put("carId", reminder.getLong("carId")); put("title", reminder.getString("title"))
                    put("dueDate", reminder.optLong("dueDate", 0L)); put("dueMileage", reminder.optInt("dueMileage", 0))
                    put("notes", reminder.optString("notes", "")); put("completed", if (reminder.optBoolean("completed", false)) 1 else 0); put("intervalMonths", reminder.optInt("intervalMonths", 0)); put("intervalKm", reminder.optInt("intervalKm", 0))
                }
                db.insertOrThrow("maintenance_reminders", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

}


data class MaintenanceReminder(
    val id: Long = 0,
    val carId: Long,
    val title: String,
    val dueDate: Long = 0L,
    val dueMileage: Int = 0,
    val notes: String = "",
    val completed: Boolean = false,
    val intervalMonths: Int = 0,
    val intervalKm: Int = 0
)
