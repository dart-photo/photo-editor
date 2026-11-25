package app.lumen.editor.engine

import app.lumen.editor.engine.ai.Face
import app.lumen.editor.engine.ai.FaceFrame
import app.lumen.editor.engine.ai.FaceMath
import app.lumen.editor.model.Makeup
import app.lumen.editor.model.MakeupCatalog
import app.lumen.editor.model.MakeupItem
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Eye makeup (04 §4.1): eyeshadow, double lid, aegyo-sal, liner, lashes, lens, catchlight.
 * Every shape is built in face-frame coordinates from the eye ring (position 0 = outer corner, 8 = inner, 9..15 upper lid),
 * so it follows tilt and size, and the eye opening is cut out of everything except lens and catchlight (which stay inside it).
 */
object MakeupEyes {
    fun paint(canvas: MakeupCanvas, face: Face, frame: FaceFrame, m: Makeup) {
        val items = listOf(m.shadow, m.lid, m.aegyo, m.liner, m.lashes, m.lens, m.catchlight)
        if (items.none { amt(it) > 0f }) return
        val p = Painter(canvas, face, frame, m)
        p.eye(FaceMath.EYE_L, 468, FaceMath.BROW_L, 0)
        p.eye(FaceMath.EYE_R, 473, FaceMath.BROW_R, 1)
    }

    private fun amt(i: MakeupItem) = if (i.amount.isNaN()) 0f else i.amount.coerceIn(0f, 1f)
    private fun pick(s: String, list: List<String>) = if (s in list) s else list[0]
    private fun col(c: Long, def: Long): Long {
        val v = if (c == 0L) def else c
        return if (((v shr 24) and 255L) == 0L) v or 0xFF000000L else v
    }
    private fun darken(c: Long, f: Float): Long {
        fun ch(s: Int) = ((((c shr s) and 255L).toFloat() * f).roundToInt().coerceIn(0, 255)).toLong() shl s
        return (c and 0xFF000000L) or ch(16) or ch(8) or ch(0)
    }
    private fun env(t: Float): Float =
        (0.35f + 0.65f * MakeupCanvas.smooth(t / 0.2f)) * (1f - 0.3f * MakeupCanvas.smooth((t - 0.85f) / 0.15f))

    /** A polyline in frame coordinates with unit tangents and normals pointing away from the eye centre. */
    private class Line(val x: FloatArray, val y: FloatArray, cx: Float, cy: Float) {
        val n = x.size
        val tx = FloatArray(n)
        val ty = FloatArray(n)
        val nx = FloatArray(n)
        val ny = FloatArray(n)

        init {
            for (i in 0 until n) {
                val a = max(0, i - 1)
                val b = min(n - 1, i + 1)
                var dx = x[b] - x[a]
                var dy = y[b] - y[a]
                val l = hypot(dx, dy).coerceAtLeast(1e-6f)
                dx /= l; dy /= l
                tx[i] = dx; ty[i] = dy
                var px = dy
                var py = -dx
                if (px * (x[i] - cx) + py * (y[i] - cy) < 0f) { px = -px; py = -py }
                nx[i] = px; ny[i] = py
            }
        }

        fun idx(t: Float) = (t * (n - 1)).roundToInt().coerceIn(0, n - 1)
    }

    private class Eye(
        val ring: IntArray,
        val iris: Int,
        val fx: FloatArray,
        val fy: FloatArray,
        val cx: Float,
        val cy: Float,
        val w: Float,
        val h: Float,
        val ox: Float,
        val oy: Float,
        val osign: Float,
        val hMax: Float,
        val seed: Int,
    ) {
        var x0 = 0; var y0 = 0; var x1 = 0; var y1 = 0
    }

    private class Painter(val canvas: MakeupCanvas, val face: Face, val frame: FaceFrame, val m: Makeup) {
        private val pool = ArrayList<FloatArray>()
        private lateinit var em: FloatArray

        private fun px(l: Float) = l * frame.unit * canvas.pxPerHeight
        private fun take() = pool.removeLastOrNull() ?: canvas.mask()
        private fun give(vararg ms: FloatArray) { for (x in ms) { java.util.Arrays.fill(x, 0f); pool.add(x) } }

