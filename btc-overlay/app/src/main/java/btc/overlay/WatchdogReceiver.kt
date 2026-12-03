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
        val hung = LiveState.running && System.currentTimeMillis() - prefs.alive > 150_000          // alive but not computing: also a stop
        if (LiveState.running && !hung) { if (prefs.killNotified) { prefs.killNotified = false; clearNotice(ctx) }; schedule(ctx); return }          // recovered: the notice goes and a later real stop is announced again
        // the flag stays up (it is what the card on the main screen reads); it is cleared only when the user stops or starts the panel
        if (!prefs.killNotified) { prefs.killNotified = true; notifyKilled(ctx, prefs.alive) }
        if (hung) schedule(ctx)
    }

    companion object {
        private const val EVERY_MS = 3 * 60_000L
        private fun pending(ctx: Context) = PendingIntent.getBroadcast(ctx, 7, Intent(ctx, WatchdogReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        /** Inexact on purpose (no special permission): the system may deliver it late while the phone sleeps. */
        fun schedule(ctx: Context) { runCatching { ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + EVERY_MS, pending(ctx)) } }
        fun cancel(ctx: Context) { runCatching { ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx)) } }
        /** "HH:mm", with the date when it was not today. */
        fun whenText(t: Long): String { if (t <= 0) return "hora desconhecida"; val day = SimpleDateFormat("yyyyMMdd", Locale.US)
            return SimpleDateFormat(if (day.format(Date(t)) == day.format(Date())) "HH:mm" else "dd/MM HH:mm", Locale.US).format(Date(t)) }
        fun clearNotice(ctx: Context) { runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(77) } }
        fun notifyKilled(ctx: Context, lastAlive: Long) {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("watchdog", "Painel encerrado pelo sistema", NotificationManager.IMPORTANCE_HIGH))
            val at = whenText(lastAlive)
            val n = Notification.Builder(ctx, "watchdog").setSmallIcon(android.R.drawable.stat_notify_error).setContentTitle("FRC Trader parou: você está SEM SINAIS")
                .setContentText("O painel parou sem você mandar (último sinal de vida: $at). Toque para religar.")
                .setStyle(Notification.BigTextStyle().bigText("O painel parou sem você mandar (último sinal de vida: $at). Pode ter sido o sistema economizando bateria, o telefone reiniciado ou uma falha do aplicativo. Nenhum alerta de entrada ou de saída foi entregue desde então. Se você está em uma operação, confira no MetaTrader. Toque para abrir e religar."))
                .setAutoCancel(true).setContentIntent(PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)).build()
            runCatching { nm.notify(77, n) }
        }
    }
}
