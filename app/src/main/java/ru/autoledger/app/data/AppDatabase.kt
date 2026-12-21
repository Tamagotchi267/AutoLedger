package ru.autoledger.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "autoledger.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE cars (id INTEGER PRIMARY KEY AUTOINCREMENT, brand TEXT NOT NULL, model TEXT NOT NULL, year INTEGER NOT NULL, plate TEXT, vin TEXT, fuel TEXT, mileage INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, mileage INTEGER NOT NULL DEFAULT 0, details TEXT, liters REAL NOT NULL DEFAULT 0, includeInCostPerKm INTEGER NOT NULL DEFAULT 1, fullTank INTEGER NOT NULL DEFAULT 0, FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE expenses ADD COLUMN includeInCostPerKm INTEGER NOT NULL DEFAULT 1")
        if (oldVersion < 3) db.execSQL("ALTER TABLE expenses ADD COLUMN fullTank INTEGER NOT NULL DEFAULT 0")
    }

    fun cars(): List<Car> {
        val result = mutableListOf<Car>()
        readableDatabase.rawQuery("SELECT id,brand,model,year,plate,vin,fuel,mileage FROM cars ORDER BY id DESC", null).use { c ->
            while (c.moveToNext()) result += Car(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3), c.getString(4) ?: "", c.getString(5) ?: "", c.getString(6) ?: "Бензин", c.getInt(7))
        }
        return result
    }
    fun saveCar(car: Car) {
        val v = android.content.ContentValues().apply { put("brand",car.brand); put("model",car.model); put("year",car.year); put("plate",car.plate); put("vin",car.vin); put("fuel",car.fuel); put("mileage",car.mileage) }
        if (car.id == 0L) writableDatabase.insert("cars", null, v) else writableDatabase.update("cars", v, "id=?", arrayOf(car.id.toString()))
    }
    fun deleteCar(id: Long) { writableDatabase.delete("expenses", "carId=?", arrayOf(id.toString())); writableDatabase.delete("cars", "id=?", arrayOf(id.toString())) }
    fun expenses(carId: Long): List<Expense> {
        val result = mutableListOf<Expense>()
        readableDatabase.rawQuery("SELECT id,carId,type,title,amount,date,mileage,details,liters,includeInCostPerKm,fullTank FROM expenses WHERE carId=? ORDER BY date DESC,id DESC", arrayOf(carId.toString())).use { c ->
            while (c.moveToNext()) result += Expense(c.getLong(0),c.getLong(1),c.getString(2),c.getString(3),c.getDouble(4),c.getLong(5),c.getInt(6),c.getString(7) ?: "",c.getDouble(8),c.getInt(9) != 0,c.getInt(10) != 0)
        }
        return result
    }
    fun saveExpense(e: Expense) {
        val v = android.content.ContentValues().apply { put("carId",e.carId); put("type",e.type); put("title",e.title); put("amount",e.amount); put("date",e.date); put("mileage",e.mileage); put("details",e.details); put("liters",e.liters); put("includeInCostPerKm", if (e.includeInCostPerKm) 1 else 0); put("fullTank", if (e.fullTank) 1 else 0) }
        if (e.id == 0L) writableDatabase.insert("expenses", null, v) else writableDatabase.update("expenses", v, "id=?", arrayOf(e.id.toString()))
    }
    fun deleteExpense(id: Long) { writableDatabase.delete("expenses", "id=?", arrayOf(id.toString())) }

    fun exportBackup(output: OutputStream) {
        val root = JSONObject().put("format", "AutoLedgerBackup").put("version", 1).put("createdAt", System.currentTimeMillis())
        val carArray = JSONArray()
        val expenseArray = JSONArray()
        cars().forEach { car ->
            carArray.put(JSONObject().put("id", car.id).put("brand", car.brand).put("model", car.model).put("year", car.year).put("plate", car.plate).put("vin", car.vin).put("fuel", car.fuel).put("mileage", car.mileage))
            expenses(car.id).forEach { expense ->
                expenseArray.put(JSONObject().put("id", expense.id).put("carId", expense.carId).put("type", expense.type).put("title", expense.title).put("amount", expense.amount).put("date", expense.date).put("mileage", expense.mileage).put("details", expense.details).put("liters", expense.liters).put("includeInCostPerKm", expense.includeInCostPerKm).put("fullTank", expense.fullTank))
            }
        }
        root.put("cars", carArray).put("expenses", expenseArray)
        output.write(root.toString(2).toByteArray(Charsets.UTF_8))
        output.flush()
    }

    fun importBackup(input: InputStream) {
        val bytes = input.readBytes()
        require(bytes.isNotEmpty() && bytes.size <= 20 * 1024 * 1024) { "Размер файла должен быть от 1 байта до 20 МБ" }
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        require(root.getString("format") == "AutoLedgerBackup") { "Это не резервная копия AutoLedger" }
        require(root.getInt("version") == 1) { "Версия резервной копии не поддерживается" }
        val carArray = root.getJSONArray("cars")
        val expenseArray = root.getJSONArray("expenses")
        val carIds = mutableSetOf<Long>()
        val expenseIds = mutableSetOf<Long>()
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
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("expenses", null, null)
            db.delete("cars", null, null)
            for (i in 0 until carArray.length()) {
                val car = carArray.getJSONObject(i)
                val values = android.content.ContentValues().apply {
                    put("id", car.getLong("id")); put("brand", car.getString("brand")); put("model", car.getString("model"))
                    put("year", car.getInt("year")); put("plate", car.optString("plate", "")); put("vin", car.optString("vin", ""))
                    put("fuel", car.optString("fuel", "Бензин")); put("mileage", car.optInt("mileage", 0))
                }
                db.insertOrThrow("cars", null, values)
            }
            for (i in 0 until expenseArray.length()) {
                val expense = expenseArray.getJSONObject(i)
                val values = android.content.ContentValues().apply {
                    put("id", expense.getLong("id")); put("carId", expense.getLong("carId")); put("type", expense.getString("type"))
                    put("title", expense.getString("title")); put("amount", expense.getDouble("amount")); put("date", expense.getLong("date"))
                    put("mileage", expense.optInt("mileage", 0)); put("details", expense.optString("details", ""))
                    put("liters", expense.optDouble("liters", 0.0)); put("includeInCostPerKm", if (expense.optBoolean("includeInCostPerKm", true)) 1 else 0); put("fullTank", if (expense.optBoolean("fullTank", false)) 1 else 0)
                }
                db.insertOrThrow("expenses", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

}
