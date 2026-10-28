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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtgelt.marmaroty.data.automation.ActionConfig
import com.avtgelt.marmaroty.data.automation.ActionType
import com.avtgelt.marmaroty.data.automation.AutomationRule
import com.avtgelt.marmaroty.data.automation.ConditionConfig
import com.avtgelt.marmaroty.data.automation.LogicOperatorType
import com.avtgelt.marmaroty.data.automation.TriggerConfig
import com.avtgelt.marmaroty.data.automation.TriggerType
import com.avtgelt.marmaroty.ui.theme.AppBackground
import com.avtgelt.marmaroty.ui.theme.HaskoyFamily
import kotlinx.coroutines.launch

private enum class PickerTarget {
    TRIGGER,
    CONDITION,
    ACTION
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutomationBuilderScreen(
    initialRuleName: String,
    onBack: () -> Unit,
    onSaveRule: (AutomationRule) -> Unit
) {
    var ruleName by remember { mutableStateOf(initialRuleName) }
    var selectedTrigger by remember { mutableStateOf<TriggerType?>(null) }
    var conditions by remember { mutableStateOf<List<ConditionConfig>>(emptyList()) }
    var selectedAction by remember { mutableStateOf<ActionType?>(null) }

    var isSheetOpen by remember { mutableStateOf(false) }
    var pickerTarget by remember { mutableStateOf(PickerTarget.TRIGGER) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF141416))
                        .border(1.dp, Color(0xFF26262A), CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Geri",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = ruleName,
                    fontFamily = HaskoyFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    color = Color.White
                )

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selectedTrigger != null && selectedAction != null) Color.White else Color(0xFF242428))
                        .clickable(enabled = selectedTrigger != null && selectedAction != null) {
                            val rule = AutomationRule(
                                name = ruleName,
                                trigger = selectedTrigger?.let { TriggerConfig(type = it) },
                                conditions = conditions,
                                action = selectedAction?.let { ActionConfig(type = it) }
                            )
                            onSaveRule(rule)
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Kaydet",
                        fontFamily = HaskoyFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (selectedTrigger != null && selectedAction != null) Color(0xFF060606) else Color(0xFF71717A)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Section 1: Tetikleyici (EĞER)
                SectionHeader(title = "EĞER (TETİKLEYİCİ)")

                if (selectedTrigger == null) {
                    EmptyBlockSelector(
                        label = "+ Tetikleyici Seç",
                        onClick = {
                            pickerTarget = PickerTarget.TRIGGER
                            isSheetOpen = true
                        }
                    )
                } else {
                    SelectedTriggerCard(
                        trigger = selectedTrigger!!,
                        onRemove = { selectedTrigger = null },
                        onClick = {
                            pickerTarget = PickerTarget.TRIGGER
                            isSheetOpen = true
                        }
                    )
                }

                // Section 2: Mantıksal Koşullar (Opsiyonel)
                if (selectedTrigger != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SectionHeader(title = "VE / VEYA (KOŞULLAR)")

                    conditions.forEachIndexed { index, cond ->
                        SelectedConditionCard(
                            condition = cond,
                            onRemove = {
                                conditions = conditions.toMutableList().also { it.removeAt(index) }
                            }
                        )
                    }

                    EmptyBlockSelector(
                        label = "+ Koşul Ekle",
                        onClick = {
                            pickerTarget = PickerTarget.CONDITION
                            isSheetOpen = true
                        }
                    )
                }

                // Section 3: Eylem (YAP)
                Spacer(modifier = Modifier.height(8.dp))
                SectionHeader(title = "YAP (EYLEM)")

                if (selectedAction == null) {
                    EmptyBlockSelector(
                        label = "+ Eylem Seç",
                        onClick = {
                            pickerTarget = PickerTarget.ACTION
                            isSheetOpen = true
                        }
                    )
                } else {
                    SelectedActionCard(
                        action = selectedAction!!,
                        onRemove = { selectedAction = null },
                        onClick = {
                            pickerTarget = PickerTarget.ACTION
                            isSheetOpen = true
                        }
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Bottom Sheet for Block Selection
        if (isSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = { isSheetOpen = false },
                sheetState = sheetState,
                containerColor = AppBackground
            ) {
                AutomationBlockPickerSheet(
                    onTriggerSelected = { trigger ->
                        if (pickerTarget == PickerTarget.TRIGGER) {
                            selectedTrigger = trigger
                        } else if (pickerTarget == PickerTarget.CONDITION) {
                            conditions = conditions + ConditionConfig(
                                operator = LogicOperatorType.AND,
                                trigger = trigger
                            )
                        }
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            isSheetOpen = false
                        }
                    },
                    onLogicSelected = { logic ->
                        // Add condition operator placeholder
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            isSheetOpen = false
                        }
                    },
                    onActionSelected = { action ->
                        selectedAction = action
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            isSheetOpen = false
                        }
                    },
                    onVariableSelected = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            isSheetOpen = false
                        }
                    },
                    onClose = {
                        scope.launch { sheetState.hide() }.invokeOnCompletion {
                            isSheetOpen = false
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontFamily = HaskoyFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        color = Color(0xFF71717A),
        letterSpacing = 1.sp
    )
}

@Composable
private fun EmptyBlockSelector(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0F0F12))
            .border(1.dp, Color(0xFF26262A), RoundedCornerShape(16.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = null,
                tint = Color(0xFFA1A1AA),
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = Color(0xFFA1A1AA)
            )
        }
    }
}

@Composable
private fun SelectedTriggerCard(
    trigger: TriggerType,
    onRemove: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141416))
            .border(1.dp, Color(0xFF2A2A2E), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TriggerIcon(type = trigger)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = trigger.title,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White
            )
            Text(
                text = trigger.description,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93)
            )
        }
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Kaldır",
            tint = Color(0xFF71717A),
            modifier = Modifier
                .size(20.dp)
                .clickable { onRemove() }
        )
    }
}

@Composable
private fun SelectedConditionCard(
    condition: ConditionConfig,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141416))
            .border(1.dp, Color(0xFF2A2A2E), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TriggerIcon(type = condition.trigger)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${condition.operator.title}: ${condition.trigger.title}",
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = Color.White
            )
            Text(
                text = condition.trigger.description,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93)
            )
        }
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Kaldır",
            tint = Color(0xFF71717A),
            modifier = Modifier
                .size(20.dp)
                .clickable { onRemove() }
        )
    }
}

@Composable
private fun SelectedActionCard(
    action: ActionType,
    onRemove: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF141416))
            .border(1.dp, Color(0xFF2A2A2E), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ActionIcon(type = action)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = action.title,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White
            )
            Text(
                text = action.description,
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                color = Color(0xFF8E8E93)
            )
        }
        Icon(
            imageVector = Icons.Default.Close,
            contentDescription = "Kaldır",
            tint = Color(0xFF71717A),
            modifier = Modifier
                .size(20.dp)
                .clickable { onRemove() }
        )
    }
}
