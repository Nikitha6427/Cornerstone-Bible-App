package com.cornerstone.bible.feature.reader

import android.content.Context
import android.content.Intent
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * Renders an editorial, typographically balanced verse image card (1080x1350 PNG)
 * in Cornerstone's Forest Black & Antique Gold aesthetic for offline sharing.
 */
object VerseImageRenderer {

    fun shareVerseAsImage(
        context: Context,
        verseText: String,
        reference: String,
        translationCode: String,
        darkCard: Boolean = true,
    ) {
        val width = 1080
        val height = 1350
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val bgColor = if (darkCard) Color.parseColor("#171F1A") else Color.parseColor("#F3EDDF")
        val inkColor = if (darkCard) Color.parseColor("#F3EDDF") else Color.parseColor("#171F1A")
        val goldColor = if (darkCard) Color.parseColor("#D1BC8A") else Color.parseColor("#8C7338")
        val frameColor = if (darkCard) Color.parseColor("#32493C") else Color.parseColor("#D5CCB8")

        canvas.drawColor(bgColor)

        // Subtle architectural border
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = frameColor
        }
        canvas.drawRect(56f, 56f, width - 56f, height - 56f, borderPaint)

        // Top gold hairline
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldColor
            strokeWidth = 3f
        }
        canvas.drawLine(120f, 170f, 220f, 170f, rulePaint)

        // Scripture text
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColor
            textSize = if (verseText.length > 260) 44f else 54f
            typeface = Typeface.SERIF
        }
        val textWidth = width - 240
        val staticLayout = StaticLayout.Builder
            .obtain("“$verseText”", 0, verseText.length + 2, textPaint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(18f, 1.15f)
            .build()

        val textTop = ((height - staticLayout.height) / 2f).coerceIn(220f, 440f)
        canvas.save()
        canvas.translate(120f, textTop)
        staticLayout.draw(canvas)
        canvas.restore()

        // Reference footer
        val refPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = goldColor
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val refY = (textTop + staticLayout.height + 90f).coerceAtMost(height - 200f)
        canvas.drawText("$reference  ·  $translationCode", 120f, refY, refPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = frameColor
            textSize = 26f
            letterSpacing = 0.25f
            typeface = Typeface.SANS_SERIF
        }
        canvas.drawText("CORNERSTONE", 120f, height - 110f, brandPaint)

        val outDir = File(context.cacheDir, "shared_verses").apply { mkdirs() }
        val file = File(outDir, "cornerstone_verse_${System.currentTimeMillis()}.png")
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bitmap.recycle()

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, "$verseText — $reference ($translationCode)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Verse Image"))
    }
}
