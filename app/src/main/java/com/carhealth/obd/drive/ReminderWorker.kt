package com.carhealth.obd.drive

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.carhealth.obd.app
import com.carhealth.obd.data.Reminder
import com.carhealth.obd.data.Store
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Once a day, mentions anything overdue, or due in exactly 30, 7, 3, 1 or 0 days. */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val store = applicationContext.app.store
        val today = LocalDate.now()
        val due = dueLines(store, today)
        if (due.isNotEmpty()) Notifier.reminders(applicationContext, due)
        return Result.success()
    }

    companion object {
        /** What is due for every car. With more than one, each line names its car. */
        fun dueLines(store: Store, today: LocalDate): List<String> = store.cars.value.flatMap { car ->
            val odometer = car.profile.odometerKm
            val owner = if (store.cars.value.size > 1) "${car.label}, " else ""
            store.readReminders(car.id).filter { reminder ->
                reminder.state(today, odometer) == Reminder.State.OVERDUE ||
                    reminder.dueDate?.let { today.until(it, java.time.temporal.ChronoUnit.DAYS) in NOTICE_DAYS } == true
            }.map { "$owner${it.kind.label}: ${it.describe(today, odometer).replaceFirstChar(Char::lowercase)}" }
        }

        private val NOTICE_DAYS = listOf(30L, 7L, 3L, 1L, 0L)

        fun schedule(context: Context) {
            // Tests run without WorkManager set up.
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    "reminders", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<ReminderWorker>(1, TimeUnit.DAYS).build(),
                )
            }
        }
    }
}