        private fun seg(mask: FloatArray, ax: Float, ay: Float, bx: Float, by: Float, rPx: Float, v: Float = 1f) {
            val (u0, v0) = frame.toUv(ax, ay)
            val (u1, v1) = frame.toUv(bx, by)
            canvas.fillSegment(mask, u0, v0, u1, v1, rPx, v)
        }

        private fun poly(mask: FloatArray, xs: FloatArray, ys: FloatArray) = canvas.fillFramePolygon(mask, frame, xs, ys, 1f)

        /** Two box passes inside the eye's box only (masks never leave it), so the bake stays cheap. */
        private fun soft(mask: FloatArray, e: Eye, rPx: Float) {
            val r = rPx.roundToInt()
            if (r < 1) return
            val rw = e.x1 - e.x0 + 1
            val rh = e.y1 - e.y0 + 1
            val sub = FloatArray(rw * rh)
            for (y in 0 until rh) System.arraycopy(mask, (e.y0 + y) * canvas.width + e.x0, sub, y * rw, rw)
            for (pass in 0..1) { boxPass(sub, rw, rh, r, true); boxPass(sub, rw, rh, r, false) }
            for (y in 0 until rh) System.arraycopy(sub, y * rw, mask, (e.y0 + y) * canvas.width + e.x0, rw)
        }

        private fun boxPass(a: FloatArray, rw: Int, rh: Int, r: Int, horizontal: Boolean) {
            val len = if (horizontal) rw else rh
            val lines = if (horizontal) rh else rw
            val tmp = FloatArray(len)
            val inv = 1f / (2 * r + 1)
            for (l in 0 until lines) {
                for (i in 0 until len) tmp[i] = a[if (horizontal) l * rw + i else i * rw + l]
                var s = 0f
                for (i in 0..min(r, len - 1)) s += tmp[i]
                for (i in 0 until len) {
                    a[if (horizontal) l * rw + i else i * rw + l] = s * inv
                    val add = i + r + 1
                    if (add < len) s += tmp[add]
                    val rem = i - r
                    if (rem >= 0) s -= tmp[rem]
                }
            }
        }

        fun eye(ring: IntArray, iris: Int, brow: IntArray, side: Int) {
            val fx = FloatArray(16)
            val fy = FloatArray(16)
            for (i in 0 until 16) { val (a, b) = frame.of(face, ring[i]); fx[i] = a; fy[i] = b }
            val w = hypot(fx[0] - fx[8], fy[0] - fy[8])
            if (w < 1e-4f) return
            val cx = fx.average().toFloat()
            val cy = fy.average().toFloat()
            val (u1, v1) = frame.of(face, if (side == 0) 159 else 386)
            val (u2, v2) = frame.of(face, if (side == 0) 145 else 374)
            val h = max(hypot(u1 - u2, v1 - v2), 0.2f * w)
            val ox = (fx[0] - fx[8]) / w
            val oy = (fy[0] - fy[8]) / w
            var browY = 0f
            for (b in brow) browY += frame.of(face, b).second
            browY /= brow.size
            var lidTop = Float.MAX_VALUE
            for (i in 9..15) lidTop = min(lidTop, fy[i])
            val gap = max(lidTop - browY, 0.3f * w)
            val e = Eye(ring, iris, fx, fy, cx, cy, w, h, ox, oy, if (ox >= 0f) 1f else -1f, 0.45f * gap, side * 7 + 11)
            // Box generous enough for lashes, tail, shadow and aegyo at any tilt.
            val (cu, cv) = frame.toUv(cx, cy)
            val half = px(2.2f * w + gap) + 4f
            e.x0 = max(0, (canvas.gx(cu) - half).toInt()); e.x1 = min(canvas.width - 1, (canvas.gx(cu) + half).toInt())
            e.y0 = max(0, (canvas.gy(cv) - half).toInt()); e.y1 = min(canvas.height - 1, (canvas.gy(cv) + half).toInt())
            if (e.x1 <= e.x0 || e.y1 <= e.y0) return

            em = take()
            canvas.fillLandmarks(em, face, ring)
            shadow(e)
            lidLine(e)
            aegyo(e)
            liner(e)
            lashes(e)
            lens(e)
            catchlight(e)
            give(em)
        }

