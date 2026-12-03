package com.nyora.hasan72341.main.ui.assistant

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import dagger.hilt.android.AndroidEntryPoint
import com.nyora.hasan72341.core.prefs.AppSettings
import kotlin.math.abs
import javax.inject.Inject

/**
 * A draggable "✦" bubble drawn over Yomiko. Tapping it opens the floating
 * assistant chat; long-pressing it removes the bubble. The bubble is started
 * from MainActivity when the user enables the assistant in Settings.
 */
@AndroidEntryPoint
class FloatingAssistantService : Service() {

	@Inject
	lateinit var settings: AppSettings

	private lateinit var windowManager: WindowManager
	private var bubble: TextView? = null
	private lateinit var params: WindowManager.LayoutParams
	private var initialX = 0
	private var initialY = 0
	private var initialTouchX = 0f
	private var initialTouchY = 0f

	override fun onBind(intent: Intent?): IBinder? = null

	override fun onCreate() {
		super.onCreate()
		if (!settings.isFloatingAssistantEnabled) {
			stopSelf()
			return
		}
		windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
		addBubble()
	}

	private fun addBubble() {
		val size = (56 * resources.displayMetrics.density).toInt()
		val view = TextView(this).apply {
			text = "✦"
			textSize = 26f
			gravity = Gravity.CENTER
			setTextColor(Color.WHITE)
			background = GradientDrawable().apply {
				shape = GradientDrawable.OVAL
				setColor(Color.rgb(124, 77, 255))
			}
			elevation = 12f
		}
		val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
		} else {
			@Suppress("DEPRECATION")
			WindowManager.LayoutParams.TYPE_PHONE
		}
		params = WindowManager.LayoutParams(
			size,
			size,
			type,
			WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
			PixelFormat.TRANSLUCENT,
		).apply {
			gravity = Gravity.TOP or Gravity.START
			x = 24
			y = 240
		}
		view.setOnTouchListener { v, event ->
			when (event.action) {
				MotionEvent.ACTION_DOWN -> {
					initialX = params.x
					initialY = params.y
					initialTouchX = event.rawX
					initialTouchY = event.rawY
					true
				}

				MotionEvent.ACTION_MOVE -> {
					params.x = initialX + (event.rawX - initialTouchX).toInt()
					params.y = initialY + (event.rawY - initialTouchY).toInt()
					windowManager.updateViewLayout(v, params)
					true
				}

				MotionEvent.ACTION_UP -> {
					val moved = abs(event.rawX - initialTouchX) + abs(event.rawY - initialTouchY) > 24
					if (!moved) {
						openChat()
					}
					true
				}

				else -> false
			}
		}
		view.setOnLongClickListener {
			stopSelf()
			true
		}
		try {
			windowManager.addView(view, params)
			bubble = view
		} catch (_: Exception) {
			// The overlay permission was revoked between the settings check and
			// the addView call. Stop silently; the user can enable it again.
			stopSelf()
		}
	}

	private fun openChat() {
		startActivity(
			Intent(this, AssistantChatActivity::class.java)
				.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
		)
	}

	override fun onDestroy() {
		bubble?.let { runCatching { windowManager.removeView(it) } }
		bubble = null
		super.onDestroy()
	}

	companion object {
		fun start(context: Context) {
			context.startService(Intent(context, FloatingAssistantService::class.java))
		}

		fun stop(context: Context) {
			context.stopService(Intent(context, FloatingAssistantService::class.java))
		}
	}
}
