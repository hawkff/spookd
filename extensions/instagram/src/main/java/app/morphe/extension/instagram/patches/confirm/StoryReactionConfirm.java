package app.morphe.extension.instagram.patches.confirm;

import java.util.Arrays;

public final class StoryReactionConfirm {
    private StoryReactionConfirm() {}

    public static boolean allow(Object[] refs, Class<?> owner, String name) {
        Boolean replay = ActionConfirm.replayVerdict(refs[0], Arrays.asList(refs[5], refs[4]));
        if (replay == null) return ActionConfirm.allowStoryReaction(refs, owner, name);
        if (!replay) return false;

        // The replay carries the original arguments even if the viewer moved on during the prompt.
        Object current = currentItemNative(refs[0]);
        return Boolean.TRUE.equals(ActionConfirm.replayVerdict(refs[0], Arrays.asList(refs[5], current)));
    }

    public static Object currentItemNative(Object handler) {
        return null;
    }
}