        private fun upper(e: Eye, k: Int, ext: Boolean): Line {
            val ids = intArrayOf(8, 9, 10, 11, 12, 13, 14, 15, 0)
            val n = ids.size + if (ext) 1 else 0
            val px = FloatArray(n)
            val py = FloatArray(n)
            for (i in ids.indices) { px[i] = e.fx[ids[i]]; py[i] = e.fy[ids[i]] }
            if (ext) {
                val dx = px[ids.size - 1] - px[ids.size - 2]
                val dy = py[ids.size - 1] - py[ids.size - 2]
                val l = hypot(dx, dy).coerceAtLeast(1e-6f)
                px[n - 1] = px[n - 2] + dx / l * 0.18f * e.w
                py[n - 1] = py[n - 2] + dy / l * 0.18f * e.w
            }
            return resample(px, py, k, e)
        }

        private fun lower(e: Eye, k: Int): Line {
            val ids = intArrayOf(8, 7, 6, 5, 4, 3, 2, 1, 0)
            return resample(FloatArray(9) { e.fx[ids[it]] }, FloatArray(9) { e.fy[ids[it]] }, k, e)
        }

        private fun resample(px: FloatArray, py: FloatArray, k: Int, e: Eye): Line {
            val n = (px.size - 1) * k + 1
            val x = FloatArray(n)
            val y = FloatArray(n)
            for (i in 0 until n) {
                val s = i.toFloat() / k
                val a = min(floor(s).toInt(), px.size - 2)
                val f = s - a
                x[i] = px[a] * (1 - f) + px[a + 1] * f
                y[i] = py[a] * (1 - f) + py[a + 1] * f
            }
            return Line(x, y, e.cx, e.cy)
        }

        // Polygon between line + n·d0(t) and line + n·d1(t) over indices i0..i1, with an optional tip after the outer end.
        private fun band(mask: FloatArray, l: Line, i0: Int, i1: Int, d0: (Float) -> Float, d1: (Float) -> Float, tipX: Float = Float.NaN, tipY: Float = 0f) {
            val cnt = i1 - i0 + 1
            val hasTip = !tipX.isNaN()
            val xs = FloatArray(cnt * 2 + if (hasTip) 1 else 0)
            val ys = FloatArray(xs.size)
            var k = 0
            for (i in i0..i1) {
                val t = i.toFloat() / (l.n - 1)
                xs[k] = l.x[i] + l.nx[i] * d0(t); ys[k++] = l.y[i] + l.ny[i] * d0(t)
            }
            if (hasTip) { xs[k] = tipX; ys[k++] = tipY }
            for (i in i1 downTo i0) {
                val t = i.toFloat() / (l.n - 1)
                xs[k] = l.x[i] + l.nx[i] * d1(t); ys[k++] = l.y[i] + l.ny[i] * d1(t)
            }
            poly(mask, xs, ys)
        }

        // ---- eyeshadow ----
        private fun shadow(e: Eye) {
            val it = m.shadow
            val a = amt(it)
            if (a <= 0f) return
            val style = pick(it.style, MakeupCatalog.SHADOW_STYLES)
            val c1 = col(it.color, MakeupCatalog.SHADOW_COLORS[0])
            val c2 = if (it.color2 != 0L) col(it.color2, 0) else darken(c1, 0.7f)
            val c3 = if (it.color3 != 0L) col(it.color3, 0) else darken(c1, 0.5f)
            val line = upper(e, 3, true)
            val n = line.n
            val hMax = e.hMax * if (style == "smoky") 1.15f else 1f
            val h = { t: Float -> hMax * (0.55f + 0.45f * t) * env(t) }
            val softPx = px(hMax) * if (style == "smoky") 0.4f else 0.22f
            val tmp = take()
            val acc = take()
            fun layer(t0: Float, t1: Float, d0: (Float) -> Float, d1: (Float) -> Float, argb: Long, mul: Float = 1f, tipX: Float = Float.NaN, tipY: Float = 0f) {
                band(tmp, line, line.idx(t0), line.idx(t1), d0, d1, tipX, tipY)
                soft(tmp, e, softPx)
                canvas.cut(tmp, em)
                canvas.paint(canvas.tint, tmp, argb, a * mul)
                for (i in 0 until canvas.n) if (tmp[i] > acc[i]) acc[i] = tmp[i]
                java.util.Arrays.fill(tmp, 0f)
            }
            val zero = { _: Float -> 0f }
            when (style) {
                "crease" -> {
                    layer(0f, 1f, zero, { t -> 0.6f * h(t) }, c1)
                    layer(0f, 1f, { t -> 0.5f * h(t) }, h, c2)
                }
                "smoky" -> {
                    layer(0f, 0.55f, zero, h, c1)
                    layer(0.3f, 0.8f, zero, h, c2)
                    layer(0.55f, 1f, zero, h, c3)
                    val lo = lower(e, 3)
                    val sm = take()
                    band(sm, lo, lo.idx(0.45f), lo.n - 1, { 0f }, { t -> 0.4f * e.h * sin(PI.toFloat() * t).coerceAtLeast(0.2f) })
                    soft(sm, e, px(0.2f * e.h))
                    canvas.cut(sm, em)
                    canvas.paint(canvas.tint, sm, c3, a * 0.6f)
                    give(sm)
                }
                "outer" -> {
                    val last = n - 1
                    layer(0.6f, 1f, zero, { t -> 1.1f * h(t) }, c1, 1f, line.x[last] + e.osign * 0.2f * e.w, line.y[last] - hMax * 1.2f)
                }
                else -> layer(0f, 1f, zero, h, c1)
            }
            when (it.finish) {
                "shimmer" -> canvas.sparkle(acc, max(2f, px(0.04f * e.w)), a * 0.5f, e.seed)
                "glitter" -> canvas.glitter(acc, max(2.5f, px(0.11f * e.w)), a, e.seed)
                "pearl" -> canvas.pearl(acc, MakeupCanvas.PINK_PEARL, a * 0.6f, e.seed)
            }
            give(tmp, acc)
        }

