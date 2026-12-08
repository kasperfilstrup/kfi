package app.shufflefit

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// Kotlin port of preview/pose.js. Keep both in sync: same maths, same constants.
private const val TORSO = 0.50f
private const val NECK = 0.15f
private const val HEAD_R = 0.10f
private const val UA = 0.30f
private const val FA = 0.27f
private const val TH = 0.43f
private const val SH = 0.43f
private const val FOOT = 0.14f

private fun rad(d: Float) = d * (PI.toFloat() / 180f)
private fun dx(d: Float) = cos(rad(d))
private fun dy(d: Float) = sin(rad(d))

private class Ik(val mid: FloatArray, val end: FloatArray)

private fun ik2(root: FloatArray, target: FloatArray, a: Float, b: Float, sign: Int): Ik {
    val ddx = target[0] - root[0]
    val ddy = target[1] - root[1]
    val d = hypot(ddx, ddy)
    val dc = min(a + b - 1e-4f, max(abs(a - b) + 1e-4f, d))
    val base = atan2(ddy, ddx)
    val cosA = ((a * a + dc * dc - b * b) / (2 * a * dc)).coerceIn(-1f, 1f)
    val ang = base + sign * acos(cosA)
    return Ik(
        mid = floatArrayOf(root[0] + a * cos(ang), root[1] + a * sin(ang)),
        end = floatArrayOf(root[0] + dc * cos(base), root[1] + dc * sin(base)),
    )
}

private fun lerp(a: Float, b: Float, u: Float) = a + (b - a) * u
private fun lerp2(a: FloatArray, b: FloatArray, u: Float) = floatArrayOf(lerp(a[0], b[0], u), lerp(a[1], b[1], u))
private fun lerp3(a: FloatArray, b: FloatArray, u: Float) =
    floatArrayOf(lerp(a[0], b[0], u), lerp(a[1], b[1], u), lerp(a[2], b[2], u))

private fun lerpPose(a: Pose, b: Pose, u: Float) = Pose(
    h = lerp2(a.h, b.h, u), t = lerp(a.t, b.t, u), hd = lerp(a.hd, b.hd, u),
    hn = lerp2(a.hn, b.hn, u), hf = lerp2(a.hf, b.hf, u),
    fn = lerp3(a.fn, b.fn, u), ff = lerp3(a.ff, b.ff, u),
    sp = lerp(a.sp, b.sp, u), d = 1f,
)

fun evalAnim(anim: Anim, time: Float): Pose {
    val poses = anim.poses
    val n = poses.size
    if (n == 1) return poses[0]
    val sum = poses.sumOf { it.d.toDouble() }.toFloat()
    var pos = (((time % anim.period) + anim.period) % anim.period) / anim.period * sum
    for (i in 0 until n) {
        val w = poses[i].d
        if (pos <= w || i == n - 1) {
            val u = min(1f, pos / w)
            val s = u * u * (3 - 2 * u)
            return lerpPose(poses[i], poses[(i + 1) % n], s)
        }
        pos -= w
    }
    return poses[0]
}

private class Limb(val elbow: FloatArray, val hand: FloatArray, val knee: FloatArray, val ankle: FloatArray, val toe: FloatArray)
private class Joints(
    val hip: FloatArray, val neck: FloatArray, val head: FloatArray, val ctrl: FloatArray, val bowed: Boolean,
    val near: Limb, val far: Limb,
)

private fun solve(p: Pose, anim: Anim): Joints {
    val neck = floatArrayOf(p.h[0] + TORSO * dx(p.t), p.h[1] + TORSO * dy(p.t))
    val head = floatArrayOf(neck[0] + NECK * dx(p.hd), neck[1] + NECK * dy(p.hd))
    fun limb(hand: FloatArray, ankle: FloatArray): Limb {
        val arm = ik2(neck, hand, UA, FA, anim.bendArm)
        val leg = ik2(p.h, ankle, TH, SH, anim.bendLeg)
        val toe = floatArrayOf(leg.end[0] + FOOT * dx(ankle[2]), leg.end[1] + FOOT * dy(ankle[2]))
        return Limb(arm.mid, arm.end, leg.mid, leg.end, toe)
    }
    val ctrl = floatArrayOf(
        (p.h[0] + neck[0]) / 2 + 2 * p.sp * dx(p.t + 90),
        (p.h[1] + neck[1]) / 2 + 2 * p.sp * dy(p.t + 90),
    )
    return Joints(p.h, neck, head, ctrl, abs(p.sp) > 1e-4f, limb(p.hn, p.fn), limb(p.hf, p.ff))
}

class FigureColors(
    val fg: Color = Color(0xFFF3F5F9),
    val far: Color = Color(0x73F3F5F9),
    val accent: Color = Color(0xFFFFB020),
    val prop: Color = Color(0xFF3A4256),
    val propLight: Color = Color(0xFF2A3144),
)

private fun benchPoint(s: Float, o: Float): FloatArray {
    // beam origin (-0.62, 0.06), direction 45 deg, offset along the user-side normal (135 deg)
    return floatArrayOf(-0.62f + s * dx(45f) + o * dx(135f), 0.06f + s * dy(45f) + o * dy(135f))
}

