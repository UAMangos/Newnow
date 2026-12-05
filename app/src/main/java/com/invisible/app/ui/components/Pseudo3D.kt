package com.invisible.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import kotlin.math.cos
import kotlin.math.sin

/*
 * Общий набор псевдо-3D примитивов для Canvas (сфера, ярусы платформы, шестигранные призмы).
 *
 * Правила (как в остальном проекте):
 *  - всё тяжёлое (кисти, Stroke, Path) строится ОДИН раз внутри drawWithCache и лежит в этих классах;
 *  - методы draw* ничего не создают: только готовые кисти, переиспользуемые Path, value-class Offset/Size/Color;
 *  - кисти сфер и призм заданы вокруг точки (0,0) и сдвигаются через translate, поэтому объект
 *    может плавать и вращаться без пересборки кисти.
 */

private const val P3_TAU = 6.2831855f

/** Затемнение цвета (0 — как есть, 1 — чёрный). */
fun p3Shade(c: Color, f: Float): Color = lerp(c, Color.Black, f)

/** Осветление цвета (0 — как есть, 1 — белый). */
fun p3Tint(c: Color, f: Float): Color = lerp(c, Color.White, f)

// ============================================================================
//  Сфера / ядро
// ============================================================================

/**
 * Объёмная сфера: тёмный терминатор по краю, цветной подповерхностный свет, острый блик,
 * мягкое свечение вокруг. Все кисти центрированы в (0,0), радиус [r].
 */
class Sphere3D(val r: Float, base: Color, accent: Color, u: Float) {
    private val body = Brush.radialGradient(
        0f to p3Tint(base, 0.55f),
        0.45f to base,
        1f to p3Shade(base, 0.82f),
        center = Offset(-r * 0.36f, -r * 0.42f),
        radius = r * 1.55f
    )
    private val terminator = Brush.radialGradient(
        0.60f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.55f),
        center = Offset.Zero,
        radius = r
    )
    private val bounce = Brush.radialGradient(
        0f to accent.copy(alpha = 0.55f),
        1f to Color.Transparent,
        center = Offset(r * 0.30f, r * 0.62f),
        radius = r * 0.75f
    )
    private val spec = Brush.radialGradient(
        0f to Color.White.copy(alpha = 0.95f),
        0.35f to Color.White.copy(alpha = 0.35f),
        1f to Color.Transparent,
        center = Offset(-r * 0.38f, -r * 0.46f),
        radius = r * 0.42f
    )
    private val halo = Brush.radialGradient(
        0f to accent.copy(alpha = 0.55f),
        1f to Color.Transparent,
        center = Offset.Zero,
        radius = r * 2.3f
    )
    private val rim = Stroke(1.3f * u)

    /** Ореол вокруг сферы (рисовать ПОД ней). */
    fun drawHalo(s: DrawScope, c: Offset, alpha: Float) {
        if (alpha <= 0.01f) return
        s.translate(c.x, c.y) { drawCircle(halo, r * 2.3f, Offset.Zero, alpha = alpha.coerceIn(0f, 1f)) }
    }

    /** Сама сфера. [alpha] — общая прозрачность, [rimColor] — цвет кромки (Fresnel). */
    fun draw(s: DrawScope, c: Offset, alpha: Float, rimColor: Color, rimAlpha: Float) {
        val a = alpha.coerceIn(0f, 1f)
        s.translate(c.x, c.y) {
            drawCircle(body, r, Offset.Zero, alpha = a)
            drawCircle(bounce, r, Offset.Zero, alpha = a)
            drawCircle(terminator, r, Offset.Zero, alpha = a)
            drawCircle(spec, r * 0.42f, Offset(-r * 0.38f, -r * 0.46f), alpha = a)
            drawCircle(rimColor.copy(alpha = rimAlpha * a), r, Offset.Zero, style = rim)
        }
    }
}

// ============================================================================
//  Ярус платформы (цилиндр: нижний овал + боковая стенка + верхний овал)
// ============================================================================

/**
 * Один ярус платформы. [topY] — Y центра верхнего овала, [rx] — радиус по X, [sq] — сжатие овала,
 * [thk] — толщина стенки. Кисти считаются в конструкторе.
 */