        // ---- double eyelid ----
        private fun lidLine(e: Eye) {
            val it = m.lid
            val a = amt(it)
            if (a <= 0f) return
            val d = (if (pick(it.style, MakeupCatalog.LID_STYLES) == "wide") 0.6f else 0.35f) * e.h
            val l = upper(e, 3, false)
            val mask = take()
            val rad = max(0.9f, px(0.07f * e.h))
            for (i in 0 until l.n - 1) {
                val t = (i + 0.5f) / (l.n - 1)
                val v = sin(PI.toFloat() * t).coerceAtLeast(0f).let { s -> sqrt(s) }.coerceAtLeast(0.05f)
                seg(mask, l.x[i] + l.nx[i] * d, l.y[i] + l.ny[i] * d, l.x[i + 1] + l.nx[i + 1] * d, l.y[i + 1] + l.ny[i + 1] * d, rad, v)
            }
            soft(mask, e, rad * 0.6f)
            canvas.cut(mask, em)
            canvas.paint(canvas.light, mask, 0xFF6B4A3AL, a * 0.6f)
            give(mask)
        }

        // ---- aegyo-sal ----
        private fun aegyo(e: Eye) {
            val a = amt(m.aegyo)
            if (a <= 0f) return
            val l = lower(e, 3)
            val mask = take()
            val pi = PI.toFloat()
            band(mask, l, 0, l.n - 1, { t -> 0.2f * e.h * sin(pi * t).coerceAtLeast(0f) }, { t -> 0.6f * e.h * sin(pi * t).coerceAtLeast(0f) })
            soft(mask, e, px(0.15f * e.h))
            canvas.cut(mask, em)
            canvas.paint(canvas.light, mask, 0xFFFFF0E8L, a * 0.8f)
            // Douyin trend: glitter or a pink pearl sheen on the under-eye puff.
            when (m.aegyo.finish) {
                "glitter" -> canvas.glitter(mask, max(2.5f, px(0.1f * e.w)), a, e.seed + 5)
                "pearl" -> canvas.pearl(mask, MakeupCanvas.PINK_PEARL, a * 0.8f, e.seed + 5)
            }
            java.util.Arrays.fill(mask, 0f)
            val rad = max(0.7f, px(0.03f * e.h))
            for (i in 0 until l.n - 1) {
                val d0 = 0.65f * e.h * sqrt(sin(pi * i / (l.n - 1)).coerceAtLeast(0f))
                val d1 = 0.65f * e.h * sqrt(sin(pi * (i + 1) / (l.n - 1)).coerceAtLeast(0f))
                seg(mask, l.x[i] + l.nx[i] * d0, l.y[i] + l.ny[i] * d0, l.x[i + 1] + l.nx[i + 1] * d1, l.y[i + 1] + l.ny[i + 1] * d1, rad, 0.9f)
            }
            soft(mask, e, rad * 0.6f)
            canvas.cut(mask, em)
            canvas.paint(canvas.light, mask, 0xFF6B4A3AL, a * 0.35f)
            give(mask)
        }

