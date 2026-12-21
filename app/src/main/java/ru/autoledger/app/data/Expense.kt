package ru.autoledger.app.data

data class Expense(
    val id: Long = 0,
    val carId: Long,
    val type: String,
    val title: String,
    val amount: Double,
    val date: Long = System.currentTimeMillis(),
    val mileage: Int = 0,
    val details: String = "",
    val liters: Double = 0.0,
    val includeInCostPerKm: Boolean = true,
    val fullTank: Boolean = false,
    val receiptPath: String = ""
)
