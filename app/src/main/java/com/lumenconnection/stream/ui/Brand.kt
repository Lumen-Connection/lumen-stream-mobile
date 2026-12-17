package com.lumenconnection.stream.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.lumenconnection.stream.R
import com.lumenconnection.stream.ui.theme.Lumen

/** A cobra da marca. A forma é fixa, a cor é a do tema; enfeite, o leitor de tela pula. */
@Composable
fun BrandSymbol(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.ic_volumen), null, modifier, colorFilter = ColorFilter.tint(Lumen.colors.accentText))
}

@Composable
fun BrandLogo(modifier: Modifier = Modifier) {
    val name = stringResource(R.string.app_name)
    Row(
        modifier.clearAndSetSemantics { contentDescription = name },
        Arrangement.spacedBy(14.dp),
        Alignment.CenterVertically,
    ) {
        BrandSymbol(Modifier.height(40.dp))
        Image(
            painterResource(R.drawable.ic_volumen_palavra),
            null,
            Modifier.height(26.dp),
            colorFilter = ColorFilter.tint(Lumen.colors.text),
        )
    }
}
