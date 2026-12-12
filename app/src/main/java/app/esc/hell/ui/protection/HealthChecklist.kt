package app.esc.hell.ui.protection

import app.esc.hell.core.link.LockInstaller
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.esc.hell.ui.theme.SecondaryButton
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.StatusDot
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.esc.hell.core.platform.launchFix
import app.esc.hell.domain.HealthCheck
import app.esc.hell.domain.HealthFix
import app.esc.hell.domain.HealthItem
import app.esc.hell.domain.HealthStatus
import app.esc.hell.domain.ProtectionHealth
import app.esc.hell.ui.theme.EscCard
import app.esc.hell.ui.theme.EscMotion
import app.esc.hell.ui.theme.EscSpacing
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.Hairline
import app.esc.hell.ui.theme.HealthRow
import app.esc.hell.ui.theme.SectionLabel
import app.esc.hell.ui.theme.StatusTone

/**
 * The live checklist: rows that need action first (each with its fix), then everything that's
 * fine or optional. Fixes that are system screens open directly; the in-app ones (the Private DNS
 * steps and the full-lockdown sheet) go through [onInAppFix].
 */
@Composable
internal fun HealthChecklist(
    health: ProtectionHealth?,
    onInAppFix: (HealthFix) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val onFix: (HealthFix) -> Unit = { fix -> if (!context.launchFix(fix)) onInAppFix(fix) }
    // Installing esc lock reports its progress (and "tap Install again" after Android's permission
    // screen) on the row that started it.
    val lockInstall by LockInstaller.status.collectAsState()

    Column(modifier.animateContentSize(EscMotion.standardOrSnap())) {
        if (health == null) {
            EscCard {
                HealthRow(title = "Checking this phone…", tone = StatusTone.NEUTRAL, stateLabel = "Checking")
            }
            return@Column
        }
        val problems = health.problems.map { check ->
            val step = lockInstall
            if (check.fix == HealthFix.INSTALL_LOCK && step != null && step.phase != LockInstaller.Phase.DONE) check.copy(detail = step.text)
            else check
        }
        // Not gaps, but worth seeing without opening the folded list.
        val notices = health.checks.filter { it.item in NOTICE_ITEMS && !it.status.isProblem }
        val rest = health.checks.filter { !it.status.isProblem && it !in notices }
        if (problems.isNotEmpty()) {
            SectionLabel(if (problems.size == 1) "Needs attention" else "Needs attention · ${problems.size}")
            Spacer(Modifier.height(EscSpacing.s))
            ChecksCard(problems, onFix)
            Spacer(Modifier.height(EscSpacing.xl))
        }
        if (notices.isNotEmpty()) {
            SectionLabel("Good to know")
            Spacer(Modifier.height(EscSpacing.s))
            ChecksCard(notices, onFix)
            Spacer(Modifier.height(EscSpacing.xl))
        }
        if (rest.isNotEmpty()) {
            SectionLabel(if (problems.isEmpty()) "All checks" else "Working")
            Spacer(Modifier.height(EscSpacing.s))
            WorkingCard(rest, onFix)
        }
        Spacer(Modifier.height(EscSpacing.s))
        Text(
            "Checked again each time you come back to esc.",
            style = EscType.bodySmall,
            color = EscTheme.colors.inkMuted
        )
    }
}

private val NOTICE_ITEMS = setOf(HealthItem.BANKING_APPS)

@Composable
private fun ChecksCard(checks: List<HealthCheck>, onFix: (HealthFix) -> Unit) {
    EscCard(contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)) {
        checks.forEachIndexed { i, check ->
            if (i > 0) Hairline()
            CheckRow(check, onFix)
        }
    }
}

@Composable
private fun CheckRow(check: HealthCheck, onFix: (HealthFix) -> Unit) {
    val optionalUpgrade = check.item == HealthItem.FULL_LOCKDOWN && check.status == HealthStatus.OPTIONAL
    val fix = check.fix
    // At large font sizes the action moves under the text, so the text keeps the full width.
    val stacked = LocalDensity.current.fontScale > STACK_FONT_SCALE
    HealthRow(
        title = check.title,
        tone = check.status.tone(),
        detail = if (optionalUpgrade) check.detail.removePrefix("Optional upgrade. ") else check.detail,
        stateLabel = if (optionalUpgrade) "Optional upgrade" else check.status.word,
        actionLabel = fix?.label?.takeIf { !stacked },
        onAction = fix?.takeIf { !stacked }?.let { { onFix(it) } }
    )
    if (stacked && fix != null) {
        SecondaryButton(
            text = fix.label,
            compact = true,
            onClick = { onFix(fix) },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = EscSpacing.m)
        )
    }
}

/** The checks that are fine or optional, folded into one summary row until opened. */
@Composable
private fun WorkingCard(checks: List<HealthCheck>, onFix: (HealthFix) -> Unit) {
    val c = EscTheme.colors
    var open by rememberSaveable { mutableStateOf(false) }
    val ok = checks.count { it.status == HealthStatus.OK }
    val optional = checks.size - ok
    val rotation by animateFloatAsState(if (open) 180f else 0f, EscMotion.standardOrSnap(), label = "chevron")
    EscCard(
        modifier = Modifier.animateContentSize(EscMotion.standardOrSnap()),
        contentPadding = PaddingValues(horizontal = EscSpacing.card, vertical = EscSpacing.xs)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .toggleable(value = open, role = Role.Button, onValueChange = { open = it })
                .semantics(mergeDescendants = true) { stateDescription = if (open) "Expanded" else "Collapsed" }
                .padding(vertical = EscSpacing.m),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusDot(StatusTone.OK)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (ok == 1) "1 check passes" else "$ok checks pass",
                    style = EscType.titleSmall,
                    color = c.ink
                )
                Text(
                    if (optional > 0) "Plus $optional optional. ${if (open) "Hide" else "Show"} details." else "${if (open) "Hide" else "Show"} details.",
                    style = EscType.bodySmall,
                    color = c.inkMuted
                )
            }
            Icon(EscIcons.ChevronDown, contentDescription = null, tint = c.inkMuted, modifier = Modifier.rotate(rotation))
        }
        if (open) {
            checks.forEach { check ->
                Hairline()
                CheckRow(check, onFix)
            }
        } else {
            // Optional upgrades stay visible: they carry an action.
            checks.filter { it.status == HealthStatus.OPTIONAL && it.fix != null }.forEach { check ->
                Hairline()
                CheckRow(check, onFix)
            }
        }
    }
}

private const val STACK_FONT_SCALE = 1.3f
