package com.sleepbot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionSamplerTest {
    @Test
    fun stationaryDeviceHasNoMotionAndSamplingResets() {
        val sampler = MotionSampler()
        repeat(30) { sampler.add(0f, 0f, 9.8f) }
        assertEquals(0f, sampler.takeLevel()!!, 0.001f)
        assertNull(sampler.takeLevel())
    }

    @Test
    fun rotationAtSameGravityMagnitudeProducesMotion() {
        val sampler = MotionSampler()
        repeat(20) { sampler.add(0f, 0f, 9.8f) }
        sampler.takeLevel()
        sampler.add(9.8f, 0f, 0f)
        assertTrue(sampler.takeLevel()!! > 0f)
    }

    @Test
    fun settledDeviceReturnsToLowMotion() {
        val sampler = MotionSampler()
        sampler.add(0f, 0f, 9.8f)
        repeat(200) { sampler.add(9.8f, 0f, 0f) }
        sampler.takeLevel()
        repeat(30) { sampler.add(9.8f, 0f, 0f) }
        assertTrue(sampler.takeLevel()!! < 0.01f)
    }
}
