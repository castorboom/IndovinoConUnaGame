package it.indovinoconuna.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import it.indovinoconuna.app.R
import it.indovinoconuna.app.core.net.thumb
import it.indovinoconuna.app.core.text.stableHash

@Composable
fun GameLogo(modifier: Modifier = Modifier) {
    val window = LocalWindow.current
    Image(
        painterResource(R.drawable.logo_white),
        contentDescription = "L'Indovino con Una!",
        modifier.widthIn(max = if (window.isTv) 440.dp else if (window.compact) 170.dp else 256.dp).aspectRatio(900f / 340f),
    )
}

/** Misure delle copertine da chiedere a iTunes: poche e fisse, così la cache le ritrova. */
private val COVER_SIZES = listOf(100, 200, 300, 400, 600)

internal fun coverPixels(wanted: Int): Int = COVER_SIZES.firstOrNull { it >= wanted } ?: COVER_SIZES.last()

/** Copertina quadrata, decodificata alla misura mostrata. Senza immagine resta la nota. Gli angoli li taglia chi la usa. */
@Composable
fun CoverImage(url: String?, size: Dp, modifier: Modifier = Modifier) {
    val colors = Ind.colors
    val pixels = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.size(size).background(colors.acquaSoft).clipToBounds(), contentAlignment = Alignment.Center) {
        if (!loaded) IndIcon(IndIcons.Note, tint = colors.acqua, size = size * .4f)
        if (url != null) {
            val context = LocalContext.current
            val request = remember(url, pixels) {
                ImageRequest.Builder(context).data(thumb(url, coverPixels(pixels))).size(pixels).build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { loaded = true },
                contentScale = ContentScale.Crop,
            )
        }
    }
}

/** I glifi sono immagini dell'app: alcune emoji mancano sui sistemi vecchi. Nella stanza viaggia sempre l'emoji. */
private val AVATAR_IMAGES = mapOf(
    "🎤" to R.drawable.avatar_1f3a4,
    "🎸" to R.drawable.avatar_1f3b8,
    "🥁" to R.drawable.avatar_1f941,
    "🎹" to R.drawable.avatar_1f3b9,
    "🎷" to R.drawable.avatar_1f3b7,
    "🎺" to R.drawable.avatar_1f3ba,
    "🎻" to R.drawable.avatar_1f3bb,
    "🎧" to R.drawable.avatar_1f3a7,
    "🪩" to R.drawable.avatar_1faa9,
    "🦄" to R.drawable.avatar_1f984,
    "🐙" to R.drawable.avatar_1f419,
    "🦊" to R.drawable.avatar_1f98a,
    "🐸" to R.drawable.avatar_1f438,
    "🐼" to R.drawable.avatar_1f43c,
    "🍕" to R.drawable.avatar_1f355,
    "🚀" to R.drawable.avatar_1f680,
)

internal fun avatarImage(avatar: String?): Int? = AVATAR_IMAGES[avatar]

/** Glifo scelto dal giocatore, o l'iniziale, su uno dei quattro colori del sistema. */
@Composable
fun Avatar(name: String, avatar: String?, modifier: Modifier = Modifier, size: Dp = Ind.dims.avatar) {
    val colors = Ind.colors
    val (container, content) = when ((stableHash(name) % 4).toInt()) {
        0 -> colors.viola to colors.onViola
        1 -> colors.acqua to colors.onAcqua
        2 -> colors.corallo to colors.onCorallo
        else -> colors.verdeMenta to colors.onMenta
    }
    Box(modifier.size(size).background(container, CircleShape), contentAlignment = Alignment.Center) {
        val image = avatarImage(avatar)
        if (image != null) {
            Image(painterResource(image), contentDescription = null, Modifier.size(size * .62f))
        } else {
            val text = avatar?.ifEmpty { null } ?: name.trim().take(1).uppercase().ifEmpty { "?" }
            val fontSize = (size.value * .42f / LocalDensity.current.fontScale).sp
            IndText(text, Ind.type.displayL.copy(fontSize = fontSize, lineHeight = fontSize * 1.2f), color = content, maxLines = 1)
        }
    }
}
