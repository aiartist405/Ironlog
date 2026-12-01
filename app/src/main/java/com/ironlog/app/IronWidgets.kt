package com.ironlog.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.net.Uri
import android.widget.RemoteViews
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

/** The three Ironlog home-screen widgets. The app hands over a summary (JSON) each time you log something. */
object IronWidgets {
    private const val PREFS = "ironlog_widget"
    private const val DAY = 86_400_000L
    private val LETTERS = arrayOf("M", "T", "W", "T", "F", "S", "S")
    private val DOTS = intArrayOf(R.id.d0, R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6)

    fun save(ctx: Context, json: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("data", json).apply()
        refreshAll(ctx)
    }

    fun refreshAll(ctx: Context) {
        val m = AppWidgetManager.getInstance(ctx)
        for (cls in listOf(StartWidget::class.java, SummaryWidget::class.java, DashboardWidget::class.java)) {
            val ids = m.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) update(ctx, m, ids, cls)
        }
    }

    /** Monday 00:00 of this week, matching the app. */
    private fun weekStart(now: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = now
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val dow = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // Monday = 0
        c.add(Calendar.DAY_OF_MONTH, -dow)
        return c.timeInMillis
    }

    private fun dayStart(t: Long): Long {
        val c = Calendar.getInstance()
        c.timeInMillis = t
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun ago(t: Long): String {
        val d = ((dayStart(System.currentTimeMillis()) - dayStart(t)) / DAY).toInt()
        return when {
            d <= 0 -> "today"
            d == 1 -> "yesterday"
            else -> "$d days ago"
        }
    }

    /** Summary with the week rolled over if the app hasn't been opened since last week. */
    private class Info(j: JSONObject?) {
        val now = System.currentTimeMillis()
        val ws = weekStart(now)
        val stale = j == null || j.optLong("ws") != ws
        val goal = j?.optInt("goal", 3)?.coerceAtLeast(1) ?: 3
        val count = if (stale) 0 else j!!.optInt("count")
        val days = DoubleArray(7).also { arr ->
            val a = if (stale) null else j?.optJSONArray("days")
            if (a != null) for (i in 0 until minOf(7, a.length())) arr[i] = a.optDouble(i)
        }
        val streak: Int = when {
            j == null -> 0
            !stale -> j.optInt("streak")
            // One week later: the streak lives on only if that week's goal was hit.
            j.optLong("ws") == ws - 7 * DAY -> if (j.optBoolean("thisMet")) j.optInt("streak") else 0
            else -> 0
        }
        val today = ((dayStart(now) - ws) / DAY).toInt().coerceIn(0, 6)
        val active: JSONObject? = j?.optJSONObject("active")
        val next: JSONObject? = j?.optJSONObject("next")
        val tip: JSONObject? = if (stale) null else j?.optJSONObject("tip")
        val pr: JSONObject? = j?.optJSONObject("pr")
        val vol = if (stale) "" else j?.optString("vol") ?: ""
        val hasData = j != null

        fun title(): String = when {
            active != null -> active.optString("name", "Workout")
            next != null -> next.optString("title", "Workout")
            else -> "Start a workout"
        }

        fun left(): String {
            val l = goal - count
            return when {
                l <= 0 -> "Goal hit this week"
                l == 1 -> "1 more keeps the streak going"
                else -> "$l more this week"
            }
        }
    }

    private fun load(ctx: Context): JSONObject? = try {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("data", null)?.let { JSONObject(it) }
    } catch (e: Exception) {
        null
    }

    private fun tap(ctx: Context, action: String, code: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java)
            .setAction("com.ironlog.app.WIDGET")
            .setData(Uri.parse("ironlog://widget/$action"))
            .putExtra("widget_action", action)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun update(ctx: Context, m: AppWidgetManager, ids: IntArray, cls: Class<*>) {
        val info = Info(load(ctx))
        for (id in ids) {
            val v = when (cls) {
                StartWidget::class.java -> start(ctx, info)
                SummaryWidget::class.java -> summary(ctx, info)
                else -> dashboard(ctx, info, m.getAppWidgetOptions(id))
            }
            m.updateAppWidget(id, v)
        }
    }

    private fun startLabel(info: Info, long: Boolean) = when {
        info.active != null -> if (long) "▶  Resume workout" else "▶ Resume"
        else -> if (long) "▶  Start workout" else "▶ Start"
    }

    private fun start(ctx: Context, info: Info): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_start)
        v.setTextViewText(R.id.w_streak, "${info.streak} wk")
        v.setTextViewText(R.id.w_title, info.title())
        v.setTextViewText(R.id.w_sub, when {
            info.active != null -> "In progress · started ${ago(info.active.optLong("start"))}"
            info.next != null -> "~${info.next.optInt("mins")} min · ${info.count}/${info.goal} this week"
            else -> "Open Ironlog once to load your plan"
        })
        v.setTextViewText(R.id.w_start, startLabel(info, true))
        v.setOnClickPendingIntent(R.id.w_root, tap(ctx, "next", 10))
        v.setOnClickPendingIntent(R.id.w_start, tap(ctx, "next", 11))
        return v
    }

    private fun weekBits(v: RemoteViews, info: Info) {
        v.setTextViewText(R.id.w_streak, info.streak.toString())
        v.setTextViewText(R.id.w_count, "${info.count} / ${info.goal} workouts")
        v.setProgressBar(R.id.w_prog, 100, (100 * info.count / info.goal).coerceAtMost(100), false)
        v.setTextViewText(R.id.w_left, info.left())
        v.setTextViewText(R.id.w_nextlbl, if (info.active != null) "IN PROGRESS" else "NEXT UP")
        v.setTextViewText(R.id.w_title, info.title())
    }

    private fun summary(ctx: Context, info: Info): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_summary)
        weekBits(v, info)
        for (i in 0 until 7) {
            v.setTextViewText(DOTS[i], LETTERS[i])
            val on = info.days[i] > 0
            v.setInt(DOTS[i], "setBackgroundResource", when {
                on -> R.drawable.w_dot_on
                i == info.today -> R.drawable.w_dot_today
                else -> R.drawable.w_dot_off
            })
            v.setTextColor(DOTS[i], if (on) 0xFF0B0B0B.toInt() else 0xB3F3E6CF.toInt())
        }
        v.setTextViewText(R.id.w_start, startLabel(info, false))
        v.setOnClickPendingIntent(R.id.w_root, tap(ctx, "open", 20))
        v.setOnClickPendingIntent(R.id.w_start, tap(ctx, "next", 21))
        return v
    }

    private fun dashboard(ctx: Context, info: Info, opts: android.os.Bundle?): RemoteViews {
        val v = RemoteViews(ctx.packageName, R.layout.widget_dashboard)
        weekBits(v, info)
        val sub = when {
            info.active != null -> "Started ${ago(info.active.optLong("start"))} · tap Resume to carry on"
            info.next != null -> {
                val items = info.next.optJSONArray("items")
                val names = (0 until (items?.length() ?: 0)).joinToString(", ") { items!!.optString(it) }
                "~${info.next.optInt("mins")} min · " + (if (names.isNotEmpty()) names else info.next.optString("why"))
            }
            else -> "Open Ironlog once to load your plan"
        }
        v.setTextViewText(R.id.w_sub, sub)
        v.setTextViewText(R.id.w_pr, info.pr?.let { "★  Latest PB: ${it.optString("text")} · ${ago(it.optLong("when"))}" } ?: "★  No personal bests yet: your first one is waiting")
        v.setTextViewText(R.id.w_tip, info.tip?.let { "${it.optString("h")}: ${it.optString("b")}" } ?: info.next?.optString("why") ?: "")
        v.setTextViewText(R.id.w_start, startLabel(info, true))
        val d = ctx.resources.displayMetrics.density
        val wDp = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)?.takeIf { it > 0 } ?: 300
        v.setImageViewBitmap(R.id.w_bars, bars(info, (wDp * d).roundToInt().coerceIn(300, 1200), (78 * d).roundToInt(), d))
        v.setOnClickPendingIntent(R.id.w_root, tap(ctx, "open", 30))
        v.setOnClickPendingIntent(R.id.w_open, tap(ctx, "open", 31))
        v.setOnClickPendingIntent(R.id.w_start, tap(ctx, "next", 32))
        return v
    }

    /** Gold day bars, like the dashboard in the app. */
    private fun bars(info: Info, w: Int, h: Int, d: Float): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10 * d; textAlign = Paint.Align.CENTER }
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x1AF3D58B }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val maxV = max(1.0, info.days.maxOrNull() ?: 1.0)
        val col = w / 7f
        val barW = minOf(col * 0.46f, 26 * d)
        val top = 2 * d
        val bottom = h - 14 * d
        for (i in 0 until 7) {
            val cx = col * i + col / 2
            val r = RectF(cx - barW / 2, top, cx + barW / 2, bottom)
            c.drawRoundRect(r, barW / 2.5f, barW / 2.5f, track)
            val v = info.days[i]
            if (v > 0) {
                val bh = max((bottom - top) * (v / maxV).toFloat(), 6 * d)
                val fr = RectF(r.left, bottom - bh, r.right, bottom)
                fill.shader = LinearGradient(0f, fr.top, 0f, fr.bottom, 0xFFF3D58B.toInt(), 0xFFB8893F.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(fr, barW / 2.5f, barW / 2.5f, fill)
            }
            label.color = if (i == info.today) 0xFFF3D58B.toInt() else 0x99F3E6CF.toInt()
            label.isFakeBoldText = i == info.today
            c.drawText(LETTERS[i], cx, h - 2 * d, label)
        }
        return bmp
    }
}

class StartWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = IronWidgets.update(ctx, m, ids, StartWidget::class.java)
}

class SummaryWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = IronWidgets.update(ctx, m, ids, SummaryWidget::class.java)
}

class DashboardWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, m: AppWidgetManager, ids: IntArray) = IronWidgets.update(ctx, m, ids, DashboardWidget::class.java)
    override fun onAppWidgetOptionsChanged(ctx: Context, m: AppWidgetManager, id: Int, newOptions: android.os.Bundle?) =
        IronWidgets.update(ctx, m, intArrayOf(id), DashboardWidget::class.java)
}
