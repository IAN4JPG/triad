package id.mikuduo.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlin.math.min
import java.util.concurrent.ConcurrentHashMap

object DuoMotion {
    val ease = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    fun reduced(context: Context): Boolean =
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f

    fun enter(view: View, delayMs: Long = 0, distanceDp: Int = 8) {
        view.animate().cancel()
        if (reduced(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.alpha = 0f
        view.translationY = view.dp(distanceDp).toFloat()
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(240)
            .setInterpolator(ease)
            .withLayer()
            .start()
    }

    fun pop(view: View) {
        if (reduced(view.context)) return
        view.animate().cancel()
        view.scaleX = 0.94f
        view.scaleY = 0.94f
        view.animate().scaleX(1f).scaleY(1f)
            .setDuration(240)
            .setInterpolator(ease)
            .start()
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun pressable(view: View) {
        if (reduced(view.context)) return
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().cancel().also {
                    v.animate().scaleX(0.98f).scaleY(0.98f)
                        .setDuration(80).setInterpolator(ease).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(160)
                        .setInterpolator(ease).start()
            }
            false
        }
    }
}

fun Context.dp(value: Int): Int =
    (value * resources.displayMetrics.density).toInt().coerceAtLeast(1)

fun View.dp(value: Int): Int = context.dp(value)

private val duoColorCache = ConcurrentHashMap<Long, Int>()

fun Context.duoColor(resId: Int): Int {
    val night = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
    val key = (night.toLong() shl 32) or (resId.toLong() and 0xffffffffL)
    return duoColorCache.getOrPut(key) { ContextCompat.getColor(this, resId) }
}

fun Context.rounded(fillRes: Int, radiusDp: Int, strokeRes: Int? = null): GradientDrawable =
    GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = (radiusDp * resources.displayMetrics.density)
        setColor(duoColor(fillRes))
        if (strokeRes != null) {
            setStroke((resources.displayMetrics.density).toInt().coerceAtLeast(1), duoColor(strokeRes))
        }
    }

enum class DuoIcon {
    LEADER, WORKER, BOARD, REFRESH, SHIELD, PLUS, CHECK, COPY, EDIT, TRASH,
    ARROW, LOCK, INFO, CLOSE, NOTE, ALERT, SEND, REVIEW, BELL
}

@android.annotation.SuppressLint("ViewConstructor")
class DuoIconView(
    context: Context,
    private val icon: DuoIcon,
    private val tintRes: Int
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = context.duoColor(tintRes)
    }
    private val scratchRect = RectF()
    private val scratchPath = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.duoColor(tintRes)
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun setTint(tintRes: Int) {
        paint.color = context.duoColor(tintRes)
        fill.color = context.duoColor(tintRes)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val s = min(width, height).toFloat()
        val u = s / 24f
        paint.strokeWidth = 2.15f * u
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            canvas.drawLine(x1 * u, y1 * u, x2 * u, y2 * u, paint)
        fun circle(x: Float, y: Float, r: Float, filled: Boolean = false) =
            canvas.drawCircle(x * u, y * u, r * u, if (filled) fill else paint)
        fun roundRect(x: Float, y: Float, r: Float, b: Float, rad: Float) {
            scratchRect.set(x * u, y * u, r * u, b * u)
            canvas.drawRoundRect(scratchRect, rad * u, rad * u, paint)
        }
        fun path(block: Path.() -> Unit) {
            scratchPath.reset()
            scratchPath.apply(block)
            canvas.drawPath(scratchPath, paint)
        }
        when (icon) {
            DuoIcon.LEADER -> {
                circle(12f, 12f, 8.5f)
                path { moveTo(15.5f*u, 8.5f*u); lineTo(13.2f*u, 13.2f*u); lineTo(8.5f*u, 15.5f*u); lineTo(10.8f*u, 10.8f*u); close() }
                circle(12f, 12f, 1.1f, true)
            }
            DuoIcon.WORKER -> {
                path { moveTo(12f*u, 3.5f*u); lineTo(13.6f*u, 9f*u); lineTo(19f*u, 10.4f*u); lineTo(14.8f*u, 14f*u); lineTo(16f*u, 19.5f*u); lineTo(12f*u, 16.4f*u); lineTo(8f*u, 19.5f*u); lineTo(9.2f*u, 14f*u); lineTo(5f*u, 10.4f*u); lineTo(10.4f*u, 9f*u); close() }
            }
            DuoIcon.BOARD -> {
                roundRect(4f, 4f, 20f, 20f, 3f)
                line(9.3f, 4f, 9.3f, 20f); line(14.7f, 4f, 14.7f, 20f)
                circle(6.7f, 8f, 1f, true); circle(12f, 12f, 1f, true); circle(17.3f, 8f, 1f, true)
            }
            DuoIcon.REFRESH -> {
                path { moveTo(19f*u, 12f*u); arcTo(RectF().apply { set(5f*u,5f*u,19f*u,19f*u) }, 0f, 290f) }
                path { moveTo(19f*u, 5.5f*u); lineTo(19f*u, 10f*u); lineTo(14.5f*u, 10f*u) }
            }
            DuoIcon.SHIELD -> {
                path { moveTo(12f*u,3.5f*u); lineTo(19f*u,6f*u); lineTo(19f*u,11.5f*u); cubicTo(19f*u,16f*u,16f*u,19f*u,12f*u,20.5f*u); cubicTo(8f*u,19f*u,5f*u,16f*u,5f*u,11.5f*u); lineTo(5f*u,6f*u); close() }
                path { moveTo(9f*u,12f*u); lineTo(11.2f*u,14.2f*u); lineTo(15.5f*u,9.8f*u) }
            }
            DuoIcon.PLUS -> { line(12f,5f,12f,19f); line(5f,12f,19f,12f) }
            DuoIcon.CHECK -> path { moveTo(5f*u,12.5f*u); lineTo(10f*u,17.5f*u); lineTo(19f*u,7f*u) }
            DuoIcon.COPY -> {
                roundRect(8f,8f,20f,20f,2.5f)
                path { moveTo(16f*u,8f*u); lineTo(16f*u,6.5f*u); quadTo(16f*u,4f*u,13.5f*u,4f*u); lineTo(6.5f*u,4f*u); quadTo(4f*u,4f*u,4f*u,6.5f*u); lineTo(4f*u,13.5f*u); quadTo(4f*u,16f*u,6.5f*u,16f*u); lineTo(8f*u,16f*u) }
            }
            DuoIcon.EDIT -> {
                path { moveTo(4.5f*u,19.5f*u); lineTo(5.7f*u,15.2f*u); lineTo(16.8f*u,4.1f*u); lineTo(19.9f*u,7.2f*u); lineTo(8.8f*u,18.3f*u); close() }
                line(14.8f,6.1f,17.9f,9.2f)
            }
            DuoIcon.TRASH -> {
                line(5f,7f,19f,7f); line(9f,7f,9f,4.5f); line(15f,7f,15f,4.5f)
                path { moveTo(7f*u,7f*u); lineTo(8f*u,20f*u); lineTo(16f*u,20f*u); lineTo(17f*u,7f*u) }
                line(10f,11f,10.4f,16f); line(14f,11f,13.6f,16f)
            }
            DuoIcon.ARROW -> { line(5f,12f,19f,12f); path { moveTo(14f*u,7f*u); lineTo(19f*u,12f*u); lineTo(14f*u,17f*u) } }
            DuoIcon.LOCK -> {
                roundRect(5.5f,10f,18.5f,20f,2.5f)
                path { moveTo(8.5f*u,10f*u); lineTo(8.5f*u,7.5f*u); arcTo(RectF().apply { set(8.5f*u,4f*u,15.5f*u,11f*u) },180f,180f); lineTo(15.5f*u,10f*u) }
                circle(12f,15f,1.2f,true)
            }
            DuoIcon.INFO -> { circle(12f,12f,8.5f); line(12f,11f,12f,16.5f); circle(12f,7.8f,1.1f,true) }
            DuoIcon.CLOSE -> { line(6f,6f,18f,18f); line(18f,6f,6f,18f) }
            DuoIcon.NOTE -> {
                line(15f,5f,15f,16f); path { moveTo(15f*u,5f*u); quadTo(18.5f*u,6f*u,19f*u,9f*u) }
                scratchRect.set(7f*u,14.5f*u,15f*u,19.5f*u); canvas.drawOval(scratchRect, fill)
            }
            DuoIcon.ALERT -> {
                path { moveTo(12f*u,4f*u); lineTo(21f*u,20f*u); lineTo(3f*u,20f*u); close() }
                line(12f,10f,12f,15f); circle(12f,17.6f,0.9f,true)
            }
            DuoIcon.SEND -> {
                path { moveTo(4f*u,12f*u); lineTo(20f*u,4.5f*u); lineTo(15.5f*u,20f*u); lineTo(11.5f*u,14.5f*u); close() }
                line(11.5f,14.5f,20f,4.5f)
            }
            DuoIcon.REVIEW -> {
                path { moveTo(3.5f*u,12f*u); quadTo(12f*u,4.5f*u,20.5f*u,12f*u); quadTo(12f*u,19.5f*u,3.5f*u,12f*u) }
                circle(12f,12f,3f)
            }
            DuoIcon.BELL -> {
                path { moveTo(6f*u,16f*u); lineTo(18f*u,16f*u); lineTo(16.8f*u,13.8f*u); lineTo(16.8f*u,10f*u); arcTo(RectF().apply { set(7.2f*u,4.8f*u,16.8f*u,14.4f*u) },0f,-180f); lineTo(7.2f*u,13.8f*u); close() }
                path { moveTo(10f*u,19f*u); arcTo(RectF().apply { set(10f*u,17f*u,14f*u,21f*u) },180f,-180f) }
                circle(12f,4.2f,1f,true)
            }
        }
    }
}

