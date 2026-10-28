package com.avtgelt.marmaroty.ui.automation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmAdd
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.CompareArrows
import androidx.compose.material.icons.filled.DirectionsTransit
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.NotInterested
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtgelt.marmaroty.data.automation.ActionType
import com.avtgelt.marmaroty.data.automation.LogicOperatorType
import com.avtgelt.marmaroty.data.automation.TriggerType
import com.avtgelt.marmaroty.data.automation.VariableType
import com.avtgelt.marmaroty.ui.theme.HaskoyFamily

@Composable
fun CircularIconContainer(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(0xFF141416))
            .border(1.dp, Color(0xFF26262A), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
fun TriggerIcon(type: TriggerType, modifier: Modifier = Modifier) {
    val icon: ImageVector = when (type) {
        TriggerType.AT_STATION,
        TriggerType.EVERY_N_STATIONS,
        TriggerType.ON_EXIT,
        TriggerType.ON_BOARDING -> Icons.Default.DirectionsTransit
        TriggerType.DISTANCE_TO_DESTINATION -> Icons.Default.NearMe
        TriggerType.CITY_CHANGE -> Icons.Default.LocationOff
        TriggerType.WRONG_DIRECTION -> Icons.Default.TurnLeft
        TriggerType.IMMOBILE_SECONDS -> Icons.Default.HourglassEmpty
        TriggerType.SPECIFIC_TIME_IN_JOURNEY -> Icons.Default.AccessTime
        TriggerType.SPEED_ABOVE -> Icons.Default.Speed
    }
    CircularIconContainer(modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = type.title,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun LogicOperatorIcon(type: LogicOperatorType, modifier: Modifier = Modifier) {
    CircularIconContainer(modifier = modifier) {
        when (type) {
            LogicOperatorType.OR -> Icon(
                imageVector = Icons.Default.Code,
                contentDescription = type.title,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            LogicOperatorType.AND -> Icon(
                imageVector = Icons.Default.CompareArrows,
                contentDescription = type.title,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            LogicOperatorType.NOT -> Icon(
                imageVector = Icons.Default.NotInterested,
                contentDescription = type.title,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun ActionIcon(type: ActionType, modifier: Modifier = Modifier) {
    val icon: ImageVector = when (type) {
        ActionType.MANAGE_SCREEN -> Icons.Default.TouchApp
        ActionType.CALL_NUMBER -> Icons.Default.Call
        ActionType.EDIT_CALENDAR -> Icons.Default.CalendarToday
        ActionType.TTS_SPEAK -> Icons.Default.RecordVoiceOver
        ActionType.EARLY_ALARM_STOP -> Icons.Default.Alarm
        ActionType.EXTRA_ALARM_CONTINUE -> Icons.Default.AlarmAdd
        ActionType.HTTP_WEBHOOK -> Icons.Default.Code
        ActionType.START_STOPWATCH -> Icons.Default.Timer
        ActionType.START_TIMER -> Icons.Default.WatchLater
    }
    CircularIconContainer(modifier = modifier) {
        Icon(
            imageVector = icon,
            contentDescription = type.title,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun VariableIcon(type: VariableType, modifier: Modifier = Modifier) {
    CircularIconContainer(modifier = modifier) {
        Icon(
            imageVector = Icons.Default.DirectionsTransit,
            contentDescription = type.title,
            tint = Color.White,
            modifier = Modifier.size(20.dp)
        )
    }
}
