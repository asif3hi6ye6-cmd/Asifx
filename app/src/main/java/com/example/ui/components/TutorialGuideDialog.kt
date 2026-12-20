package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LiveTv
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.theme.EarningsGreenBright
import com.example.ui.theme.TaraGold
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtSurface
import com.example.ui.theme.YtSurfaceVariant
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary

private data class TutorialStepInfo(
    val stepTitle: String,
    val badge: String,
    val icon: ImageVector,
    val accentColor: Color,
    val headline: String,
    val englishSummary: String,
    val urduSummary: String,
    val highlights: List<Pair<String, String>>,
)

private val APP_TUTORIAL_STEPS = listOf(
    TutorialStepInfo(
        stepTitle = "Downloads Folder",
        badge = "STEP 1 OF 4",
        icon = Icons.Filled.Download,
        accentColor = EarningsGreenBright,
        headline = "Offline Downloads Folder",
        englishSummary = "Tap Downloads in the bottom bar to open all saved videos and audio files, paste any link to download fast, and watch offline anytime.",
        urduSummary = "نیچے بار میں Downloads بٹن دبائیں اور اپنی تمام ڈاؤن لوڈ کی ہوئی ویڈیوز آف لائن دیکھیں۔ یہاں کسی بھی ویڈیو کا لنک پیسٹ کر کے تیز ڈاؤن لوڈ بھی کر سکتے ہیں۔",
        highlights = listOf(
            "One-Tap Downloads" to "Open your saved videos & audio directly from the bottom bar.",
            "Paste Link to Save" to "Paste any link inside Downloads to save offline quickly.",
            "Super Lightweight" to "All old TV channel clutter removed so SnackLink runs smoothly.",
        ),
    ),
    TutorialStepInfo(
        stepTitle = "Auto Live Ads",
        badge = "STEP 2 OF 4",
        icon = Icons.Filled.AccountBalanceWallet,
        accentColor = TaraGold,
        headline = "Live Ads • Stream Keeps Playing Nonstop",
        englishSummary = "During Live TV and Live videos, non-blocking Live Ads appear below the stream so live video never pauses or stops, while regular videos show fast pre-loaded in-app ads.",
        urduSummary = "لائیو ٹی وی اور لائیو ویڈیو کے دوران اشتہارات نیچے الگ پینل میں چلتے ہیں تاکہ لائیو سٹریمنگ کبھی بند نہ ہو۔",
        highlights = listOf(
            "Nonstop Live Stream" to "Live TV & Live Video continue playing while Live Ads run.",
            "Mute Control" to "Ads start muted by default so your live audio stays clear.",
            "Creator Wallet" to "Open You -> Creator Wallet to track stats and payout methods.",
        ),
    ),
    TutorialStepInfo(
        stepTitle = "Shorts & Feed",
        badge = "STEP 3 OF 4",
        icon = Icons.Filled.PlayCircle,
        accentColor = YtRed,
        headline = "Instant Shorts & Smart Category Up Next",
        englishSummary = "Swipe through Shorts smoothly or play any video to get matching Up Next suggestions automatically — Songs stay with Songs, Movies with Movies, and Gaming with Gaming.",
        urduSummary = "شارٹس تیز اسکرول کریں اور گانے، موویز یا گیمنگ کے مطابق خودکار اگلی ویڈیو لسٹ دیکھیں۔",
        highlights = listOf(
            "Personalized Home" to "Your favorite watched categories appear higher in your Home feed.",
            "Background Audio" to "Minimize or listen in background mode while multitasking.",
            "Quick Search" to "Tap Search in the top bar to find any video or channel.",
        ),
    ),
    TutorialStepInfo(
        stepTitle = "Offline 4K Save",
        badge = "STEP 4 OF 4",
        icon = Icons.Filled.Download,
        accentColor = Color(0xFF3EA6FF),
        headline = "Download Up to 4K & Watch Without Internet",
        englishSummary = "Save videos in 4K, 1080p, 720p, or Audio-Only MP3/M4A. When mobile data or Wi-Fi is off, open saved Downloads directly to keep watching smoothly.",
        urduSummary = "کسی بھی ویڈیو لنک کو 4K، 720p یا آڈیو میں ڈاؤن لوڈ کریں اور انٹرنیٹ نہ ہونے پر بھی آف لائن دیکھیں۔",
        highlights = listOf(
            "Paste Link Anywhere" to "Tap the link icon in the top bar to download from YouTube or Reels.",
            "No-Data Mode" to "Offline banner takes you straight to your saved video & audio library.",
            "10 Concurrent Slots" to "Queue multiple downloads cleanly with pause & resume support.",
        ),
    ),
)

