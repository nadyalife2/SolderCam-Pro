package com.povacam.pro

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.media.Image
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min

object BurstProcessor {

    private val WEIGHT_LUT = FloatArray(256) { i ->
        val diff = i / 255f - 0.5f
        exp(-(diff * diff) / (2f * 0.22f * 0.22f))
    }

    fun processAndSave(
        context: Context,
        images: List<Image>,
        profile: ColorProfile,
        rotationDegrees: Int,
        watermark: Boolean = false,
        metaInfo: String = "",
        mirror: Boolean = false
    ): Pair<String, Uri> = runBlocking {
        require(images.isNotEmpty()) { "Burst list is empty" }
        val t0 = SystemClock.elapsedRealtime()
        val w = images[0].width
        val h = images[0].height
        val normRot = ((rotationDegrees % 360) + 360) % 360
        val outW = if (normRot == 90 || normRot == 270) h else w
        val outH = if (normRot == 90 || normRot == 270) w else h
        val pixels = IntArray(outW * outH)

        // Выравнивание и отсев смаза относительно базового кадра EV0 (индекс 1 или 0)
        val baseIdx = if (images.size >= 3) 1 else 0
        val baseImg = images[baseIdx]
        val baseSharpness = measureSharpnessY(baseImg, w, h)
        val activeImages = mutableListOf<Image>()
        val shiftsX = mutableListOf<Int>()
        val shiftsY = mutableListOf<Int>()

        for (i in images.indices) {
            val img = images[i]
            if (i == baseIdx) {
                activeImages.add(img)
                shiftsX.add(0)
                shiftsY.add(0)
                continue
            }
            if (images.size >= 3 && i == 2) {
                val sharp = measureSharpnessY(img, w, h)
                if (baseSharpness > 0f && sharp < baseSharpness * 0.65f) {
                    continue
                }
            }
            val (dx, dy) = estimateGlobalShiftY(baseImg, img, w, h)
            activeImages.add(img)
            shiftsX.add(dx)
            shiftsY.add(dy)
        }

        try {
            val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
            val chunk = (h + workers - 1) / workers
            withContext(Dispatchers.Default) {
                (0 until workers).map { workerIdx ->
                    async {
                        val yStart = workerIdx * chunk
                        val yEnd = min(h, yStart + chunk)
                        if (yStart >= yEnd) return@async

                        val rowR = FloatArray(w)
                        val rowG = FloatArray(w)
                        val rowB = FloatArray(w)
                        val rowW = FloatArray(w)

                        for (y in yStart until yEnd) {
                            rowR.fill(0f)
                            rowG.fill(0f)
                            rowB.fill(0f)
                            rowW.fill(0f)

                            for (i in activeImages.indices) {
                                accumulateYuvRow(activeImages[i], y, w, h, shiftsX[i], shiftsY[i], rowR, rowG, rowB, rowW)
                            }

                            for (x in 0 until w) {
                                val weight = max(rowW[x], 1e-5f)
                                var r = rowR[x] / weight
                                var g = rowG[x] / weight
                                var b = rowB[x] / weight

                                if (profile == ColorProfile.LEICA_MONOCHROM) {
                                    val luma = filmic((0.2126f * r + 0.7152f * g + 0.0722f * b) * profile.contrast)
                                    r = luma; g = luma; b = luma
                                } else if (profile == ColorProfile.CINE_TEAL_ORANGE) {
                                    r = filmic(r * profile.contrast)
                                    g = filmic(g * profile.contrast)
                                    b = filmic(b * profile.contrast)
                                    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                                    r = luma + (r - luma) * profile.saturation + 0.12f * luma
                                    g = luma + (g - luma) * profile.saturation + 0.08f * (1f - luma) + 0.05f * luma
                                    b = luma + (b - luma) * profile.saturation + 0.12f * (1f - luma) - 0.04f * luma
                                } else if (profile != ColorProfile.NEUTRAL) {
                                    r = filmic(r * profile.contrast)
                                    g = filmic(g * profile.contrast)
                                    b = filmic(b * profile.contrast)
                                    val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                                    r = luma + (r - luma) * profile.saturation + profile.warmth
                                    g = luma + (g - luma) * profile.saturation
                                    b = luma + (b - luma) * profile.saturation - profile.warmth * 0.6f
                                }

                                val ri = (clamp01(r) * 255f + 0.5f).toInt()
                                val gi = (clamp01(g) * 255f + 0.5f).toInt()
                                val bi = (clamp01(b) * 255f + 0.5f).toInt()
                                val argb = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi

                                val dx = if (mirror) (w - 1 - x) else x
                                val outIdx = when (normRot) {
                                    90 -> dx * outW + (h - 1 - y)
                                    180 -> (h - 1 - y) * outW + (w - 1 - dx)
                                    270 -> (w - 1 - dx) * outW + y
                                    else -> y * outW + dx
                                }
                                pixels[outIdx] = argb
                            }
                        }
                    }
                }.awaitAll()
            }
        } finally {
            for (img in images) {
                try { img.close() } catch (_: Exception) {}
            }
        }

        val rotatedBmp = Bitmap.createBitmap(pixels, outW, outH, Bitmap.Config.ARGB_8888)
        val finalBmp = if (watermark) {
            addWatermark(rotatedBmp, profile, metaInfo).also {
                if (it !== rotatedBmp) rotatedBmp.recycle()
            }
        } else {
            rotatedBmp
        }
        val result = withContext(Dispatchers.IO) {
            saveBitmapToMediaStore(context, finalBmp, "POVA_${profile.label}")
        }
        finalBmp.recycle()
        val elapsedMs = SystemClock.elapsedRealtime() - t0
        Log.i("PovaCam", "Burst processed in $elapsedMs ms")
        result
    }

