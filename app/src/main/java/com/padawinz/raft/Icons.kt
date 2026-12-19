package com.padawinz.raft

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * Hand-inked vector icons, drawn in a -12..12 box and scaled to size.
 * Thick ink outline + flat fill, matching the Ink & Lantern style guide.
 */
object Icons {
    private const val INK = 0xFF111111.toInt()
    private const val PARCH = 0xFFE8E1CC.toInt()
    private const val LANTERN = 0xFFFFD36E.toInt()
    private const val EMBER = 0xFFD9692A.toInt()
    private const val MOSS = 0xFF7FA65A.toInt()
    private const val HEART = 0xFFB13D2E.toInt()
    private const val SPIRIT = 0xFFBFF5EA.toInt()
    private const val WOOD = 0xFFA0683A.toInt()
    private const val WOOD_END = 0xFFD9A86A.toInt()
    private const val METAL = 0xFF9AA0A6.toInt()
    private const val NIGHT = 0xFF2B2F36.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = INK; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val p = Path()
    private val r = RectF()

    /** Draws icon [id] centred at (cx, cy), [size] px across. [alpha] 0..255 fades it (for disabled). */
    fun draw(c: Canvas, id: String, cx: Float, cy: Float, size: Float, alpha: Int = 255) {
        c.save()
        c.translate(cx, cy)
        val s = size / 24f
        c.scale(s, s)
        ink.strokeWidth = 1.7f
        fill.alpha = 255
        if (alpha < 255) c.saveLayerAlpha(-14f, -14f, 14f, 14f, alpha)
        when (id) {
            "wood" -> {
                r.set(-10f, -4.5f, 6f, 4.5f); shape(c, WOOD) { addRect(r, Path.Direction.CW) }
                line(c, -7f, -1.5f, 1f, -1.5f); line(c, -4f, 1.8f, 3f, 1.8f)
                r.set(2.5f, -4.5f, 9.5f, 4.5f); shape(c, WOOD_END) { addOval(r, Path.Direction.CW) }
                r.set(4.5f, -2f, 7.5f, 2f); c.drawOval(r, ink)
            }
            "scrap" -> {
                shape(c, METAL) { poly(this, 0f, 0f, 9f, 6, 0f) }
                fill.color = NIGHT; c.drawCircle(0f, 0f, 3.2f, fill); c.drawCircle(0f, 0f, 3.2f, ink)
            }
            "fish" -> fish(c, 0xFF7FA6C9.toInt(), false)
            "cooked" -> fish(c, 0xFFC27A3A.toInt(), true)
            "oil" -> {
                r.set(-6.5f, -5f, 6.5f, 10f); shape(c, 0xFFE0A030.toInt()) { addRoundRect(r, 2.5f, 2.5f, Path.Direction.CW) }
                r.set(-5f, -9.5f, 5f, -5f); shape(c, 0xFF5A3A20.toInt()) { addRect(r, Path.Direction.CW) }
                shape(c, LANTERN) { moveTo(0f, -1f); quadTo(3.5f, 4f, 0f, 6.5f); quadTo(-3.5f, 4f, 0f, -1f); close() }
            }
            "seed" -> {
                shape(c, 0xFF6B4A2E.toInt()) { moveTo(-9f, 10f); quadTo(0f, 2f, 9f, 10f); close() }
                line(c, 0f, 5f, 0f, -3f)
                shape(c, MOSS) { moveTo(0f, -2f); quadTo(-8f, -4f, -8f, -9f); quadTo(-2f, -9f, 0f, -2f); close() }
                shape(c, MOSS) { moveTo(0f, -1f); quadTo(8f, -2f, 8f, -7f); quadTo(2f, -7.5f, 0f, -1f); close() }
                fill.color = SPIRIT; c.drawCircle(0f, -4f, 1.6f, fill)
            }
            "berry" -> {
                shape(c, MOSS) { moveTo(0f, -6f); quadTo(5f, -11f, 9f, -9f); quadTo(5f, -5f, 0f, -6f); close() }
                for ((x, y) in listOf(-4f to 0f, 4f to 0f, 0f to 5.5f)) {
                    fill.color = 0xFF6FA8DC.toInt(); c.drawCircle(x, y, 4.5f, fill); c.drawCircle(x, y, 4.5f, ink)
                    fill.color = SPIRIT; c.drawCircle(x - 1.4f, y - 1.4f, 1.3f, fill)
                }
            }
            "plank" -> {
                shape(c, 0xFFB07A45.toInt()) { moveTo(0f, -7f); lineTo(11f, 0f); lineTo(0f, 7f); lineTo(-11f, 0f); close() }
                shape(c, 0xFF8F5D33.toInt()) { moveTo(-11f, 0f); lineTo(0f, 7f); lineTo(11f, 0f); lineTo(11f, 3f); lineTo(0f, 10f); lineTo(-11f, 3f); close() }
                line(c, -7.3f, -2.3f, 3.7f, 4.7f); line(c, -3.7f, -4.7f, 7.3f, 2.3f)
            }
            "lantern" -> {
                r.set(-4f, -12f, 4f, -4f); c.drawArc(r, 180f, 180f, false, ink)
                r.set(-5.5f, -8f, 5.5f, -5f); shape(c, INK) { addRect(r, Path.Direction.CW) }
                r.set(-5f, -5f, 5f, 8f); shape(c, LANTERN) { addRect(r, Path.Direction.CW) }
                line(c, 0f, -5f, 0f, 8f)
                shape(c, EMBER) { moveTo(0f, -1f); quadTo(3f, 3f, 0f, 5f); quadTo(-3f, 3f, 0f, -1f); close() }
                r.set(-6f, 8f, 6f, 10.5f); shape(c, INK) { addRect(r, Path.Direction.CW) }
            }
            "brazier", "flame" -> {
                if (id == "brazier") {
                    shape(c, 0xFF3A3A3A.toInt()) { moveTo(-9f, 2f); lineTo(9f, 2f); quadTo(8f, 9f, 0f, 9f); quadTo(-8f, 9f, -9f, 2f); close() }
                    line(c, -4f, 9f, -6f, 12f); line(c, 4f, 9f, 6f, 12f)
                }
                val dy = if (id == "brazier") -1f else 6f
                shape(c, EMBER) { moveTo(-6f, 2f + dy); quadTo(-8f, -6f + dy, 0f, -13f + dy); quadTo(1f, -7f + dy, 4f, -8f + dy); quadTo(8f, -3f + dy, 6f, 2f + dy); close() }
                shape(c, LANTERN) { moveTo(-3f, 2f + dy); quadTo(-3f, -3f + dy, 0f, -6f + dy); quadTo(3f, -3f + dy, 3f, 2f + dy); close() }
            }
            "plot" -> {
                shape(c, 0xFF4A3220.toInt()) { moveTo(0f, -5f); lineTo(11f, 1f); lineTo(0f, 7f); lineTo(-11f, 1f); close() }
                for (x in listOf(-5f, 0f, 5f)) {
                    ink.color = 0xFF3E7A2E.toInt(); ink.strokeWidth = 2f; c.drawLine(x, 2f, x, -7f, ink)
                    ink.color = INK; ink.strokeWidth = 1.7f
                    fill.color = MOSS; c.drawCircle(x, -7f, 2f, fill)
                }
            }
            "hut" -> {
                r.set(-8f, -2f, 8f, 10f); shape(c, PARCH) { addRect(r, Path.Direction.CW) }
                shape(c, HEART) { moveTo(-11f, -1f); lineTo(0f, -11f); lineTo(11f, -1f); close() }
                r.set(-2.5f, 3f, 2.5f, 10f); shape(c, 0xFF5A3A20.toInt()) { addRect(r, Path.Direction.CW) }
            }
            "sail" -> {
                line(c, -4f, 11f, -4f, -11f)
                shape(c, EMBER) { moveTo(-4f, -11f); lineTo(1f, -9.5f); lineTo(-4f, -8f); close() }
                shape(c, 0xFFF2EBD8.toInt()) { moveTo(-4f, -6f); quadTo(10f, 0f, -2f, 8f); lineTo(-4f, 8f); close() }
                shape(c, WOOD) { moveTo(-10f, 8f); lineTo(8f, 8f); lineTo(5f, 11.5f); lineTo(-7f, 11.5f); close() }
            }
            "raft" -> {
                line(c, 0f, 4f, 0f, -11f)
                shape(c, 0xFFF2EBD8.toInt()) { moveTo(0f, -10f); quadTo(9f, -3f, 1f, 2f); lineTo(0f, 2f); close() }
                shape(c, WOOD) { moveTo(-11f, 3f); lineTo(11f, 3f); lineTo(8f, 9f); lineTo(-8f, 9f); close() }
                line(c, -4f, 3f, -4f, 9f); line(c, 4f, 3f, 4f, 9f)
            }
            "hammer" -> {
                c.save(); c.rotate(-40f)
                r.set(-1.8f, -4f, 1.8f, 12f); shape(c, WOOD) { addRoundRect(r, 1f, 1f, Path.Direction.CW) }
                r.set(-8f, -9f, 8f, -3f); shape(c, METAL) { addRoundRect(r, 1f, 1f, Path.Direction.CW) }
                c.restore()
            }
            "map" -> {
                shape(c, PARCH) { moveTo(-11f, -8f); lineTo(-4f, -10f); lineTo(4f, -8f); lineTo(11f, -10f); lineTo(11f, 8f); lineTo(4f, 10f); lineTo(-4f, 8f); lineTo(-11f, 10f); close() }
                line(c, -4f, -10f, -4f, 8f); line(c, 4f, -8f, 4f, 10f)
                ink.color = HEART; ink.strokeWidth = 2f
                line(c, 5.5f, -3f, 9f, 0.5f); line(c, 9f, -3f, 5.5f, 0.5f)
                ink.color = INK; ink.strokeWidth = 1.7f
            }
            "ghost" -> {
                shape(c, SPIRIT) {
                    moveTo(-8f, 10f); lineTo(-8f, -2f)
                    arcTo(RectF(-8f, -10f, 8f, 6f), 180f, 180f)
                    lineTo(8f, 10f); lineTo(5f, 7f); lineTo(2.5f, 10f); lineTo(0f, 7f); lineTo(-2.5f, 10f); lineTo(-5f, 7f); close()
                }
                fill.color = INK; c.drawCircle(-3f, -2f, 1.4f, fill); c.drawCircle(3f, -2f, 1.4f, fill)
            }
            "bag" -> {
                r.set(-4f, -12f, 4f, -4f); c.drawArc(r, 180f, 180f, false, ink)
                r.set(-8f, -8f, 8f, 11f); shape(c, HEART) { addRoundRect(r, 4f, 4f, Path.Direction.CW) }
                r.set(-8f, -8f, 8f, 0f); shape(c, 0xFF8E2E22.toInt()) { addRoundRect(r, 4f, 4f, Path.Direction.CW) }
                r.set(-4f, 4f, 4f, 9f); shape(c, 0xFF8E2E22.toInt()) { addRoundRect(r, 1.5f, 1.5f, Path.Direction.CW) }
            }
            "meat" -> {
                c.save(); c.rotate(-35f)
                r.set(-1.5f, 2f, 1.5f, 11f); shape(c, PARCH) { addRect(r, Path.Direction.CW) }
                fill.color = PARCH; c.drawCircle(-2f, 11f, 2.2f, fill); c.drawCircle(2f, 11f, 2.2f, fill)
                c.drawCircle(-2f, 11f, 2.2f, ink); c.drawCircle(2f, 11f, 2.2f, ink)
                r.set(-7f, -11f, 7f, 4f); shape(c, 0xFFB5652E.toInt()) { addOval(r, Path.Direction.CW) }
                c.restore()
            }
            "heart" -> shape(c, HEART) { heart(this, 0f, 0f, 10f) }
            "heart_empty" -> shape(c, PARCH) { heart(this, 0f, 0f, 10f) }
            "hand" -> {
                shape(c, PARCH) {
                    // palm + fingers as one silhouette
                    moveTo(-6f, 11f); lineTo(-7f, 2f); lineTo(-10f, -2f); quadTo(-10.5f, -4f, -8.5f, -4f); lineTo(-6f, -1f)
                    lineTo(-6f, -9f); quadTo(-4.5f, -11f, -3f, -9f); lineTo(-3f, -3f)
                    lineTo(-2.5f, -11f); quadTo(-1f, -13f, 0.5f, -11f); lineTo(0.5f, -3f)
                    lineTo(1f, -10f); quadTo(2.5f, -12f, 4f, -10f); lineTo(4f, -2f)
                    lineTo(4.5f, -7f); quadTo(6f, -9f, 7.5f, -7f); lineTo(7f, 4f); quadTo(6f, 10f, 3f, 11f); close()
                }
            }
            "bug" -> {
                line(c, -8f, -3f, 8f, -3f); line(c, -9f, 3f, 9f, 3f); line(c, -7f, 8f, 7f, 8f)
                r.set(-6f, -5f, 6f, 11f); shape(c, HEART) { addOval(r, Path.Direction.CW) }
                line(c, 0f, -5f, 0f, 11f)
                fill.color = INK; c.drawCircle(0f, -7f, 4f, fill)
                line(c, -2f, -10f, -4f, -13f); line(c, 2f, -10f, 4f, -13f)
            }
            "moon" -> shape(c, PARCH) {
                addCircle(0f, 0f, 9f, Path.Direction.CW)
                val cut = Path().apply { addCircle(-5f, -3f, 8f, Path.Direction.CW) }
                op(cut, Path.Op.DIFFERENCE)
            }
            "wave" -> {
                ink.color = 0xFF5D7F8C.toInt(); ink.strokeWidth = 2.2f
                for (y in listOf(-5f, 1f, 7f)) {
                    p.reset(); p.moveTo(-10f, y); p.quadTo(-5f, y - 4f, 0f, y); p.quadTo(5f, y + 4f, 10f, y); c.drawPath(p, ink)
                }
                ink.color = INK; ink.strokeWidth = 1.7f
            }
            "lighthouse" -> {
                shape(c, PARCH) { moveTo(-5f, 11f); lineTo(-3f, -5f); lineTo(3f, -5f); lineTo(5f, 11f); close() }
                r.set(-4.2f, 1f, 4.2f, 4f); fill.color = HEART; c.drawRect(r, fill)
                r.set(-3.5f, -11f, 3.5f, -5f); shape(c, LANTERN) { addRect(r, Path.Direction.CW) }
            }
            "arrow" -> { line(c, -8f, 0f, 8f, 0f); line(c, 3f, -5f, 8f, 0f); line(c, 3f, 5f, 8f, 0f) }
            else -> { fill.color = INK; c.drawCircle(0f, 0f, 4f, fill) }
        }
        if (alpha < 255) c.restore()
        c.restore()
    }