class Tier3D(
    val cx: Float,
    val topY: Float,
    val rx: Float,
    val sq: Float,
    val thk: Float,
    topLight: Color,
    topDark: Color,
    sideDark: Color,
    sideLight: Color,
    u: Float
) {
    private val ry = rx * sq
    private val top = Brush.radialGradient(
        0f to topLight,
        1f to topDark,
        center = Offset(cx - rx * 0.25f, topY - ry * 0.35f),
        radius = rx * 1.15f
    )
    private val side = Brush.horizontalGradient(
        0f to sideDark,
        0.28f to sideLight,
        0.55f to p3Shade(sideLight, 0.35f),
        1f to sideDark,
        startX = cx - rx,
        endX = cx + rx
    )
    private val rimStroke = Stroke(1.6f * u)
    private val rimWide = Stroke(7f * u)
    private val shadowColor = p3Shade(sideDark, 0.7f)

    /** Нижний овал стенки (чтобы низ был скруглён, а не срезан). */
    private fun bottomTop() = topY + thk

    fun draw(s: DrawScope, rimColor: Color, rimAlpha: Float) {
        val bt = bottomTop()
        // нижний овал + стенка
        s.drawOval(shadowColor, Offset(cx - rx, bt - ry), Size(rx * 2f, ry * 2f))
        s.drawRect(side, Offset(cx - rx, topY), Size(rx * 2f, thk))
        // верхний овал
        s.drawOval(top, Offset(cx - rx, topY - ry), Size(rx * 2f, ry * 2f))
        // неоновая кромка: мягкая широкая + чёткая
        if (rimAlpha > 0.01f) {
            s.drawOval(rimColor.copy(alpha = 0.10f * rimAlpha), Offset(cx - rx, topY - ry), Size(rx * 2f, ry * 2f), style = rimWide)
            s.drawOval(rimColor.copy(alpha = 0.80f * rimAlpha), Offset(cx - rx, topY - ry), Size(rx * 2f, ry * 2f), style = rimStroke)
            // подсветка нижней кромки стенки (передняя дуга)
            s.drawArc(
                rimColor.copy(alpha = 0.45f * rimAlpha), 0f, 180f, false,
                Offset(cx - rx, bt - ry), Size(rx * 2f, ry * 2f), style = rimStroke
            )
        }
        // световой блик по передней верхней кромке
        s.drawArc(
            Color.White.copy(alpha = 0.30f), 20f, 140f, false,
            Offset(cx - rx, topY - ry), Size(rx * 2f, ry * 2f), style = rimStroke
        )
    }
}

// ============================================================================
//  Шестигранная призма (узлы сети)
// ============================================================================

/**
 * Шестигранная призма, вид сверху-спереди. Все вершины считаются на лету без аллокаций:
 * боковые грани — четырёхугольники в переиспользуемом [path], освещение — по углу нормали грани.
 */
class HexPrism3D(val u: Float) {
    private val path = Path()
    private val edge = Stroke(1.1f * u)

    /**
     * [c] — центр НИЖНЕГО основания, [r] — радиус шестиугольника, [hgt] — высота призмы,
     * [sq] — сжатие по вертикали (наклон камеры), [rot] — поворот в радианах,
     * [col] — цвет, [lit] — яркость 0..1 (мерцание).
     */
    fun draw(s: DrawScope, c: Offset, r: Float, hgt: Float, sq: Float, rot: Float, col: Color, lit: Float, alpha: Float) {
        if (alpha <= 0.01f || r <= 0.5f) return
        val a = alpha.coerceIn(0f, 1f)
        // мягкое свечение у основания: три вложенных овала вместо кисти (цвет узла разный, кисть не кэшируется)
        val g = a * lit
        s.drawOval(col.copy(alpha = 0.07f * g), Offset(c.x - r * 2.5f, c.y - r * 2.5f * sq), Size(r * 5f, r * 5f * sq))
        s.drawOval(col.copy(alpha = 0.12f * g), Offset(c.x - r * 1.8f, c.y - r * 1.8f * sq), Size(r * 3.6f, r * 3.6f * sq))
        s.drawOval(col.copy(alpha = 0.20f * g), Offset(c.x - r * 1.25f, c.y - r * 1.25f * sq), Size(r * 2.5f, r * 2.5f * sq))
        // боковые грани: видны те, у которых нормаль смотрит к зрителю (sin > 0)
        for (j in 0..5) {
            val a0 = rot + j * P3_TAU / 6f
            val a1 = a0 + P3_TAU / 6f
            val mid = (a0 + a1) * 0.5f
            val facing = sin(mid)
            if (facing <= -0.05f) continue
            val x0 = c.x + cos(a0) * r
            val y0 = c.y + sin(a0) * r * sq
            val x1 = c.x + cos(a1) * r
            val y1 = c.y + sin(a1) * r * sq
            path.reset()
            path.moveTo(x0, y0)
            path.lineTo(x1, y1)
            path.lineTo(x1, y1 - hgt)
            path.lineTo(x0, y0 - hgt)
            path.close()
            val shade = 0.20f + 0.55f * (0.5f + 0.5f * cos(mid + 0.9f))
            s.drawPath(path, p3Shade(col, 0.62f - 0.45f * shade).copy(alpha = a))
            s.drawPath(path, p3Tint(col, 0.35f).copy(alpha = 0.30f * a), style = edge)
        }
        // верхняя грань
        path.reset()
        for (j in 0..5) {
            val ang = rot + j * P3_TAU / 6f
            val x = c.x + cos(ang) * r
            val y = c.y - hgt + sin(ang) * r * sq
            if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        s.drawPath(path, p3Tint(col, 0.15f + 0.45f * lit).copy(alpha = a))
        s.drawPath(path, Color.White.copy(alpha = (0.45f + 0.45f * lit) * a), style = edge)
        // внутренний светящийся шестиугольник на крышке
        path.reset()
        for (j in 0..5) {
            val ang = rot + j * P3_TAU / 6f
            val x = c.x + cos(ang) * r * 0.5f
            val y = c.y - hgt + sin(ang) * r * 0.5f * sq
            if (j == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        s.drawPath(path, Color.White.copy(alpha = 0.55f * lit * a))
    }
}
