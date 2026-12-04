package com.nyora.hasan72341.main.ui.assistant

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.nyora.hasan72341.R
import com.nyora.hasan72341.main.ui.MainActivity

/**
 * Holds the MediaProjection used by the assistant's "see my screen" action.
 * Android 14+ requires a mediaProjection foreground service before the
 * projection is created, so the capture lives here rather than in the sheet.
 */
class ScreenCaptureService : Service() {

	private var projection: MediaProjection? = null
	private var reader: ImageReader? = null
	private var display: VirtualDisplay? = null
	private var width = 0
	private var height = 0

	override fun onBind(intent: Intent?): IBinder? = null

	override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
		if (intent?.action == ACTION_STOP) {
			stopSelf()
			return START_NOT_STICKY
		}
		val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
		val data = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
		} else {
			@Suppress("DEPRECATION")
			intent?.getParcelableExtra(EXTRA_DATA)
		}
		if (data == null) {
			stopSelf()
			return START_NOT_STICKY
		}
		startForegroundWithType()
		val manager = getSystemService(MediaProjectionManager::class.java)
		val mediaProjection = runCatching { manager.getMediaProjection(resultCode, data) }.getOrNull()
		if (mediaProjection == null) {
			stopSelf()
			return START_NOT_STICKY
		}
		projection = mediaProjection
		mediaProjection.registerCallback(
			object : MediaProjection.Callback() {
				override fun onStop() {
					cleanup()
					stopSelf()
				}
			},
			Handler(Looper.getMainLooper()),
		)

		val (w, h) = screenMetrics()
		width = w
		height = h
		val density = resources.displayMetrics.densityDpi
		reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
		display = mediaProjection.createVirtualDisplay(
			"yomiko-screen",
			width,
			height,
			density,
			DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
			reader?.surface,
			null,
			Handler(Looper.getMainLooper()),
		)
		instance = this
		return START_NOT_STICKY
	}

	private fun startForegroundWithType() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			val manager = getSystemService(NotificationManager::class.java)
			if (manager.getNotificationChannel(CHANNEL_ID) == null) {
				manager.createNotificationChannel(
					NotificationChannel(
						CHANNEL_ID,
						getString(R.string.assistant_capture_channel),
						NotificationManager.IMPORTANCE_LOW,
					),
				)
			}
		}
		val contentIntent = PendingIntent.getActivity(
			this,
			0,
			Intent(this, MainActivity::class.java),
			PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
		)
		val stopIntent = PendingIntent.getService(
			this,
			1,
			Intent(this, ScreenCaptureService::class.java).setAction(ACTION_STOP),
			PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
		)
		val notification = NotificationCompat.Builder(this, CHANNEL_ID)
			.setSmallIcon(R.drawable.ic_ai_assistant)
			.setContentTitle(getString(R.string.assistant_capture_notification_title))
			.setContentText(getString(R.string.assistant_capture_notification_text))
			.setOngoing(true)
			.setContentIntent(contentIntent)
			.addAction(0, getString(R.string.assistant_capture_stop), stopIntent)
			.build()
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			startForeground(
				NOTIFICATION_ID,
				notification,
				ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
			)
		} else {
			startForeground(NOTIFICATION_ID, notification)
		}
	}

	/** Latest frame of the mirrored display, or null while the first frame is not ready. */
	fun capture(): Bitmap? {
		val imageReader = reader ?: return null
		val image = runCatching { imageReader.acquireLatestImage() }.getOrNull() ?: return null
		try {
			val plane = image.planes.firstOrNull() ?: return null
			val buffer = plane.buffer
			val pixelStride = plane.pixelStride
			val rowStride = plane.rowStride
			val rowPadding = rowStride - pixelStride * width
			val paddedWidth = width + rowPadding / pixelStride
			val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
			padded.copyPixelsFromBuffer(buffer)
			val cropped = Bitmap.createBitmap(padded, 0, 0, width, height)
			if (cropped !== padded) {
				padded.recycle()
			}
			return cropped
		} finally {
			image.close()
		}
	}

	private fun screenMetrics(): Pair<Int, Int> {
		val windowManager = getSystemService(WindowManager::class.java)
		return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			val bounds = windowManager.currentWindowMetrics.bounds
			bounds.width() to bounds.height()
		} else {
			@Suppress("DEPRECATION")
			val metrics = DisplayMetrics().also { windowManager.defaultDisplay.getRealMetrics(it) }
			metrics.widthPixels to metrics.heightPixels
		}
	}

	private fun cleanup() {
		display?.release()
		display = null
		reader?.close()
		reader = null
		projection?.stop()
		projection = null
		if (instance === this) {
			instance = null
		}
	}

	override fun onDestroy() {
		cleanup()
		super.onDestroy()
	}

	companion object {
		const val EXTRA_RESULT_CODE = "result_code"
		const val EXTRA_DATA = "result_data"
		private const val ACTION_STOP = "com.nyora.hasan72341.assistant.STOP_CAPTURE"
		private const val CHANNEL_ID = "yomiko_assistant_capture"
		private const val NOTIFICATION_ID = 0x594D

		@Volatile
		var instance: ScreenCaptureService? = null
			private set

		fun isReady(): Boolean = instance != null

		fun start(context: Context, resultCode: Int, data: Intent) {
			val intent = Intent(context, ScreenCaptureService::class.java)
				.putExtra(EXTRA_RESULT_CODE, resultCode)
				.putExtra(EXTRA_DATA, data)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
				context.startForegroundService(intent)
			} else {
				context.startService(intent)
			}
		}
	}
}