    fun savePanorama(
        context: Context,
        images: List<Image>,
        profile: ColorProfile,
        rotationDegrees: Int
    ): Pair<String, Uri> {
        require(images.isNotEmpty()) { "Panorama list empty" }
        val targetH = 1080
        var pano: Bitmap? = null
        var canvas: Canvas? = null
        var stripW = 0

        images.forEachIndexed { idx, img ->
            val w = img.width
            val h = img.height
            val step = max(1, minOf(w, h) / targetH)
            val sw = (w + step - 1) / step
            val sh = (h + step - 1) / step
            val px = IntArray(sw * sh)
            val rowR = FloatArray(w)
            val rowG = FloatArray(w)
            val rowB = FloatArray(w)
            val rowW = FloatArray(w)
            try {
                for (sy in 0 until sh) {
                    val y = sy * step
                    rowR.fill(0f); rowG.fill(0f); rowB.fill(0f); rowW.fill(0f)
                    accumulateYuvRow(img, y, w, h, 0, 0, rowR, rowG, rowB, rowW)
                    val outRow = sy * sw
                    for (sx in 0 until sw) {
                        val x = sx * step
                        val wt = max(rowW[x], 1e-5f)
                        val ri = (clamp01(rowR[x] / wt) * 255f).toInt()
                        val gi = (clamp01(rowG[x] / wt) * 255f).toInt()
                        val bi = (clamp01(rowB[x] / wt) * 255f).toInt()
                        px[outRow + sx] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                    }
                }
            } finally {
                try { img.close() } catch (_: Exception) {}
            }
            val bmp = Bitmap.createBitmap(px, sw, sh, Bitmap.Config.ARGB_8888)
            val m = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
            val rot = Bitmap.createBitmap(bmp, 0, 0, sw, sh, m, true)
            if (rot !== bmp) bmp.recycle()
            val scale = targetH.toFloat() / rot.height
            val scaled = Bitmap.createScaledBitmap(rot, (rot.width * scale).toInt(), targetH, true)
            if (scaled !== rot) rot.recycle()

            if (pano == null) {
                stripW = scaled.width / 2
                val totalW = stripW * images.size + scaled.width / 2
                pano = Bitmap.createBitmap(totalW, targetH, Bitmap.Config.ARGB_8888)
                canvas = Canvas(pano!!)
            }
            canvas!!.drawBitmap(scaled, (idx * stripW).toFloat(), 0f, null)
            scaled.recycle()
        }

        val finalPano = pano ?: throw IllegalStateException("Panorama bitmap not created")
        val result = saveBitmapToMediaStore(context, finalPano, "POVA_PANO_${profile.label}")
        finalPano.recycle()
        return result
    }

