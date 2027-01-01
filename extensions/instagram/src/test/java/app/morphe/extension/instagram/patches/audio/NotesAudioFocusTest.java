package app.morphe.extension.instagram.patches.audio;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.media.AudioFocusRequest;
import android.media.AudioManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadow.api.Shadow;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = NotesAudioFocusTest.Audio.class)
public class NotesAudioFocusTest {
    @Implements(AudioManager.class)
    public static class Audio {
        int result = AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        int requests, releases;
        AudioFocusRequest requested, released;

        @Implementation public int requestAudioFocus(AudioFocusRequest request) {
            requests++;
            requested = request;
            return result;
        }

        @Implementation public int abandonAudioFocusRequest(AudioFocusRequest request) {
            releases++;
            released = request;
            return AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        }
    }

    private final Object note = new Object();
    private final AudioManager.OnAudioFocusChangeListener listener = change -> {};
    private Audio audio;

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        audio = Shadow.extract(Utils.getContext().getSystemService(AudioManager.class));
        NotesAudioFocus.register(note);
        SharedPref.setBooleanPref(Settings.NOTES_PAUSE_OTHER_AUDIO.key, true);
        SettingsStatus.notesPauseOtherAudio = true;
    }

    @After public void reset() {
        NotesAudioFocus.release(note);
        SettingsStatus.notesPauseOtherAudio = false;
        SharedPref.setBooleanPref(Settings.NOTES_PAUSE_OTHER_AUDIO.key, false);
    }

    @Test public void onlyEnabledNotesReplaceNativeFocus() {
        assertFalse(NotesAudioFocus.request(new Object(), listener));
        SettingsStatus.notesPauseOtherAudio = false;
        assertFalse(NotesAudioFocus.request(note, listener));
        SettingsStatus.notesPauseOtherAudio = true;
        SharedPref.setBooleanPref(Settings.NOTES_PAUSE_OTHER_AUDIO.key, false);
        assertFalse(NotesAudioFocus.request(note, listener));
        assertEquals(0, audio.requests);
    }

    @Test public void prepareDoesNotPauseAndExitReleasesOnceEvenAfterSwitchingOff() {
        assertTrue(NotesAudioFocus.deferFocus(note));
        assertEquals(0, audio.requests);
        assertTrue(NotesAudioFocus.request(note, listener));
        assertTrue(NotesAudioFocus.request(note, listener));
        assertEquals(1, audio.requests);
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, audio.requested.getFocusGain());
        NotesAudioFocus.release(new Object());
        assertEquals(0, audio.releases);
        SharedPref.setBooleanPref(Settings.NOTES_PAUSE_OTHER_AUDIO.key, false);
        NotesAudioFocus.release(note);
        NotesAudioFocus.release(note);
        assertEquals(1, audio.releases);
        assertSame(audio.requested, audio.released);
    }

    @Test public void denialLeavesNativeFocusAloneAndResumeCanRetry() {
        audio.result = AudioManager.AUDIOFOCUS_REQUEST_FAILED;
        assertFalse(NotesAudioFocus.request(note, listener));
        NotesAudioFocus.release(note);
        assertEquals(0, audio.releases);
        audio.result = AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        assertTrue(NotesAudioFocus.request(note, listener));
        NotesAudioFocus.release(note);
        assertTrue(NotesAudioFocus.request(note, listener));
        assertEquals(3, audio.requests);
    }
}