    private inline fun shape(c: Canvas, color: Int, build: Path.() -> Unit) {
        p.reset(); p.build()
        fill.color = color
        c.drawPath(p, fill); c.drawPath(p, ink)
    }

    private fun line(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) = c.drawLine(x0, y0, x1, y1, ink)

    private fun fish(c: Canvas, color: Int, cooked: Boolean) {
        shape(c, color) { moveTo(5f, 0f); lineTo(11f, -5f); lineTo(11f, 5f); close() }
        shape(c, color) { moveTo(-10f, 0f); quadTo(-3f, -8f, 6f, 0f); quadTo(-3f, 8f, -10f, 0f); close() }
        fill.color = INK; c.drawCircle(-6f, -1f, 1.1f, fill)
        if (cooked) { line(c, -3f, -3f, -1f, 3f); line(c, 1f, -3f, 3f, 3f) }
        else line(c, -3.5f, -3f, -3.5f, 3f)
    }

    private fun poly(path: Path, cx: Float, cy: Float, rad: Float, n: Int, rot: Float) {
        for (i in 0 until n) {
            val a = rot + i * 2 * Math.PI / n
            val x = cx + rad * Math.cos(a).toFloat(); val y = cy + rad * Math.sin(a).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun heart(path: Path, cx: Float, cy: Float, s: Float) {
        path.moveTo(cx, cy + s)
        path.cubicTo(cx - s * 1.4f, cy - s * 0.1f, cx - s * 0.7f, cy - s * 1.1f, cx, cy - s * 0.4f)
        path.cubicTo(cx + s * 0.7f, cy - s * 1.1f, cx + s * 1.4f, cy - s * 0.1f, cx, cy + s)
        path.close()
    }
}
