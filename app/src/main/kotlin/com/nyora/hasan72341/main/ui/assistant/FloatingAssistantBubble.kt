package com.nyora.hasan72341.main.ui.assistant

import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.nyora.hasan72341.R
import com.nyora.hasan72341.core.ui.BaseActivity
import kotlin.math.abs

/**
 * The assistant bubble, drawn inside the current activity's window (NOT a
 * system overlay). It therefore appears only while Yomiko is on screen and
 * disappears the moment the user leaves the app.
 */
class FloatingAssistantBubble private constructor(
	private val bubble: View,
	private val activity: BaseActivity<*>,
) {

	fun detach() {
		(bubble.parent as? ViewGroup)?.removeView(bubble)
	}

	companion object {
		private const val PREFS = "assistant_bubble"
		private const val KEY_X = "x"
		private const val KEY_Y = "y"
		private const val TAP_SLOP = 24

		fun attach(activity: BaseActivity<*>, onTap: () -> Unit): FloatingAssistantBubble? {
			val root = activity.findViewById<ViewGroup>(android.R.id.content) ?: return null
			if (root.findViewById<View>(R.id.assistant_bubble) != null) {
				return null
			}
			val view = LayoutInflater.from(activity).inflate(R.layout.view_assistant_bubble, root, false)
			val density = activity.resources.displayMetrics.density
			val size = (56 * density).toInt()
			val params = FrameLayout.LayoutParams(size, size, Gravity.TOP or Gravity.END)
			val prefs = activity.getSharedPreferences(PREFS, 0)
			params.topMargin = prefs.getInt(KEY_Y, (150 * density).toInt())
			params.marginEnd = prefs.getInt(KEY_X, (14 * density).toInt())
			root.addView(view, params)

			var startTop = 0
			var startEnd = 0
			var startRawX = 0f
			var startRawY = 0f
			view.setOnTouchListener { v, event ->
				when (event.action) {
					MotionEvent.ACTION_DOWN -> {
						startTop = params.topMargin
						startEnd = params.marginEnd
						startRawX = event.rawX
						startRawY = event.rawY
						true
					}

					MotionEvent.ACTION_MOVE -> {
						params.topMargin = (startTop + (event.rawY - startRawY)).toInt()
							.coerceIn(0, (root.height - v.height).coerceAtLeast(0))
						params.marginEnd = (startEnd - (event.rawX - startRawX)).toInt()
							.coerceIn(0, (root.width - v.width).coerceAtLeast(0))
						v.layoutParams = params
						true
					}

					MotionEvent.ACTION_UP -> {
						val moved = abs(event.rawX - startRawX) + abs(event.rawY - startRawY) > TAP_SLOP
						if (!moved) {
							onTap()
						} else {
							prefs.edit()
								.putInt(KEY_Y, params.topMargin)
								.putInt(KEY_X, params.marginEnd)
								.apply()
						}
						true
					}

					else -> false
				}
			}
			return FloatingAssistantBubble(view, activity)
		}
	}
}
