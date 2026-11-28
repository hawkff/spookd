package app.morphe.extension.instagram.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashSet;

import org.junit.Test;

public class PrefConfirmDmActionsOnTest {
    @Test
    public void theOldSwitchKeepsAskingOnlyBeforeVanishMode() {
        assertEquals(new HashSet<>(Collections.singletonList("vanish")), Pref.migratedConfirmDmActionsOn(true));
        assertTrue(Pref.migratedConfirmDmActionsOn(false).isEmpty());
    }
}
