package com.cryptery.vault.faces

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.cryptery.vault.data.Embedding
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Détection de visages (ML Kit, modèle embarqué -> 100% hors ligne)
 * et calcul d'empreinte faciale (FaceNet TFLite, 23 Mo embarqué).
 *
 * Aucune image ne sort de l'appareil, aucune connexion réseau n'est possible
 * (l'application ne demande même pas la permission INTERNET).
 */
class FaceEngine(private val ctx: Context) {

    data class Detected(val box: Rect, val embedding: FloatArray, val crop: Bitmap, val score: Float)

    companion object {
        private const val MODEL = "facenet.tflite"
        private const val DEFAULT_INPUT = 160
    }

    private var interpreter: Interpreter? = null
    private var outputDim = 512
    private var inputW = DEFAULT_INPUT
    private var inputH = DEFAULT_INPUT
    private var inputIsFloat = true
    private var outputIsFloat = true
    private val lock = Any()

    private val detector: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(0.04f)
            .build()
    )

    val isReady: Boolean get() = interpreter != null

    fun ensureLoaded() {
        synchronized(lock) {
            if (interpreter != null) return
            val buffer = loadModel()
            val interp = Interpreter(buffer, Interpreter.Options().setNumThreads(4))
            val inTensor = interp.getInputTensor(0)
            val shape = inTensor.shape()
            inputH = if (shape.size >= 3 && shape[1] > 0) shape[1] else DEFAULT_INPUT
            inputW = if (shape.size >= 4 && shape[2] > 0) shape[2] else DEFAULT_INPUT
            inputIsFloat = inTensor.dataType() == DataType.FLOAT32
            val outTensor = interp.getOutputTensor(0)
            outputIsFloat = outTensor.dataType() == DataType.FLOAT32
            outputDim = outTensor.shape().lastOrNull()?.takeIf { it > 0 } ?: 512
            interpreter = interp
        }
    }

    private fun loadModel(): ByteBuffer {
        try {
            ctx.assets.openFd(MODEL).use { afd ->
                FileInputStream(afd.fileDescriptor).use { stream ->
                    val mapped = stream.channel.map(
                        FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.declaredLength
                    )
                    return mapped.order(ByteOrder.nativeOrder())
                }
            }
        } catch (e: Exception) {
            // Assets compressés : lecture en mémoire.
            val bytes = ctx.assets.open(MODEL).use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
            buf.put(bytes)
            buf.rewind()
            return buf
        }
    }

    /** Détecte les visages et calcule leur empreinte. À appeler hors du thread principal. */
    suspend fun analyze(bitmap: Bitmap): List<Detected> {
        ensureLoaded()
        val interp = interpreter ?: return emptyList()
        val faces = try {
            detect(bitmap)
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<Detected>(faces.size)
        for (face in faces) {
            val box = face.boundingBox
            if (box.width() < 24 || box.height() < 24) continue
            val crop = cropPadded(bitmap, box) ?: continue
            val emb = try {
                embed(interp, crop)
            } catch (e: Exception) {
                continue
            }
            if (emb.isEmpty()) continue
            out.add(Detected(box, emb, crop, 1f))
        }
        return out
    }

    private suspend fun detect(bitmap: Bitmap): List<Face> =
        suspendCancellableCoroutine { cont ->
            detector.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { cont.resume(it) }
                .addOnFailureListener { cont.resumeWithException(it) }
        }

    private fun cropPadded(bitmap: Bitmap, box: Rect): Bitmap? {
        val padX = (box.width() * 0.22f).toInt()
        val padY = (box.height() * 0.22f).toInt()
        val left = (box.left - padX).coerceAtLeast(0)
        val top = (box.top - padY).coerceAtLeast(0)
        val right = (box.right + padX).coerceAtMost(bitmap.width)
        val bottom = (box.bottom + padY).coerceAtMost(bitmap.height)
        val w = right - left
        val h = bottom - top
        if (w < 16 || h < 16) return null
        return try {
            Bitmap.createBitmap(bitmap, left, top, w, h)
        } catch (e: Exception) {
            null
        }
    }

    private fun embed(interp: Interpreter, crop: Bitmap): FloatArray {
        val scaled = Bitmap.createScaledBitmap(crop, inputW, inputH, true)
        val pixelCount = inputW * inputH
        val buffer = if (inputIsFloat) {
            ByteBuffer.allocateDirect(pixelCount * 3 * 4).order(ByteOrder.nativeOrder())
        } else {
            ByteBuffer.allocateDirect(pixelCount * 3).order(ByteOrder.nativeOrder())
        }
        val px = IntArray(pixelCount)
        scaled.getPixels(px, 0, inputW, 0, 0, inputW, inputH)
        for (p in px) {
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            if (inputIsFloat) {
                buffer.putFloat((r - 127.5f) / 128f)
                buffer.putFloat((g - 127.5f) / 128f)
                buffer.putFloat((b - 127.5f) / 128f)
            } else {
                buffer.put(r.toByte())
                buffer.put(g.toByte())
                buffer.put(b.toByte())
            }
        }
        buffer.rewind()
        return if (outputIsFloat) {
            val out = Array(1) { FloatArray(outputDim) }
            interp.run(buffer, out)
            Embedding.normalize(out[0])
        } else {
            val out = Array(1) { ByteArray(outputDim) }
            interp.run(buffer, out)
            val f = FloatArray(outputDim) { (out[0][it].toInt() and 0xFF) / 255f }
            Embedding.normalize(f)
        }.also {
            if (scaled != crop) scaled.recycle()
        }
    }

    fun close() {
        try {
            detector.close()
        } catch (_: Exception) {
        }
        try {
            interpreter?.close()
        } catch (_: Exception) {
        }
        interpreter = null
    }
}