@Composable
fun TutorialGuideDialog(
    onDismiss: () -> Unit,
    onOpenLiveTv: (() -> Unit)? = null,
    initialStep: Int = 0,
) {
    var currentStep by remember {
        mutableIntStateOf(initialStep.coerceIn(0, APP_TUTORIAL_STEPS.lastIndex))
    }
    val step = APP_TUTORIAL_STEPS[currentStep]

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = true,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .padding(16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                color = YtBackground,
                shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, step.accentColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .testTag("tutorial_guide_dialog"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(step.accentColor.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = null,
                                    tint = step.accentColor,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            Column {
                                Text(
                                    text = "SnackLink App Tutorial",
                                    color = YtTextPrimary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "${step.badge} • ${step.stepTitle}",
                                    color = step.accentColor,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("tutorial_close_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = "Close Tutorial",
                                tint = YtTextSecondary,
                            )
                        }
                    }

                    // Step selector pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        APP_TUTORIAL_STEPS.forEachIndexed { idx, item ->
                            val selected = idx == currentStep
                            Surface(
                                color = if (selected) item.accentColor else YtSurfaceVariant,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { currentStep = idx }
                                    .testTag("tutorial_step_tab_$idx"),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = "${idx + 1}. ${item.stepTitle.substringBefore(" ")}",
                                        color = if (selected) Color.Black else YtTextPrimary,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    // Hero Card
                    Surface(
                        color = YtSurface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            step.accentColor.copy(alpha = 0.16f),
                                            YtSurface,
                                        ),
                                    ),
                                )
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(CircleShape)
                                        .background(step.accentColor.copy(alpha = 0.22f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = step.icon,
                                        contentDescription = null,
                                        tint = step.accentColor,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                                Text(
                                    text = step.headline,
                                    color = YtTextPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Text(
                                text = step.englishSummary,
                                color = YtTextPrimary,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                            )
                            Surface(
                                color = Color.Black.copy(alpha = 0.28f),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = step.urduSummary,
                                    color = step.accentColor,
                                    fontSize = 12.5.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }

                    // Key Highlights
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        step.highlights.forEach { (title, desc) ->
                            Surface(
                                color = YtSurfaceVariant.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = step.accentColor,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            color = YtTextPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = desc,
                                            color = YtTextSecondary,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    // Navigation Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (currentStep > 0) {
                            OutlinedButton(
                                onClick = { currentStep -= 1 },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("tutorial_prev_button"),
                            ) {
                                Text("Back", color = YtTextPrimary, fontWeight = FontWeight.Bold)
                            }
                        } else if (onOpenLiveTv != null) {
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onOpenLiveTv()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("tutorial_open_live_tv_button"),
                            ) {
                                Text("Open Downloads", color = EarningsGreenBright, fontWeight = FontWeight.Bold)
                            }
                        }

                        Button(
                            onClick = {
                                if (currentStep < APP_TUTORIAL_STEPS.lastIndex) {
                                    currentStep += 1
                                } else {
                                    onDismiss()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = step.accentColor,
                                contentColor = Color.Black,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("tutorial_next_done_button"),
                        ) {
                            Text(
                                text = if (currentStep < APP_TUTORIAL_STEPS.lastIndex) "Next Tip" else "OK",
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }
        }
    }
}
