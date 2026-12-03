package btc.overlay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import btc.overlay.ui.Theme
import btc.overlay.ui.Theme.dp
import btc.overlay.ui.Theme.dpi

/**
 * Screen reading through MediaProjection, started only from the user's own consent dialog.
 * One frame every [PERIOD_MS] is recognised in memory and recycled at once: nothing is written
 * to disk, no video is recorded. A red chip stays on screen while it runs; tapping it stops
 * the capture immediately, and so does the notification button.
 */
class CaptureService : Service() {
    private val thread = HandlerThread("capture").apply { start() }
    private val h = Handler(thread.looper)
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var chip: TextView? = null
    private var w = 0; private var hgt = 0
    private var busy = false
    private lateinit var settings: RobotSettings

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP || intent == null) { stopSelf(); return START_NOT_STICKY }
        settings = RobotSettings(this)
        startInForeground()
        val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_DATA)
        val mp = data?.let { runCatching { getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra(EXTRA_CODE, 0), it) }.getOrNull() }
        if (mp == null) { stopSelf(); return START_NOT_STICKY }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() { override fun onStop() { stopSelf() } }, h)   // the user revoked it from the system
        val dm = DisplayMetrics(); @Suppress("DEPRECATION") getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(dm)
        w = dm.widthPixels; hgt = dm.heightPixels
        reader = ImageReader.newInstance(w, hgt, PixelFormat.RGBA_8888, 2)
        display = mp.createVirtualDisplay("btc-signal", w, hgt, dm.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader!!.surface, null, h)
        RobotHub.captureActive = true
        showChip()
        h.postDelayed(tick, PERIOD_MS)
        return START_NOT_STICKY
    }

    private val tick = object : Runnable { override fun run() { frame(); h.postDelayed(this, PERIOD_MS) } }

    private fun frame() {
        val image = runCatching { reader?.acquireLatestImage() }.getOrNull() ?: return
        // read only while MetaTrader is in front; any other app's frame is dropped unread
        val front = RobotHub.accessibility?.foregroundPackage()
        if (busy || front == null || front !in RobotAccessibilityService.ALLOWED) { image.close(); if (front == null || front !in RobotAccessibilityService.ALLOWED) RobotHub.ocr = emptyList(); return }
        val bmp = try {
            val plane = image.planes[0]; val rowPad = plane.rowStride - plane.pixelStride * image.width
            val full = Bitmap.createBitmap(image.width + rowPad / plane.pixelStride, image.height, Bitmap.Config.ARGB_8888)
            full.copyPixelsFromBuffer(plane.buffer)
            if (rowPad == 0) full else Bitmap.createBitmap(full, 0, 0, image.width, image.height).also { full.recycle() }
        } catch (e: Exception) { null } finally { image.close() }
        if (bmp == null) return
        // privacy zones and our own panel are painted black before anything is recognised
        val canvas = Canvas(bmp); val black = Paint().apply { color = Color.BLACK }
        for (z in settings.zones(bmp.width, bmp.height) + listOfNotNull(RobotHub.panelBox))
            canvas.drawRect(z.l.toFloat(), z.t.toFloat(), z.r.toFloat(), z.b.toFloat(), black)
        busy = true
        Ocr.read(bmp) { items -> bmp.recycle(); busy = false; if (items != null) { RobotHub.ocr = items; RobotHub.ocrAt = System.currentTimeMillis() } }
    }

    private fun showChip() {
        val wm = getSystemService(WindowManager::class.java)
        val v = TextView(this).apply {
            text = "● LENDO A TELA · toque para parar"; textSize = 11f; typeface = Theme.BOLD; setTextColor(Color.WHITE)
            setPadding(dpi(10), dpi(5), dpi(10), dpi(5))
            background = GradientDrawable().apply { cornerRadius = dp(12f); setColor(Color.parseColor("#E6DC2626")) }
            setOnClickListener { stopSelf() }
        }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dpi(30) }
        if (runCatching { wm.addView(v, lp) }.isSuccess) chip = v
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        runCatching { display?.release() }; runCatching { reader?.close() }; runCatching { projection?.stop() }
        chip?.let { c -> runCatching { getSystemService(WindowManager::class.java).removeView(c) } }
        RobotHub.captureActive = false; RobotHub.ocr = emptyList(); RobotHub.ocrAt = 0
        thread.quitSafely()
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("capture", "Leitura da tela", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = Notification.Builder(this, "capture").setContentTitle("BTC Signal está lendo a tela")
            .setContentText("Somente o MetaTrader, em memória, sem gravar. Toque em Parar para encerrar.")
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Parar", stop).build()).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(2, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION) else startForeground(2, n)
    }

    companion object {
        const val PERIOD_MS = 1200L
        private const val ACTION_STOP = "btc.overlay.STOP_CAPTURE"; private const val EXTRA_CODE = "code"; private const val EXTRA_DATA = "data"
        /** [data] is the result of the system's own consent dialog; without it nothing can be captured. */
        fun start(ctx: Context, resultCode: Int, data: Intent) =
            ctx.startForegroundService(Intent(ctx, CaptureService::class.java).putExtra(EXTRA_CODE, resultCode).putExtra(EXTRA_DATA, data))
        fun stop(ctx: Context) { ctx.stopService(Intent(ctx, CaptureService::class.java)) }
    }
}
