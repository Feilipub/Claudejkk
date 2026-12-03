package btc.overlay

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Notices that the panel died without the user stopping it. The service raises a flag while it runs and an alarm
 * checks it every few minutes; when the flag is up and the service is gone, the user is TOLD. It never restarts the
 * panel by itself: the system decided to stop it and only the user turns it back on.
 */
class WatchdogReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        val prefs = Prefs(ctx); if (!prefs.runFlag) return
        if (LiveState.running) { schedule(ctx); return }
        prefs.runFlag = false; notifyKilled(ctx, prefs.alive)
    }

    companion object {
        private const val EVERY_MS = 3 * 60_000L
        private fun pending(ctx: Context) = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, WatchdogReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        /** Inexact on purpose (no special permission): the system may deliver it late while the phone sleeps. */
        fun schedule(ctx: Context) { runCatching { ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY_MS, pending(ctx)) } }
        fun cancel(ctx: Context) { runCatching { ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx)) } }
        fun notifyKilled(ctx: Context, lastAlive: Long) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("watchdog", "Painel encerrado pelo sistema", NotificationManager.IMPORTANCE_HIGH))
            val at = if (lastAlive > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(lastAlive)) else "hora desconhecida"
            val n = Notification.Builder(ctx, "watchdog").setSmallIcon(android.R.drawable.stat_notify_error).setContentTitle("FRC Trader parou: você está SEM SINAIS")
                .setContentText("O sistema encerrou o painel (último sinal de vida às $at). Toque para religar.")
                .setStyle(Notification.BigTextStyle().bigText("O sistema encerrou o painel (último sinal de vida às $at). Nenhum alerta de entrada ou de saída foi entregue desde então. Se você está em uma operação, confira no MetaTrader. Toque para abrir e religar."))
                .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)).build()
            runCatching { nm.notify(77, n) }
        }
    }
}
