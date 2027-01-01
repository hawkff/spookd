package app.morphe.extension.instagram.patches.audio;

import android.media.AudioFocusRequest;
import android.media.AudioManager;

import java.util.WeakHashMap;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public final class NotesAudioFocus {
    // Only the two note viewers register players. A null value means no outstanding request.
    private static final WeakHashMap<Object, AudioFocusRequest> players = new WeakHashMap<>();

    private NotesAudioFocus() {
    }

    public static synchronized void register(Object player) {
        players.putIfAbsent(player, null);
    }

    public static synchronized boolean deferFocus(Object player) {
        return players.containsKey(player) && SafeHook.decide("Reading music note audio setting failed", false,
                () -> SettingsStatus.notesPauseOtherAudio && Pref.on(Settings.NOTES_PAUSE_OTHER_AUDIO));
    }

    // Reuse the player's loss listener so Instagram still pauses for calls and other apps.
    public static synchronized boolean request(Object player, AudioManager.OnAudioFocusChangeListener listener) {
        if (!deferFocus(player)) return false;
        if (players.get(player) != null) return true;
        try {
            AudioFocusRequest request = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setOnAudioFocusChangeListener(listener)
                    .build();
            AudioManager audio = Utils.getContext().getSystemService(AudioManager.class);
            if (audio.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false;
            players.put(player, request);
            return true;
        } catch (Throwable t) {
            SafeHook.logFailure("Requesting music note audio focus failed", t);
            return false;
        }
    }

    public static synchronized void release(Object player) {
        AudioFocusRequest request = players.get(player);
        if (request == null) return;
        try {
            Utils.getContext().getSystemService(AudioManager.class).abandonAudioFocusRequest(request);
        } catch (Throwable t) {
            SafeHook.logFailure("Releasing music note audio focus failed", t);
        } finally {
            players.put(player, null);
        }
    }
}