        // ---- liner ----
        private fun liner(e: Eye) {
            val it = m.liner
            val a = amt(it)
            if (a <= 0f) return
            val style = pick(it.style, MakeupCatalog.LINER_STYLES)
            val argb = col(it.color, MakeupCatalog.LINER_COLORS[0])
            val l = upper(e, 4, false)
            val mask = take()
            val thick = if (style == "cat") 1.3f else 1f
            fun th(t: Float) = e.w * (0.02f + 0.04f * t) * thick
            for (i in 0 until l.n - 1) {
                val t0 = i.toFloat() / (l.n - 1)
                val t1 = (i + 1f) / (l.n - 1)
                val c0 = th(t0) / 2
                val c1 = th(t1) / 2
                seg(mask, l.x[i] + l.nx[i] * c0, l.y[i] + l.ny[i] * c0, l.x[i + 1] + l.nx[i + 1] * c1, l.y[i + 1] + l.ny[i + 1] * c1, max(0.75f, px((c0 + c1) / 2)))
            }
            val tail = when (style) { "wing" -> 0.25f to 20f; "cat" -> 0.4f to 25f; "down" -> 0.15f to -10f; else -> 0f to 0f }
            if (tail.first > 0f) {
                val last = l.n - 1
                val c = th(1f) / 2
                val bx = l.x[last] + l.nx[last] * c
                val by = l.y[last] + l.ny[last] * c
                val ang = tail.second * PI.toFloat() / 180f
                val dx = e.osign * cos(ang)
                val dy = -sin(ang)
                val len = tail.first * e.w
                var sx = bx
                var sy = by
                val steps = 6
                for (s in 0 until steps) {
                    val f0 = s.toFloat() / steps
                    val f1 = (s + 1f) / steps
                    val ex = sx + dx * len / steps
                    val ey = sy + dy * len / steps
                    seg(mask, sx, sy, ex, ey, max(0.75f, px(c * (1f - 0.75f * (f0 + f1) / 2))))
                    sx = ex; sy = ey
                }
                if (tail.second > 0f) {
                    // Fill the notch between the lid line and an upswept tail, so the corner reads as one wing, not a V.
                    val j = l.idx(0.75f)
                    val cj = th(0.75f)
                    poly(
                        mask,
                        floatArrayOf(l.x[j] + l.nx[j] * cj, bx + dx * 0.45f * len + l.nx[last] * c, bx),
                        floatArrayOf(l.y[j] + l.ny[j] * cj, by + dy * 0.45f * len + l.ny[last] * c, by),
                    )
                }
            }
            soft(mask, e, max(0.6f, px(th(1f)) * 0.2f))
            canvas.cut(mask, em)
            // Liner and lashes read as grey at half alpha; they reach near-black well before full amount.
            canvas.paint(canvas.over, mask, argb, sqrt(a))
            give(mask)
        }

