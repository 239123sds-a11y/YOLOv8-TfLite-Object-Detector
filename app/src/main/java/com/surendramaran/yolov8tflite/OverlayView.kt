package com.surendramaran.yolov8tflite;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;

class OverlayView(context: Context?, attrs: AttributeSet?) : View(context, attrs) {

    init {
        setWillNotDraw(false);
    }

    private var currentFrame: Bitmap? = null;
    private var maskBitmap: Bitmap? = null;
    private val hueAngle = 120f;

    private val colorPaint = Paint().apply {
        isAntiAlias = true;
        colorFilter = createHueFilter(hueAngle);
    };

    private val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN);
    };

    private val statusPaint = Paint().apply {
        isAntiAlias = true;
    };

    fun updateMaskAndFrame(frame: Bitmap, mask: Bitmap?) {
        this.currentFrame = frame;
        this.maskBitmap = mask;
        invalidate();
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas);
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);

        val frame = currentFrame;
        val mask = maskBitmap;

        // Círculo más grande (radio 25) y más centrado (x=100, y=100) para que no lo tape la cámara frontal o muesca del celular
        statusPaint.color = if (mask != null) Color.GREEN else Color.RED;
        canvas.drawCircle(100f, 100f, 25f, statusPaint);

        if (frame == null || mask == null) return;

        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null);
        val destRect = Rect(0, 0, width, height);
        canvas.drawBitmap(frame, null, destRect, colorPaint);
        canvas.drawBitmap(mask, null, destRect, maskPaint);
        canvas.restoreToCount(saveCount);
    }

    private fun createHueFilter(hueDegrees: Float): ColorMatrixColorFilter {
        val rad = Math.toRadians(hueDegrees.toDouble());
        val cos = Math.cos(rad).toFloat();
        val sin = Math.sin(rad).toFloat();
        val lumR = 0.213f;
        val lumG = 0.715f;
        val lumB = 0.072f;

        val matrix = ColorMatrix(floatArrayOf(
            lumR + cos * (1 - lumR) + sin * (-lumR), lumG + cos * (-lumG) + sin * (-lumG), lumB + cos * (-lumB) + sin * (1 - lumB), 0f, 0f,
            lumR + cos * (-lumR) + sin * (0.143f), lumG + cos * (1 - lumG) + sin * (0.140f), lumB + cos * (-lumB) + sin * (-0.283f), 0f, 0f,
            lumR + cos * (-lumR) + sin * (-(1 - lumR)), lumG + cos * (-lumG) + sin * (lumG), lumB + cos * (1 - lumB) + sin * (lumB), 0f, 0f,
            0f, 0f, 0f, 1f, 0f
        ));
        return ColorMatrixColorFilter(matrix);
    }
}
