package ru.autoledger.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import ru.autoledger.app.data.AppDatabase
import java.util.concurrent.TimeUnit

class ReminderNotificationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result = try {
        val db = AppDatabase(applicationContext)
        val cars = db.cars()
        val reminders = db.reminders()
        val preferences = applicationContext.getSharedPreferences("reminder_notifications", Context.MODE_PRIVATE)
        val activeKeys = reminders.filter { !it.completed }.map { "reminder_${it.id}" }.toSet()
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith("reminder_") && it !in activeKeys }.forEach(editor::remove)

        val mileageByCar = cars.associate { car ->
            car.id to maxOf(car.mileage, db.expenses(car.id).maxOfOrNull { it.mileage } ?: 0)
        }
        val now = System.currentTimeMillis()
        createNotificationChannel(applicationContext)
        reminders.forEach { reminder ->
            val dueByDate = reminder.dueDate > 0L && reminder.dueDate <= now
            val dueByMileage = reminder.dueMileage > 0 && (mileageByCar[reminder.carId] ?: 0) >= reminder.dueMileage
            val key = "reminder_${reminder.id}"
            if (!reminder.completed && (dueByDate || dueByMileage)) {
                if (!preferences.getBoolean(key, false)) {
                    val car = cars.firstOrNull { it.id == reminder.carId }
                    if (showNotification(applicationContext, reminder.id, reminder.title, car?.title ?: "Автомобиль")) {
                        editor.putBoolean(key, true)
                    }
                }
            } else {
                editor.remove(key)
            }
        }
        editor.apply()
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }

    companion object {
        private const val CHANNEL_ID = "maintenance_reminders"

        fun schedule(context: Context) {
            val periodic = PeriodicWorkRequestBuilder<ReminderNotificationWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "autoledger-maintenance-reminders",
                ExistingPeriodicWorkPolicy.UPDATE,
                periodic
            )
            WorkManager.getInstance(context).enqueueUniqueWork(
                "autoledger-maintenance-reminders-now",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<ReminderNotificationWorker>().build()
            )
        }

        private fun createNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(CHANNEL_ID, "Напоминания об обслуживании", NotificationManager.IMPORTANCE_DEFAULT)
                channel.description = "Уведомления о наступивших сроках обслуживания автомобиля"
                manager.createNotificationChannel(channel)
            }
        }

        private fun showNotification(context: Context, id: Long, title: String, car: String): Boolean {
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context, id.toInt(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("AutoLedger: пора обслужить автомобиль")
                .setContentText("$car — $title")
                .setStyle(NotificationCompat.BigTextStyle().bigText("$car: $title"))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            try {
                NotificationManagerCompat.from(context).notify(id.toInt(), notification)
                return true
            } catch (_: SecurityException) {
                // Retry on a later check if notification permission is granted afterward.
                return false
            }
        }
    }
}