        // ---- lashes ----
        private fun lashes(e: Eye) {
            val it = m.lashes
            val a = amt(it)
            if (a <= 0f) return
            val style = pick(it.style, MakeupCatalog.LASH_STYLES)
            val argb = col(it.color, MakeupCatalog.LASH_COLORS[0])
            val up = upper(e, 6, false)
            val mask = take()
            val rBase = max(0.8f, px(0.016f * e.w))
            fun strand(l: Line, t: Float, len: Float, lean: Float, curl: Boolean, id: Int) {
                val i = l.idx(t)
                val dir = if (l.tx[i] * e.ox + l.ty[i] * e.oy >= 0f) 1f else -1f
                val ox = l.tx[i] * dir
                val oy = l.ty[i] * dir
                var d0x = l.nx[i] + ox * lean
                var d0y = l.ny[i] + oy * lean
                val d0l = hypot(d0x, d0y).coerceAtLeast(1e-6f)
                d0x /= d0l; d0y /= d0l
                var d1x = if (curl) l.nx[i] + ox * lean * 0.2f else d0x
                var d1y = if (curl) l.ny[i] + oy * lean * 0.2f else d0y
                val d1l = hypot(d1x, d1y).coerceAtLeast(1e-6f)
                d1x /= d1l; d1y /= d1l
                val bx = l.x[i]; val by = l.y[i]
                val cx = bx + d0x * 0.62f * len; val cy = by + d0y * 0.62f * len
                val ex = cx + d1x * 0.5f * len; val ey = cy + d1y * 0.5f * len
                var px0 = bx; var py0 = by
                val steps = 4
                for (s in 1..steps) {
                    val f = s.toFloat() / steps
                    val q = 1f - f
                    val qx = q * q * bx + 2 * q * f * cx + f * f * ex
                    val qy = q * q * by + 2 * q * f * cy + f * f * ey
                    seg(mask, px0, py0, qx, qy, max(0.55f, rBase * (1f - 0.65f * (f - 0.125f))))
                    px0 = qx; py0 = qy
                }
            }
            fun jit(id: Int) = 0.88f + 0.24f * MakeupCanvas.hash(id, e.seed, 5)
            when (style) {
                "doll" -> {
                    val clusters = 12
                    for (c in 0 until clusters) {
                        val t0 = 0.08f + 0.86f * (c + 0.5f) / clusters
                        for (j in -1..1) {
                            val t = (t0 + j * 0.012f).coerceIn(0.03f, 0.97f)
                            strand(up, t, 0.25f * e.w * (0.7f + 0.5f * t) * jit(c * 3 + j + 1), 0.35f + 0.9f * t + j * 0.3f, true, c)
                        }
                    }
                    val lo = lower(e, 6)
                    for (s in 0 until 8) {
                        val t = 0.15f + 0.75f * s / 7f
                        strand(lo, t, 0.08f * e.w * jit(100 + s), 0.3f, false, s)
                    }
                }
                else -> {
                    val (count, length) = when (style) { "long" -> 30 to 0.28f; "dense" -> 45 to 0.2f; else -> 25 to 0.18f }
                    for (s in 0 until count) {
                        val t = 0.06f + 0.9f * (s + 0.5f * MakeupCanvas.hash(s, e.seed, 9)) / count
                        strand(up, t.coerceAtMost(0.97f), length * e.w * (0.7f + 0.5f * t) * jit(s), 0.35f + 0.9f * t, true, s)
                    }
                }
            }
            // Anti-alias only once strands are a few grid pixels thick; on a coarse grid a blur would smear them into a band.
            soft(mask, e, rBase * 0.6f)
            canvas.cut(mask, em)
            canvas.paint(canvas.over, mask, argb, sqrt(a))
            give(mask)
        }

        private fun irisGeo(e: Eye): FloatArray {
            val (cfx, cfy) = frame.of(face, e.iris)
            var r = 0f
            for (k in 1..4) { val (bx, by) = frame.of(face, e.iris + k); r += hypot(bx - cfx, by - cfy) }
            return floatArrayOf(cfx, cfy, r / 4f)
        }

        // ---- lens ----
        private fun lens(e: Eye) {
            val it = m.lens
            val a = amt(it)
            if (a <= 0f) return
            val style = pick(it.style, MakeupCatalog.LENS_STYLES)
            val c1 = col(it.color, MakeupCatalog.LENS_COLORS[0])
            val c2 = if (it.color2 != 0L) col(it.color2, 0) else darken(c1, 0.5f)
            val g = irisGeo(e)
            val rPx = px(g[2])
            if (rPx < 0.5f) return
            val cxg = canvas.gx(face.x(e.iris))
            val cyg = canvas.gy(face.y(e.iris))
            val ma = take()
            val mb = take()
            val x0 = max(0, floor(cxg - rPx - 2).toInt())
            val x1 = min(canvas.width - 1, (cxg + rPx + 2).toInt())
            val y0 = max(0, floor(cyg - rPx - 2).toInt())
            val y1 = min(canvas.height - 1, (cyg + rPx + 2).toInt())
            val fa = atan2(frame.axisY, frame.axisX)
            for (y in y0..y1) for (x in x0..x1) {
                val i = y * canvas.width + x
                if (em[i] <= 0f) continue
                val dx = x + 0.5f - cxg
                val dy = y + 0.5f - cyg
                val dist = sqrt(dx * dx + dy * dy)
                val inIris = ((rPx - dist) / 1f).coerceIn(0f, 1f)
                if (inIris <= 0f) continue
                val d = dist / rPx
                val v = inIris * ((d - 0.3f) * rPx / 1f).coerceIn(0f, 1f)
                if (v <= 0f) continue
                when (style) {
                    "ring" -> { val r = MakeupCanvas.smooth((d - 0.75f) / 0.1f); ma[i] = v * (1f - r); mb[i] = v * r }
                    "sun" -> { val s = 0.5f + 0.5f * cos(24f * (atan2(dy, dx) - fa)); ma[i] = v * s; mb[i] = v * (1f - s) }
                    "gradient" -> { val s = ((d - 0.3f) / 0.7f).coerceIn(0f, 1f); ma[i] = v * (1f - s); mb[i] = v * s }
                    else -> ma[i] = v
                }
            }
            canvas.paint(canvas.tint, ma, c1, a)
            canvas.paint(canvas.tint, mb, c2, a)
            give(ma, mb)
        }

