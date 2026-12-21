/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import app.morphe.extension.instagram.db.SpookdMessageDb;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class SaveDeletedMessagesTest {
    private SpookdMessageDb db;

    @Before
    public void openDatabase() {
        db = SpookdMessageDb.getInstance(RuntimeEnvironment.getApplication());
    }

    @After
    public void closeDatabase() {
        db.close();
        ReflectionHelpers.setStaticField(SpookdMessageDb.class, "instance", null);
    }

    @Test
    public void excludesOwnMessages() {
        assertFalse(SavedMessagesHook.shouldCaptureReceived(true, null, "me"));
        assertFalse(SavedMessagesHook.shouldCaptureReceived(false, "me", "me"));
        assertTrue(SavedMessagesHook.shouldCaptureReceived(false, "sender", "me"));
        assertFalse(SavedMessagesHook.shouldCaptureStored("me", "me"));
        assertTrue(SavedMessagesHook.shouldCaptureStored("sender", "me"));
    }

    @Test
    public void mergesTwoCapturesWithoutLosingDeletion() {
        String imageUrl = "https://example.invalid/image.jpg";
        String local = db.upsertMessage(null, "client", "thread", "42", null,
                "Photo", "unknown", 100L);
        String remote = db.upsertMessage("123", null, null, "42", "sender",
                imageUrl, "media", 101L);
        assertNotNull(local);
        assertNotEquals(local, remote);
        assertTrue(db.getDeletedMessages().isEmpty());
        assertTrue(db.markDeleted(remote));

        String merged = db.resolveAndMergeMessageId("123", "client");
        assertNotNull(merged);
        db.close();
        assertEquals(merged, db.resolveAndMergeMessageId("123", null));
        assertEquals(merged, db.resolveAndMergeMessageId(null, "client"));
        // Rows: [messageId, threadId, senderUsername, content, messageType, timestamp, senderId, rowId].
        List<String[]> history = db.getDeletedMessages();
        assertEquals(1, history.size());
        String[] message = history.get(0);
        assertEquals(merged, message[0]);
        assertEquals("thread", message[1]);
        assertEquals("42", message[6]);
        assertEquals("sender", message[2]);
        assertEquals("media", message[4]);
        assertEquals(imageUrl, message[3]);
        assertFalse(db.markDeleted(merged));
    }

    @Test
    public void deletingSelectionKeepsOtherMessages() {
        String selected = db.upsertMessage("123", null, "first", "42", "sender",
                "Hello", "text", 100L);
        String other = db.upsertMessage("456", null, "second", "42", "sender",
                "Hello", "text", 101L);
        assertTrue(db.markDeleted(selected));
        assertTrue(db.markDeleted(other));

        db.deleteSaved(List.of(selected));
        db.close();
        assertNull(db.resolveAndMergeMessageId("123", null));
        List<String[]> history = db.getDeletedMessages();
        assertEquals(1, history.size());
        assertEquals(other, history.get(0)[0]);
        assertEquals("second", history.get(0)[1]);
        assertEquals("Hello", history.get(0)[3]);
    }
}
