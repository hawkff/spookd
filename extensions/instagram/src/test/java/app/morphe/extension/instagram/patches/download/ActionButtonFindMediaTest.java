/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.instagram.feed.media.Media;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class ActionButtonFindMediaTest {
    private static final String MEDIA_CLASS = Media.class.getName();

    static class Wrapper {
        Object other = "text";
        Media media;
    }

    static class Message {
        Deep deep = new Deep();
        Wrapper wrapper = new Wrapper();
    }

    static class Deep {
        Wrapper inner = new Wrapper();
    }

    @Test
    public void findsTheNearestMediaWithinTheDepth() {
        Message message = new Message();
        Media near = new Media();
        Media far = new Media();
        message.wrapper.media = near;
        message.deep.inner.media = far;

        assertNull(ActionButton.findMedia(near, 0, Wrapper.class.getName()));
        assertSame(near, ActionButton.findMedia(near, 0, MEDIA_CLASS));
        assertNull(ActionButton.findMedia(message, 1, MEDIA_CLASS));
        assertSame(near, nearest(message));
        message.wrapper.media = null;
        assertSame(far, nearest(message));
        assertNull(ActionButton.findMedia(message, 2, MEDIA_CLASS));
    }

    private static Object nearest(Object source) {
        Object media = null;
        for (int depth = 0; media == null && depth <= 3; depth++) media = ActionButton.findMedia(source, depth, MEDIA_CLASS);
        return media;
    }
}
