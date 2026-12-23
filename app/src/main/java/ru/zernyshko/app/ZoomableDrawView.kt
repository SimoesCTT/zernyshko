package ru.zernyshko.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import android.view.View

class ZoomableDrawView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var pdfBitmap: Bitmap? = null
        set(value) {
            field = value
            setupInitialMatrix()
            invalidate()
        }

    var currentTool: ToolMode = ToolMode.NONE
        set(v) { field = v; invalidate() }
    var onTextTapListener: ((Float, Float) -> Unit)? = null
    /** Called with +1/-1 when a page-turn swipe is detected in a tool mode. */
    var onPageSwipeListener: ((Int) -> Unit)? = null

    private val matrix = Matrix()
    private var scale = 1.0f
    private val minScale = 1.0f
    private val maxScale = 5.0f

    private val scaleDetector = ScaleGestureDetector(context, ScaleListener())
    private val gestureDetector = GestureDetector(context, GestureListener())

    private val strokes = mutableListOf<Any>()
    private var currentPath = Path()
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var downViewX = 0f
    private var downViewY = 0f
    private var downTimeMs = 0L
    private var pageSwipeFired = false
    /** True once a touch is direction-locked as a stroke (started vertical/curved). */
    private var strokeDirectionLocked = false
    private val touchSlopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var currentRect = RectF()

    private val drawPaint = Paint().apply {
        color = Color.RED
        isAntiAlias = true
        strokeWidth = 5f
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val signPaint = Paint().apply {
        color = Color.BLACK
        isAntiAlias = true
        strokeWidth = 10f
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val highlightPaint = Paint().apply {
        color = 0x66FFEB3B.toInt()
        style = Paint.Style.FILL
    }
    private val redactPaint = Paint().apply {
        color = Color.BLACK
        style = Paint.Style.FILL
    }
    private val textPaint = Paint().apply {
        color = Color.BLACK
        textSize = 40f
        isAntiAlias = true
    }

    private fun newPaint(color: Int, width: Float): Paint = Paint().apply {
        this.color = color
        isAntiAlias = true
        strokeWidth = width
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private fun newPaintFill(color: Int): Paint = Paint().apply {
        this.color = color
        style = Paint.Style.FILL
    }

    data class Stroke(val path: Path, val paint: Paint)
    data class HighlightItem(val rect: RectF, val paint: Paint)
    data class RedactItem(val rect: RectF, val paint: Paint)
    data class TextItem(val text: String, val x: Float, val y: Float, val paint: Paint)

    private fun setupInitialMatrix() {
        val bmp = pdfBitmap ?: return
        val viewW = width.toFloat()
        val viewH = height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return
        matrix.reset()
        val scaleX = viewW / bmp.width
        val scaleY = viewH / bmp.height
        val initialScale = minOf(scaleX, scaleY)
        val dx = (viewW - bmp.width * initialScale) / 2f
        val dy = (viewH - bmp.height * initialScale) / 2f
        matrix.postScale(initialScale, initialScale)
        matrix.postTranslate(dx, dy)
        scale = initialScale
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        setupInitialMatrix()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (currentTool == ToolMode.NONE) {
            scaleDetector.onTouchEvent(event)
            gestureDetector.onTouchEvent(event)
            parent?.requestDisallowInterceptTouchEvent(scale > minScale + 0.05f)
            return true
        }

        parent?.requestDisallowInterceptTouchEvent(true)
        if (pdfBitmap == null) return true
        val (lx, ly) = viewToBitmapCoordinates(event.x, event.y)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (currentTool == ToolMode.TEXT) {
                    onTextTapListener?.invoke(lx, ly)
                    return true
                }
                touchStartX = lx
                touchStartY = ly
                downViewX = event.x
                downViewY = event.y
                downTimeMs = event.eventTime
                pageSwipeFired = false
                strokeDirectionLocked = false
                currentPath = Path().apply { moveTo(lx, ly) }
                currentRect.set(lx, ly, lx, ly)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pageSwipeFired) return true
                // Normal page drag: any deliberate horizontal drag, slow or
                // fast, anywhere on the page turns the page. Cancels the
                // in-progress stroke so paging never signs. A stroke that
                // starts vertical/curved direction-locks first and can
                // never become a page drag.
                val dragDx = event.x - downViewX
                val dragDy = event.y - downViewY
                if (!strokeDirectionLocked &&
                    kotlin.math.abs(dragDy) > touchSlopPx &&
                    kotlin.math.abs(dragDy) >= kotlin.math.abs(dragDx)
                ) {
                    strokeDirectionLocked = true
                }
                val dir = if (strokeDirectionLocked) 0 else PageNavigation.pageSwipeDirection(
                    downViewX, downViewY, event.x, event.y, width,
                    event.eventTime - downTimeMs, touchSlopPx
                )
                if (dir != 0 && onPageSwipeListener != null) {
                    pageSwipeFired = true
                    currentPath = Path()
                    currentRect = RectF()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    onPageSwipeListener?.invoke(dir)
                    invalidate()
                    return true
                }
                when (currentTool) {
                    ToolMode.DRAW, ToolMode.SIGN -> currentPath.lineTo(lx, ly)
                    ToolMode.HIGHLIGHT, ToolMode.REDACT -> currentRect.set(
                        minOf(touchStartX, lx), minOf(touchStartY, ly),
                        maxOf(touchStartX, lx), maxOf(touchStartY, ly)
                    )
                    else -> {}
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (pageSwipeFired) { pageSwipeFired = false; strokeDirectionLocked = false; return true }
                when (currentTool) {
                    ToolMode.DRAW -> strokes.add(Stroke(Path(currentPath), newPaint(Color.RED, 5f)))
                    ToolMode.SIGN -> strokes.add(Stroke(Path(currentPath), newPaint(Color.BLACK, 10f)))
                    ToolMode.HIGHLIGHT -> strokes.add(HighlightItem(RectF(currentRect), newPaintFill(0x66FFEB3B.toInt())))
                    ToolMode.REDACT -> strokes.add(RedactItem(RectF(currentRect), newPaintFill(Color.BLACK)))
                    else -> {}
                }
                currentPath = Path()
                currentRect = RectF()
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                // Never commit a stroke for a cancelled touch (e.g. paging).
                pageSwipeFired = false
                strokeDirectionLocked = false
                currentPath = Path()
                currentRect = RectF()
                invalidate()
                return true
            }
        }
        return true
    }

    private fun viewToBitmapCoordinates(viewX: Float, viewY: Float): Pair<Float, Float> {
        val inv = Matrix()
        matrix.invert(inv)
        val pts = floatArrayOf(viewX, viewY)
        inv.mapPoints(pts)
        val bmp = pdfBitmap
        val cx = bmp?.let { pts[0].coerceIn(0f, it.width.toFloat()) } ?: pts[0]
        val cy = bmp?.let { pts[1].coerceIn(0f, it.height.toFloat()) } ?: pts[1]
        return Pair(cx, cy)
    }

    private inner class ScaleListener : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            if (currentTool != ToolMode.NONE) return false
            val factor = detector.scaleFactor
            val newScale = (scale * factor).coerceIn(minScale, maxScale)
            val actual = newScale / scale
            scale = newScale
            matrix.postScale(actual, actual, detector.focusX, detector.focusY)
            invalidate()
            return true
        }
    }

    private inner class GestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (currentTool != ToolMode.NONE) return false
            matrix.postTranslate(-dx, -dy)
            invalidate()
            return true
        }
    }

    fun addText(text: String, x: Float, y: Float) {
        strokes.add(TextItem(text, x, y, Paint(textPaint)))
        invalidate()
    }

    fun undo() {
        if (strokes.isNotEmpty()) { strokes.removeAt(strokes.lastIndex); invalidate() }
    }

    fun clear() {
        strokes.clear(); invalidate()
    }

    fun hasContent(): Boolean = strokes.isNotEmpty()
    fun getStrokes(): List<Any> = strokes

    /** Burn all annotations onto a copy of the bitmap at native resolution. */
    fun getAnnotatedBitmap(): Bitmap? {
        val bmp = pdfBitmap ?: return null
        // Transparent bitmap — annotations only. Background is drawn separately by Apply.
        val transparentBmp = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(transparentBmp)
        for (item in strokes) {
            when (item) {
                is Stroke -> canvas.drawPath(item.path, item.paint)
                is HighlightItem -> canvas.drawRect(item.rect, item.paint)
                is RedactItem -> canvas.drawRect(item.rect, item.paint)
                is TextItem -> canvas.drawText(item.text, item.x, item.y, item.paint)
            }
        }
        return transparentBmp
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.DKGRAY)
        val bmp = pdfBitmap ?: return
        canvas.save()
        canvas.concat(matrix)
        canvas.drawBitmap(bmp, 0f, 0f, null)
        for (item in strokes) {
            when (item) {
                is Stroke -> canvas.drawPath(item.path, item.paint)
                is HighlightItem -> canvas.drawRect(item.rect, item.paint)
                is RedactItem -> canvas.drawRect(item.rect, item.paint)
                is TextItem -> canvas.drawText(item.text, item.x, item.y, item.paint)
            }
        }
        if (!currentPath.isEmpty && (currentTool == ToolMode.DRAW || currentTool == ToolMode.SIGN)) {
            val p = if (currentTool == ToolMode.SIGN) signPaint else drawPaint
            canvas.drawPath(currentPath, p)
        }
        if (!currentRect.isEmpty && currentTool == ToolMode.HIGHLIGHT) {
            canvas.drawRect(currentRect, highlightPaint)
        }
        if (!currentRect.isEmpty && currentTool == ToolMode.REDACT) {
            canvas.drawRect(currentRect, redactPaint)
        }
        canvas.restore()
    }
}
