package com.khorchika.app

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.khorchika.app.data.RuleKind
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Once a day, every bill that is waiting to be confirmed gets a notification, until it is confirmed. */
object Reminders {
    const val EXTRA_RULE = "rule"
    private const val CHANNEL = "bills"
    private val time: LocalTime = LocalTime.of(9, 0)

    fun allowed(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    fun isPastTime(): Boolean = LocalTime.now() >= time

    /** A few minutes' delay is fine here, so this needs no exact-alarm permission. */
    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        val next = now.with(time).let { if (it > now) it else it.plusDays(1) }
        val intent = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), intent,
        )
    }

    suspend fun show(context: Context) {
        if (!allowed(context)) return
        val app = context.applicationContext as KhorchikaApp
        val dao = app.database.dao()
        val today = LocalDate.now()
        val balances = dao.accounts(today.toEpochDay()).first().associate { it.account.id to it.balance }
        val currency = app.settings.data.first().currency
        val bills = dueBills(dao.rules().first(), balances, today)
        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Bills and payments", NotificationManager.IMPORTANCE_HIGH)
                .apply { description = "Rent, bills and savings that are waiting to be paid" },
        )
        bills.forEach { bill ->
            val rule = bill.item.rule
            val open = PendingIntent.getActivity(
                context,
                rule.id.toInt(),
                Intent(context, MainActivity::class.java).putExtra(EXTRA_RULE, rule.id)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val short = if (bill.shortBy > 0) ". ${bill.item.account.name} is ${currency.format(bill.shortBy)} short" else ""
            val text = "${bill.status(today)}$short"
            manager.notify(
                rule.id.toInt(),
                NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFF0B6E4F.toInt())
                    .setContentTitle("${bill.item.title}: ${currency.format(rule.amount)}")
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setOngoing(true)
                    .setContentIntent(open)
                    .addAction(0, if (rule.kind == RuleKind.TRANSFER) "I've saved it" else "I've paid", open)
                    .build(),
            )
        }
    }

    /** Takes down reminders for anything no longer waiting. */
    fun keepOnly(context: Context, bills: List<DueBill>) {
        val waiting = bills.map { it.item.rule.id.toInt() }.toSet()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.activeNotifications.filter { it.notification.channelId == CHANNEL && it.id !in waiting }
            .forEach { manager.cancel(it.id) }
    }
}

/** Runs for the daily alarm, and after anything that clears or shifts alarms, such as a restart. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                if (intent.action == null || (intent.action == Intent.ACTION_BOOT_COMPLETED && Reminders.isPastTime())) {
                    Reminders.show(context)
                }
                Reminders.schedule(context)
            } finally {
                pending.finish()
            }
        }
    }
}
