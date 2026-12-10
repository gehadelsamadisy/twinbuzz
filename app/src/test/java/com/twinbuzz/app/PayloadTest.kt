package com.twinbuzz.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PayloadTest {
    private val n = Payload(type = "n", from = "a", deviceName = "Pixel", skip = listOf("pc1"))

    @Test fun switchedOffDeviceIgnoresNotifications() = assertFalse(n.isFor("pc1"))
    @Test fun otherDevicesStillGetThem() = assertTrue(n.isFor("phone2"))
    @Test fun onlyNotificationsAreSkipped() = assertTrue(n.copy(type = "h").isFor("pc1"))
    @Test fun addressedToSomeoneElse() =
        assertFalse(Payload(type = "a", from = "a", deviceName = "Pixel", to = "other").isFor("pc1"))
}
