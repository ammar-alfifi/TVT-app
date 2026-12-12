package com.alfifi.tvtracker.feature.profile.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.alfifi.tvtracker.feature.profile.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.common.BitMatrix
import com.google.zxing.qrcode.QRCodeWriter

/**
 * A QR rendering of the share [link], encoded and drawn on-device so showing it never waits on
 * the network — the same in-person exchange Letterboxd offers from its profile menu. Modules
 * are drawn as rects from the encoder matrix rather than through a bitmap, so no density or
 * scaling step can stretch them: a QR scanner needs square modules and its quiet zone intact.
 */
@Composable
internal fun ProfileQrCode(link: String, modifier: Modifier = Modifier) {
    val matrix = remember(link) { encodeQr(link) } ?: return
    val description = stringResource(R.string.share_qr_desc)
    Box(
        modifier = modifier
            .size(QR_SIZE)
            .aspectRatio(1f)
            .background(Color.White)
            .semantics { contentDescription = description },
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cellWidth = size.width / matrix.width
            val cellHeight = size.height / matrix.height
            for (y in 0 until matrix.height) {
                for (x in 0 until matrix.width) {
                    if (matrix[x, y]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(x * cellWidth, y * cellHeight),
                            size = Size(cellWidth, cellHeight),
                        )
                    }
                }
            }
        }
    }
}

private fun encodeQr(link: String): BitMatrix? = runCatching {
    val hints = mapOf(
        EncodeHintType.CHARACTER_SET to "UTF-8",
        EncodeHintType.MARGIN to QR_QUIET_ZONE,
    )
    // Zero requested size asks the writer for the code's natural module grid.
    QRCodeWriter().encode(link, BarcodeFormat.QR_CODE, QR_NATURAL_SIZE, QR_NATURAL_SIZE, hints)
}.getOrNull()

private val QR_SIZE = 220.dp
private const val QR_QUIET_ZONE = 2
private const val QR_NATURAL_SIZE = 0
