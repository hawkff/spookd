/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ChatMenuEntryTest {
    private enum Button { DELETE, DETAILS, REPLAY }

    private final ChatMenuEntry entry = new ChatMenuEntry();

    @Test
    public void theEntryBorrowsAButtonTheMenuLacksWithoutChangingInstagramsList() {
        List<Button> buttons = Collections.unmodifiableList(Arrays.asList(Button.DELETE, Button.DETAILS));

        assertEquals(Arrays.asList(Button.DELETE, Button.DETAILS, Button.REPLAY),
                entry.addTo(buttons, true, "DETAILS", "REPLAY"));

        assertTrue(entry.adds());
        assertTrue(entry.owns(Button.REPLAY));
        assertFalse(entry.owns(Button.DETAILS));
    }

    @Test
    public void aMenuWithNoFreeButtonGetsNoEntry() {
        List<Button> buttons = Arrays.asList(Button.values());

        assertSame(buttons, entry.addTo(buttons, true, "DETAILS", "REPLAY"));
        assertFalse(entry.owns(Button.REPLAY));
    }

    @Test
    public void theNextMenuDoesNotInheritTheEntry() {
        entry.addTo(Collections.singletonList(Button.DELETE), false, "DETAILS");
        assertFalse(entry.adds());

        entry.reset();

        assertFalse(entry.owns(Button.DETAILS));
        String[] labels = {"Details"};
        assertSame(labels, entry.label(Collections.singletonList(Button.DETAILS), labels, "add", "remove"));
        assertEquals("Details", labels[0]);
    }
}
