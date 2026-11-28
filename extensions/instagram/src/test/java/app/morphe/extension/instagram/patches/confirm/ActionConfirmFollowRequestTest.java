package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ActionConfirmFollowRequestTest {
    @Test
    public void onlyAcceptAndDeleteInTheRequestsListAreAsked() {
        assertEquals(ActionConfirm.FOLLOW_REQUEST, ActionConfirm.followRequestAction(10, 10, 20));
        assertEquals(ActionConfirm.FOLLOW_REQUEST_DELETE, ActionConfirm.followRequestAction(20, 10, 20));
        assertNull(ActionConfirm.followRequestAction(30, 10, 20));
    }
}
