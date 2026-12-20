package com.sleepbot

import kotlin.math.sqrt

class MotionSampler {
    private var gravityX = 0f
    private var gravityY = 0f
    private var gravityZ = 0f
    private var initialized = false
    private var total = 0f
    private var count = 0

    fun add(x: Float, y: Float, z: Float) {
        if (!initialized) {
            gravityX = x
            gravityY = y
            gravityZ = z
            initialized = true
            return
        }

        gravityX = FILTER * gravityX + (1f - FILTER) * x
        gravityY = FILTER * gravityY + (1f - FILTER) * y
        gravityZ = FILTER * gravityZ + (1f - FILTER) * z
        val dx = x - gravityX
        val dy = y - gravityY
        val dz = z - gravityZ
        total += sqrt(dx * dx + dy * dy + dz * dz)
        count++
    }

    fun takeLevel(): Float? {
        val level = if (count > 0) (total / count * SCALE).coerceIn(0f, 100f) else null
        total = 0f
        count = 0
        return level
    }

    companion object {
        private const val FILTER = 0.9f
        private const val SCALE = 30f
    }
}