    private fun measureSharpnessY(image: Image, w: Int, h: Int): Float {
        val yPlane = image.planes[0]
        val yBuf = yPlane.buffer
        val stride = yPlane.rowStride
        val pStride = yPlane.pixelStride
        val stepX = max(4, w / 256)
        val stepY = max(4, h / 256)
        val x0 = w / 4
        val x1 = (w * 3) / 4 - stepX
        val y0 = h / 4
        val y1 = (h * 3) / 4 - stepY
        var sum = 0L
        var count = 0
        var y = y0
        while (y < y1) {
            val rowOff = y * stride
            val nextRowOff = (y + stepY) * stride
            var x = x0
            while (x < x1) {
                val c = yBuf.get(rowOff + x * pStride).toInt() and 0xFF
                val r = yBuf.get(rowOff + (x + stepX) * pStride).toInt() and 0xFF
                val d = yBuf.get(nextRowOff + x * pStride).toInt() and 0xFF
                sum += kotlin.math.abs(r - c) + kotlin.math.abs(d - c)
                count++
                x += stepX
            }
            y += stepY
        }
        return if (count > 0) sum.toFloat() / count else 0f
    }

    private fun estimateGlobalShiftY(base: Image, target: Image, w: Int, h: Int): Pair<Int, Int> {
        val bPlane = base.planes[0]
        val tPlane = target.planes[0]
        val bBuf = bPlane.buffer
        val tBuf = tPlane.buffer
        val bStride = bPlane.rowStride
        val tStride = tPlane.rowStride
        val bPS = bPlane.pixelStride
        val tPS = tPlane.pixelStride

        val cx0 = w / 2 - 256
        val cy0 = h / 2 - 256
        val step = 4 // 128x128 точек

        var bestDx = 0
        var bestDy = 0
        var bestSad = Long.MAX_VALUE

        // Грубый поиск с шагом 4 px в окне +-16
        for (dy in -16..16 step 4) {
            for (dx in -16..16 step 4) {
                var sad = 0L
                var sy = 0
                while (sy < 512) {
                    val by = (cy0 + sy).coerceIn(0, h - 1)
                    val ty = (by + dy).coerceIn(0, h - 1)
                    val bRow = by * bStride
                    val tRow = ty * tStride
                    var sx = 0
                    while (sx < 512) {
                        val bx = (cx0 + sx).coerceIn(0, w - 1)
                        val tx = (bx + dx).coerceIn(0, w - 1)
                        val bv = bBuf.get(bRow + bx * bPS).toInt() and 0xFF
                        val tv = tBuf.get(tRow + tx * tPS).toInt() and 0xFF
                        sad += kotlin.math.abs(bv - tv)
                        sx += step
                    }
                    sy += step
                }
                if (sad < bestSad) {
                    bestSad = sad
                    bestDx = dx
                    bestDy = dy
                }
            }
        }

        // Уточнение +-3 px с шагом 1 px
        var fineDx = bestDx
        var fineDy = bestDy
        for (dy in (bestDy - 3)..(bestDy + 3)) {
            for (dx in (bestDx - 3)..(bestDx + 3)) {
                var sad = 0L
                var sy = 0
                while (sy < 512) {
                    val by = (cy0 + sy).coerceIn(0, h - 1)
                    val ty = (by + dy).coerceIn(0, h - 1)
                    val bRow = by * bStride
                    val tRow = ty * tStride
                    var sx = 0
                    while (sx < 512) {
                        val bx = (cx0 + sx).coerceIn(0, w - 1)
                        val tx = (bx + dx).coerceIn(0, w - 1)
                        val bv = bBuf.get(bRow + bx * bPS).toInt() and 0xFF
                        val tv = tBuf.get(tRow + tx * tPS).toInt() and 0xFF
                        sad += kotlin.math.abs(bv - tv)
                        sx += step
                    }
                    sy += step
                }
                if (sad < bestSad) {
                    bestSad = sad
                    fineDx = dx
                    fineDy = dy
                }
            }
        }
        return Pair(fineDx, fineDy)
    }

