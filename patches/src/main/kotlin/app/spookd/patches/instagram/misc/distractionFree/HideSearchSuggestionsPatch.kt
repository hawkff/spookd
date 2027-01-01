package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode

private const val KEYWORD_ROW = "LX/0E8T;"
private const val SEARCH_SUGGESTIONS = "$PATCHES_DESCRIPTOR/distractionFree/SearchSuggestions;"

private fun filterSuggestions(rows: Int, scratch: Int) = """
    const-class v$scratch, $KEYWORD_ROW
    invoke-static {v$rows, v$scratch}, $SEARCH_SUGGESTIONS->filter(Ljava/util/List;Ljava/lang/Class;)Ljava/util/List;
    move-result-object v$rows
""".trimIndent()

@Suppress("unused")
val hideSearchSuggestionsPatch = patch(
    name = "Hide search suggestions",
    description = "Adds an option to hide suggested searches while typing in Explore, keeping accounts and hashtags.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        // The empty query uses a separate state builder. Filter the merged rows before creating the typed state.
        val reducer = Fingerprint(
            definingClass = "LX/0C29;",
            name = "emit",
            filters = listOf(
                fieldAccess(type = KEYWORD_ROW, opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "LX/0TyJ;->A03()Z"),
                opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
                opcode(Opcode.NEW_INSTANCE, location = MatchAfterImmediately()),
                opcode(Opcode.MOVE_OBJECT, location = MatchAfterImmediately()),
                methodCall(smali = "LX/0F2u;-><init>(LX/0D8X;Ljava/util/List;ZZZZ)V"),
                string("SearchTypeaheadViewModel_reducer"),
            ),
        ).match()
        val allocation = reducer.instructionMatches[3]
        val (destination, rows) = reducer.instructionMatches[4].instruction.registersUsed
        val constructor = reducer.instructionMatches[5].instruction.registersUsed
        val scratch = allocation.instruction.registersUsed.single()
        require(scratch == constructor.first() && destination == constructor[2] && scratch != rows)
        reducer.method.addInstructionsAtControlFlowLabel(allocation.index, filterSuggestions(rows, scratch))

        // The older adapter submits the empty-query list and returns before this final typed update.
        val adapter = Fingerprint(
            definingClass = "LX/0E4R;",
            parameters = emptyList(),
            returnType = "V",
            filters = listOf(
                string("bootstrap"),
                fieldAccess(definingClass = KEYWORD_ROW, type = "LX/0D7R;", opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "LX/02Rs;->A01(Ljava/util/List;)V"),
                fieldAccess(definingClass = "this", type = "LX/02VL;", opcode = Opcode.IGET_OBJECT,
                    location = MatchAfterImmediately()),
            ),
        ).match()
        val submit = adapter.instructionMatches[2]
        val temp = adapter.instructionMatches.last().instruction.registersUsed.first()
        val arguments = submit.instruction.registersUsed
        require(temp !in arguments)
        adapter.method.addInstructionsAtControlFlowLabel(submit.index, filterSuggestions(arguments.last(), temp))
        enableSettings("hideSearchSuggestions")
    }
}
