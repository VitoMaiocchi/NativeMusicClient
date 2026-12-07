package ch.vitomaiocchi.navidromeclient.ui.util

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.theme.AppColors
import ch.vitomaiocchi.navidromeclient.ui.theme.AppSizes

internal val ArtShape = RoundedCornerShape(AppSizes.s)
internal val LargeArtShape = RoundedCornerShape(AppSizes.m)

@Composable
internal fun Cover(
    art: CoverArt,
    missingIcon: ImageVector,
    modifier: Modifier = Modifier,
    shape: Shape = ArtShape,
    description: String? = null,
) {
    Box(modifier.clip(shape).background(AppColors.surface), contentAlignment = Alignment.Center) {
        when (art) {
            is CoverArt.Ready -> Image(
                bitmap = remember(art.bitmap) { art.bitmap.asImageBitmap() },
                contentDescription = description,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )

            CoverArt.Missing -> Icon(
                missingIcon,
                contentDescription = null,
                tint = AppColors.secondary,
                modifier = Modifier.fillMaxSize(AppSizes.FADED),
            )

            CoverArt.Loading -> Unit
        }
    }
}

@Composable
internal fun SkeletonLine(style: TextStyle, modifier: Modifier) {
    Box(contentAlignment = Alignment.CenterStart) {
        Text(" ", style = style)
        Box(
            modifier
                .height(with(LocalDensity.current) { style.fontSize.toDp() } * AppSizes.PROMINENT)
                .clip(RoundedCornerShape(AppSizes.xs))
                .background(AppColors.surface),
        )
    }
}
