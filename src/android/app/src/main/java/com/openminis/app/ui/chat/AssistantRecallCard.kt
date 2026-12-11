package com.openminis.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.memory.AdvancedMemoryRecallSnapshot
import com.openminis.app.ui.theme.ChatColors

/** Transcript-only disclosure; plain text does not register with chat search or selection. */
@Composable
internal fun AssistantRecallCard(snapshot: AdvancedMemoryRecallSnapshot, modifier: Modifier = Modifier) {
    var expanded by remember(snapshot) { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    val state = stringResource(if (expanded) R.string.assistant_recall_expanded else R.string.assistant_recall_collapsed)
    val action = stringResource(if (expanded) R.string.assistant_recall_hide else R.string.assistant_recall_show)
    Column(
        modifier.padding(vertical = 3.dp)
            .clip(shape)
            .background(ChatColors.toolCapsuleBg)
            .border(0.5.dp, ChatColors.toolBorder, shape),
    ) {
        Row(
            Modifier.heightIn(min = 40.dp)
                .clickable(role = Role.Button, onClickLabel = action) { expanded = !expanded }
                .semantics { stateDescription = state }
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = ChatColors.secondaryText,
            )
            Text(
                stringResource(R.string.assistant_recall_summary, snapshot.sceneCount, snapshot.coreCount),
                color = ChatColors.secondaryText,
                fontSize = 13.sp,
            )
        }
        if (expanded) {
            Text(
                snapshot.evidence,
                modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                color = ChatColors.secondaryText,
                fontSize = 13.sp,
                lineHeight = 19.sp,
            )
        }
    }
}
