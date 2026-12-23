package org.videolan.vlc.gui.dialogs

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkServerPortTest {
    @Test fun omitsOnlyTheSelectedProtocolsDefaultPort() {
        val defaults = mapOf("FTP" to "21", "FTPS" to "990", "FTPES" to "21", "SFTP" to "22",
            "HTTP" to "80", "HTTPS" to "443", "SMB" to "445")
        for ((protocol, default) in defaults) {
            assertFalse(protocol, includeNetworkServerPort(protocol, default))
            for (port in defaults.values.toSet() - default) {
                assertTrue("$protocol:$port", includeNetworkServerPort(protocol, port))
            }
        }
    }

    @Test fun preservesExplicitSmbPortsAndSkipsBlankPorts() {
        for (port in listOf("21", "22", "80", "443", "1445")) {
            assertTrue(includeNetworkServerPort("SMB", port))
        }
        assertFalse(includeNetworkServerPort("SMB", ""))
        assertFalse(includeNetworkServerPort("FTP", ""))
    }
}
