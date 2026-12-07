#!/usr/bin/env python3
"""Check the displayed-item capture bridge and frozen viewer session in a patched 456 APK."""

import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
callback_type = "LX/0TTC;"
item_type = "LX/02Lq;"
viewer_type = "Lcom/instagram/quicksnap/viewer/viewmodel/QuickSnapConsumptionViewModel;"
hook_type = "Lapp/morphe/extension/instagram/patches/instants/InstantsDownloadHook;"
session_type = "Lcom/instagram/common/session/UserSession;"
bridge_name = "spookdRetainDisplayedInstant"


def read(descriptor):
    return (root / descriptor[1:-1]).with_suffix(".smali").read_text()


def method(source, name, signature=None):
    matches = re.findall(r"^\.method [^\n]* " + re.escape(name)
                         + (re.escape(signature) if signature else r"\([^\n]*")
                         + r"\n.*?^\.end method", source, re.M | re.S)
    assert len(matches) == 1, (name, len(matches))
    return matches[0]


def label_position(source, label):
    matches = list(re.finditer(r"^[ \t]*" + re.escape(label) + r"[ \t]*$", source, re.M))
    assert len(matches) == 1, (label, "expected one standalone label definition")
    return matches[0].start()


callback = read(callback_type)
assert "onMediaShowingChange(Ljava/lang/String;Z)V" in callback
invoke = method(callback, "invoke", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")
bridge_call = (f"invoke-static {{v1, v5}}, {callback_type}->{bridge_name}"
               f"({item_type}{viewer_type})V")
assert invoke.count(bridge_call) == 1
assert ".locals 20" in invoke or ".registers 23" in invoke
position = invoke.index(bridge_call)
# The exact-ID success edge, before the unrelated Integer timing filter; the mismatch still loops.
edge = re.search(r"invoke-virtual \{v12, v0\}, Ljava/lang/String;->equals\(Ljava/lang/Object;\)Z\s+"
                 r"move-result v0\s+if-eqz v0, (:\w+)\s+" + re.escape(bridge_call)
                 + r"\s+iget-object v0, v1, LX/02Lq;->\w+:Ljava/lang/Integer;\s+"
                   r"if-nez v0, \1", invoke)
assert edge, "capture is not the exact-ID success edge"
loop = edge.group(1)
assert label_position(invoke, loop) < edge.start()
gate = list(re.finditer(r"^[ \t]*if-eqz v4, (:\w+)[ \t]*$", invoke[:position], re.M))[-1]
assert label_position(invoke, gate.group(1)) > position
assert hook_type + "->onInstantDisplayed" not in invoke  # No caller scratch-register writes.

bridge = method(callback, bridge_name)
assert ".locals 3" in bridge or ".registers 5" in bridge
expected = [
    "iget-object v0, p0, LX/02Lq;->A02:Lcom/instagram/feed/media/Media;",
    "iget-object v1, p0, LX/02Lq;->A08:Lcom/instagram/user/model/User;",
    f"iget-object v2, p1, {viewer_type}->A0V:{session_type}",
    f"invoke-static {{v0, v1, v2}}, {hook_type}->onInstantDisplayed(Ljava/lang/Object;Ljava/lang/Object;{session_type})V",
    "return-void",
]
body = [line.strip() for line in bridge.splitlines()
        if line.strip() and not line.strip().startswith((".", ":", "#"))]
assert body == expected, body
assert f".field public final A0V:{session_type}" in read(viewer_type)
item = read(item_type)
assert "spookdRetainDisplayedInstant" not in item
assert "->onInstantDisplayed(" not in item and "->noteInstantMedia(" not in item
hook = read(hook_type)
assert "QuickSnapApi" not in hook and "InstantsSeen;->" not in hook and "VaultViewer;->" not in hook
entry = method(hook, "onInstantDisplayed")
assert session_type + "->getUserId()Ljava/lang/String;" in entry
assert "GalleryStore;->captureEpoch()J" in entry
status = read("Lapp/morphe/extension/instagram/settings/SettingsStatus;")
assert status.count("->instantsDownload()V") == 1
print("456 Instants: one showing/exact-ID edge, isolated five-instruction bridge, frozen viewer session; no constructor or receipt capture")
