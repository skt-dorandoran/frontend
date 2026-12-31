package org.duckdns.dorandoran.callaiassistant.ui.screens

import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativePaint
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.duckdns.dorandoran.callaiassistant.ui.theme.LocalAppColors
import org.duckdns.dorandoran.callaiassistant.R
import org.duckdns.dorandoran.callaiassistant.ui.theme.CallaiassistantTheme
import org.duckdns.dorandoran.callaiassistant.util.formatPhoneNumberByRule

@Composable
fun IncomingCallScreen(
    modifier: Modifier = Modifier,
    callerName: String = "상대방",
    callerNumber: String = "",
    onAccept: () -> Unit,
    onReject: () -> Unit
) {
    val colors = LocalAppColors.current
    val backgroundColor = colors.callBackground
    val primaryTextColor = colors.textStrong
    val subtitleColor = colors.textIncoming
    val phoneNumberColor = colors.textMuted
    val rejectColor = Color(0xFFEF3D3D)
    val acceptColor = colors.accept
    // 이름이 두 줄이 되면 기본 줄 높이로는 글자가 겹친다.
    var isNameWrapped by remember(callerName) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .navigationBarsPadding()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .fillMaxWidth()
                .padding(top = 83.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "T.mate 수신 중",
                color = subtitleColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = formatIncomingDisplay(callerName),
                color = primaryTextColor,
                fontSize = 30.sp,
                lineHeight = if (isNameWrapped) 38.sp else TextUnit.Unspecified,
                onTextLayout = { if (it.lineCount > 1) isNameWrapped = true },
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            if (callerNumber.isNotBlank()) {
                Spacer(modifier = Modifier.height(9.dp))

                Text(
                    text = formatIncomingDisplay(callerNumber),
                    color = phoneNumberColor,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center
                )
            }
        }

        Row(
            modifier = Modifier
                .width(296.dp)
                .padding(bottom = 32.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(73.dp)
                        .incomingButtonShadow()
                        .clip(CircleShape)
                        .background(rejectColor)
                        .clickable(onClick = onReject),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_call_end_solar),
                        contentDescription = "거절",
                        modifier = Modifier.fillMaxSize(0.7f),
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(11.dp))
                Text(
                    text = "거절",
                    color = primaryTextColor,
                    fontSize = 12.sp
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(73.dp)
                        .incomingButtonShadow()
                        .clip(CircleShape)
                        .background(acceptColor)
                        .clickable(onClick = onAccept),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_call_accept_solar),
                        contentDescription = "응답",
                        modifier = Modifier.fillMaxSize(0.56f),
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.height(11.dp))
                Text(
                    text = "응답",
                    color = primaryTextColor,
                    fontSize = 12.sp
                )
            }
        }
    }
}

private fun Modifier.incomingButtonShadow() = this.drawBehind {
    val shadowColor = Color(0x4D959DA5).toArgb()
    val transparentColor = Color.Transparent.toArgb()

    drawIntoCanvas { canvas ->
        val paint = Paint()
        val frameworkPaint = paint.nativePaint
        frameworkPaint.color = transparentColor
        frameworkPaint.setShadowLayer(
            24.dp.toPx(),
            0.dp.toPx(),
            8.dp.toPx(),
            shadowColor
        )
        canvas.drawCircle(
            center = center,
            radius = size.minDimension / 2f,
            paint = paint
        )
    }
}

private fun formatIncomingDisplay(raw: String): String {
    return formatPhoneNumberByRule(raw)
}

@Preview(showBackground = true)
@Composable
fun IncomingCallScreenPreview() {
    CallaiassistantTheme {
        IncomingCallScreen(
            callerName = "보라매 병원",
            callerNumber = "02-1233-2342",
            onAccept = {},
            onReject = {}
        )
    }
}
