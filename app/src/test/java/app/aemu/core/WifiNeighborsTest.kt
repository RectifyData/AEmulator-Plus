/* AEmulator Super Plus, 2026-10-11: Wi-Fi signal level and neighbouring networks. GPL-3.0; see LICENSE and NOTICE.md. */
package app.aemu.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Properties

class WifiNeighborsTest {
    private fun props(s: VmSettings) = Properties().apply { load(ByteArrayInputStream(WifiEmu.encode(WifiEmu.properties(s)))) }

    @Test fun signalBarsMapToRssi() {
        assertEquals("-48", props(VmSettings()).getProperty("rssi"))     // the old fixed value stays the default
        assertEquals("-84", props(VmSettings(wifiSignal = 1)).getProperty("rssi"))
        // Android's calculateSignalLevel(rssi, 5): (rssi + 100) * 4 / 45
        for (bars in 1..4) assertEquals(bars, (WifiEmu.rssiFor(bars) + 100) * 4 / 45)
    }

    @Test fun configuredNeighboursAreStableAndParseable() {
        val network = WifiNetworkDef("Guest", password = "guest-password", signal = 2)
        val settings = VmSettings(wifiSsid = "Home", wifiExtra = listOf(network, network, network.copy(ssid = "Home")))
        assertEquals(listOf(network), WifiEmu.usableExtras(settings))
        val encoded = props(settings).getProperty("extras")
        assertEquals(encoded, props(settings).getProperty("extras"))
        val fields = encoded.split('|')
        assertEquals(8, fields.size)
        assertEquals(WifiEmu.rssiFor(2).toString(), fields[2])
        assertEquals(WifiEmu.bssid("Guest"), fields[3])
        assertEquals(WifiSecurity.WPA2.id, fields[4])
        assertFalse(props(VmSettings()).containsKey("extras"))
    }
}
