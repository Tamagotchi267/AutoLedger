package ru.autoledger.app.data

data class Car(
    val id: Long = 0,
    val brand: String,
    val model: String,
    val year: Int,
    val plate: String = "",
    val vin: String = "",
    val fuel: String = "Бензин",
    val mileage: Int = 0,
    val purchaseDate: Long = 0L,
    val purchasePrice: Double = 0.0
) {
    val title: String get() = "$brand $model".trim()
}