class DuoMarkView(context: Context) : View(context) {
    private val staff = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_outline)
    }
    private val leader = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_primary)
    }
    private val worker = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_secondary)
    }
    private val leaderFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = context.duoColor(R.color.duo_primary)
    }
    private val scratchBeam = Path()
    private val beamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_text)
    }
    private val workerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = context.duoColor(R.color.duo_secondary)
    }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val u = min(width, height) / 48f
        staff.strokeWidth = 1.4f * u
        listOf(15f, 21f, 27f, 33f).forEach { y ->
            canvas.drawLine(4f*u, y*u, 44f*u, y*u, staff)
        }
        leader.strokeWidth = 3.2f*u; worker.strokeWidth = 3.2f*u
        canvas.drawLine(20f*u, 34f*u, 20f*u, 13f*u, leader)
        canvas.drawLine(34f*u, 30f*u, 34f*u, 9f*u, worker)
        scratchBeam.reset()
        scratchBeam.moveTo(20f*u,13f*u)
        scratchBeam.cubicTo(25f*u,8f*u,29f*u,14f*u,34f*u,9f*u)
        beamPaint.strokeWidth = 3.2f*u
        canvas.drawPath(scratchBeam, beamPaint)
        canvas.drawOval(RectF().apply { set(11f*u,30f*u,21f*u,38f*u) }, leaderFill)
        canvas.drawOval(RectF().apply { set(25f*u,26f*u,35f*u,34f*u) }, workerFill)
    }
}

