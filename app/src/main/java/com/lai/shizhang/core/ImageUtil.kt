package com.lai.shizhang.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.ByteArrayOutputStream

/**
 * 图片压缩。
 *
 * 拍照记账没必要把 5000 万像素原图发给模型——又慢又贵，还可能超请求体上限。
 * 压到长边 1280、JPEG 质量 80，账单上的字照样看得清。
 *
 * 顺带处理 EXIF 旋转：手机拍的照片经常存的是「旋转前的像素 + 一个角度标记」，
 * 不转正的话模型看到的是躺着的账单。
 */
object ImageUtil {

    private const val MAX_DIM = 1280
    private const val QUALITY = 80

    fun compress(context: Context, uri: Uri): ByteArray? {
        return try {
            val resolver = context.contentResolver

            // 先读尺寸，算采样率，避免把整张原图读进内存
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            val sample = sampleSize(bounds.outWidth, bounds.outHeight)
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return null

            val rotated = applyOrientation(context, uri, raw)
            val scaled = scaleDown(rotated, MAX_DIM)

            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, QUALITY, out)
            if (scaled !== rotated) rotated.recycle()
            out.toByteArray()
        } catch (e: Exception) {
            null
        } catch (o: OutOfMemoryError) {
            null
        }
    }

    private fun sampleSize(w: Int, h: Int): Int {
        var sample = 1
        var longest = maxOf(w, h)
        while (longest / 2 >= MAX_DIM * 2) {
            longest /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleDown(bmp: Bitmap, maxDim: Int): Bitmap {
        val longest = maxOf(bmp.width, bmp.height)
        if (longest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * ratio).toInt().coerceAtLeast(1),
            (bmp.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun applyOrientation(context: Context, uri: Uri, bmp: Bitmap): Bitmap {
        val degrees = try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                when (ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        } catch (e: Exception) {
            0f
        }
        if (degrees == 0f) return bmp
        val m = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        if (rotated !== bmp) bmp.recycle()
        return rotated
    }
}
