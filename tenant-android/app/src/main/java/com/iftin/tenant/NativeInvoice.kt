package com.iftin.tenant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.Color
import android.graphics.RectF
import java.io.OutputStream

// Render only values from the local order record and the observed delivery status.
// This is an order summary, not proof that a payment has been received.
internal fun writeNativeInvoice(context: Context, output: OutputStream, rows: List<Pair<String, String>>, brandColor: Int) {
    val brand = context.applicationInfo.loadLabel(context.packageManager).toString()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val bitmap = Bitmap.createBitmap(900, 340 + rows.size * 100, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.rgb(248, 250, 252))
        paint.color = Color.WHITE
        canvas.drawRoundRect(RectF(32f, 32f, 868f, bitmap.height - 32f), 28f, 28f, paint)
        paint.color = brandColor
        canvas.drawRoundRect(RectF(52f, 52f, 848f, 190f), 18f, 18f, paint)
        paint.color = Color.WHITE
        paint.textSize = 36f
        paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        while (paint.measureText(brand) > 720f && paint.textSize > 16f) paint.textSize -= 1f
        canvas.drawText(brand, 78f, 109f, paint)
        paint.textSize = 25f
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        canvas.drawText("Faahfaahinta Dalabka", 78f, 153f, paint)
        var y = 236f
        for ((label, value) in rows) {
            paint.color = Color.rgb(100, 116, 139)
            paint.textSize = 23f
            paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            canvas.drawText(label, 78f, y, paint)
            paint.color = Color.rgb(25, 34, 47)
            paint.textSize = 31f
            paint.typeface = Typeface.create("sans-serif", Typeface.BOLD)
            var shown = value
            while (paint.measureText(shown) > 740f && paint.textSize > 18f) paint.textSize -= 1f
            while (shown.length > 1 && paint.measureText(shown + "…") > 740f) shown = shown.dropLast(1)
            if (shown != value) shown += "…"
            canvas.drawText(shown, 78f, y + 38f, paint)
            paint.color = Color.rgb(226, 232, 240)
            paint.strokeWidth = 1f
            canvas.drawLine(78f, y + 57f, 822f, y + 57f, paint)
            y += 100f
        }
        paint.color = Color.rgb(100, 116, 139)
        paint.textSize = 22f
        paint.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        canvas.drawText("Iftin Digital Solutions", 78f, bitmap.height - 64f, paint)
        if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) throw java.io.IOException("Invoice not saved")
    } finally {
        bitmap.recycle()
    }
}
