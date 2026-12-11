/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest;
import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.entity.DashVideoData;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.shared.Utils;

import app.morphe.extension.instagram.entity.AudioMediaInterface;
import app.morphe.extension.instagram.entity.MediaData;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadAudioOwnerTest {
    private static final class Media extends MediaData {
        private final AudioMediaInterface audio;

        Media(AudioMediaInterface audio) {
            super(new Object());
            this.audio = audio;
        }

        @Override
        public AudioMediaInterface getAudioMedia() {
            return audio;
        }
    }

    private static AudioMediaInterface audio() {
        return new AudioMediaInterface() {
            @Override
            public String getAudioUrl() {
                return "https://example.com/a.m4a";
            }

            @Override
            public String getDownloadName() {
                return "a";
            }

            @Override
            public String getAudioDashManifest() {
                return null;
            }

            @Override
            public Integer getDurationMs() {
                return null;
            }
        };
    }

    @Test
    public void aCarouselItemWithoutAudioTakesItsPostsAudio() throws Exception {
        Media post = new Media(audio());
        Media child = new Media(null);
        assertSame(post, DownloadUtils.audioOwner(post, child));
    }

    @Test
    public void anItemsOwnAudioComesFirst() throws Exception {
        Media child = new Media(audio());
        assertSame(child, DownloadUtils.audioOwner(new Media(audio()), child));
    }

    @Test
    public void anItemWhoseAudioCannotBeReadFallsBackToItsPost() throws Exception {
        Media post = new Media(audio());
        MediaData broken = new MediaData(new Object()) {
            @Override
            public AudioMediaInterface getAudioMedia() throws Exception {
                throw new NoSuchMethodException("obfuscated getter");
            }
        };
        assertSame(post, DownloadUtils.audioOwner(post, broken));
    }

    @Test
    public void aPhotoHasNoOwnAudioTrack() {
        MediaData photo = new MediaData(new Object()) {
            @Override
            public boolean isVideo() {
                return false;
            }
        };
        assertNull(DownloadUtils.dashAudioUrl(photo));
    }

    /** A Reel whose audio info cannot be read at all, though its DASH manifest carries an audio track. */
    private static final class UnreadableAudioReel extends MediaData {
        UnreadableAudioReel() {
            super(new Object());
        }

        @Override
        public AudioMediaInterface getAudioMedia() throws Exception {
            throw new NoSuchMethodException("obfuscated getter");
        }

        @Override
        public boolean isVideo() {
            return true;
        }

        @Override
        public List<DashVideoData> getDashVideos() {
            try {
                return DashVideoData.parse("<MPD><Period>"
                        + "<AdaptationSet mimeType=\"video/mp4\" codecs=\"avc1.64001f\">"
                        + "<Representation width=\"720\" height=\"1280\" bandwidth=\"1000000\">"
                        + "<BaseURL>https://example.com/video.mp4</BaseURL></Representation></AdaptationSet>"
                        + "<AdaptationSet mimeType=\"audio/mp4\" codecs=\"mp4a.40.2\">"
                        + "<Representation bandwidth=\"128000\">"
                        + "<BaseURL>https://example.com/audio.mp4</BaseURL></Representation></AdaptationSet>"
                        + "</Period></MPD>");
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }

        @Override
        public String getMediaPkId() {
            return "123";
        }

        @Override
        public UserData getUserData() {
            return new UserData(new Object()) {
                @Override
                public String getUsername() {
                    return "someone";
                }
            };
        }
    }

    @Test
    public void unreadableAudioInfoOnItemAndPostDownloadsTheVideosOwnAudioTrack() throws Exception {
        Utils.setContext(RuntimeEnvironment.getApplication());
        // Robolectric replaces the Application between tests. Drop the store cached by the previous one.
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        UnreadableAudioReel reel = new UnreadableAudioReel();

        assertNull(DownloadUtils.audioOwner(reel, reel));
        DownloadRequest request = DownloadUtils.audioRequest(reel, reel, 0, null);
        assertEquals("https://example.com/audio.mp4", request.url);
        assertTrue(request.fileName, request.fileName.endsWith(".m4a"));
    }

    @Test
    public void noAudioAnywhereGivesNone() throws Exception {
        assertNull(DownloadUtils.audioOwner(new Media(null), new Media(null)));
    }
}
