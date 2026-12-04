package com.gymnote.app

import android.net.NetworkCapabilities
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.NetworkType
import com.gymnote.app.transfer.driveBackupConstraints
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DriveBackupPolicyTest {
    @Test
    fun wifiOnlyUsesTransportInsteadOfMeteredStatus() {
        val unrestricted = driveBackupConstraints(wifiOnly = false)
        assertEquals(NetworkType.CONNECTED, unrestricted.requiredNetworkType)
        assertNull(unrestricted.requiredNetworkRequest)
        val restricted = driveBackupConstraints(wifiOnly = true)
        if (Build.VERSION.SDK_INT >= 31) {
            val request = requireNotNull(restricted.requiredNetworkRequest)
            assertTrue(request.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
            assertFalse(request.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
            assertFalse(request.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED))
        } else if (Build.VERSION.SDK_INT < 28) {
            assertEquals(NetworkType.CONNECTED, restricted.requiredNetworkType)
        }
    }
}
