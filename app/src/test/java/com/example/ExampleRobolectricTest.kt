package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.ai.AiGenerationResult
import com.example.ai.AiRepository
import com.example.ai.AppCheckState
import com.example.ai.FirebaseBootstrap
import com.example.ai.FirebaseInitState
import com.example.ai.applyCustomDebugToken
import com.example.ai.configureAppCheck
import com.example.ai.getAppCheckDebugToken
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Before
    fun setUp() {
        FirebaseBootstrap.resetForTesting()
        AppCheckState.resetForTesting()
    }

    @Test
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Jarvis Mobile", appName)
    }

    @Test
    fun `firebase initialization handles test environment without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = FirebaseBootstrap.ensureInitialized(context)
        val second = FirebaseBootstrap.ensureInitialized(context)
        assertEquals(first, second)
        assertTrue(first is FirebaseInitState.Ready || first is FirebaseInitState.ConfigurationError)

        val appCheckState = configureAppCheck(context, null)
        assertTrue(appCheckState is FirebaseInitState.Ready || appCheckState is FirebaseInitState.ConfigurationError)
    }

    @Test
    fun `app check persists intent debug token and generates fallback when omitted`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val state = configureAppCheck(context, null)
        if (state is FirebaseInitState.Ready) {
            val generated = getAppCheckDebugToken(context)
            assertNotNull(generated)
            assertFalse(generated.isNullOrBlank())

            val customUuid = "11111111-2222-3333-4444-555555555555"
            val intent = Intent().putExtra("FIREBASE_APPCHECK_DEBUG_TOKEN", customUuid)
            configureAppCheck(context, intent)
            assertEquals(customUuid, getAppCheckDebugToken(context))

            val updatedUuid = "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee"
            val result = applyCustomDebugToken(context, updatedUuid)
            assertTrue(result.isSuccess)
            assertEquals(updatedUuid, getAppCheckDebugToken(context))
        }
    }

    @Test
    fun `ai repository reports error cleanly if firebase is not configured`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = AiRepository(context)
        val state = FirebaseBootstrap.ensureInitialized(context)
        if (state is FirebaseInitState.ConfigurationError) {
            val result = repo.generateTaskPlan("Test goal", emptyList(), "gemini-3.8-flash")
            assertTrue(result is AiGenerationResult.Error)
            var caught: Throwable? = null
            try {
                repo.streamChatReply(emptyList(), "Hello", emptyList(), "gemini-3.8-flash").first()
            } catch (t: Throwable) {
                caught = t
            }
            assertTrue(caught is IllegalStateException)
        }
    }
}
