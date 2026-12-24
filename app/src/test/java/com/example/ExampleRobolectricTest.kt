package com.example

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import com.example.ads.AdsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun appNameAndAdsDisabledAreVerified() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("DownloadX", context.getString(R.string.app_name))
        assertFalse(AdsManager.ADS_ENABLED)
        assertFalse(AdsManager.shouldShowBanner())
    }

    @Test
    fun romanUrduResourcesLoadProperly() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val config = Configuration(base.resources.configuration).apply {
            setLocale(Locale("ur"))
        }
        val urContext = base.createConfigurationContext(config)
        assertEquals("Link Check Karein", urContext.getString(R.string.action_analyze))
        assertEquals(
            "Ye link webpage kholta hai; direct downloadable file nahi mili.",
            urContext.getString(R.string.error_webpage_only)
        )
    }
}
