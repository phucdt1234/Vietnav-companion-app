package com.yvii.vietnav.wazemod

import com.yvii.vietnav.state.NavHub
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets

class WazePayloadTest {
    @Test
    fun resolveProfileSelectsExpectedCapabilities() {
        assertEquals(
            WazePayload.TargetProfile.LEGACY_V3,
            WazePayload.TargetProfile.resolve(NavHub.DEVICE_WATCHS4, 3)
        )
        assertEquals(
            WazePayload.TargetProfile.BAND10_V4,
            WazePayload.TargetProfile.resolve(NavHub.DEVICE_BAND10, 4)
        )
        assertEquals(
            WazePayload.TargetProfile.WATCHS4_V4,
            WazePayload.TargetProfile.resolve(NavHub.DEVICE_WATCHS4, 4)
        )
    }

    @Test
    fun legacyV3OmitsV4FieldsAndFits180Bytes() {
        val raw = WazePayload.build(
            direction = "ROUNDABOUT_EXIT_2",
            distance = "250m",
            street = "Đường Nguyễn Văn Linh Kéo Dài",
            eta = "14:30",
            speedKmh = 48,
            limitKmh = 60,
            cam = "speed:450",
            rem = "4.2km",
            avg = "58:1200:45",
            thenTurn = "RIGHT",
            lanes = "4:4,1:0,32:0",
            profile = WazePayload.TargetProfile.LEGACY_V3
        )
        assertTrue(raw.toByteArray(StandardCharsets.UTF_8).size <= 180)
        val obj = JSONObject(raw)
        assertFalse(obj.has("rem"))
        assertFalse(obj.has("avg"))
        assertFalse(obj.has("then"))
        assertFalse(obj.has("lanes"))
        assertEquals("speed:450", obj.getString("cam"))
        assertEquals("60", obj.getString("limit"))
    }

    @Test
    fun band10V4IncludesRemAndAvgButNotWatchFields() {
        val raw = WazePayload.build(
            direction = "LEFT",
            distance = "350m",
            street = "Nguyễn Văn Linh",
            eta = "14:30",
            speedKmh = 52,
            limitKmh = 60,
            cam = "police:350",
            rem = "3.8km",
            avg = "55:900:60",
            thenTurn = "RIGHT",
            lanes = "4:4,1:0",
            profile = WazePayload.TargetProfile.BAND10_V4
        )
        assertTrue(raw.toByteArray(StandardCharsets.UTF_8).size <= 200)
        val obj = JSONObject(raw)
        assertEquals("3.8km", obj.getString("rem"))
        assertEquals("55:900:60", obj.getString("avg"))
        assertFalse(obj.has("then"))
        assertFalse(obj.has("lanes"))
    }

    @Test
    fun watchS4V4IncludesFullCockpitAndRespects280ByteBudget() {
        val raw = WazePayload.build(
            direction = "ROUNDABOUT_EXIT_2",
            distance = "180m",
            street = "Đại lộ Nguyễn Văn Linh Khu Chế Xuất Tân Thuận",
            eta = "14:35",
            speedKmh = 52,
            limitKmh = 60,
            cam = "speed:140",
            rem = "4.2km",
            avg = "58:1200:45",
            thenTurn = "SHARP_RIGHT",
            lanes = "4:0,1:1,16:0,32:32,64:0",
            profile = WazePayload.TargetProfile.WATCHS4_V4
        )
        assertTrue(raw.toByteArray(StandardCharsets.UTF_8).size <= 280)
        val obj = JSONObject(raw)
        assertEquals("4.2km", obj.getString("rem"))
        assertEquals("58:1200:45", obj.getString("avg"))
        assertEquals("SHARP_RIGHT", obj.getString("then"))
        assertEquals("4:0,1:1,16:0,32:32,64:0", obj.getString("lanes"))
    }

    @Test
    fun encodeLanesAndAvgZoneHandleEdgeCases() {
        assertNull(WazePayload.encodeLanes(emptyList()))
        assertNull(WazePayload.encodeLanes(listOf(WazePayload.LaneItem(0, 0))))
        val sixLanes = (1..6).map { WazePayload.LaneItem(it, if (it == 2) 2 else 0) }
        assertEquals("1:0,2:2,3:0,4:0,5:0", WazePayload.encodeLanes(sixLanes))

        assertNull(WazePayload.encodeAvgZone(null))
        assertNull(WazePayload.encodeAvgZone(WazePayload.AvgZone(0, -1, 0)))
        assertEquals("60:1500:100", WazePayload.encodeAvgZone(WazePayload.AvgZone(60, 1500, 140)))
    }

    @Test
    fun directionAndDistanceFormatting() {
        assertEquals("ROUNDABOUT_EXIT_2", WazePayload.direction(10, 2))
        assertEquals("ROUNDABOUT", WazePayload.direction(20, 0))
        assertEquals("450m", WazePayload.distanceLabel(450))
        assertEquals("2.5km", WazePayload.distanceLabel(2500))
        assertEquals("12km", WazePayload.distanceLabel(12400))
    }
}
