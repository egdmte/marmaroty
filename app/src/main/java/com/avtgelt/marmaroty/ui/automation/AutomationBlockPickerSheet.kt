package com.avtgelt.marmaroty.ui.automation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtgelt.marmaroty.data.automation.ActionType
import com.avtgelt.marmaroty.data.automation.BlockCategory
import com.avtgelt.marmaroty.data.automation.LogicOperatorType
import com.avtgelt.marmaroty.data.automation.TriggerType
import com.avtgelt.marmaroty.data.automation.VariableType
import com.avtgelt.marmaroty.ui.theme.AppBackground
import com.avtgelt.marmaroty.ui.theme.HaskoyFamily

@Composable
fun AutomationBlockPickerSheet(
    modifier: Modifier = Modifier,
    onTriggerSelected: (TriggerType) -> Unit,
    onLogicSelected: (LogicOperatorType) -> Unit,
    onActionSelected: (ActionType) -> Unit,
    onVariableSelected: (VariableType) -> Unit,
    onClose: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf(BlockCategory.TRIGGER) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(AppBackground)
            .padding(top = 16.dp)
    ) {
        // Drag handle / Close bar
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(36.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0xFF2C2C30))
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Title
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Blok Seçin",
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = Color.White
            )
            Text(
                text = "Kapat",
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = Color(0xFF8E8E93),
                modifier = Modifier
                    .clickable { onClose() }
                    .padding(8.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Category Pills (Triggers, Logic, Actions, Variables)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(BlockCategory.values()) { category ->
                val isSelected = category == selectedCategory
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (isSelected) Color.White else Color(0xFF141416))
                        .border(
                            1.dp,
                            if (isSelected) Color.White else Color(0xFF26262A),
                            RoundedCornerShape(20.dp)
                        )
                        .clickable { selectedCategory = category }
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = category.title,
                        fontFamily = HaskoyFamily,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp,
                        color = if (isSelected) Color(0xFF060606) else Color(0xFF8E8E93)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Content List according to selected category (Matching Frame 8 design)
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            when (selectedCategory) {
                BlockCategory.TRIGGER -> {
                    items(TriggerType.values()) { trigger ->
                        BlockItemRow(
                            title = trigger.title,
                            description = trigger.description,
                            icon = { TriggerIcon(type = trigger) },
                            onClick = { onTriggerSelected(trigger) }
                        )
                    }
                }
                BlockCategory.LOGIC -> {
                    items(LogicOperatorType.values()) { logic ->
                        BlockItemRow(
                            title = logic.title,
                            description = logic.description,
                            icon = { LogicOperatorIcon(type = logic) },
                            onClick = { onLogicSelected(logic) }
                        )
                    }
                }
                BlockCategory.ACTION -> {
                    items(ActionType.values()) { action ->
                        BlockItemRow(
                            title = action.title,
                            description = action.description,
                            icon = { ActionIcon(type = action) },
                            onClick = { onActionSelected(action) }
                        )
                    }
                }
                BlockCategory.VARIABLE -> {
                    items(VariableType.values()) { variable ->
                        BlockItemRow(
                            title = variable.title,
                            description = variable.description,
                            icon = { VariableIcon(type = variable) },
                            onClick = { onVariableSelected(variable) }
                        )
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

@Composable
fun BlockItemRow(
    title: String,
    description: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()

        Spacer(modifier = Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = description,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93),
                lineHeight = 16.sp
            )
        }
    }
}