fun DrawScope.drawFigure(anim: Anim, pose: Pose, colors: FigureColors = FigureColors()) {
    val cam = anim.cam
    val k = min(size.width / cam[2], size.height / cam[3])
    val ox = (size.width - cam[2] * k) / 2f
    val oy = (size.height - cam[3] * k) / 2f
    fun X(x: Float) = ox + (x - cam[0]) * k
    fun Y(y: Float) = size.height - oy - (y - cam[1]) * k
    fun pt(p: FloatArray) = Offset(X(p[0]), Y(p[1]))

    fun seg(p: FloatArray, q: FloatArray, color: Color, w: Float) =
        drawLine(color, pt(p), pt(q), strokeWidth = w, cap = StrokeCap.Round)

    fun poly(points: List<FloatArray>, color: Color, w: Float) {
        val path = Path()
        path.moveTo(X(points[0][0]), Y(points[0][1]))
        for (i in 1 until points.size) path.lineTo(X(points[i][0]), Y(points[i][1]))
        drawPath(path, color, style = Stroke(width = w, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    // props
    seg(floatArrayOf(-5f, 0f), floatArrayOf(5f, 0f), colors.prop, 0.012f * k)
    for (prop in anim.props) {
        when (prop.k) {
            "mat" -> drawRect(colors.propLight, Offset(X(prop.x0), Y(0f)), Size((prop.x1 - prop.x0) * k, 0.03f * k))
            "wall" -> seg(floatArrayOf(prop.x, 0f), floatArrayOf(prop.x, 1.9f), colors.prop, 0.02f * k)
            "bench" -> {
                seg(benchPoint(0f, 0f), benchPoint(1.55f, 0f), colors.prop, 0.05f * k)
                seg(benchPoint(0.85f, 0f), floatArrayOf(0.56f, 0.04f), colors.prop, 0.04f * k)
                seg(floatArrayOf(-0.74f, 0.03f), floatArrayOf(-0.50f, 0.03f), colors.prop, 0.04f * k)
                seg(floatArrayOf(0.44f, 0.03f), floatArrayOf(0.68f, 0.03f), colors.prop, 0.04f * k)
                seg(benchPoint(0.40f, 0f), benchPoint(0.40f, 0.27f), colors.prop, 0.03f * k)
                val padColor = Color(0xFF4A5370)
                seg(benchPoint(1.0f, 0.07f), benchPoint(1.5f, 0.07f), padColor, 0.10f * k)
                seg(benchPoint(0.34f, 0.27f), benchPoint(0.34f, 0.27f), padColor, 0.075f * k)
                seg(benchPoint(0.46f, 0.27f), benchPoint(0.46f, 0.27f), padColor, 0.075f * k)
            }
        }
    }

    val j = solve(pose, anim)
    val lw = 0.034f * k
    fun limbs(l: Limb, color: Color) {
        poly(listOf(j.neck, l.elbow, l.hand), color, lw)
        poly(listOf(j.hip, l.knee, l.ankle, l.toe), color, lw)
    }
    fun dumbbell(hand: FloatArray) {
        if (anim.db) drawCircle(colors.accent, radius = 0.05f * k, center = pt(hand))
    }

    fun kettlebell(hand: FloatArray, elbow: FloatArray) {
        val lo = anim.lo
        val cx: Float
        val cy: Float
        if (lo != null) {
            cx = hand[0] + lo[0]; cy = hand[1] + lo[1]
        } else {
            val ddx = hand[0] - elbow[0]
            val ddy = hand[1] - elbow[1]
            val d = hypot(ddx, ddy).let { if (it == 0f) 1f else it }
            cx = hand[0] + ddx / d * 0.11f; cy = hand[1] + ddy / d * 0.11f
        }
        val ux = hand[0] - cx
        val uy = hand[1] - cy
        val ul = hypot(ux, uy).let { if (it == 0f) 1f else it }
        val hcx = cx + ux / ul * 0.085f
        val hcy = cy + uy / ul * 0.085f
        drawCircle(colors.accent, radius = 0.045f * k, center = Offset(X(hcx), Y(hcy)), style = Stroke(width = 0.018f * k))
        drawCircle(colors.accent, radius = 0.075f * k, center = Offset(X(cx), Y(cy)))
    }
    fun sandbag() {
        val lo = anim.lo ?: floatArrayOf(0f, 0f)
        val cx = (j.near.hand[0] + j.far.hand[0]) / 2f + lo[0]
        val cy = (j.near.hand[1] + j.far.hand[1]) / 2f + lo[1]
        val tl = Offset(X(cx) - 0.2f * k, Y(cy) - 0.1f * k)
        val sz = Size(0.4f * k, 0.2f * k)
        drawOval(Color(0xFF8A6A3C), tl, sz)
        drawOval(Color(0xFFC9A566), tl, sz, style = Stroke(width = 0.01f * k))
    }

    limbs(j.far, colors.far)
    dumbbell(j.far.hand)

    if (j.bowed) {
        val path = Path()
        path.moveTo(X(j.hip[0]), Y(j.hip[1]))
        path.quadraticBezierTo(X(j.ctrl[0]), Y(j.ctrl[1]), X(j.neck[0]), Y(j.neck[1]))
        drawPath(path, colors.fg, style = Stroke(width = lw, cap = StrokeCap.Round))
    } else {
        seg(j.hip, j.neck, colors.fg, lw)
    }
    if (anim.strap) seg(j.near.hand, j.near.toe, colors.accent, 0.012f * k)
    drawCircle(colors.fg, radius = HEAD_R * k, center = pt(j.head), style = Stroke(width = lw))
    if (anim.load == "sb") sandbag()
    limbs(j.near, colors.fg)
    dumbbell(j.near.hand)
    if (anim.load == "kb") kettlebell(j.near.hand, j.near.elbow)
}