        // ---- catchlight ----
        private fun catchlight(e: Eye) {
            val it = m.catchlight
            val a = amt(it)
            if (a <= 0f) return
            val style = pick(it.style, MakeupCatalog.CATCHLIGHT_STYLES)
            val argb = col(it.color, MakeupCatalog.CATCHLIGHT_COLORS[0])
            val g = irisGeo(e)
            val r = g[2]
            if (px(r) < 0.5f) return
            val px0 = g[0] - 0.35f * r
            val py0 = g[1] - 0.35f * r
            val mask = take()
            fun dot(fx: Float, fy: Float, rf: Float) {
                val (u, v) = frame.toUv(fx, fy)
                canvas.fillEllipse(mask, u, v, max(0.9f, px(rf)), max(0.9f, px(rf)), 0f, 1f, 0.35f)
            }
            var soften = true
            when (style) {
                "double" -> { dot(px0, py0, 0.22f * r); dot(g[0] + 0.32f * r, g[1] + 0.38f * r, 0.11f * r) }
                "star" -> {
                    val xs = FloatArray(8)
                    val ys = FloatArray(8)
                    for (k in 0 until 8) {
                        val ang = k * PI.toFloat() / 4f
                        val rr = (if (k % 2 == 0) 0.34f else 0.1f) * r
                        xs[k] = px0 + rr * cos(ang); ys[k] = py0 + rr * sin(ang)
                    }
                    poly(mask, xs, ys)
                }
                "window" -> {
                    val hw = 0.2f * r
                    val c = 0.07f * r
                    val xs = floatArrayOf(-hw + c, hw - c, hw, hw, hw - c, -hw + c, -hw, -hw)
                    val ys = floatArrayOf(-hw, -hw, -hw + c, hw - c, hw, hw, hw - c, -hw + c)
                    poly(mask, FloatArray(8) { px0 + xs[it] }, FloatArray(8) { py0 + ys[it] })
                    val hole = take()
                    val gw = max(0.04f * r, 0.6f / (frame.unit * canvas.pxPerHeight))
                    poly(hole, floatArrayOf(px0 - hw, px0 + hw, px0 + hw, px0 - hw), floatArrayOf(py0 - gw, py0 - gw, py0 + gw, py0 + gw))
                    poly(hole, floatArrayOf(px0 - gw, px0 + gw, px0 + gw, px0 - gw), floatArrayOf(py0 - hw, py0 - hw, py0 + hw, py0 + hw))
                    canvas.cut(mask, hole)
                    give(hole)
                    soften = false
                }
                "heart" -> {
                    val k = 32
                    val s = 0.32f * r / 16f
                    val xs = FloatArray(k)
                    val ys = FloatArray(k)
                    for (j in 0 until k) {
                        val t = j * 2f * PI.toFloat() / k
                        val sx = sin(t)
                        xs[j] = px0 + s * 16f * sx * sx * sx
                        ys[j] = py0 - s * (13f * cos(t) - 5f * cos(2 * t) - 2f * cos(3 * t) - cos(4 * t)) + s * 2f
                    }
                    poly(mask, xs, ys)
                }
                else -> dot(px0, py0, 0.22f * r)
            }
            if (soften) soft(mask, e, 1f)
            for (i in 0 until canvas.n) if (mask[i] > 0f) mask[i] *= em[i]
            canvas.paint(canvas.over, mask, argb, a)
            give(mask)
        }
    }
}
