package com.ammar.tvtracker.core.ui.util

import android.util.Log
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.ammar.tvtracker.BuildConfig
import com.ammar.tvtracker.core.ui.theme.CinematiqueSpacing

/**
 * [البروتوكول الأول: التناظر الأفقي والعمودي]
 * يفرض تساوي padding.left == padding.right و padding.top == padding.bottom.
 * يمنع استخدام start/end منفصلين — يضمن التناظر البعدي.
 *
 * @param horizontal القيمة الموحدة للمحور الأفقي (start و end).
 * @param vertical القيمة الموحدة للمحور العمودي (top و bottom).
 */
fun Modifier.symmetricPadding(
    horizontal: Dp = CinematiqueSpacing.lg,
    vertical: Dp = CinematiqueSpacing.sm,
): Modifier = this.padding(
    start = horizontal,
    end = horizontal,
    top = vertical,
    bottom = vertical,
)

/**
 * [البروتوكول الثاني: التناظر الرباعي]
 * يفرض padding متساوياً على الجهات الأربع.
 * يُستخدم للعناصر التي تريد حشوة متساوية (كروت، Badges، Buttons).
 *
 * @param all القيمة الموحدة للحشو على جميع الجهات.
 */
fun Modifier.uniformPadding(
    all: Dp = CinematiqueSpacing.md,
): Modifier = this.padding(all = all)

/**
 * [البروتوكول الثالث: إجبار النسبة البعدية]
 * posterRatio — 2:3 لبطاقات الأفلام والمسلسلات.
 */
fun Modifier.posterRatio(): Modifier = this.aspectRatio(2f / 3f)

/**
 * heroRatio — 16:9 للـ Header الرئيسي.
 */
fun Modifier.heroRatio(): Modifier = this.aspectRatio(16f / 9f)

/**
 * thumbnailRatio — 2:3 للصور المصغرة مع حد أدنى للعرض 80.dp.
 */
fun Modifier.thumbnailRatio(): Modifier = this
    .widthIn(min = 80.dp)
    .aspectRatio(2f / 3f)

/**
 * [البروتوكول الرابع: إجبار الطول الموحد]
 * يفرض الطول المحدد ويضبط العرض تلقائياً حسب النسبة.
 * يُستخدم في الـ Rows الأفقية لمنع اختلاف أطوال البطاقات.
 *
 * @param height الطول الثابت لجميع العناصر.
 * @param fallbackWidthRatio النسبة البعدية لحساب العرض إن لم توجد نسبة أخرى (الافتراضي 2:3).
 */
fun Modifier.uniformHeight(
    height: Dp,
    fallbackWidthRatio: Float = 2f / 3f,
): Modifier = this
    .height(height)
    .aspectRatio(fallbackWidthRatio)

/**
 * [البروتوكول الخامس: كاشف عدم التناظر (Debug only)]
 * يرمي IllegalStateException إذا تم الكشف عن أبعاد ثابتة في كلا المحورين
 * (أي استخدام width(x).height(y) بدلاً من aspectRatio).
 * لا يؤثر على Release build.
 */
fun Modifier.assertSymmetric(): Modifier {
    if (BuildConfig.DEBUG) {
        return this.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val bothFixed = constraints.hasBoundedWidth && constraints.hasBoundedHeight
            val tightlyConstrained = constraints.maxWidth == constraints.minWidth &&
                    constraints.maxHeight == constraints.minHeight

            if (tightlyConstrained) {
                val msg = "SymmetryViolation: Fixed dimensions detected " +
                        "${placeable.width}x${placeable.height}. " +
                        "Use posterRatio()/heroRatio()/thumbnailRatio() or uniformHeight() instead."
                Log.w("SymmetryEnforcer", msg)
                if (BuildConfig.DEBUG) {
                    throw IllegalStateException(msg)
                }
            }
            placeable
        }
    }
    return this
}
