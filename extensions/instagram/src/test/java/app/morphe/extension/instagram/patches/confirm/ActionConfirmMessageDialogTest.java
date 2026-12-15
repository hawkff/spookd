package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.Set;

import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        CapturedAccountActionTestSupport.CurrentActivity.class,
        CapturedAccountActionTestSupport.PlatformDialogStyle.class,
        CapturedAccountActionTestSupport.Strings.class,
        ActionConfirmMessageDialogTest.MessagePreference.class})
public class ActionConfirmMessageDialogTest extends CapturedAccountActionTestSupport {
    @Implements(value = Pref.class, isInAndroidSdk = false)
    public static class MessagePreference {
        @Implementation protected static Set<String> confirmDmActionsOn() {
            return Set.of(ActionConfirm.MESSAGE);
        }
    }

    static final class Composer {
        String text = "first";
        final ActionConfirmChatSendTest.Input input = () -> text;
        int sends;

        boolean send(boolean edit) {
            if (ActionConfirm.allowMessageSend(this, edit, "input", "text", "send")) sends++;
            return true;
        }
    }

    @Test
    public void approvalCallsTheSameInstanceOnlyForTheOriginalMessage() {
        Composer composer = new Composer();
        assertTrue(composer.send(false));
        assertEquals(0, composer.sends);
        approve();
        assertEquals(1, composer.sends);

        composer.send(false);
        composer.text = "second";
        approve();
        assertEquals(1, composer.sends);

        composer.send(false);
        cancel();
        assertEquals(1, composer.sends);
    }
}
