package com.steve1316.uma_android_automation.types

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("Trainee aptitude resolution")
class TraineeAptitudeTest {
    @Test
    fun `all-G aptitudes return defaultMaxKey instead of lowest ordinal`() {
        val trainee = Trainee()
        assertEquals(TrackDistance.MEDIUM, trainee.trackDistance)
        assertEquals(TrackSurface.TURF, trainee.trackSurface)
        assertEquals(RunningStyle.FRONT_RUNNER, trainee.runningStyle)

        val customDefault =
            trainee.getMaxAptitude(
                aptitudeMap = trainee.runningStyleAptitudes,
                defaultMaxKey = RunningStyle.LATE_SURGER,
            )
        assertEquals(RunningStyle.LATE_SURGER, customDefault)
    }

    @Test
    fun `empty aptitude map returns defaultMaxKey`() {
        val trainee = Trainee()
        assertEquals(TrackDistance.LONG, trainee.getMaxAptitude(mutableMapOf(), defaultMaxKey = TrackDistance.LONG))
    }

    @Test
    fun `any aptitude above G overrides defaultMaxKey`() {
        val trainee = Trainee()
        trainee.trackDistanceAptitudes[TrackDistance.LONG] = Aptitude.F
        assertEquals(TrackDistance.LONG, trainee.trackDistance)
    }

    @Test
    fun `ties above G still break toward the lowest ordinal regardless of map order`() {
        val trainee = Trainee()
        trainee.trackDistanceAptitudes[TrackDistance.LONG] = Aptitude.A
        trainee.trackDistanceAptitudes[TrackDistance.MEDIUM] = Aptitude.A
        trainee.trackDistanceAptitudes[TrackDistance.MILE] = Aptitude.A
        assertEquals(TrackDistance.MILE, trainee.trackDistance)

        val reversed =
            linkedMapOf(
                TrackDistance.LONG to Aptitude.B,
                TrackDistance.MEDIUM to Aptitude.B,
                TrackDistance.SPRINT to Aptitude.B,
            )
        assertEquals(TrackDistance.SPRINT, trainee.getMaxAptitude(reversed, defaultMaxKey = TrackDistance.MEDIUM))
    }
}
