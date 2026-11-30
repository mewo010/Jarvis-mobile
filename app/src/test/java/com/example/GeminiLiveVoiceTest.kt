package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.FREE_LIVE_MODELS
import com.example.ai.JARVIS_LIVE_VOICES
import com.example.ai.LiveModelPolicy
import com.example.ai.LiveToolConfirmationRequest
import com.example.ai.LiveToolPolicy
import com.example.ai.LiveToolsBridge
import com.example.ai.LiveTranscriptHelper
import com.example.data.local.AppDatabase
import com.example.data.local.JarvisRepository
import com.example.data.local.MemoryEntity
import com.example.data.local.SettingsDataStore
import com.example.research.WebResearchRepository
import com.example.voice.EpochPlaybackQueue
import com.example.voice.PcmAudioUtils
import com.google.firebase.ai.type.FunctionCallPart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GeminiLiveVoiceTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: JarvisRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = JarvisRepository(
            projectDao = db.projectDao(),
            taskDao = db.taskDao(),
            memoryDao = db.memoryDao(),
            chatDao = db.chatDao(),
            settingsDataStore = SettingsDataStore(context)
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `live model policy strictly enforces zero-dollar free tier models`() {
        assertEquals(
            LiveModelPolicy.DEFAULT_LIVE_MODEL,
            LiveModelPolicy.getSafeFreeLiveModelId("gemini-live-2.5-flash-native-audio") // Vertex-paid model blocked
        )
        assertEquals(
            LiveModelPolicy.DEFAULT_LIVE_MODEL,
            LiveModelPolicy.getSafeFreeLiveModelId("gemini-4-argon")
        )
        assertEquals(
            LiveModelPolicy.PREVIEW_LIVE_MODEL,
            LiveModelPolicy.getSafeFreeLiveModelId(LiveModelPolicy.PREVIEW_LIVE_MODEL)
        )
        assertTrue(FREE_LIVE_MODELS.all { it.costLabel.contains("$0") })
    }

    @Test
    fun `live voice catalog defaults to calm British-style Charon persona`() {
        assertEquals("Charon", LiveModelPolicy.DEFAULT_LIVE_VOICE)
        assertEquals("Charon", LiveModelPolicy.getSafeLiveVoiceName("UnknownVoiceXYZ"))
        assertEquals("Orus", LiveModelPolicy.getSafeLiveVoiceName("Orus"))
        assertTrue(JARVIS_LIVE_VOICES.any { it.voiceName == "Charon" && it.isDefault })
    }

    @Test
    fun `pcm rms returns zero on silence and positive amplitude on active speech signal`() {
        val silent = ByteArray(1280) { 0 }
        assertEquals(0f, PcmAudioUtils.computeNormalizedRms(silent), 0.0001f)

        // Generate 16-bit little-endian ~0.25 amplitude tone
        val tone = ByteArray(1280)
        val sampleVal = 8192 // ~0.25 of 32768
        for (i in tone.indices step 2) {
            tone[i] = (sampleVal and 0xFF).toByte()
            tone[i + 1] = ((sampleVal shr 8) and 0xFF).toByte()
        }
        val rms = PcmAudioUtils.computeNormalizedRms(tone)
        assertTrue("Expected positive RMS, got $rms", rms > 0.5f && rms <= 1.0f)
    }

    @Test
    fun `epoch playback queue purges stale audio immediately on barge-in interruption`() {
        val queue = EpochPlaybackQueue()
        val epoch0 = queue.activeEpoch()
        assertTrue(queue.enqueue(byteArrayOf(1, 2, 3, 4), epoch0))
        assertTrue(queue.enqueue(byteArrayOf(5, 6, 7, 8), epoch0))

        // Simulate user speaking over JARVIS (interruption!)
        val epoch1 = queue.interrupt()
        assertTrue(epoch1 > epoch0)

        // Stale frames from epoch0 must be drained and late writes from epoch0 must be rejected
        assertNull(queue.tryReceiveCurrent())
        assertFalse(queue.enqueue(byteArrayOf(9, 10), epoch0))

        // New response audio in epoch1 must play normally
        assertTrue(queue.enqueue(byteArrayOf(11, 12), epoch1))
        val received = queue.tryReceiveCurrent()
        assertNotNull(received)
        assertEquals(11.toByte(), received!![0])
    }

    @Test
    fun `live transcript helper merges deltas and cumulative chunks cleanly`() {
        var acc = ""
        acc = LiveTranscriptHelper.mergeFragment(acc, "Good")
        acc = LiveTranscriptHelper.mergeFragment(acc, "evening,")
        acc = LiveTranscriptHelper.mergeFragment(acc, "sir.")
        assertEquals("Good evening, sir.", acc)

        // Cumulative update shouldn't duplicate prefix
        val updated = LiveTranscriptHelper.mergeFragment("Good evening,", "Good evening, sir. Systems online.")
        assertEquals("Good evening, sir. Systems online.", updated)
    }

    @Test
    fun `read-only live tools execute immediately while mutating tools require confirmation`() = runBlocking {
        repository.saveMemory(
            MemoryEntity(
                category = "USER_PREF",
                title = "Accent",
                content = "Prefer concise British responses.",
                isEnabled = true
            )
        )

        val confirmationRequests = mutableListOf<LiveToolConfirmationRequest>()
        val bridge = LiveToolsBridge(
            repository = repository,
            researchRepository = WebResearchRepository(),
            systemStatusProvider = { mapOf("online" to "true", "billingMode" to "$0 Free Tier Only") },
            onRequestConfirmation = { confirmationRequests.add(it) }
        )

        // 1. Read-only tool runs directly and sees real Room data
        val readResp = bridge.handleToolCall(FunctionCallPart("get_memories", emptyMap(), "call-1"))
        assertEquals("1", readResp.response["activeMemories"]?.jsonPrimitive?.content)
        assertTrue(confirmationRequests.isEmpty())

        // 2. Mutating tool MUST NOT create task immediately; must gate behind confirmation
        assertTrue(LiveToolPolicy.isMutatingTool("create_task"))
        val createResp = bridge.handleToolCall(
            FunctionCallPart(
                name = "create_task",
                args = mapOf(
                    "title" to JsonPrimitive("Review Release APK"),
                    "step1" to JsonPrimitive("Verify App Check token")
                ),
                id = "call-2"
            )
        )
        assertEquals("confirmation_required", createResp.response["status"]?.jsonPrimitive?.content)
        assertEquals(1, confirmationRequests.size)
        assertEquals(0, repository.allTasksWithSteps.first().size)

        // 3. After explicit approval, Room mutation executes cleanly
        val outcome = bridge.executeConfirmedAction(confirmationRequests.first())
        assertTrue(outcome.contains("created", ignoreCase = true))
        val tasks = repository.allTasksWithSteps.first()
        assertEquals(1, tasks.size)
        assertEquals("Review Release APK", tasks.first().task.title)
    }
}
