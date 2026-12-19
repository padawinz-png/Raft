package com.padawinz.raft

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlin.reflect.KMutableProperty0

@SuppressLint("ViewConstructor")
class GameView(ctx: Context, private val game: Game, private val updater: Updater? = null) : View(ctx) {

    enum class Tab(val label: String, val icon: String) {
        RAFT("Raft", "raft"), CRAFT("Craft", "hammer"), MAP("Map", "map"), SPIRITS("Spirits", "ghost"), BAG("Bag", "bag"), DEBUG("Debug", "bug")
    }

    private val d = resources.displayMetrics.density
    private var tab = Tab.RAFT
    private var selRecipe = 0
    private var insetTop = 0f
    private var insetBottom = 0f

    private class Hit(val r: RectF, val fn: () -> Unit)
    private val hits = ArrayList<Hit>()

    private var last = System.nanoTime()
    private var time = 0f

    // camera
    private var hw = 0f
    private var hh = 0f
    private var ox = 0f
    private var oy = 0f

    // touch / scroll
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var dragging = false
    private var debugScroll = 0f
    private var debugContentH = 0f

    // palette (from the style guide)
    private val INK = 0xFF111111.toInt()
    private val PARCH = 0xFFE8E1CC.toInt()
    private val PARCH2 = 0xFFF5F0E0.toInt()
    private val NIGHT = 0xFF2B2F36.toInt()
    private val DAYSEA = 0xFF5D7F8C.toInt()
    private val LANTERN = 0xFFFFD36E.toInt()
    private val EMBER = 0xFFD9692A.toInt()
    private val MOSS = 0xFF7FA65A.toInt()
    private val HEART = 0xFFB13D2E.toInt()
    private val SPIRIT = 0xFFBFF5EA.toInt()
    private val GREYBTN = 0xFFBDB5A0.toInt()

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = INK; strokeWidth = 2f * d; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val serifItalic = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
    private val path = Path()

