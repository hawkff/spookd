package app.spookd.patches.instagram.misc.longvideo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.classDefBy
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.replaceBody
import app.spookd.patches.instagram.utils.requirePublic

private const val PLAYBACK = "$PATCHES_DESCRIPTOR/longvideo/LongVideoPlayback;"
private const val CONTROLLER = "LX/0qdt;"
private const val PLAYER = "LX/0oAR;"
private const val VIEWER = "LX/0hq9;"

internal fun installLongVideoPlayback() {
    fun stub(name: String) = Fingerprint(definingClass = PLAYBACK, name = name).method

    // Follow the same active binding as LongformVideoPlaybackSession.position and seek.
    val position = Fingerprint(
        definingClass = "LX/11ww;", name = "A04", returnType = "J",
        filters = listOf(methodCall(smali = "$PLAYER->A05()I")),
    ).instructionMatches.single().methodReference
    val seek = Fingerprint(
        definingClass = "LX/11ww;", name = "A0C", parameters = listOf("J"),
        filters = listOf(methodCall(smali = "$PLAYER->A08(IZ)V")),
    ).instructionMatches.single().methodReference
    stub("fullPlayer").replaceBody(4, """
        check-cast p0, $VIEWER
        iget-object v0, p0, $VIEWER->A09:LX/11ww;
        iget-object v0, v0, LX/11ww;->A01:LX/0xdp;
        if-eqz v0, :none
        invoke-virtual {v0}, LX/0xdp;->A01()Z
        move-result v1
        if-eqz v1, :none
        iget-object v1, v0, LX/0xdp;->A01:LX/0d5P;
        sget-object p0, LX/0d5P;->A03:LX/0d5P;
        if-ne v1, p0, :none
        iget-object v0, v0, LX/0xdp;->A02:LX/0rJ7;
        iget-object v0, v0, LX/0rJ7;->A01:$PLAYER
        iget-object v1, v0, $PLAYER->A05:$USER_SESSION_CLASS
        if-ne v1, p1, :none
        return-object v0
        :none
        const/4 v0, 0x0
        return-object v0
    """)
    stub("playerId").replaceBody("""
        check-cast p0, $PLAYER
        iget-object p0, p0, $PLAYER->A0D:LX/06lE;
        if-eqz p0, :none
        iget-object p0, p0, LX/06lE;->A0L:Ljava/lang/String;
        return-object p0
        :none
        const/4 p0, 0x0
        return-object p0
    """)
    stub("isPlaying").replaceBody("""
        check-cast p0, $PLAYER
        iget-object p0, p0, $PLAYER->A0E:LX/0Y3X;
        if-eqz p0, :none
        iget-object p0, p0, LX/0Y3X;->A05:LX/069z;
        invoke-virtual {p0}, LX/069z;->A0q()Z
        move-result p0
        return p0
        :none
        const/4 p0, 0x0
        return p0
    """)
    stub("position").replaceBody("""
        check-cast p0, $PLAYER
        invoke-virtual {p0}, $position
        move-result p0
        return p0
    """)
    stub("duration").replaceBody("""
        check-cast p0, $PLAYER
        iget-object p0, p0, $PLAYER->A0C:LX/0nuD;
        invoke-virtual {p0}, LX/0nuD;->A01()I
        move-result p0
        return p0
    """)
    // The scrub callback records the change but does not seek the decoder itself.
    stub("seek").replaceBody(3, """
        check-cast p0, $PLAYER
        const/4 v0, 0x0
        invoke-virtual {p0, p1, v0}, $seek
        return-void
    """)

    fun state(name: String, field: String, type: String) {
        val value = classDefBy("LX/0nzo;").fields.single { it.name == field && it.type == type }
        requirePublic("$value", value.accessFlags)
        val read = if (type == "Z") "iget-boolean" else "iget"
        stub(name).replaceBody("""
            check-cast p0, $VIEWER
            iget-object p0, p0, $VIEWER->A0E:LX/0nuH;
            iget-object p0, p0, LX/0nuH;->A03:LX/1Qa4;
            invoke-interface {p0}, LX/1Qa4;->getValue()Ljava/lang/Object;
            move-result-object p0
            check-cast p0, LX/0nzo;
            $read p0, p0, $value
            return p0
        """)
    }
    state("requested", "A0A", "Z")
    state("isMuted", "A08", "Z")
    state("currentSpeed", "A00", "F")

    fun callback(name: String, method: String, vararg parameters: String) {
        val target = Fingerprint(
            definingClass = CONTROLLER, name = method, parameters = parameters.toList(), returnType = "V",
        ).method
        requirePublic("$target", target.accessFlags)
        val registers = (0..parameters.size).joinToString { "p$it" }
        stub(name).replaceBody("""
            check-cast p0, $CONTROLLER
            invoke-virtual {$registers}, $target
            return-void
        """)
    }
    callback("togglePlayback", "G25")
    callback("toggleSound", "FvG")
    callback("changeSpeed", "G2T", "F")
    callback("onScrubbed", "GII", "I", "I")
}
