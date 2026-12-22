package org.videolan.television.ui.compose.composable.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import org.videolan.television.R

@Composable
internal fun CineVaultMark(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.cinevault_mark), contentDescription = null, modifier = modifier)
}
