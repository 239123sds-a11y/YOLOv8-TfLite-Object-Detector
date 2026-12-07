package com.surendramaran.yolov8tflite
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        // 1. Mantener el resto de la pantalla 100% transparente para ver Wild Rift
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val frame = currentFrame ?: return
        val mask = maskBitmap ?: return

        // 2. Recortar y cambiar color únicamente sobre la silueta de tu campeón
        val saveCount = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        
        val destRect = Rect(0, 0, width, height)
        canvas.drawBitmap(frame, null, destRect, colorPaint)
        canvas.drawBitmap(mask, null, destRect, maskPaint)
        
        canvas.restoreToCount(saveCount)
    }
