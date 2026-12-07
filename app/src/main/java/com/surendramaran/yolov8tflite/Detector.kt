package com.surendramaran.yolov8tflite
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import org.tensorflow.lite.support.common.FileUtil
import org.tensorflow.lite.support.common.ops.CastOp
import org.tensorflow.lite.support.common.ops.NormalizeOp
import org.tensorflow.lite.support.image.ImageProcessor
import org.tensorflow.lite.support.image.TensorImage
import org.tensorflow.lite.support.tensorbuffer.TensorBuffer

class Detector(
    private val context: Context,
    private val modelPath: String,
    private val labelPath: String,
    private val detectorListener: DetectorListener
) {
    private var interpreter: Interpreter
    private var tensorWidth = 0
    private var tensorHeight = 0

    // Salidas de segmentación YOLO (-seg)
    private var out0Shape = intArrayOf()
    private var out1Shape = intArrayOf()

    private val imageProcessor = ImageProcessor.Builder()
        .add(NormalizeOp(0f, 255f))
        .add(CastOp(DataType.FLOAT32))
        .build()

    init {
        val compatList = CompatibilityList()
        val options = Interpreter.Options().apply {
            if (compatList.isDelegateSupportedOnThisDevice) {
                addDelegate(GpuDelegate(compatList.bestOptionsForThisDevice))
            } else {
                setNumThreads(4)
            }
        }
        val model = FileUtil.loadMappedFile(context, modelPath)
        interpreter = Interpreter(model, options)

        val inputShape = interpreter.getInputTensor(0).shape()
        tensorWidth = inputShape[1]
        tensorHeight = inputShape[2]

        out0Shape = interpreter.getOutputTensor(0).shape() // [1, 37, N] (cajas + clase + 32 coef)
        out1Shape = interpreter.getOutputTensor(1).shape() // [1, maskH, maskW, 32] (prototipos)
    }

    fun detect(frame: Bitmap) {
        if (tensorWidth == 0 || tensorHeight == 0) return

        val resizedBitmap = Bitmap.createScaledBitmap(frame, tensorWidth, tensorHeight, false)
        val tensorImage = TensorImage(DataType.FLOAT32)
        tensorImage.load(resizedBitmap)
        val processedImage = imageProcessor.process(tensorImage)

        val output0 = TensorBuffer.createFixedSize(out0Shape, DataType.FLOAT32)
        val output1 = TensorBuffer.createFixedSize(out1Shape, DataType.FLOAT32)

        val outputs = mapOf(
            0 to output0.buffer.rewind(),
            1 to output1.buffer.rewind()
        )

        interpreter.runForMultipleInputsOutputs(arrayOf(processedImage.buffer), outputs)

        val maskBitmap = extractBestMask(output0.floatArray, output1.floatArray)
        detectorListener.onSegmentResult(frame, maskBitmap)
    }

    private fun extractBestMask(predArray: FloatArray, protoArray: FloatArray): Bitmap? {
        val numChannels = out0Shape[1] // 4 coords + 1 clase + 32 mask weights = 37
        val numElements = out0Shape[2]
        val maskDim = 32

        var bestConf = 0.45f // Umbral de confianza mínimo
        var bestIdx = -1

        // 1. Buscar la detección con mayor confianza de tu campeón (clase índice 4)
        for (i in 0 until numElements) {
            val conf = predArray[4 * numElements + i]
            if (conf > bestConf) {
                bestConf = conf
                bestIdx = i
            }
        }

        if (bestIdx == -1) return null

        // 2. Extraer los 32 coeficientes de la máscara del campeón
        val maskWeights = FloatArray(maskDim)
        for (m in 0 until maskDim) {
            maskWeights[m] = predArray[(5 + m) * numElements + bestIdx]
        }

        // 3. Combinar coeficientes con prototipos para generar el Bitmap de silueta
        val maskH = out1Shape[1]
        val maskW = out1Shape[2]
        val pixels = IntArray(maskW * maskH)

        for (y in 0 until maskH) {
            for (x in 0 until maskW) {
                var sum = 0f
                val baseIdx = (y * maskW + x) * maskDim
                for (m in 0 until maskDim) {
                    sum += maskWeights[m] * protoArray[baseIdx + m]
                }
                // Función Sigmoide > 0.5 indica píxel dentro de tu campeón
                val prob = 1f / (1f + Math.exp(-sum.toDouble())).toFloat()
                pixels[y * maskW + x] = if (prob > 0.5f) Color.WHITE else Color.TRANSPARENT
            }
        }

        return Bitmap.createBitmap(pixels, maskW, maskH, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        interpreter.close()
    }

    interface DetectorListener {
        fun onSegmentResult(frame: Bitmap, mask: Bitmap?)
    }
}
