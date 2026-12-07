#!/usr/bin/env python3
"""Check the manual visual-message seen bridges in a patched 456 APK."""

import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
viewer_type = "Linstagram/features/direct/visual/internal/DirectVisualMessageViewerController;"
seen_type = "Lapp/morphe/extension/instagram/patches/dm/VisualMessageSeen;"
viewer = (root / viewer_type[1:-1]).with_suffix(".smali").read_text()
seen = (root / seen_type[1:-1]).with_suffix(".smali").read_text()
status = (root / "app/morphe/extension/instagram/settings/SettingsStatus.smali").read_text()


def method(source, name):
    matches = re.findall(r"^\.method [^\n]* " + re.escape(name)
                         + r"\([^\n]*\n.*?^\.end method", source, re.M | re.S)
    assert len(matches) == 1, (name, len(matches))
    return matches[0]


producer = method(viewer, "A0C")
assert producer.count(seen_type + "->onItemShown(") == 1
assert producer.count(seen_type + "->queueReceipt(") == 1
assert "LX/023W;->A1O(" not in producer
assert producer.index(seen_type + "->onItemShown(") < producer.index("LX/0aU6;->A0J:")
# The raw and replayable receipt tasks both reach the same intercepted handoff.
assert "new-instance v4, LX/0JLg;" in producer
assert "new-instance v4, LX/06aJ;" in producer

for name, read in {
    "composerNative": "->replyComposer:Landroid/view/View;",
    "sessionNative": "->A0Q:Lcom/instagram/common/session/UserSession;",
    "selectionNative": "->A0W:LX/0hDy;",
    "selectedModelNative": "LX/0hDy;->A00()LX/0aU6;",
    "modelIdNative": "LX/0aU6;->A0J:Ljava/lang/String;",
}.items():
    body = method(seen, name)
    assert read in body, (name, "missing native read")
    assert "return-object p0" in body

enqueue = method(seen, "enqueueNative")
assert "check-cast p0, Lcom/instagram/common/session/UserSession;" in enqueue
assert "check-cast p1, LX/09z3;" in enqueue
assert "invoke-static {p0, p1}, LX/023W;->A1O(Lcom/instagram/common/session/UserSession;LX/09z3;)V" in enqueue
assert viewer_type + "->" in method(seen, "advanceNative")
assert status.count("->markVisualMessagesSeen()V") == 1
print("456 manual visual-message seen: both receipt tasks, seven bridges and one registration")
