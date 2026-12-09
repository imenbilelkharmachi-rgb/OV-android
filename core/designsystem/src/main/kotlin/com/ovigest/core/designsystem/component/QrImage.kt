package com.ovigest.core.designsystem.component

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

/**
 * LOT INTEROP — génération de QR code MUTUALISÉE (design system).
 * Auparavant dupliquée dans feature/screenstreaming (QR d'appairage) ; sert désormais
 * aussi aux QR de fiche animal (feature/flock : affichage, partage PNG, impression).
 * Rendu 100 % local : aucune donnée envoyée en ligne.
 */

/** Bitmap QR (noir sur blanc, marge 1 module). Null si l'encodage échoue — jamais de crash. */
fun qrBitmap(content: String, sizePx: Int = 512): Bitmap? = runCatching {
    val matrix = QRCodeWriter().encode(
        content, BarcodeFormat.QR_CODE, sizePx, sizePx,
        mapOf(EncodeHintType.MARGIN to 1),
    )
    val pixels = IntArray(sizePx * sizePx) { i ->
        if (matrix[i % sizePx, i / sizePx]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
    }
    Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.RGB_565)
}.getOrNull()

/** QR prêt à afficher (fond blanc, coins arrondis). [sizeDp] : côté du composant. */
@Composable
fun QrImage(content: String, modifier: Modifier = Modifier, sizeDp: Dp = 220.dp) {
    val bitmap = remember(content) { qrBitmap(content) }
    bitmap?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = null,
            modifier = modifier
                .size(sizeDp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White)
                .padding(8.dp),
        )
    }
}