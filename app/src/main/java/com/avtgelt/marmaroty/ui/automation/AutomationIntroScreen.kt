package com.avtgelt.marmaroty.ui.automation

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.ui.theme.AppBackground
import com.avtgelt.marmaroty.ui.theme.HaskoyFamily

@Composable
fun AutomationIntroScreen(
    onNext: (ruleName: String) -> Unit,
    onSettingsClick: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    var ruleName by remember { mutableStateOf("") }
    val defaultNameHint = "Benim ilk otomasyonum"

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
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Top Left: Avatar + Offline/Sync pill
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF161618))
                        .border(1.dp, Color(0xFF28282C), RoundedCornerShape(24.dp))
                        .clickable { onProfileClick() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.acc_plc_ns),
                        contentDescription = "Profile",
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                    )
                    Image(
                        painter = painterResource(id = R.drawable.nosync_ic),
                        contentDescription = "Sync Status",
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Top Right: Settings circular button
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF161618))
                        .border(1.dp, Color(0xFF28282C), CircleShape)
                        .clickable { onSettingsClick() },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.set_ic),
                        contentDescription = "Settings",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Main Title
            Text(
                text = "İlk otomasyonunuzu oluşturun",
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(48.dp))

            // Center Illustration (Temporary asset: ic_automation_intro_illus)
            // Replaceable with custom asset in res/drawable/ic_automation_intro_illus.png
            Image(
                painter = painterResource(id = R.drawable.ic_automation_intro_illus),
                contentDescription = "Automation Illustration",
                modifier = Modifier.size(140.dp)
            )

            Spacer(modifier = Modifier.height(36.dp))

            // Description / Subtitle
            Text(
                text = "Daha sonradan otomasyonunuzu düzenleyebilmek için bir isim girin. Otomasyonlarınızı pazarlama veya reklam amaçlı kullanmıyoruz.",
                fontFamily = HaskoyFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = Color(0xFF8E8E93),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(28.dp))

            // Rounded Input Field
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF0F0F12))
                    .border(1.dp, Color(0xFF2C2C32), RoundedCornerShape(26.dp))
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                if (ruleName.isEmpty()) {
                    Text(
                        text = defaultNameHint,
                        fontFamily = HaskoyFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        color = Color(0xFF636366),
                        textAlign = TextAlign.Center
                    )
                }
                BasicTextField(
                    value = ruleName,
                    onValueChange = { ruleName = it },
                    singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(
                        fontFamily = HaskoyFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        color = Color.White,
                        textAlign = TextAlign.Center
                    ),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            // Bottom "İleri →" Action Button
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .background(Color(0xFF2C2C2E))
                    .clickable {
                        val finalName = ruleName.ifBlank { defaultNameHint }
                        onNext(finalName)
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "İleri →",
                    fontFamily = HaskoyFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bottom Navigation Bar placeholder (4 icons matching the screenshot)
            BottomNavBarPlaceholder()

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BottomNavBarPlaceholder() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 16.dp, bottomEnd = 16.dp))
            .background(Color(0xFF141416))
            .border(
                width = 1.dp,
                color = Color(0xFF242428),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 16.dp, bottomEnd = 16.dp)
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.tools_ic_ns),
                contentDescription = "Tools",
                modifier = Modifier.size(24.dp)
            )
            Image(
                painter = painterResource(id = R.drawable.auto_ic_ns),
                contentDescription = "Automation / Cards",
                modifier = Modifier.size(24.dp)
            )
            Image(
                painter = painterResource(id = R.drawable.home_ic_s),
                contentDescription = "Home",
                modifier = Modifier.size(24.dp)
            )
            Image(
                painter = painterResource(id = R.drawable.acc_plc_ns),
                contentDescription = "Profile",
                modifier = Modifier.size(24.dp)
            )
        }
    }
}
