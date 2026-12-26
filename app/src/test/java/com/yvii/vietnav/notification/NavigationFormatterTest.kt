package com.yvii.vietnav.notification

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.Locale

class NavigationFormatterTest {
    @Test
    fun parsesVietnameseRoundaboutFromNotification() {
        val parsed = NavigationFormatter.parseNotificationFields(
            title = "200 m · Vòng xoay Dân Chủ",
            text = "Đi theo lối ra thứ 2 vào Cách Mạng Tháng 8",
            bigText = "",
            subText = "15 phút (4,2 km) · 14:35",
            lines = emptyList()
        )
        assertNotNull(parsed)
        assertEquals("ROUNDABOUT_EXIT_2", parsed!!.direction)
        assertTrue(parsed.directionFromText)
        assertEquals("200m", parsed.distance)
        assertEquals("14:35", parsed.eta)
    }

    @Test
    fun flagsTextWithoutExplicitDirectionForBitmapFallback() {
        val parsed = NavigationFormatter.parseNotificationFields(
            title = "350 m",
            text = "Nguyễn Văn Linh",
            bigText = "",
            subText = "10 phút · 15:20",
            lines = emptyList()
        )
        assertNotNull(parsed)
        assertEquals("STRAIGHT", parsed!!.direction)
        assertFalse(parsed.directionFromText)
        assertEquals("350m", parsed.distance)
        assertEquals("Nguyễn Văn Linh", parsed.street)
    }

    @Test
    fun calculatesEtaFromDurationWhenClockMissing() {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 10)
            set(Calendar.MINUTE, 15)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val parsed = NavigationFormatter.parseNotificationFields(
            title = "Turn left onto Le Loi",
            text = "400 m",
            bigText = "",
            subText = "1 hr 20 min · 18 km",
            lines = emptyList(),
            nowMs = cal.timeInMillis
        )
        assertNotNull(parsed)
        assertEquals("LEFT", parsed!!.direction)
        assertEquals("400m", parsed.distance)
        assertEquals("11:35", parsed.eta)
    }

    @Test
    fun rejectsOfflineMapDownloadsAndRespectsByteLimit() {
        val rejected = NavigationFormatter.parseNotificationFields(
            title = "Đang tải bản đồ ngoại tuyến",
            text = "50%",
            bigText = "",
            subText = "200 MB",
            lines = emptyList()
        )
        assertNull(rejected)

        val longStreet = NavigationFormatter.ParsedNotification(
            direction = "RIGHT",
            distance = "120m",
            street = "Đường Võ Văn Kiệt Phường Bến Nghé Quận 1 Thành Phố Hồ Chí Minh",
            eta = "18:45",
            hasNavSignal = true,
            directionFromText = true
        )
        val json = NavigationFormatter.buildJson(longStreet, "Google Maps", 42)
        assertTrue(json.toByteArray(StandardCharsets.UTF_8).size <= 180)
        val obj = JSONObject(json)
        assertEquals("RIGHT", obj.getString("dir"))
        assertEquals("42", obj.getString("speed"))
    }
}
