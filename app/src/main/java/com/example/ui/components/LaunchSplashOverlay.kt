package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.YtBackground
import com.example.ui.theme.YtRed
import com.example.ui.theme.YtTextPrimary
import com.example.ui.theme.YtTextSecondary
import kotlinx.coroutines.launch

private val SPLASH_ATMOSPHERE_GLOW = Brush.radialGradient(
    colors = listOf(
        Color(0x38FF0033),
        Color(0x1800E5FF),
        Color.Transparent,
    )
)

@Composable
fun LaunchSplashOverlay(
    visible: Boolean,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        exit = fadeOut(animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)),
        modifier = modifier.fillMaxSize(),
    ) {
        val logoScale = remember { Animatable(0.84f) }
        val logoAlpha = remember { Animatable(0f) }

        LaunchedEffect(Unit) {
            launch {
                logoAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
                )
            }
            launch {
                logoScale.animateTo(
                    targetValue = 1f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessLow,
                    ),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(YtBackground)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Main).changes.forEach { it.consume() }
                        }
                    }
                }
                .testTag("launch_splash_overlay"),
        ) {
            // Subtle ambient radial glow matching YouTube / TikTok dark launch stage
            Box(
                modifier = Modifier
                    .size(340.dp)
                    .align(Alignment.Center)
                    .background(SPLASH_ATMOSPHERE_GLOW),
            )

            // Large centered hero emblem photo
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 32.dp)
                    .graphicsLayer {
                        scaleX = logoScale.value
                        scaleY = logoScale.value
                        alpha = logoAlpha.value
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_splash_hero),
                    contentDescription = "StreamTube Launch Emblem",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(236.dp)
                        .clip(RoundedCornerShape(48.dp)),
                )
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = "StreamTube",
                    color = YtTextPrimary,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                )
            }

            // Clean bottom brand signature like YouTube / TikTok
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 30.dp)
                    .graphicsLayer { alpha = logoAlpha.value },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 36.dp, height = 3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(YtRed),
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "HD Videos • Shorts • All Social Downloads",
                    color = YtTextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.3.sp,
                )
            }
        }
    }
}
