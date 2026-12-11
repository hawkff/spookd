/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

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

    @Test
    public void noAudioAnywhereGivesNone() throws Exception {
        assertNull(DownloadUtils.audioOwner(new Media(null), new Media(null)));
    }
}
