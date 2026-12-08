package app.esc.hell.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.esc.hell.model.InstalledAppItem
import app.esc.hell.ui.theme.AppIcon
import app.esc.hell.ui.theme.EscIcons
import app.esc.hell.ui.theme.EscTheme
import app.esc.hell.ui.theme.EscType
import app.esc.hell.ui.theme.PrimaryButton

@Composable
fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val c = EscTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(CircleShape)
            .background(c.surfaceSunken)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(EscIcons.Search, null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(placeholder, style = EscType.body, color = c.inkFaint)
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = EscType.body.copy(color = c.ink),
                cursorBrush = SolidColor(c.ink),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Icon(
                EscIcons.Close, "Clear",
                tint = c.inkMuted,
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .clickable { onQueryChange("") }
            )
        }
    }
}

@Composable
fun CheckMark(checked: Boolean, modifier: Modifier = Modifier) {
    val c = EscTheme.colors
    Box(
        modifier = modifier
            .size(24.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (checked) c.invertedBg else Color.Transparent)
            .border(1.5.dp, if (checked) c.invertedBg else c.inkFaint, RoundedCornerShape(7.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) Icon(EscIcons.Check, null, tint = c.invertedText, modifier = Modifier.size(16.dp))
    }
}

fun List<InstalledAppItem>.filterByQuery(query: String): List<InstalledAppItem> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return this
    return filter { it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppPickerSheet(
    title: String,
    installedApps: List<InstalledAppItem>,
    initialSelection: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (Set<String>) -> Unit
) {
    val c = EscTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selection by remember { mutableStateOf(initialSelection) }
    var query by remember { mutableStateOf("") }
    val sorted = remember(installedApps) {
        installedApps.sortedWith(compareByDescending<InstalledAppItem> { it.packageName in initialSelection }.thenBy { it.label.lowercase() })
    }
    val shown = remember(sorted, query) { sorted.filterByQuery(query) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = c.background,
        contentColor = c.ink,
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(c.hairline)
            )
        }
    ) {
        Column(
            Modifier
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
        ) {
            Column(Modifier.padding(horizontal = 20.dp)) {
                Text(title, style = EscType.title, color = c.ink)
                Text("${selection.size} selected", style = EscType.bodySmall, color = c.inkMuted)
                Spacer(Modifier.height(14.dp))
                SearchField(query, { query = it }, "Search apps")
                Spacer(Modifier.height(8.dp))
            }
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                if (installedApps.isEmpty()) {
                    item { Text("Loading apps…", style = EscType.body, color = c.inkMuted, modifier = Modifier.padding(12.dp)) }
                }
                items(shown, key = { it.packageName }) { app ->
                    val checked = app.packageName in selection
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                selection = if (checked) selection - app.packageName else selection + app.packageName
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(app.icon, app.label, size = 38.dp, grayscale = !checked)
                        Spacer(Modifier.width(14.dp))
                        Text(app.label, style = EscType.body, color = c.ink, modifier = Modifier.weight(1f), maxLines = 1)
                        CheckMark(checked)
                    }
                }
            }
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrimaryButton(
                    text = "Done",
                    onClick = { onConfirm(selection) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}
