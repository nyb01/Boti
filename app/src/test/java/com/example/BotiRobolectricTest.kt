package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BotiRobolectricTest {

    @Test
    fun appMetadataAndConfigResourcesAreHardened() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val appName = context.getString(R.string.app_name)
        val dbId = context.getString(R.string.firestore_database_id)
        val nscResId = context.resources.getIdentifier("network_security_config", "xml", context.packageName)

        assertEquals("Boti", appName)
        assertTrue("firestore_database_id must be non-blank", dbId.isNotBlank())
        assertNotEquals("network_security_config.xml must exist", 0, nscResId)
    }
}