    private fun accumulateYuvRow(
        image: Image,
        y: Int,
        w: Int,
        h: Int,
        dx: Int,
        dy: Int,
        rowR: FloatArray,
        rowG: FloatArray,
        rowB: FloatArray,
        rowW: FloatArray
    ) {
        val yPlane = image.planes[0]
        val uPlane = image.planes[1]
        val vPlane = image.planes[2]

        val yBuf = yPlane.buffer
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer

        val sy = (y + dy).coerceIn(0, h - 1)
        val yRowOff = sy * yPlane.rowStride
        val yPixelStride = yPlane.pixelStride
        val uvRow = sy shr 1
        val uRowOff = uvRow * uPlane.rowStride
        val uPixelStride = uPlane.pixelStride
        val vRowOff = uvRow * vPlane.rowStride
        val vPixelStride = vPlane.pixelStride

        for (x in 0 until w) {
            val sx = (x + dx).coerceIn(0, w - 1)
            val yByte = yBuf.get(yRowOff + sx * yPixelStride).toInt() and 0xFF
            val yVal = yByte / 255f
            val uvCol = sx shr 1
            val uVal = ((uBuf.get(uRowOff + uvCol * uPixelStride).toInt() and 0xFF) - 128) / 255f
            val vVal = ((vBuf.get(vRowOff + uvCol * vPixelStride).toInt() and 0xFF) - 128) / 255f

            val r = clamp01(yVal + 1.402f * vVal)
            val g = clamp01(yVal - 0.344136f * uVal - 0.714136f * vVal)
            val b = clamp01(yVal + 1.772f * uVal)

            val weight = WEIGHT_LUT[yByte]

            rowR[x] += r * weight
            rowG[x] += g * weight
            rowB[x] += b * weight
            rowW[x] += weight
        }
    }

    private fun addWatermark(src: Bitmap, profile: ColorProfile, metaInfo: String): Bitmap {
        val barH = max(120, src.height / 14)
        val out = Bitmap.createBitmap(src.width, src.height + barH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, 0f, 0f, null)
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = barH * 0.34f
            isFakeBoldText = true
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textSize = barH * 0.24f
        }
        val pad = barH * 0.35f
        canvas.drawText("TECNO POVA 5  |  ${profile.label}", pad, src.height + barH * 0.45f, titlePaint)
        if (metaInfo.isNotEmpty()) {
            canvas.drawText(metaInfo, pad, src.height + barH * 0.80f, subPaint)
        }
        return out
    }

    private fun filmic(x: Float): Float {
        val a = x * (x + 0.0245786f) - 0.000090537f
        val b = x * (0.983729f * x + 0.4329510f) + 0.238081f
        return clamp01(a / b)
    }

    private fun clamp01(v: Float): Float = min(1f, max(0f, v))

    private fun saveBitmapToMediaStore(
        context: Context,
        bitmap: Bitmap,
        prefix: String
    ): Pair<String, Uri> {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val name = "${prefix}_${ts}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_DCIM}/PovaCam")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("MediaStore insert failed")

        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 96, out)
        }

        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return Pair(name, uri)
    }
}