class StaffLinesView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_outline)
        alpha = 72
    }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // Decorative match-parent children must never force a wrap-content
        // parent to the full available height. The real content drives size;
        // once the parent has an exact size this view fills it in layout.
        setMeasuredDimension(
            resolveSize(0, widthMeasureSpec),
            resolveSize(0, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.strokeWidth = resources.displayMetrics.density.toInt().coerceAtLeast(1).toFloat()
        val gap = height / 5f
        for (i in 1..4) {
            val y = gap * i
            canvas.drawLine(0f, y, width.toFloat(), y, paint)
        }
    }
}

private val duoTypefaceRegular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)
private val duoTypefaceMedium: Typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)

fun Context.duoText(
    value: String,
    sizeSp: Float,
    colorRes: Int = R.color.duo_text,
    bold: Boolean = false,
    lineSpacing: Float = 1.12f
): TextView = TextView(this).apply {
    text = value
    textSize = sizeSp
    setTextColor(duoColor(colorRes))
    includeFontPadding = false
    setLineSpacing(0f, lineSpacing)
    typeface = if (bold) duoTypefaceMedium else duoTypefaceRegular
    letterSpacing = if (bold) 0.005f else 0.01f
}

fun Context.duoCard(
    fillRes: Int = R.color.duo_surface,
    strokeRes: Int = R.color.duo_outline,
    radiusDp: Int = 20
): MaterialCardView = MaterialCardView(this).apply {
    radius = dp(radiusDp).toFloat()
    cardElevation = 0f
    setCardBackgroundColor(duoColor(fillRes))
    strokeColor = duoColor(strokeRes)
    strokeWidth = resources.displayMetrics.density.toInt().coerceAtLeast(1)
    layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    ).apply { setMargins(0, dp(8), 0, dp(8)) }
}

