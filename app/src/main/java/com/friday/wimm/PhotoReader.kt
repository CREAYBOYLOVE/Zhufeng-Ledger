package com.friday.wimm

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import java.time.*
import java.util.concurrent.TimeUnit
import java.security.MessageDigest
import com.friday.wimm.data.model.Transaction

fun ContentResolver.readBill(uri:Uri): List<Transaction> {
    val bytes = requireNotNull(openInputStream(uri)).use { stream ->
        val buffer = java.io.ByteArrayOutputStream()
        val block = ByteArray(16384)
        while(true) {
            val n=stream.read(block)
            if(n<0) break
            require(buffer.size()+n<=24000000)
            buffer.write(block,0,n)
        }
        buffer.toByteArray()
    }
    val id = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    val lines = readLines(bytes,1080)
    // A store icon can be grouped into the same text box as the merchant.
    // Retry those names at a different scale without changing the amounts or dates.
    val joined = lines.filter { it.left<115 && it.right in 250..805 && it.y>450 }
    if (joined.isEmpty()) return parseBillPhoto(lines,imageDay(uri),id)
    val retry = readLines(bytes,900)
    val repaired = lines.map { line ->
        if (line !in joined) line else retry.firstOrNull {
            it.left in 140..245 && kotlin.math.abs(it.y-line.y)<22 && kotlin.math.abs(it.right-line.right)<55
        } ?: line
    }
    return parseBillPhoto(repaired,imageDay(uri),id)
}

private fun ContentResolver.imageDay(uri:Uri): LocalDate? = runCatching {
    query(uri,null,null,null,null)?.use { c ->
        if (!c.moveToFirst()) return@use null
        fun field(name:String) = c.getColumnIndex(name).takeIf { it>=0 }?.let { c.getString(it) }
        val name = field(OpenableColumns.DISPLAY_NAME).orEmpty()
        val date = Regex("""(20\d\d)[-_]?(\d\d)[-_]?(\d\d)""").find(name)?.groupValues
        if (date!=null) runCatching { LocalDate.parse("${date[1]}-${date[2]}-${date[3]}") }.getOrNull()?.let { return@use it }
        val time = field(MediaStore.MediaColumns.DATE_TAKEN)?.toLongOrNull()?.takeIf { it>0 }
            ?: field(DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.toLongOrNull()?.takeIf { it>0 }
            ?: field(MediaStore.MediaColumns.DATE_MODIFIED)?.toLongOrNull()?.times(1000)
        time?.takeIf { it>0 }?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
    }
}.getOrNull()

private fun readLines(data: ByteArray,width:Int): List<BillLine> {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data,0,data.size,opts)
    require(opts.outWidth>0 && opts.outHeight>0)
    opts.inJustDecodeBounds = false
    opts.inSampleSize = 1
    while (opts.outWidth.toLong()*opts.outHeight / opts.inSampleSize / opts.inSampleSize > 8000000L)
        opts.inSampleSize *= 2
    val raw = requireNotNull(BitmapFactory.decodeByteArray(data,0,data.size,opts))
    val bitmap = if(raw.width<=width) raw else android.graphics.Bitmap.createScaledBitmap(raw,width,raw.height*width/raw.width,true).also { raw.recycle() }
    return recognizeLines(bitmap)
}

internal fun recognizeLines(bitmap:android.graphics.Bitmap):List<BillLine> {
    val recognizer = TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
    return try {
        val result = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap,0)),40,TimeUnit.SECONDS)
        val scale = 1000f/bitmap.width
        result.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val r = line.boundingBox ?: return@mapNotNull null
            BillLine(line.text,(r.left*scale).toInt(),(r.right*scale).toInt(),(r.centerY()*scale).toInt())
        }.sortedBy { it.y }
    } finally {
        recognizer.close()
        bitmap.recycle()
    }
}
