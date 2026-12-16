package app.esc.hell.ui.setup

import app.esc.hell.model.FriendChannel
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import app.esc.hell.model.EscUiState

/** The wizard's steps, in order. [label] is the short name shown as "Step n of m · Label". */
internal enum class SetupStep(val label: String) {
    WELCOME("Welcome"),
    WHY("Your why"),
    PLEDGE("Pledge"),
    CHECKLIST("Permissions"),
    DNS("DNS filter"),
    LOCKS("Extra locks"),
    CODE("Friend code"),
    LOCKDOWN("Full lockdown"),
    CONFIRM("Confirm"),
    TEST_DRIVE("Test drive"),
    DONE("Done");

    /** Protection is already on once the wizard is here: there is no going back to earlier steps. */
    val afterActivation: Boolean get() = ordinal > CONFIRM.ordinal

    companion object {
        val COUNT = entries.size
        fun at(index: Int): SetupStep = entries[index.coerceIn(0, entries.lastIndex)]
    }
}

/** How the pledge is given. Typing is the accessible alternative to drawing. */
internal enum class PledgeMode { SIGN, TYPE }

/**
 * Everything the wizard holds before it is saved, kept across configuration changes and process
 * death. Signature strokes are not kept (only whether the pledge was made); the friend code lives
 * in the repository, not here.
 */
@Stable
internal class SetupDraft(
    step: Int,
    why: String,
    reasons: List<String>,
    phone: String,
    pledged: Boolean = false,
    pledgeMode: PledgeMode = PledgeMode.SIGN,
    typedPledge: String = "",
    readback: String = "",
    oneTimeCodes: List<String> = emptyList(),
    activated: Boolean = false,
    testBaseline: Int = -1,
    notificationAsked: Boolean = false,
    channel: FriendChannel = FriendChannel.WHATSAPP
) {
    var stepIndex by mutableIntStateOf(step)
    val step: SetupStep get() = SetupStep.at(stepIndex)

    var why by mutableStateOf(why)
    var reasons by mutableStateOf(reasons)
    var phone by mutableStateOf(phone)
    /** How esc sends the friend messages. */
    var channel by mutableStateOf(channel)
    var pledged by mutableStateOf(pledged)
    var pledgeMode by mutableStateOf(pledgeMode)
    var typedPledge by mutableStateOf(typedPledge)
    var readback by mutableStateOf(readback)
    var oneTimeCodes by mutableStateOf(oneTimeCodes)

    /** Protection was turned on by this run of the wizard (so the shell must not skip it). */
    var activated by mutableStateOf(activated)

    /** Pages closed plus attempts stopped when the test drive started, or -1 before it. */
    var testBaseline by mutableIntStateOf(testBaseline)

    /** The notification permission prompt was shown once; later taps open Settings instead. */
    var notificationAsked by mutableStateOf(notificationAsked)

    companion object {
        /**
         * A first-time user starts at Welcome. Someone who already went through the intro (they
         * came from Home) starts where the work is: their why if it is empty, else the checklist.
         */
        fun initial(state: EscUiState): SetupDraft {
            val p = state.protection
            val start = when {
                !state.onboardingDone -> SetupStep.WELCOME
                p.whyNote.isBlank() -> SetupStep.WHY
                else -> SetupStep.CHECKLIST
            }
            return SetupDraft(
                step = start.ordinal, why = p.whyNote, reasons = p.reasons, phone = p.friendPhone,
                channel = p.friendChannel ?: FriendChannel.WHATSAPP
            )
        }

        val Saver: Saver<SetupDraft, Any> = listSaver(
            save = {
                listOf(
                    it.stepIndex, it.why, ArrayList(it.reasons), it.phone, it.pledged, it.pledgeMode.name,
                    it.typedPledge, it.readback, ArrayList(it.oneTimeCodes), it.activated, it.testBaseline,
                    it.notificationAsked, it.channel.name
                )
            },
            restore = {
                @Suppress("UNCHECKED_CAST")
                SetupDraft(
                    step = it[0] as Int,
                    why = it[1] as String,
                    reasons = it[2] as List<String>,
                    phone = it[3] as String,
                    pledged = it[4] as Boolean,
                    pledgeMode = PledgeMode.valueOf(it[5] as String),
                    typedPledge = it[6] as String,
                    readback = it[7] as String,
                    oneTimeCodes = it[8] as List<String>,
                    activated = it[9] as Boolean,
                    testBaseline = it[10] as Int,
                    notificationAsked = it[11] as Boolean,
                    channel = FriendChannel.fromName(it.getOrNull(12) as? String) ?: FriendChannel.WHATSAPP
                )
            }
        )
    }
}
