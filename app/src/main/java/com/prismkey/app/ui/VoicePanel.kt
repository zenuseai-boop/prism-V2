package com.prismkey.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Send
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.prismkey.app.engine.VoiceFx
import com.prismkey.app.engine.VoicePhase
import com.prismkey.app.engine.VoiceUi
import kotlin.math.PI
import kotlin.math.sin

private val WaveCyan = Color(0xFF4DE3FF)
private val WavePurple = Color(0xFFB08CFF)
private val WaveBlue = Color(0xFF9FC4FF)

/**
 * Replaces the keys while the mic is on: "Listening...", live waveform, ABC (back to keys),
 * big mic button (pause / resume), and the Voice Changer pill with its send arrow.
 */
@Composable
internal fun VoicePanel(
    height: Dp,
    voice: VoiceUi,
    text: Color,
    sub: Color,
    accent: Color,
    onAbc: () -> Unit,
    onToggle: () -> Unit,
    onEffect: (String) -> Unit,
    onSend: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val active = voice.phase == VoicePhase.LISTENING || voice.phase == VoicePhase.RECORDING
    val level by animateFloatAsState(voice.level, tween(110), label = "voiceLevel")
    val amp by animateFloatAsState(if (active) 0.16f + level * 0.84f else 0.06f, tween(160), label = "voiceAmp")
    val inf = rememberInfiniteTransition(label = "voiceWave")
    val phase: Float by inf.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing)),
        label = "voicePhase"
    )

    val title = voice.message ?: when (voice.phase) {
        VoicePhase.LISTENING -> "Listening..."
        VoicePhase.IDLE -> "Tap the mic to speak"
        VoicePhase.RECORDING -> "Recording  " + clock(voice.seconds) + "  ·  tap ➤ to send"
        VoicePhase.PROCESSING -> "Preparing voice message..."
    }
    val recording = voice.phase == VoicePhase.RECORDING
    val fxOn = voice.effect != "Normal"

    Box(modifier = Modifier.fillMaxWidth().height(height)) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = text,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Box(Modifier.fillMaxWidth().height(20.dp), contentAlignment = Alignment.Center) {
                if (voice.partial.isNotBlank()) {
                    Text(
                        text = voice.partial.takeLast(40),
                        color = sub,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val w = size.width
                val h = size.height
                val mid = h / 2f
                val specs = listOf(
                    Triple(WaveCyan, 1.0f, 2.0f),
                    Triple(WavePurple, 0.7f, 3.0f),
                    Triple(WaveBlue.copy(alpha = 0.6f), 0.5f, 1.4f)
                )
                specs.forEachIndexed { idx, (col, a, f) ->
                    val path = Path()
                    var x = 0f
                    var first = true
                    while (x <= w) {
                        val t = x / w
                        val env = sin(PI.toFloat() * t)
                        val y: Float = mid + sin(t * 2f * PI.toFloat() * f + phase * (1f + idx * 0.5f) + idx) *
                            (h * 0.46f) * amp * a * env * env
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        x += 6f
                    }
                    drawPath(path, col, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                }
            }
            Box(modifier = Modifier.fillMaxWidth().height(70.dp)) {
                Text(
                    text = "ABC",
                    color = text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .clip(RoundedCornerShape(percent = 50))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onAbc() }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                )

                // big mic button with a glowing ring
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(66.dp)
                        .graphicsLayer {
                            val sc = 1f + level * 0.08f
                            scaleX = sc
                            scaleY = sc
                        }
                        .clip(CircleShape)
                        .background(Brush.sweepGradient(listOf(WaveCyan, WavePurple, WaveCyan)))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onToggle() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF2A2633)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Mic,
                            contentDescription = "Mic",
                            tint = if (active) WaveCyan else Color.White,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }

                // Voice Changer pill: tap the label = presets, tap the arrow = send as voice message
                val pillShape = RoundedCornerShape(percent = 50)
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .height(44.dp)
                        .clip(pillShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(0.8.dp, if (fxOn || recording) accent else Color.White.copy(alpha = 0.30f), pillShape),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { menuOpen = !menuOpen }
                            .padding(start = 10.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = if (fxOn) accent else text,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (fxOn) voice.effect else "Voice Changer",
                            color = text,
                            fontSize = 10.5.sp,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        modifier = Modifier
                            .padding(end = 4.dp, start = 2.dp)
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (recording) accent else Color.White.copy(alpha = 0.22f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                menuOpen = false
                                onSend()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Send,
                            contentDescription = "Send voice message",
                            tint = if (recording) Color(0xFF2B2622) else Color.White,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        if (menuOpen) {
            val menuShape = RoundedCornerShape(18.dp)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 78.dp)
                    .clip(menuShape)
                    .background(Color(0xFF2B2622).copy(alpha = 0.88f))
                    .border(0.8.dp, Color.White.copy(alpha = 0.25f), menuShape)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                VoiceFx.ALL.forEach { name ->
                    val selected = voice.effect == name
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(if (selected) Color.White.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                onEffect(name)
                                menuOpen = false
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = name,
                            color = Color.White.copy(alpha = if (selected) 1f else 0.82f),
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

private fun clock(sec: Int): String = (sec / 60).toString() + ":" + (sec % 60).toString().padStart(2, '0')
