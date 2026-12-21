package ru.autoledger.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class AppDatabase(context: Context) : SQLiteOpenHelper(context, "autoledger.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE cars (id INTEGER PRIMARY KEY AUTOINCREMENT, brand TEXT NOT NULL, model TEXT NOT NULL, year INTEGER NOT NULL, plate TEXT, vin TEXT, fuel TEXT, mileage INTEGER NOT NULL DEFAULT 0)")
        db.execSQL("CREATE TABLE expenses (id INTEGER PRIMARY KEY AUTOINCREMENT, carId INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, amount REAL NOT NULL, date INTEGER NOT NULL, mileage INTEGER NOT NULL DEFAULT 0, details TEXT, liters REAL NOT NULL DEFAULT 0, includeInCostPerKm INTEGER NOT NULL DEFAULT 1, FOREIGN KEY(carId) REFERENCES cars(id) ON DELETE CASCADE)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE expenses ADD COLUMN includeInCostPerKm INTEGER NOT NULL DEFAULT 1")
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
        readableDatabase.rawQuery("SELECT id,carId,type,title,amount,date,mileage,details,liters,includeInCostPerKm FROM expenses WHERE carId=? ORDER BY date DESC,id DESC", arrayOf(carId.toString())).use { c ->
            while (c.moveToNext()) result += Expense(c.getLong(0),c.getLong(1),c.getString(2),c.getString(3),c.getDouble(4),c.getLong(5),c.getInt(6),c.getString(7) ?: "",c.getDouble(8),c.getInt(9) != 0)
        }
        return result
    }
    fun saveExpense(e: Expense) {
        val v = android.content.ContentValues().apply { put("carId",e.carId); put("type",e.type); put("title",e.title); put("amount",e.amount); put("date",e.date); put("mileage",e.mileage); put("details",e.details); put("liters",e.liters); put("includeInCostPerKm", if (e.includeInCostPerKm) 1 else 0) }
        if (e.id == 0L) writableDatabase.insert("expenses", null, v) else writableDatabase.update("expenses", v, "id=?", arrayOf(e.id.toString()))
    }
    fun deleteExpense(id: Long) { writableDatabase.delete("expenses", "id=?", arrayOf(id.toString())) }
}
