package com.aitorgf.threekt.animation

import com.aitorgf.threekt.animation.tracks.*
import com.aitorgf.threekt.math.interpolants.CubicInterpolant
import com.aitorgf.threekt.math.interpolants.DiscreteInterpolant
import com.aitorgf.threekt.math.interpolants.QuaternionLinearInterpolant
import kotlin.test.*

class KeyframeTrackTest {
    @Test
    fun rejectsEmptyTracks() {
        assertFailsWith<IllegalArgumentException> { NumberKeyframeTrack(".opacity", DoubleArray(0), DoubleArray(0)) }
    }

    @Test
    fun choosesInterpolantsByInterpolation() {
        val track = VectorKeyframeTrack(".position", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 0.0, 0.0, 2.0, 4.0, 6.0))
        assertEquals(Interpolation.Linear, track.interpolation)
        assertEquals(3, track.getValueSize())
        assertContentEquals(doubleArrayOf(1.0, 2.0, 3.0), track.createInterpolant().evaluate(0.5))
        track.setInterpolation(Interpolation.Smooth)
        assertIs<CubicInterpolant>(track.createInterpolant())
        assertIs<DiscreteInterpolant>(ColorKeyframeTrack(".color", doubleArrayOf(0.0), doubleArrayOf(1.0, 0.0, 0.0), Interpolation.Discrete).createInterpolant())
    }

    @Test
    fun keepsSupportedInterpolationWhenTheTypeCannotInterpolate() {
        val quaternion = QuaternionKeyframeTrack(".quaternion", doubleArrayOf(0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0))
        assertIs<QuaternionLinearInterpolant>(quaternion.createInterpolant())
        quaternion.setInterpolation(Interpolation.Smooth)
        assertEquals(Interpolation.Linear, quaternion.interpolation)
        val flags = BooleanKeyframeTrack(".visible", doubleArrayOf(0.0, 1.0), arrayOf(true, false))
        assertEquals(Interpolation.Discrete, flags.interpolation)
        assertEquals(Interpolation.Discrete, QuaternionKeyframeTrack(".quaternion", doubleArrayOf(0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0), Interpolation.Discrete).interpolation)
        // An unsupported interpolation in the constructor falls back to the default one.
        assertEquals(Interpolation.Linear, QuaternionKeyframeTrack(".quaternion", doubleArrayOf(0.0), doubleArrayOf(0.0, 0.0, 0.0, 1.0), Interpolation.Smooth).interpolation)
        assertContentEquals(arrayOf(true, false), flags.booleanValues)
    }

    @Test
    fun stringTracksKeepTheirStrings() {
        val track = StringKeyframeTrack(".name", doubleArrayOf(0.0, 1.0), arrayOf("first", "second"))
        assertContentEquals(arrayOf("first", "second"), track.stringValues)
        assertContentEquals(arrayOf("first", "second"), track.clone().stringValues)
    }

    @Test
    fun shiftsAndScalesTimesAndTangents() {
        val track = NumberKeyframeTrack(".opacity", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0), Interpolation.Bezier)
        track.settings = KeyframeTrack.Settings(doubleArrayOf(0.0, 0.0, 1.0, 1.0), doubleArrayOf(0.5, 0.0, 1.5, 1.0))
        track.shift(1.0).scale(2.0)
        assertContentEquals(doubleArrayOf(2.0, 4.0), track.times)
        assertContentEquals(doubleArrayOf(2.0, 0.0, 4.0, 1.0), track.settings!!.inTangents)
        assertContentEquals(doubleArrayOf(3.0, 0.0, 5.0, 1.0), track.settings!!.outTangents)
    }

    @Test
    fun trimsKeysOutsideTheRange() {
        val track = NumberKeyframeTrack(".opacity", doubleArrayOf(0.0, 1.0, 2.0, 3.0), doubleArrayOf(0.0, 1.0, 2.0, 3.0))
        track.trim(0.5, 2.0)
        assertContentEquals(doubleArrayOf(1.0, 2.0), track.times)
        assertContentEquals(doubleArrayOf(1.0, 2.0), track.values)
        track.trim(5.0, 6.0)
        assertContentEquals(doubleArrayOf(2.0), track.times)
    }

    @Test
    fun optimizeRemovesRedundantKeys() {
        val values = doubleArrayOf(0.0, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
        val times = DoubleArray(values.size) { it.toDouble() }
        val track = NumberKeyframeTrack(".opacity", times, values).optimize()
        assertContentEquals(doubleArrayOf(0.0, 3.0, 4.0, 6.0, 7.0, 13.0), track.times)
        assertContentEquals(doubleArrayOf(0.0, 0.0, 1.0, 1.0, 0.0, 0.0), track.values)
        assertContentEquals(DoubleArray(values.size) { it.toDouble() }, times, "The original arrays are not changed.")
    }

    @Test
    fun validateReportsUnsortedTimesAndNaN() {
        assertTrue(NumberKeyframeTrack(".a", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0)).validate())
        assertFalse(NumberKeyframeTrack(".a", doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0)).validate())
        assertFalse(NumberKeyframeTrack(".a", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, Double.NaN)).validate())
        assertFalse(NumberKeyframeTrack(".a", doubleArrayOf(0.0, 1.0), doubleArrayOf(0.0, 1.0, 2.0)).validate())
    }

    @Test
    fun cloneCopiesKeyframesAndInterpolation() {
        val track = VectorKeyframeTrack(".scale", doubleArrayOf(0.0, 1.0), doubleArrayOf(1.0, 1.0, 1.0, 2.0, 2.0, 2.0), Interpolation.Smooth)
        val clone = track.clone()
        assertIs<VectorKeyframeTrack>(clone)
        assertEquals(Interpolation.Smooth, clone.interpolation)
        assertNotSame(track.times, clone.times)
        assertContentEquals(track.values, clone.values)
    }
}
