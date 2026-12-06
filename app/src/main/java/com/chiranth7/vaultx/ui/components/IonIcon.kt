package com.chiranth7.vaultx.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import com.chiranth7.vaultx.R
import com.chiranth7.vaultx.ui.IoniconsMap

private val IoniconsFontFamily = FontFamily(Font(R.font.ionicons))

@Composable
fun IonIcon(
    name: String,
    size: Dp,
    color: Color,
    modifier: Modifier = Modifier,
    contentDescription: String? = null
) {
    val fontSizeSp = with(LocalDensity.current) { size.toSp() }
    val glyph = IoniconsMap.glyph(name)
    Box(
        modifier = modifier
            .size(size)
            .then(
                if (contentDescription != null) {
                    Modifier.semantics { this.contentDescription = contentDescription }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = glyph,
            color = color,
            fontFamily = IoniconsFontFamily,
            fontSize = fontSizeSp,
            lineHeight = fontSizeSp * 1.2f,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                platformStyle = PlatformTextStyle(includeFontPadding = false)
            ),
            modifier = Modifier
                .wrapContentSize(unbounded = true)
                .clearAndSetSemantics {}
        )
    }
}
