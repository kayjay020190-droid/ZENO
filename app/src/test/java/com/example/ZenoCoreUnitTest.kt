package com.example

import com.example.billing.BillingProductIds
import com.example.billing.BillingState
import com.example.data.AiProvider
import com.example.data.DeviceTelemetry
import com.example.data.MultiProviderAiClient
import com.example.data.VoiceSettings
import com.example.device.FastCommandRouter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZenoCoreUnitTest {

    private val telemetry = DeviceTelemetry(
        batteryPercent = 82,
        isCharging = true,
        mediaVolumePercent = 45,
        ringerModeLabel = "Normal",
        networkLabel = "Wi-Fi",
        flashlightOn = false,
        hasFlashlight = true
    )

    @Test
    fun `default AI provider is Gemini and requires no key`() {
        val defaults = VoiceSettings()
        assertEquals(AiProvider.GEMINI, defaults.aiProvider)
        assertFalse(defaults.aiProvider.requiresApiKey)
        assertFalse(defaults.onboardingCompleted)
        assertTrue(AiProvider.OPENAI.requiresApiKey)
        assertTrue(AiProvider.ANTHROPIC.requiresApiKey)
        assertTrue(AiProvider.OPENROUTER.requiresApiKey)
    }

    @Test
    fun `billing catalog exposes all three Play Console product IDs`() {
        val ids = BillingState.defaultCatalog().map { it.productId }
        assertEquals(
            listOf(
                BillingProductIds.PRO_MONTHLY,
                BillingProductIds.PRO_YEARLY,
                BillingProductIds.PRO_LIFETIME
            ),
            ids
        )
        assertFalse(BillingState().isProActive)
    }

    @Test
    fun `normalizeSpokenUrl resolves spoken and bare website formats`() {
        assertEquals("https://youtube.com", FastCommandRouter.normalizeSpokenUrl("youtube dot com"))
        assertEquals("https://reddit.com", FastCommandRouter.normalizeSpokenUrl("the website reddit.com"))
        assertEquals("https://google.com", FastCommandRouter.normalizeSpokenUrl("google"))
        assertEquals("https://example.org/docs", FastCommandRouter.normalizeSpokenUrl("example.org slash docs"))
        assertNull(FastCommandRouter.normalizeSpokenUrl("hello world"))
    }

    @Test
    fun `tryResolve routes website commands directly to open_url`() {
        val decision = FastCommandRouter.tryResolve("open chrome and go to youtube.com", telemetry)
        assertNotNull(decision)
        assertEquals("open_url", decision?.actionType)
        assertEquals("https://youtube.com", decision?.target)
        assertTrue(decision?.autoEnterPip == true)

        val spoken = FastCommandRouter.tryResolve("type reddit dot com", telemetry)
        assertNotNull(spoken)
        assertEquals("open_url", spoken?.actionType)
        assertEquals("https://reddit.com", spoken?.target)
    }

    @Test
    fun `tryResolve routes screen controls and hardware shortcuts`() {
        val back = FastCommandRouter.tryResolve("go back", telemetry)
        assertEquals("screen_global", back?.actionType)
        assertEquals("back", back?.target)

        val scroll = FastCommandRouter.tryResolve("scroll down", telemetry)
        assertEquals("screen_scroll", scroll?.actionType)
        assertEquals("down", scroll?.target)

        val tap = FastCommandRouter.tryResolve("tap Sign In button", telemetry)
        assertEquals("screen_tap", tap?.actionType)
        assertEquals("sign in", tap?.target)

        val enter = FastCommandRouter.tryResolve("press enter", telemetry)
        assertEquals("screen_enter", enter?.actionType)

        val timer = FastCommandRouter.tryResolve("set a 5 minute timer", telemetry)
        assertEquals("set_timer", timer?.actionType)
        assertEquals(300, timer?.amount)

        val vol = FastCommandRouter.tryResolve("set media volume to 65%", telemetry)
        assertEquals("adjust_volume", vol?.actionType)
        assertEquals(65, vol?.amount)

        val prev = FastCommandRouter.tryResolve("previous track", telemetry)
        assertEquals("media_control", prev?.actionType)
        assertEquals("previous", prev?.target)
    }

    @Test
    fun `tryResolve leaves multi-step prompts for AI planning`() {
        val multi = FastCommandRouter.tryResolve(
            "check my battery and then turn on the flashlight",
            telemetry
        )
        assertNull(multi)
    }

    @Test
    fun `validateBaseUrl allows HTTPS and localhost and rejects insecure external URLs`() {
        val client = MultiProviderAiClient()
        assertEquals("https://openrouter.ai/api/v1", client.validateBaseUrl("https://openrouter.ai/api/v1/"))
        assertEquals("http://localhost:11434/v1", client.validateBaseUrl("http://localhost:11434/v1"))
        assertEquals("http://127.0.0.1:8000/v1", client.validateBaseUrl("http://127.0.0.1:8000/v1"))
        assertEquals("http://10.0.2.2:11434/v1", client.validateBaseUrl("http://10.0.2.2:11434/v1"))

        val rejected = listOf(
            "http://example.com/v1",
            "javascript:alert(1)",
            "file:///etc/passwd",
            "https://",
            "ftp://example.com"
        )
        rejected.forEach { bad ->
            var threw = false
            try {
                client.validateBaseUrl(bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected validateBaseUrl to reject: $bad", threw)
        }
    }
}
