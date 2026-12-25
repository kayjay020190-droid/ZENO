package com.example

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.device.ZenoAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Zeno", appName)
    }

    @Test
    fun `bundled cloud config resources exist for zero-setup install`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbId = context.getString(R.string.firestore_database_id)
        val recaptchaId = context.resources.getIdentifier("recaptcha_site_key", "string", context.packageName)
        assertTrue("Expected named firestore_database_id to be bundled", dbId.isNotBlank())
        assertTrue("Expected recaptcha_site_key resource to be bundled", recaptchaId != 0)
    }

    @Test
    fun `accessibility service is declared with bind permission`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, ZenoAccessibilityService::class.java)
        val serviceInfo = context.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
        assertNotNull(serviceInfo)
        assertEquals("android.permission.BIND_ACCESSIBILITY_SERVICE", serviceInfo.permission)
        assertTrue(serviceInfo.exported)
    }

    @Test
    fun `application id stays locked`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("com.aistudio.noraassistant.vqmwkt", context.packageName)
    }

    @Test
    fun `parseDecisionJson handles fenced JSON, caps steps at 5, and falls back for plain text`() {
        val client = com.example.data.MultiProviderAiClient()
        val fenced = """
            ```json
            {
              "spokenReply": "Opening YouTube.",
              "displayReply": "Opening YouTube.",
              "autoEnterPip": true,
              "steps": [
                {"actionType": "none", "title": "Ignore"},
                {"actionType": "open_url", "title": "Open YouTube", "target": "https://youtube.com", "amount": -1},
                {"actionType": "screen_scroll", "title": "Scroll 1", "target": "down"},
                {"actionType": "screen_scroll", "title": "Scroll 2", "target": "down"},
                {"actionType": "screen_scroll", "title": "Scroll 3", "target": "down"},
                {"actionType": "screen_scroll", "title": "Scroll 4", "target": "down"}
              ]
            }
            ```
        """.trimIndent()
        val parsed = client.parseDecisionJson(fenced)
        assertEquals("Opening YouTube.", parsed.spokenReply)
        assertTrue(parsed.autoEnterPip)
        assertEquals(5, parsed.steps.size)
        assertEquals("open_url", parsed.actionType)

        val plain = client.parseDecisionJson("Just chatting with no JSON at all.")
        assertEquals("none", plain.actionType)
        assertTrue(plain.steps.isEmpty())
        assertEquals("Just chatting with no JSON at all.", plain.displayReply)
    }
}

