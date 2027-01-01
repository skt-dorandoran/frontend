package org.duckdns.dorandoran.callaiassistant.voiceclone

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class VoiceCloneStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("voice_clone_prefs", Context.MODE_PRIVATE)

    @Test
    fun savedVoice_isReplacedAndDeleted() {
        VoiceCloneStore.save(context, floatArrayOf(1f))
        VoiceCloneStore.save(context, floatArrayOf(0.5f, -2f))
        assertArrayEquals(floatArrayOf(0.5f, -2f), VoiceCloneStore.load(context), 0f)
        assertTrue(context.noBackupFilesDir.list()!!.any { it == "voice_tone.bin" })

        assertTrue(VoiceCloneStore.delete(context))
        assertFalse(VoiceCloneStore.hasVoice(context))
        assertNull(VoiceCloneStore.load(context))
        assertTrue(context.noBackupFilesDir.list()!!.none { it.startsWith("voice_tone") })
    }

    @Test
    fun voiceFromOldVersion_asksToRecordAgain() {
        assertFalse(VoiceCloneStore.isRetrainRequired(context))
        prefs.edit().putString("voice_id", "old").commit()
        assertTrue(VoiceCloneStore.isRetrainRequired(context))
        VoiceCloneStore.save(context, floatArrayOf(1f))
        assertFalse(VoiceCloneStore.isRetrainRequired(context))
    }
}