fun Context.chip(
    label: String,
    fillRes: Int,
    textRes: Int,
    icon: DuoIcon? = null
): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    background = rounded(fillRes, 999)
    setPadding(dp(if (icon == null) 12 else 9), dp(7), dp(12), dp(7))
    if (icon != null) {
        addView(DuoIconView(context, icon, textRes), LinearLayout.LayoutParams(dp(15), dp(15)).apply {
            marginEnd = dp(5)
        })
    }
    addView(duoText(label, 12f, textRes, bold = true))
}

fun Context.iconButton(
    icon: DuoIcon,
    description: String,
    fillRes: Int = R.color.duo_surface_variant,
    tintRes: Int = R.color.duo_text,
    action: () -> Unit
): FrameLayout = FrameLayout(this).apply {
    contentDescription = description
    isClickable = true
    isFocusable = true
    background = rounded(fillRes, 999)
    addView(DuoIconView(context, icon, tintRes), FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
    setOnClickListener { action() }
    DuoMotion.pressable(this)
}

fun Context.duoButton(
    label: String,
    primary: Boolean = false,
    danger: Boolean = false,
    action: () -> Unit
): MaterialButton = MaterialButton(this).apply {
    text = label
    minHeight = dp(52)
    cornerRadius = dp(999)
    insetTop = 0
    insetBottom = 0
    elevation = 0f
    stateListAnimator = null
    val fill = when {
        danger -> R.color.duo_danger_soft
        primary -> R.color.duo_primary
        else -> R.color.duo_surface_variant
    }
    val textColor = when {
        danger -> R.color.duo_danger
        primary -> R.color.duo_on_primary
        else -> R.color.duo_text
    }
    setBackgroundColor(duoColor(fill))
    setTextColor(duoColor(textColor))
    textSize = 14f
    typeface = duoTypefaceMedium
    setOnClickListener { action() }
    DuoMotion.pressable(this)
}

fun animateIndicator(indicator: View, targetX: Float, targetWidth: Int, animate: Boolean = true) {
    (indicator.tag as? ValueAnimator)?.cancel()
    val params = indicator.layoutParams
    if (params.width <= 0) {
        params.width = targetWidth
        indicator.layoutParams = params
    }
    indicator.pivotX = 0f
    val baseWidth = params.width.coerceAtLeast(1)
    val targetScale = targetWidth.toFloat() / baseWidth
    if (!animate || DuoMotion.reduced(indicator.context)) {
        indicator.translationX = targetX
        indicator.scaleX = targetScale
        indicator.tag = null
        return
    }
    val startX = indicator.translationX
    val startScale = indicator.scaleX
    val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 320
        interpolator = DuoMotion.ease
        addUpdateListener {
            val f = it.animatedValue as Float
            indicator.translationX = startX + (targetX - startX) * f
            indicator.scaleX = startScale + (targetScale - startScale) * f
        }
    }
    indicator.tag = animator
    animator.start()
}


/**
 * Soft pastel atmosphere inspired by calm mobile UI references: large
 * lavender, peach, and blue fields with no per-frame grain allocation.
 */
class DuoTextureView(context: Context) : View(context) {
    private val lavender = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.duoColor(R.color.duo_primary_soft)
        alpha = 150
    }
    private val peach = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.duoColor(R.color.duo_peach)
        alpha = 125
    }
    private val blue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = context.duoColor(R.color.duo_blue_soft)
        alpha = 140
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = context.duoColor(R.color.duo_outline_strong)
        alpha = 42
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isClickable = false
        isFocusable = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            resolveSize(0, widthMeasureSpec),
            resolveSize(0, heightMeasureSpec)
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width == 0 || height == 0) return
        canvas.drawCircle(width * 0.08f, height * 0.02f, width * 0.52f, lavender)
        canvas.drawCircle(width * 0.94f, height * 0.18f, width * 0.42f, peach)
        canvas.drawCircle(width * 0.58f, height * 1.05f, width * 0.48f, blue)
        ring.strokeWidth = dp(1).toFloat()
        canvas.drawCircle(width * 0.88f, height * 0.05f, width * 0.20f, ring)
        canvas.drawCircle(width * 0.88f, height * 0.05f, width * 0.27f, ring)
    }
}