    private val layerPaint = Paint().apply {
        val cm = ColorMatrix().apply { setSaturation(0f) }
        cm.postConcat(ColorMatrix().apply { setScale(0.5f, 0.52f, 0.58f, 1f) })
        colorFilter = ColorMatrixColorFilter(cm)
    }
    private val holePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }

    private val stars = List(70) { val r = Random(it * 31 + 7); floatArrayOf(r.nextFloat(), r.nextFloat() * 0.42f, 0.6f + r.nextFloat() * 1.2f) }
    private val waves = List(46) { val r = Random(it * 17 + 3); floatArrayOf(r.nextFloat(), 0.42f + r.nextFloat() * 0.5f) }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        @Suppress("DEPRECATION")
        insetTop = insets.systemWindowInsetTop.toFloat()
        @Suppress("DEPRECATION")
        insetBottom = insets.systemWindowInsetBottom.toFloat()
        return super.onApplyWindowInsets(insets)
    }

    /** Back button closes sheets / placement first. Returns true if handled. */
    fun onBack(): Boolean {
        if (game.placing != null) { game.placing = null; return true }
        if (tab != Tab.RAFT) { tab = Tab.RAFT; return true }
        return false
    }

    private val tabTop get() = height - insetBottom - 64 * d

    // ---------------------------------------------------------------- frame
    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = min(0.05f, (now - last) / 1e9f)
        last = now
        time += dt
        game.update(dt)
        hits.clear()
        updateCamera(dt)

        drawWorld(c)
        drawLighting(c)
        drawPlacement(c)
        drawHud(c)
        when (tab) {
            Tab.CRAFT -> drawCraft(c)
            Tab.BAG -> drawBag(c)
            Tab.SPIRITS -> drawSpirits(c)
            Tab.MAP -> drawMap(c)
            Tab.DEBUG -> drawDebug(c)
            Tab.RAFT -> {}
        }
        drawTabBar(c)
        if (game.dead) drawGameOver(c)
        postInvalidateOnAnimation()
    }

    private fun updateCamera(dt: Float) {
        val b = game.bounds()
        val span = (b[2] - b[0]) + (b[3] - b[1]) + 5
        val target = min(60 * d, width * 0.9f / span)
        hw = if (hw == 0f) target else hw + (target - hw) * min(1f, dt * 4f)
        hh = hw / 2f
        val cx = (b[0] + b[2]) / 2f
        val cy = (b[1] + b[3]) / 2f
        ox = width / 2f - (cx - cy) * hw
        oy = height * 0.5f - (cx + cy) * hh
    }

    private fun sx(gx: Float, gy: Float) = ox + (gx - gy) * hw
    private fun sy(gx: Float, gy: Float) = oy + (gx + gy) * hh

    private fun screenToGrid(x: Float, y: Float): Pair<Int, Int> {
        val a = (x - ox) / hw
        val b = (y - oy) / hh
        return ((a + b) / 2f).roundToInt() to ((b - a) / 2f).roundToInt()
    }

    // ---------------------------------------------------------------- world
    private fun drawWorld(c: Canvas) {
        val dark = game.darkness
        c.drawColor(lerpColor(DAYSEA, NIGHT, dark))

        // sky: stars, moon or sun
        if (dark > 0f) {
            fill.color = Color.argb((200 * dark).toInt(), 232, 225, 204)
            for (s in stars) c.drawCircle(s[0] * width, insetTop + s[1] * height, s[2] * d, fill)
        }
        val mx = width * 0.72f
        val my = insetTop + 180 * d
        if (dark > 0.3f) {
            fill.color = PARCH; c.drawCircle(mx, my, 26 * d, fill)
            fill.color = lerpColor(DAYSEA, NIGHT, dark); c.drawCircle(mx - 12 * d, my - 8 * d, 24 * d, fill)
        } else {
            fill.color = LANTERN; c.drawCircle(mx, my, 22 * d, fill); c.drawCircle(mx, my, 22 * d, stroke)
        }

        // waves
        stroke.strokeWidth = 1.5f * d
        stroke.color = Color.argb(150, 20, 22, 26)
        for (wv in waves) {
            val x = ((wv[0] * width + time * 9 * d) % (width + 40 * d)) - 20 * d
            val y = wv[1] * height
            path.reset(); path.moveTo(x, y)
            path.quadTo(x + 5 * d, y - 4 * d, x + 10 * d, y)
            path.quadTo(x + 15 * d, y + 4 * d, x + 20 * d, y)
            c.drawPath(path, stroke)
        }
        stroke.color = INK; stroke.strokeWidth = 2f * d

        // debris
        textP.textAlign = Paint.Align.CENTER
        textP.textSize = hw * 0.55f
        for (db in game.debris) {
            val x = sx(db.x, db.y)
            val y = sy(db.x, db.y) + sin(time * 2 + db.bob) * 2 * d
            fill.color = 0x55111111
            c.drawOval(x - hw * 0.4f, y - hh * 0.1f, x + hw * 0.4f, y + hh * 0.5f, fill)
            Icons.draw(c, db.item.icon, x, y, hw * 0.6f)
        }

        // raft tiles, back to front
        val keys = game.tiles.keys.sortedBy { game.kx(it) + game.ky(it) }
        val playerDepth = game.px + game.py
        var playerDrawn = false
        for (k in keys) {
            if (!playerDrawn && game.kx(k) + game.ky(k) > playerDepth + 0.5f) { drawPlayer(c); playerDrawn = true }
            drawTile(c, game.kx(k), game.ky(k), game.tiles[k]!!)
        }
        if (!playerDrawn) drawPlayer(c)

        game.spirit?.let { s ->
            val x = sx(s.gx.toFloat(), s.gy.toFloat())
            val y = sy(s.gx.toFloat(), s.gy.toFloat()) - hh * 0.9f + sin(time * 2.2f) * 3 * d
            drawGhost(c, x, y, hw * 0.55f)
        }
    }

    private fun drawTile(c: Canvas, gx: Int, gy: Int, tl: Tile) {
        val x = sx(gx.toFloat(), gy.toFloat())
        val y = sy(gx.toFloat(), gy.toFloat())
        val th = hh * 0.45f
        stroke.strokeWidth = 1.5f * d
        // left face
        path.reset(); path.moveTo(x - hw, y); path.lineTo(x, y + hh); path.lineTo(x, y + hh + th); path.lineTo(x - hw, y + th); path.close()
        fill.color = 0xFF7A4E2A.toInt(); c.drawPath(path, fill); c.drawPath(path, stroke)
        // right face
        path.reset(); path.moveTo(x, y + hh); path.lineTo(x + hw, y); path.lineTo(x + hw, y + th); path.lineTo(x, y + hh + th); path.close()
        fill.color = 0xFF8F5D33.toInt(); c.drawPath(path, fill); c.drawPath(path, stroke)
        // top
        path.reset(); path.moveTo(x, y - hh); path.lineTo(x + hw, y); path.lineTo(x, y + hh); path.lineTo(x - hw, y); path.close()
        fill.color = 0xFFB07A45.toInt(); c.drawPath(path, fill); c.drawPath(path, stroke)
        // plank seams
        stroke.strokeWidth = 1f * d
        for (i in 1..2) {
            val f = i / 3f
            c.drawLine(x - hw + hw * f, y - hh * f, x + hw * f, y + hh - hh * f, stroke)
        }
        stroke.strokeWidth = 2f * d

        if (game.t.showGrid) {
            textP.textAlign = Paint.Align.CENTER; textP.textSize = 9 * d; textP.color = INK; textP.typeface = Typeface.DEFAULT
            c.drawText("$gx,$gy", x, y + 3 * d, textP)
        }

        when (tl.building) {
            Building.LANTERN -> {
                c.drawLine(x, y, x, y - hw * 1.3f, stroke)
                val r = RectF(x - hw * 0.17f, y - hw * 1.3f, x + hw * 0.17f, y - hw * 0.95f)
                fill.color = if (game.fuel > 0) LANTERN else 0xFF8A7A50.toInt()
                c.drawRect(r, fill); c.drawRect(r, stroke)
            }
            Building.BRAZIER -> {
                val r = RectF(x - hw * 0.3f, y - hh * 0.6f, x + hw * 0.3f, y + hh * 0.1f)
                fill.color = 0xFF3A3A3A.toInt(); c.drawOval(r, fill); c.drawOval(r, stroke)
                val fl = 1f + sin(time * 9) * 0.08f
                path.reset(); path.moveTo(x - hw * 0.18f, y - hh * 0.3f)
                path.quadTo(x, y - hh * 1.6f * fl, x + hw * 0.18f, y - hh * 0.3f); path.close()
                fill.color = EMBER; c.drawPath(path, fill); c.drawPath(path, stroke)
            }
            Building.PLOT -> {
                path.reset(); path.moveTo(x, y - hh * 0.6f); path.lineTo(x + hw * 0.6f, y); path.lineTo(x, y + hh * 0.6f); path.lineTo(x - hw * 0.6f, y); path.close()
                fill.color = 0xFF4A3220.toInt(); c.drawPath(path, fill); c.drawPath(path, stroke)
                if (tl.growth >= 0f) {
                    val gh = hh * (0.3f + 0.9f * min(1f, tl.growth))
                    stroke.color = 0xFF3E7A2E.toInt()
                    for (i in -1..1) c.drawLine(x + i * hw * 0.2f, y, x + i * hw * 0.25f, y - gh, stroke)
                    stroke.color = INK
                    if (tl.growth >= 1f) {
                        fill.color = SPIRIT
                        for (i in -1..1) c.drawCircle(x + i * hw * 0.25f, y - gh, 3.5f * d, fill)
                    }
                }
            }
            Building.HUT -> {
                val r = RectF(x - hw * 0.4f, y - hw * 0.55f, x + hw * 0.4f, y + hh * 0.2f)
                fill.color = PARCH; c.drawRect(r, fill); c.drawRect(r, stroke)
                path.reset(); path.moveTo(x - hw * 0.55f, r.top); path.lineTo(x, r.top - hw * 0.5f); path.lineTo(x + hw * 0.55f, r.top); path.close()
                fill.color = HEART; c.drawPath(path, fill); c.drawPath(path, stroke)
                fill.color = 0xFF5A3A20.toInt()
                val door = RectF(x - hw * 0.1f, r.bottom - hw * 0.3f, x + hw * 0.1f, r.bottom)
                c.drawRect(door, fill); c.drawRect(door, stroke)
            }
            Building.SAIL -> {
                val top = y - hw * 2.1f
                c.drawLine(x, y, x, top, stroke)
                // flag
                path.reset(); path.moveTo(x, top); path.lineTo(x + hw * 0.3f, top + hw * 0.08f); path.lineTo(x, top + hw * 0.16f); path.close()
                fill.color = EMBER; c.drawPath(path, fill); c.drawPath(path, stroke)
                // sail, bellied by the wind
                val sway = sin(time * 1.5f) * hw * 0.05f
                path.reset(); path.moveTo(x, top + hw * 0.25f)
                path.quadTo(x + hw * 0.9f + sway, y - hw * 1.2f, x + hw * 0.1f, y - hw * 0.35f)
                path.lineTo(x, y - hw * 0.35f); path.close()
                fill.color = 0xFFF2EBD8.toInt(); c.drawPath(path, fill); c.drawPath(path, stroke)
            }
            null -> {}
        }
    }

    /** The survivor: ink outline, spiky hair, pale coat. Bobs while walking, holds a rod while fishing. */
    private fun drawPlayer(c: Canvas) {
        val x = sx(game.px, game.py)
        val base = sy(game.px, game.py)
        val s = hw * 0.5f
        val bob = if (game.walking) abs(sin(time * 12f)) * 2.5f * d else 0f
        val y = base - bob
        // shadow
        fill.color = 0x44111111
        c.drawOval(x - s * 0.45f, base - s * 0.12f, x + s * 0.45f, base + s * 0.12f, fill)
        // legs
        val step = if (game.walking) sin(time * 12f) * s * 0.15f else 0f
        c.drawLine(x - s * 0.15f, y - s * 0.5f, x - s * 0.18f + step, y, stroke)
        c.drawLine(x + s * 0.15f, y - s * 0.5f, x + s * 0.18f - step, y, stroke)
        // body
        val body = RectF(x - s * 0.3f, y - s * 1.35f, x + s * 0.3f, y - s * 0.45f)
        fill.color = PARCH; c.drawRoundRect(body, s * 0.15f, s * 0.15f, fill); c.drawRoundRect(body, s * 0.15f, s * 0.15f, stroke)
        // head
        val hy = y - s * 1.7f
        fill.color = 0xFFF0E6D0.toInt(); c.drawCircle(x, hy, s * 0.36f, fill); c.drawCircle(x, hy, s * 0.36f, stroke)
        // spiky hair
        path.reset(); path.moveTo(x - s * 0.38f, hy - s * 0.05f)
        for (i in 0..4) {
            val hx = x - s * 0.38f + i * s * 0.19f
            path.lineTo(hx + s * 0.05f, hy - s * 0.55f); path.lineTo(hx + s * 0.14f, hy - s * 0.22f)
        }
        path.lineTo(x + s * 0.38f, hy - s * 0.05f); path.close()
        fill.color = INK; c.drawPath(path, fill)
        c.drawCircle(x - s * 0.12f, hy + s * 0.05f, s * 0.05f, fill)
        c.drawCircle(x + s * 0.12f, hy + s * 0.05f, s * 0.05f, fill)
        // fishing rod and line while the hand button cools down
        if (game.handCooldown > 0) {
            val rx = x + s * 1.1f; val ry = y - s * 2.2f
            c.drawLine(x + s * 0.3f, y - s * 0.9f, rx, ry, stroke)
            stroke.strokeWidth = 1f * d
            val bx = x + hw * 1.6f; val by = base + hh * 0.9f + sin(time * 6f) * 2 * d
            c.drawLine(rx, ry, bx, by, stroke)
            stroke.strokeWidth = 2f * d
            fill.color = HEART; c.drawCircle(bx, by, 3 * d, fill); c.drawCircle(bx, by, 3 * d, stroke)
        }
    }

    private fun drawGhost(c: Canvas, x: Float, y: Float, s: Float) {
        path.reset()
        path.moveTo(x - s * 0.5f, y + s * 0.6f)
        path.lineTo(x - s * 0.5f, y)
        path.arcTo(RectF(x - s * 0.5f, y - s * 0.5f, x + s * 0.5f, y + s * 0.5f), 180f, 180f)
        path.lineTo(x + s * 0.5f, y + s * 0.6f)
        for (i in 0 until 4) {
            val x0 = x + s * 0.5f - i * s * 0.25f
            path.quadTo(x0 - s * 0.0625f, y + s * 0.45f, x0 - s * 0.125f, y + s * 0.6f)
            path.quadTo(x0 - s * 0.1875f, y + s * 0.75f, x0 - s * 0.25f, y + s * 0.6f)
        }
        path.close()
        fill.color = SPIRIT; c.drawPath(path, fill); c.drawPath(path, stroke)
        fill.color = INK
        c.drawCircle(x - s * 0.17f, y - s * 0.05f, s * 0.07f, fill)
        c.drawCircle(x + s * 0.17f, y - s * 0.05f, s * 0.07f, fill)
    }

    private fun drawLighting(c: Canvas) {
        val dark = game.darkness
        if (dark <= 0.01f) return
        layerPaint.alpha = (dark * 255).toInt()
        c.saveLayer(null, layerPaint)
        drawWorld(c)
        val flick = 1f + sin(time * 7f) * 0.02f
        for (l in game.lights()) {
            val x = sx(l[0], l[1])
            val y = sy(l[0], l[1]) - hh * 0.6f
            val r = max(1f, l[2] * hw * 1.35f * flick)
            holePaint.shader = RadialGradient(x, y, r, intArrayOf(Color.BLACK, Color.BLACK, Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, holePaint)
        }
        c.restore()
    }

    private fun drawPlacement(c: Canvas) {
        val r = game.placing ?: return
        val b = game.bounds()
        val pulse = 0.5f + 0.5f * sin(time * 5f)
        stroke.color = LANTERN; stroke.strokeWidth = 2.5f * d
        fill.color = Color.argb((60 + 60 * pulse).toInt(), 255, 211, 110)
        for (gx in b[0] - 1..b[2] + 1) for (gy in b[1] - 1..b[3] + 1) {
            if (!game.validSpot(gx, gy)) continue
            val x = sx(gx.toFloat(), gy.toFloat()); val y = sy(gx.toFloat(), gy.toFloat())
            path.reset(); path.moveTo(x, y - hh); path.lineTo(x + hw, y); path.lineTo(x, y + hh); path.lineTo(x - hw, y); path.close()
            c.drawPath(path, fill); c.drawPath(path, stroke)
        }
        stroke.color = INK; stroke.strokeWidth = 2f * d

        // banner
        val top = insetTop + 112 * d
        val br = RectF(12 * d, top, width - 12 * d, top + 40 * d)
        panel(c, br, PARCH)
        text(c, "Place ${r.name}: tap a glowing spot", br.left + 12 * d, br.centerY() + 5 * d, 13f, INK, bold = true)
        button(c, RectF(br.right - 80 * d, br.top + 6 * d, br.right - 6 * d, br.bottom - 6 * d), "Cancel", PARCH2, size = 12f) { game.placing = null }
    }

    // ---------------------------------------------------------------- HUD
    private fun drawHud(c: Canvas) {
        // status card (option 3A: card with three bars on top)
        val card = RectF(12 * d, insetTop + 10 * d, width - 12 * d, insetTop + 98 * d)
        panel(c, card, PARCH)
        val tl = game.timeLabel()
        text(c, tl, card.left + 12 * d, card.top + 22 * d, 14f, INK, bold = true)
        val bugR = RectF(card.right - 40 * d, card.top + 6 * d, card.right - 8 * d, card.top + 30 * d)
        button(c, bugR, "", PARCH2, size = 12f) { tab = if (tab == Tab.DEBUG) Tab.RAFT else Tab.DEBUG }
        Icons.draw(c, "bug", bugR.centerX(), bugR.centerY(), 18 * d)
        bar(c, "meat", game.hunger, EMBER, card, 0)
        bar(c, "heart", game.health, HEART, card, 1)
        bar(c, "flame", game.warmth, 0xFFE0A030.toInt(), card, 2)

        // toast
        if (game.messageTime > 0 && game.message.isNotEmpty() && game.placing == null) {
            val a = min(1f, game.messageTime)
            textP.textSize = 12 * d; textP.typeface = Typeface.DEFAULT_BOLD
            val tw = textP.measureText(game.message) + 28 * d
            val top = insetTop + 108 * d
            val r = RectF(width / 2f - tw / 2, top, width / 2f + tw / 2, top + 28 * d)
            fill.color = PARCH; fill.alpha = (230 * a).toInt()
            c.drawRoundRect(r, 14 * d, 14 * d, fill)
            stroke.alpha = (255 * a).toInt()
            c.drawRoundRect(r, 14 * d, 14 * d, stroke)
            stroke.alpha = 255; fill.alpha = 255
            text(c, game.message, r.centerX(), r.centerY() + 4.5f * d, 12f, Color.argb((255 * a).toInt(), 17, 17, 17), bold = true, align = Paint.Align.CENTER)
        }

        if (tab != Tab.RAFT) return
        // lantern button (fuel) and hand button (fish)
        val lx = 24 * d + 28 * d
        val ly = tabTop - 46 * d
        circleButton(c, lx, ly, 26 * d, LANTERN, "lantern", 30f) { game.refuel() }
        stroke.color = EMBER; stroke.strokeWidth = 4 * d
        c.drawArc(lx - 31 * d, ly - 31 * d, lx + 31 * d, ly + 31 * d, -90f, 360f * game.fuel / 100f, false, stroke)
        stroke.color = INK; stroke.strokeWidth = 2 * d
        text(c, "Fuel ${game.fuel.toInt()}%", lx, ly + 44 * d, 10f, PARCH, bold = true, align = Paint.Align.CENTER)

        val hx = width - 24 * d - 34 * d
        val hy = tabTop - 50 * d
        circleButton(c, hx, hy, 32 * d, MOSS, "hand", 38f) { game.fish() }
        if (game.handCooldown > 0) {
            fill.color = 0x88111111.toInt()
            c.drawArc(hx - 32 * d, hy - 32 * d, hx + 32 * d, hy + 32 * d, -90f, 360f * game.handCooldown / 1.5f, true, fill)
        }
        text(c, "Fish", hx, hy + 46 * d, 10f, PARCH, bold = true, align = Paint.Align.CENTER)
    }

    private fun bar(c: Canvas, icon: String, v: Float, color: Int, card: RectF, i: Int) {
        val shake = if (v < 25f) sin(time * 40f) * 1.5f * d else 0f
        val y = card.top + 40 * d + i * 17 * d
        Icons.draw(c, icon, card.left + 19 * d + shake, y, 14 * d)
        val r = RectF(card.left + 34 * d + shake, y - 5 * d, card.right - 14 * d + shake, y + 4 * d)
        fill.color = 0xFFD8D0B8.toInt(); c.drawRoundRect(r, 5 * d, 5 * d, fill)
        val fr = RectF(r.left, r.top, r.left + r.width() * (v / 100f), r.bottom)
        fill.color = color; c.drawRoundRect(fr, 5 * d, 5 * d, fill)
        stroke.strokeWidth = 1.5f * d; c.drawRoundRect(r, 5 * d, 5 * d, stroke); stroke.strokeWidth = 2 * d
    }

    private fun drawTabBar(c: Canvas) {
        val top = tabTop
        val r = RectF(0f, top, width.toFloat(), height.toFloat())
        fill.color = PARCH; c.drawRect(r, fill)
        c.drawLine(0f, top, width.toFloat(), top, stroke)
        hits.add(Hit(r) {})
        val tabs = Tab.entries.filter { it != Tab.DEBUG }
        val w = width / tabs.size.toFloat()
        for ((i, t) in tabs.withIndex()) {
            val cell = RectF(i * w + 6 * d, top + 6 * d, (i + 1) * w - 6 * d, top + 58 * d)
            if (t == tab) { fill.color = LANTERN; c.drawRoundRect(cell, 10 * d, 10 * d, fill) }
            Icons.draw(c, t.icon, cell.centerX(), cell.top + 20 * d, 24 * d)
            text(c, t.label, cell.centerX(), cell.top + 45 * d, 11f, INK, bold = true, align = Paint.Align.CENTER)
            hits.add(Hit(cell) { tab = if (tab == t && t != Tab.RAFT) Tab.RAFT else t })
        }
    }

    // ---------------------------------------------------------------- sheets
    private fun sheet(c: Canvas, title: String, heightDp: Float): RectF {
        val top = tabTop - min(heightDp * d, height * 0.66f)
        val r = RectF(6 * d, top, width - 6 * d, tabTop + 14 * d)
        panel(c, r, PARCH)
        hits.add(Hit(r) {})
        fill.color = INK
        c.drawRoundRect(RectF(r.centerX() - 20 * d, top + 7 * d, r.centerX() + 20 * d, top + 11 * d), 2 * d, 2 * d, fill)
        text(c, title, r.left + 16 * d, top + 34 * d, 16f, INK, bold = true)
        return r
    }

    private fun drawCraft(c: Canvas) {
        val r = sheet(c, "Craft", 410f)
        val cols = 3
        val gap = 8 * d
        val cw = (r.width() - 32 * d - gap * (cols - 1)) / cols
        val ch = 58 * d
        var y0 = r.top + 46 * d
        for ((i, rec) in Game.RECIPES.withIndex()) {
            val col = i % cols; val row = i / cols
            val cell = RectF(r.left + 16 * d + col * (cw + gap), y0 + row * (ch + gap), r.left + 16 * d + col * (cw + gap) + cw, y0 + row * (ch + gap) + ch)
            val ok = game.canAfford(rec) && game.brazierOk(rec)
            panel(c, cell, if (i == selRecipe) LANTERN else PARCH2, radius = 8f)
            Icons.draw(c, rec.icon, cell.centerX(), cell.top + 21 * d, 26 * d, if (ok) 255 else 110)
            text(c, rec.name, cell.centerX(), cell.top + 47 * d, 11f, if (ok) INK else 0xFF777777.toInt(), bold = true, align = Paint.Align.CENTER)
            hits.add(Hit(cell) { selRecipe = i })
        }
        val rows = (Game.RECIPES.size + cols - 1) / cols
        y0 += rows * (ch + gap) + 4 * d
        val rec = Game.RECIPES[selRecipe]
        Icons.draw(c, rec.icon, r.left + 26 * d, y0 + 10 * d, 22 * d)
        text(c, rec.name, r.left + 42 * d, y0 + 16 * d, 15f, INK, bold = true)
        text(c, rec.desc, r.left + 16 * d, y0 + 34 * d, 12f, 0xFF333333.toInt())
        var cx = r.left + 16 * d
        val missing = ArrayList<String>()
        for ((item, n) in rec.cost) {
            val have = game.inv[item.ordinal]
            val label = "$have/$n"
            textP.textSize = 12 * d; textP.typeface = Typeface.DEFAULT_BOLD
            val w = textP.measureText(label) + 36 * d
            val chip = RectF(cx, y0 + 44 * d, cx + w, y0 + 66 * d)
            panel(c, chip, PARCH2, radius = 6f)
            Icons.draw(c, item.icon, chip.left + 14 * d, chip.centerY(), 16 * d)
            text(c, label, chip.left + 26 * d, chip.centerY() + 4 * d, 12f, INK, bold = true)
            if (have < n) {
                missing.add(item.label.lowercase())
                stroke.color = HEART; c.drawLine(chip.left + 6 * d, chip.bottom - 4 * d, chip.right - 6 * d, chip.bottom - 4 * d, stroke); stroke.color = INK
            }
            cx += w + 6 * d
        }
        val ok = game.canAfford(rec) && game.brazierOk(rec)
        val label = when {
            !game.brazierOk(rec) -> "Needs a brazier on the raft"
            ok -> "Craft · ${rec.name}"
            else -> "Need " + missing.joinToString(", ")
        }
        val br = RectF(r.left + 16 * d, y0 + 76 * d, r.right - 16 * d, y0 + 120 * d)
        button(c, br, label, if (ok) MOSS else GREYBTN, size = 14f) {
            if (game.craft(rec)) tab = Tab.RAFT
        }
    }

    private fun drawBag(c: Canvas) {
        val r = sheet(c, "Bag", 380f)
        var y = r.top + 50 * d
        val owned = Item.entries.filter { game.inv[it.ordinal] > 0 }
        if (owned.isEmpty()) text(c, "Your bag is empty. Hook debris from the sea.", r.left + 16 * d, y + 16 * d, 13f, INK)
        for (item in owned) {
            val row = RectF(r.left + 16 * d, y, r.right - 16 * d, y + 36 * d)
            panel(c, row, PARCH2, radius = 8f)
            Icons.draw(c, item.icon, row.left + 20 * d, row.centerY(), 24 * d)
            text(c, item.label, row.left + 40 * d, row.centerY() + 5 * d, 13f, INK, bold = true)
            text(c, "× ${game.inv[item.ordinal]}", row.right - 92 * d, row.centerY() + 5 * d, 13f, INK, bold = true)
            if (item.food > 0) {
                button(c, RectF(row.right - 62 * d, row.top + 5 * d, row.right - 6 * d, row.bottom - 5 * d), "Eat", MOSS, size = 12f) { game.eat(item) }
            }
            y += 42 * d
        }
        text(c, "Tip: the lantern button on the Raft tab burns oil or wood.", r.left + 16 * d, min(y + 18 * d, tabTop - 8 * d), 11f, 0xFF555555.toInt())
    }

    private fun drawSpirits(c: Canvas) {
        val r = sheet(c, "Spirits", 360f)
        val s = game.spirit
        val left = r.left + 16 * d
        if (s == null) {
            text(c, "Spirits only visit at night, inside your light.", left, r.top + 64 * d, 13f, INK)
            var y = r.top + 100 * d
            text(c, "Friends", left, y, 14f, INK, bold = true)
            for ((i, sp) in Game.SPIRITS.withIndex()) {
                y += 24 * d
                text(c, sp.name, left, y, 13f, INK)
                hearts(c, game.hearts[i], r.right - 16 * d - 5 * 16 * d, y - 5 * d)
            }
            return
        }
        val type = Game.SPIRITS[s.type]
        drawGhost(c, r.right - 50 * d, r.top + 40 * d, 40 * d)
        text(c, type.name, left, r.top + 64 * d, 15f, INK, bold = true)
        hearts(c, game.hearts[s.type], left, r.top + 80 * d)
        var y = r.top + 110 * d
        for (line in wrap("\"${type.quote}\"", r.width() - 32 * d, 14f, serifItalic)) {
            text(c, line, left, y, 14f, 0xFF333333.toInt(), typeface = serifItalic)
            y += 19 * d
        }
        y += 8 * d
        var cx = left
        for ((item, n) in type.give) {
            val chip = RectF(cx, y, cx + 62 * d, y + 36 * d)
            panel(c, chip, PARCH2, radius = 6f)
            val have = game.inv[item.ordinal]
            Icons.draw(c, item.icon, chip.left + 16 * d, chip.centerY(), 22 * d)
            text(c, "$have/$n", chip.left + 30 * d, chip.centerY() + 5 * d, 12f, if (have >= n) INK else HEART, bold = true)
            cx += 68 * d
        }
        Icons.draw(c, "arrow", cx + 12 * d, y + 18 * d, 18 * d)
        val out = RectF(cx + 28 * d, y, cx + 104 * d, y + 36 * d)
        panel(c, out, SPIRIT, radius = 6f)
        Icons.draw(c, type.get.first.icon, out.left + 20 * d, out.centerY(), 22 * d)
        text(c, "×${type.get.second}", out.left + 36 * d, out.centerY() + 5 * d, 12f, INK, bold = true)
        y += 50 * d
        val half = (r.width() - 40 * d) / 2
        button(c, RectF(left, y, left + half, y + 44 * d), "Not tonight", PARCH2, size = 14f) { tab = Tab.RAFT }
        val canTrade = !game.tradedTonight && (game.t.freeCraft || type.give.all { game.has(it.first, it.second) })
        button(c, RectF(left + half + 8 * d, y, left + 2 * half + 8 * d, y + 44 * d),
            if (game.tradedTonight) "Traded tonight" else "Trade", if (canTrade) MOSS else GREYBTN, size = 14f) { game.trade() }
    }

    private fun drawMap(c: Canvas) {
        val r = sheet(c, "Map", 300f)
        val left = r.left + 16 * d
        var y = r.top + 64 * d
        val lines = listOf(
            "moon" to "Day ${game.day}" + if (game.isNight) " (night)" else "",
            "raft" to "${game.tiles.size} tiles · ${game.count(Building.LANTERN)} lanterns · ${game.count(Building.SAIL)} sails",
            "hut" to "${game.count(Building.HUT)} huts · ${game.count(Building.BRAZIER)} braziers · ${game.count(Building.PLOT)} plots",
            "wave" to "Drifted ${"%.1f".format(game.distance)} sea-miles",
            "ghost" to "${game.hearts.count { it > 0 }} of ${Game.SPIRITS.size} spirits befriended",
            "lighthouse" to "The lighthouse: ${max(0, 30 - game.day)} days away",
        )
        for ((ic, l) in lines) {
            Icons.draw(c, ic, left + 10 * d, y - 5 * d, 20 * d)
            text(c, l, left + 30 * d, y, 13f, INK); y += 30 * d
        }
    }

    private fun drawDebug(c: Canvas) {
        val r = sheet(c, "Debug", 620f)
        val clip = RectF(r.left, r.top + 44 * d, r.right, tabTop)
        c.save()
        c.clipRect(clip)
        val left = r.left + 16 * d
        val right = r.right - 16 * d
        var y = clip.top - debugScroll

        // updates
        updater?.let { u ->
            text(c, "Version ${u.versionName} (build ${u.versionCode})", left, y + 22 * d, 13f, INK, bold = true)
            button(c, RectF(right - 140 * d, y + 4 * d, right, y + 36 * d), if (u.busy) "Checking…" else "Check for update",
                if (u.busy) GREYBTN else LANTERN, size = 12f, clip = clip) { u.check() }
            y += 40 * d
            if (u.status.isNotEmpty()) { text(c, u.status, left, y + 12 * d, 11f, 0xFF444444.toInt()); y += 22 * d }
            y += 8 * d
        }

        // quick actions
        val actions: List<Pair<String, () -> Unit>> = listOf(
            "+10 all items" to { for (i in game.inv.indices) game.inv[i] += 10 },
            "Refill stats" to { game.hunger = 100f; game.health = 100f; game.warmth = 100f; game.fuel = 100f },
            "Empty fuel" to { game.fuel = 0f },
            "Skip to night" to { game.skipToNight() },
            "Skip to day" to { game.skipToDay() },
            "Spawn spirit" to { game.spawnSpirit() },
            "Debris ×5" to { repeat(5) { game.spawnTimer = 0f; game.update(0.001f) } },
            "Ripen crops" to { game.tiles.values.forEach { if (it.building == Building.PLOT && it.growth >= 0f) it.growth = 1f } },
            "Starve" to { game.hunger = 0f; game.warmth = 0f },
            "Kill player" to { game.health = 0f; game.dead = true },
            "Reset game" to { game.reset(); tab = Tab.RAFT },
            "Reset tunables" to { resetTunables() },
        )
        val cols = 3
        val bw = (right - left - 8 * d * (cols - 1)) / cols
        for ((i, a) in actions.withIndex()) {
            val col = i % cols
            if (col == 0 && i > 0) y += 44 * d
            val br = RectF(left + col * (bw + 8 * d), y, left + col * (bw + 8 * d) + bw, y + 36 * d)
            button(c, br, a.first, PARCH2, size = 11f, clip = clip, fn = a.second)
        }
        y += 52 * d

        // toggles
        val t = game.t
        for ((label, prop) in listOf("God mode (stats never drop)" to t::godMode, "Free craft & trades" to t::freeCraft, "Show tile coordinates" to t::showGrid)) {
            text(c, label, left, y + 22 * d, 13f, INK)
            val on = prop.get()
            button(c, RectF(right - 64 * d, y + 4 * d, right, y + 32 * d), if (on) "ON" else "OFF", if (on) MOSS else GREYBTN, size = 12f, clip = clip) { prop.set(!prop.get()) }
            y += 36 * d
        }
        y += 8 * d

        // tunables
        text(c, "Tunables", left, y + 16 * d, 14f, INK, bold = true)
        y += 26 * d
        val rows: List<Triple<String, KMutableProperty0<Float>, Float>> = listOf(
            Triple("Time speed ×", t::timeScale, 0.25f),
            Triple("Day length (s)", t::dayLength, 10f),
            Triple("Hunger drain /s", t::hungerDrain, 0.05f),
            Triple("Cold drain /s (night)", t::warmthDrain, 0.1f),
            Triple("Warmth regen /s (day)", t::warmthRegen, 0.1f),
            Triple("Lantern fuel drain /s", t::fuelDrain, 0.1f),
            Triple("Starve damage /s", t::starveDamage, 0.5f),
            Triple("Heal rate /s", t::healRate, 0.1f),
            Triple("Debris rate ×", t::debrisRate, 0.25f),
            Triple("Fish chance", t::fishChance, 0.05f),
            Triple("Crop grow time (s)", t::growTime, 10f),
            Triple("Light radius (tiles)", t::lightRadius, 0.2f),
            Triple("Walk speed (tiles/s)", t::walkSpeed, 0.5f),
            Triple("Cold outside light /s", t::darkCold, 0.1f),
            Triple("Sail boost ×", t::sailBoost, 0.1f),
        )
        for ((label, prop, step) in rows) {
            text(c, label, left, y + 22 * d, 12f, INK)
            text(c, "%.2f".format(prop.get()), right - 74 * d, y + 22 * d, 12f, INK, bold = true, align = Paint.Align.RIGHT)
            button(c, RectF(right - 66 * d, y + 4 * d, right - 36 * d, y + 32 * d), "−", PARCH2, size = 14f, clip = clip) {
                prop.set(max(step, ((prop.get() - step) * 100).roundToInt() / 100f))
                if (prop == t::fishChance) prop.set(prop.get().coerceIn(0f, 1f))
            }
            button(c, RectF(right - 30 * d, y + 4 * d, right, y + 32 * d), "+", PARCH2, size = 14f, clip = clip) {
                prop.set(((prop.get() + step) * 100).roundToInt() / 100f)
                if (prop == t::fishChance) prop.set(prop.get().coerceIn(0f, 1f))
            }
            y += 34 * d
        }
        y += 12 * d
        c.restore()
        debugContentH = y + debugScroll - clip.top
        debugScroll = debugScroll.coerceIn(0f, max(0f, debugContentH - clip.height()))
    }

    private fun resetTunables() {
        val fresh = Tunables()
        val t = game.t
        t.timeScale = fresh.timeScale; t.dayLength = fresh.dayLength; t.hungerDrain = fresh.hungerDrain
        t.warmthDrain = fresh.warmthDrain; t.warmthRegen = fresh.warmthRegen; t.fuelDrain = fresh.fuelDrain
        t.starveDamage = fresh.starveDamage; t.healRate = fresh.healRate; t.debrisRate = fresh.debrisRate
        t.fishChance = fresh.fishChance; t.growTime = fresh.growTime; t.lightRadius = fresh.lightRadius
        t.walkSpeed = fresh.walkSpeed; t.darkCold = fresh.darkCold; t.sailBoost = fresh.sailBoost
        t.godMode = false; t.freeCraft = false; t.showGrid = false
    }

    private fun drawGameOver(c: Canvas) {
        fill.color = 0xCC111111.toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        val r = RectF(32 * d, height / 2f - 90 * d, width - 32 * d, height / 2f + 90 * d)
        panel(c, r, PARCH)
        hits.add(Hit(RectF(0f, 0f, width.toFloat(), height.toFloat())) {})
        text(c, "The dark took you", r.centerX(), r.top + 44 * d, 20f, INK, bold = true, align = Paint.Align.CENTER)
        text(c, "You lasted ${game.day} day${if (game.day == 1) "" else "s"} on ${game.tiles.size} tiles.", r.centerX(), r.top + 74 * d, 13f, INK, align = Paint.Align.CENTER)
        button(c, RectF(r.left + 24 * d, r.bottom - 64 * d, r.right - 24 * d, r.bottom - 20 * d), "Start again", MOSS, size = 15f) {
            game.reset(); tab = Tab.RAFT
        }
    }

    // ---------------------------------------------------------------- input
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; lastY = e.y; dragging = false }
            MotionEvent.ACTION_MOVE -> {
                if (abs(e.y - downY) > 10 * d || abs(e.x - downX) > 10 * d) dragging = true
                if (dragging && tab == Tab.DEBUG) debugScroll += lastY - e.y
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> if (!dragging) tap(e.x, e.y)
        }
        return true
    }

    private fun tap(x: Float, y: Float) {
        for (i in hits.indices.reversed()) {
            if (hits[i].r.contains(x, y)) { hits[i].fn(); return }
        }
        if (game.dead) return
        if (tab != Tab.RAFT) { tab = Tab.RAFT; return }
        if (game.placing != null) {
            val (gx, gy) = screenToGrid(x, y)
            if (!game.place(gx, gy)) game.say("Can't place there")
            return
        }
        // debris
        var best: Debris? = null
        var bestD = hw * 0.9f
        for (db in game.debris) {
            val dd = Game.dist(x, y, sx(db.x, db.y), sy(db.x, db.y))
            if (dd < bestD) { bestD = dd; best = db }
        }
        if (best != null) { game.collect(best); return }
        // spirit
        game.spirit?.let { s ->
            val dd = Game.dist(x, y, sx(s.gx.toFloat(), s.gy.toFloat()), sy(s.gx.toFloat(), s.gy.toFloat()) - hh)
            if (dd < hw) { tab = Tab.SPIRITS; return }
        }
        val (gx, gy) = screenToGrid(x, y)
        game.tapTile(gx, gy)
    }

    // ---------------------------------------------------------------- helpers
    private fun panel(c: Canvas, r: RectF, color: Int, radius: Float = 12f) {
        fill.color = color
        c.drawRoundRect(r, radius * d, radius * d, fill)
        c.drawRoundRect(r, radius * d, radius * d, stroke)
    }

    private fun button(c: Canvas, r: RectF, label: String, color: Int, size: Float = 13f, clip: RectF? = null, fn: () -> Unit) {
        panel(c, r, color, radius = 10f)
        text(c, label, r.centerX(), r.centerY() + size * 0.36f * d, size, INK, bold = true, align = Paint.Align.CENTER)
        if (clip == null) hits.add(Hit(RectF(r), fn))
        else {
            val hr = RectF(r)
            if (hr.intersect(clip)) hits.add(Hit(hr, fn))
        }
    }

    private fun circleButton(c: Canvas, x: Float, y: Float, rad: Float, color: Int, icon: String, size: Float, fn: () -> Unit) {
        fill.color = color
        c.drawCircle(x, y, rad, fill)
        stroke.strokeWidth = 2.5f * d; c.drawCircle(x, y, rad, stroke); stroke.strokeWidth = 2f * d
        Icons.draw(c, icon, x, y, size * d)
        hits.add(Hit(RectF(x - rad, y - rad, x + rad, y + rad), fn))
    }

    private fun text(
        c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int,
        bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT, typeface: Typeface? = null,
    ) {
        textP.textSize = size * d
        textP.color = color
        textP.textAlign = align
        textP.typeface = typeface ?: if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        c.drawText(s, x, y, textP)
    }

    private fun wrap(s: String, maxW: Float, size: Float, tf: Typeface): List<String> {
        textP.textSize = size * d; textP.typeface = tf
        val out = ArrayList<String>()
        var line = ""
        for (w in s.split(" ")) {
            val t = if (line.isEmpty()) w else "$line $w"
            if (textP.measureText(t) > maxW && line.isNotEmpty()) { out.add(line); line = w } else line = t
        }
        if (line.isNotEmpty()) out.add(line)
        return out
    }

    private fun hearts(c: Canvas, n: Int, x: Float, y: Float) {
        for (i in 0 until 5) Icons.draw(c, if (i < n) "heart" else "heart_empty", x + 8 * d + i * 16 * d, y, 13 * d)
    }

    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val tt = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * tt).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * tt).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * tt).toInt(),
        )
    }

}
