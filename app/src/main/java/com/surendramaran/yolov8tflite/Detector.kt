package com.surendramaran.yolov8tflite;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import org.tensorflow.lite.DataType;
import org.tensorflow.lite.Interpreter;
import org.tensorflow.lite.support.common.FileUtil;
import org.tensorflow.lite.support.common.ops.CastOp;
import org.tensorflow.lite.support.common.ops.NormalizeOp;
import org.tensorflow.lite.support.image.ImageProcessor;
import org.tensorflow.lite.support.image.TensorImage;
import org.tensorflow.lite.support.tensorbuffer.TensorBuffer;

class Detector(
    private val context: Context,
    private val modelPath: String,
    private val labelPath: String,
    private val detectorListener: DetectorListener
) {
    private var interpreter: Interpreter;
    private var tensorWidth = 0;
    private var tensorHeight = 0;

    private var detIndex = 0;
    private var protoIndex = 1;
    private var detShape = intArrayOf();
    private var protoShape = intArrayOf();

    private val imageProcessor = ImageProcessor.Builder()
        .add(NormalizeOp(0f, 255f))
        .add(CastOp(DataType.FLOAT32))
        .build();

    init {
        val options = Interpreter.Options().apply {
            setNumThreads(4);
        };
        val model = FileUtil.loadMappedFile(context, modelPath);
        interpreter = Interpreter(model, options);

        val inputShape = interpreter.getInputTensor(0).shape();
        tensorWidth = inputShape[1];
        tensorHeight = inputShape[2];

        // Identificar automáticamente cuál salida es 3D (detecciones) y cuál es 4D (prototipos de máscara)
        val s0 = interpreter.getOutputTensor(0).shape();
        val s1 = interpreter.getOutputTensor(1).shape();

        if (s0.size == 3 && s1.size == 4) {
            detIndex = 0; detShape = s0;
            protoIndex = 1; protoShape = s1;
        } else {
            detIndex = 1; detShape = s1;
            protoIndex = 0; protoShape = s0;
        }
    }

    fun detect(frame: Bitmap) {
        if (tensorWidth == 0 || tensorHeight == 0) return;

        val resizedBitmap = Bitmap.createScaledBitmap(frame, tensorWidth, tensorHeight, false);
        val tensorImage = TensorImage(DataType.FLOAT32);
        tensorImage.load(resizedBitmap);
        val processedImage = imageProcessor.process(tensorImage);

        val detBuffer = TensorBuffer.createFixedSize(detShape, DataType.FLOAT32);
        val protoBuffer = TensorBuffer.createFixedSize(protoShape, DataType.FLOAT32);

        val outputs = mapOf(
            detIndex to detBuffer.buffer.rewind(),
            protoIndex to protoBuffer.buffer.rewind()
        );

        interpreter.runForMultipleInputsOutputs(arrayOf(processedImage.buffer), outputs);

        val maskBitmap = extractBestMask(detBuffer.floatArray, protoBuffer.floatArray);
        detectorListener.onSegmentResult(frame, maskBitmap);
    }

    private fun extractBestMask(predArray: FloatArray, protoArray: FloatArray): Bitmap? {
        val dim1 = detShape[1];
        val dim2 = detShape[2];
        val maskDim = 32;

        // Detectar si el tensor viene [1, 37, N] (channelsFirst) o [1, N, 37] (YOLO26)
        val channelsFirst = dim1 < dim2;
        val numChannels = if (channelsFirst) dim1 else dim2;
        val numElements = if (channelsFirst) dim2 else dim1;

        fun getVal(c: Int, i: Int): Float {
            return if (channelsFirst) predArray[c * numElements + i] else predArray[i * numChannels + c];
        }

        var bestConf = 0.25f; // Umbral más sensible para detectar al campeón en movimiento
        var bestIdx = -1;

        for (i in 0 until numElements) {
            val conf = getVal(4, i);
            if (conf > bestConf) {
                bestConf = conf;
                bestIdx = i;
            }
        }

        if (bestIdx == -1) return null;

        val maskWeights = FloatArray(maskDim);
        for (m in 0 until maskDim) {
            maskWeights[m] = getVal(5 + m, bestIdx);
        }

        val maskH = protoShape[1];
        val maskW = protoShape[2];
        val pixels = IntArray(maskW * maskH);

        for (y in 0 until maskH) {
            for (x in 0 until maskW) {
                var sum = 0f;
                val baseIdx = (y * maskW + x) * maskDim;
                for (m in 0 until maskDim) {
                    sum += maskWeights[m] * protoArray[baseIdx + m];
                }
                val prob = 1f / (1f + Math.exp(-sum.toDouble())).toFloat();
                pixels[y * maskW + x] = if (prob > 0.5f) Color.WHITE else Color.TRANSPARENT;
            }
        }

        return Bitmap.createBitmap(pixels, maskW, maskH, Bitmap.Config.ARGB_8888);
    }

    fun close() {
        interpreter.close();
    }

    interface DetectorListener {
        fun onSegmentResult(frame: Bitmap, mask: Bitmap?);
    }
}
