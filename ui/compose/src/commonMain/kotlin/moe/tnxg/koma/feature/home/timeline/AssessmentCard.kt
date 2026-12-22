package moe.tnxg.koma.feature.home.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import moe.tnxg.koma.domain.calendar.formatTime
import moe.tnxg.koma.domain.model.Assessment
import moe.tnxg.koma.ui.component.text.KomaText
import moe.tnxg.koma.ui.theme.KomaTheme

@Composable
internal fun AssessmentCard(assessment: Assessment) {
    val c = KomaTheme.colors
    val shape = RoundedCornerShape(14.dp)
    val marker = c.danger
    val badgeInk = lerp(c.ink, marker, .64f)
    val shadow = c.scrim.copy(alpha = .23f)
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)
        .shadow(8.dp, shape, clip = false, ambientColor = shadow, spotColor = shadow)
        .border(1.dp, lerp(c.line, c.ink, .10f), shape).clip(shape)
        .background(Brush.verticalGradient(listOf(c.surface, lerp(c.surface, c.surface2, .45f))))) {
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            drawRect(marker.copy(alpha = .14f))
            val step = 7.dp.toPx()
            var x = -size.height
            while (x < size.width) {
                drawLine(marker, Offset(x, size.height), Offset(x + size.height, 0f), 2.dp.toPx())
                x += step
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.background(marker.copy(alpha = .13f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(5.dp).background(marker, RoundedCornerShape(1.dp)))
                    KomaText(assessment.label, size = 11, weight = FontWeight.Bold, color = badgeInk, maxLines = 2)
                }
                KomaText("${formatTime(assessment.start)}–${formatTime(assessment.end)}",
                    Modifier.padding(start = 6.dp, top = 2.dp), size = 14, weight = FontWeight.Bold)
            }
            KomaText(assessment.courseName, size = 17, weight = FontWeight.ExtraBold, lineHeight = 1.28f)
        }
        if (assessment.room != null || assessment.campus != null) {
            val rim = c.line
            val inset = Brush.verticalGradient(0f to c.scrim.copy(alpha = .08f), 1f to c.surface2)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).background(c.surface2)
                .drawWithCache {
                    onDrawBehind {
                        drawRect(inset, size = size.copy(height = 5.dp.toPx()))
                        drawLine(rim, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx())
                    }
                }) {
                assessment.room?.let { AssessmentDetail("考场", it, Modifier.weight(1.35f)) }
                if (assessment.room != null && assessment.campus != null) {
                    Box(Modifier.fillMaxHeight().width(1.dp).background(rim))
                }
                assessment.campus?.let { AssessmentDetail("校区", it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun AssessmentDetail(label: String, value: String, modifier: Modifier) {
    Column(modifier.padding(horizontal = 15.dp, vertical = 9.dp)) {
        KomaText(label, size = 11, weight = FontWeight.Medium, color = KomaTheme.colors.ink2)
        KomaText(value, size = 13, weight = FontWeight.SemiBold, lineHeight = 1.3f)
    }
}
