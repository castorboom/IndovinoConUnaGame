package it.indovinoconuna.app.ui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import it.indovinoconuna.app.R

/** Colori del design system (src/design/tokens.css). */
@Immutable
data class IndColors(
    val surface: Color,
    val surfaceSunken: Color,
    val surfaceRaised: Color,
    val surfaceHigh: Color,
    val line: Color,
    val lineStrong: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val acqua: Color,
    val onAcqua: Color,
    val acquaSoft: Color,
    val corallo: Color,
    val onCorallo: Color,
    val coralloSoft: Color,
    val viola: Color,
    val onViola: Color,
    val violaSoft: Color,
    val errore: Color,
    val onErrore: Color,
    val focus: Color,
    val scrim: Color,
    val acquaBrand: Color = Color(0xFF008D7E),
    val verdeNotte: Color = Color(0xFF005847),
    val verdeMenta: Color = Color(0xFF7DC189),
    val onMenta: Color = Color(0xFF0F1A12),
    /** A, B, C, D. */
    val risposte: List<Color> = listOf(Color(0xFFD4343F), Color(0xFF2F62E0), Color(0xFFF2B81F), Color(0xFF13804A)),
    val onRisposte: List<Color> = listOf(Color.White, Color.White, Color(0xFF1A1405), Color.White),
)

val Palco = IndColors(
    surface = Color(0xFF121212),
    surfaceSunken = Color(0xFF0B0B0D),
    surfaceRaised = Color(0xFF1C1C20),
    surfaceHigh = Color(0xFF27272D),
    line = Color(0xFF3B3B43),
    lineStrong = Color(0xFF6B6B76),
    ink = Color(0xFFF6F3EC),
    inkMuted = Color(0xFFB9B5AD),
    inkFaint = Color(0xFF8F8B84),
    acqua = Color(0xFF1FC7AD),
    onAcqua = Color(0xFF06201C),
    acquaSoft = Color(0xFF0F3A34),
    corallo = Color(0xFFFF7A5C),
    onCorallo = Color(0xFF22100B),
    coralloSoft = Color(0xFF3D1D16),
    viola = Color(0xFFB28CFF),
    onViola = Color(0xFF1B1030),
    violaSoft = Color(0xFF2A1F45),
    errore = Color(0xFFFF6B7A),
    onErrore = Color(0xFF22100B),
    focus = Color(0xFFFFE066),
    scrim = Color(0xB8050508),
)

/** Tema chiaro: definito come sul sito, dove non è ancora attivabile. */
val Riviera = IndColors(
    surface = Color(0xFFFBF5EA),
    surfaceSunken = Color(0xFFF1E8D6),
    surfaceRaised = Color(0xFFFFFFFF),
    surfaceHigh = Color(0xFFF6EEDF),
    line = Color(0xFFDDD0B8),
    lineStrong = Color(0xFF9C8C6C),
    ink = Color(0xFF1C1914),
    inkMuted = Color(0xFF5C5448),
    inkFaint = Color(0xFF7A7062),
    acqua = Color(0xFF007A6A),
    onAcqua = Color.White,
    acquaSoft = Color(0xFFE3F6F2),
    corallo = Color(0xFFC2412A),
    onCorallo = Color.White,
    coralloSoft = Color(0xFFFBE0D8),
    viola = Color(0xFF6A3FD6),
    onViola = Color.White,
    violaSoft = Color(0xFFEBE3FB),
    errore = Color(0xFFB8342C),
    onErrore = Color.White,
    focus = Color(0xFF1F4FD1),
    scrim = Color(0x8C1C1914),
)

private val Atkinson = FontFamily(
    Font(R.font.atkinson_regular, FontWeight.Normal),
    Font(R.font.atkinson_semibold, FontWeight.SemiBold),
    Font(R.font.atkinson_bold, FontWeight.Bold),
    Font(R.font.atkinson_extrabold, FontWeight.ExtraBold),
)
private val Unbounded = FontFamily(
    Font(R.font.unbounded_bold, FontWeight.Bold),
    Font(R.font.unbounded_extrabold, FontWeight.ExtraBold),
)

private fun style(
    family: FontFamily,
    weight: FontWeight,
    size: Int,
    line: Int,
    spacing: Float = 0f,
    digits: Boolean = false,
) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.em,
    // Cifre a larghezza fissa: i numeri che cambiano non devono ballare.
    fontFeatureSettings = if (digits) "tnum" else null,
    // Senza questi due Unbounded resta fuori centro in bottoni e dischi.
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

@Immutable
data class IndType(
    val displayL: TextStyle,
    val displayM: TextStyle,
    /** Etichette: il maiuscolo lo mette chi scrive il testo. */
    val caps: TextStyle,
    val points: TextStyle,
    val title: TextStyle,
    val bodyL: TextStyle,
    val body: TextStyle,
    val label: TextStyle,
    val caption: TextStyle,
    val answerTitle: TextStyle,
    val answerArtist: TextStyle,
    val button: TextStyle,
)

internal val PhoneType = IndType(
    // Unbounded è larghissimo: con i corpi del sito «indovinare?» non starebbe su una riga.
    displayL = style(Unbounded, FontWeight.ExtraBold, 36, 42, -.01f, digits = true),
    displayM = style(Unbounded, FontWeight.Bold, 26, 32, -.01f, digits = true),
    caps = style(Unbounded, FontWeight.Bold, 14, 18, .06f),
    points = style(Unbounded, FontWeight.Bold, 17, 24, digits = true),
    title = style(Atkinson, FontWeight.Bold, 24, 30),
    bodyL = style(Atkinson, FontWeight.Normal, 20, 28),
    body = style(Atkinson, FontWeight.Normal, 17, 24),
    label = style(Atkinson, FontWeight.Bold, 15, 20),
    caption = style(Atkinson, FontWeight.Normal, 13, 18),
    answerTitle = style(Atkinson, FontWeight.Bold, 19, 24),
    answerArtist = style(Atkinson, FontWeight.Normal, 15, 20),
    button = style(Atkinson, FontWeight.Bold, 17, 20),
)

/** Un tablet si guarda da più lontano, anche in due o tre. */
internal val TabletType = IndType(
    displayL = style(Unbounded, FontWeight.ExtraBold, 54, 60, -.01f, digits = true),
    displayM = style(Unbounded, FontWeight.Bold, 34, 40, -.01f, digits = true),
    caps = style(Unbounded, FontWeight.Bold, 16, 20, .06f),
    points = style(Unbounded, FontWeight.Bold, 20, 26, digits = true),
    title = style(Atkinson, FontWeight.Bold, 26, 32),
    bodyL = style(Atkinson, FontWeight.Normal, 22, 30),
    body = style(Atkinson, FontWeight.Normal, 18, 26),
    label = style(Atkinson, FontWeight.Bold, 16, 22),
    caption = style(Atkinson, FontWeight.Normal, 15, 20),
    answerTitle = style(Atkinson, FontWeight.Bold, 23, 28),
    answerArtist = style(Atkinson, FontWeight.Normal, 17, 22),
    button = style(Atkinson, FontWeight.Bold, 18, 22),
)

/** Sulla TV nessun testo sotto i 24. */
internal val TvType = IndType(
    displayL = style(Unbounded, FontWeight.ExtraBold, 72, 76, -.01f, digits = true),
    displayM = style(Unbounded, FontWeight.Bold, 48, 54, -.01f, digits = true),
    caps = style(Unbounded, FontWeight.Bold, 24, 30, .06f),
    points = style(Unbounded, FontWeight.Bold, 29, 36, digits = true),
    title = style(Atkinson, FontWeight.Bold, 40, 48),
    bodyL = style(Atkinson, FontWeight.Normal, 32, 42),
    body = style(Atkinson, FontWeight.Normal, 28, 36),
    label = style(Atkinson, FontWeight.Bold, 26, 32),
    caption = style(Atkinson, FontWeight.Normal, 24, 30),
    answerTitle = style(Atkinson, FontWeight.Bold, 28, 34),
    answerArtist = style(Atkinson, FontWeight.Normal, 24, 30),
    button = style(Atkinson, FontWeight.Bold, 32, 38),
)

@Immutable
data class IndDims(
    /** Sulla TV è il margine di overscan. */
    val screenPadH: Dp,
    val screenPadV: Dp,
    val gap: Dp,
    val gapLarge: Dp,
    val tapMin: Dp,
    val buttonPadX: Dp,
    val buttonRadius: Dp,
    val answerMinH: Dp,
    val answerPadV: Dp,
    val answerPadH: Dp,
    val answerRadius: Dp,
    val answerDisc: Dp,
    val avatar: Dp,
    val boardRowMinH: Dp,
    val boardRankCol: Dp,
    val revealCover: Dp,
    val stageTimer: Dp,
    val focusRing: Dp,
    val focusGap: Dp,
    val contentMax: Dp,
    val icon: Dp,
    val border: Dp,
    val cardRadius: Dp,
    val dialogMax: Dp,
)

/** Oltre questo i titoli non crescono più: sono già grandi, e le parole si spezzerebbero a metà. */
private const val TITLE_SCALE = 1.15f

/** I corpi del dispositivo. Con i caratteri ingranditi dall'utente crescono i testi, molto meno i titoli. */
internal fun indType(form: FormFactor, fontScale: Float): IndType {
    val base = when (form) {
        FormFactor.Tv -> return TvType
        FormFactor.Tablet -> TabletType
        FormFactor.Phone -> PhoneType
    }
    if (fontScale <= TITLE_SCALE) return base
    val k = TITLE_SCALE / fontScale
    fun TextStyle.held() = copy(fontSize = fontSize * k, lineHeight = lineHeight * k)
    return base.copy(
        displayL = base.displayL.held(),
        displayM = base.displayM.held(),
        caps = base.caps.held(),
        points = base.points.held(),
    )
}

internal fun indDims(window: WindowInfo): IndDims = when {
    window.isTv -> TvDims
    window.compact -> PhoneLandDims
    window.form == FormFactor.Tablet -> TabletDims
    else -> PhoneDims
}

internal val PhoneDims = IndDims(
    screenPadH = 16.dp,
    screenPadV = 16.dp,
    gap = 12.dp,
    gapLarge = 24.dp,
    tapMin = 48.dp,
    buttonPadX = 20.dp,
    buttonRadius = 14.dp,
    answerMinH = 64.dp,
    answerPadV = 12.dp,
    answerPadH = 16.dp,
    answerRadius = 14.dp,
    answerDisc = 40.dp,
    avatar = 36.dp,
    boardRowMinH = 48.dp,
    boardRankCol = 28.dp,
    revealCover = 120.dp,
    stageTimer = 72.dp,
    focusRing = 3.dp,
    focusGap = 3.dp,
    contentMax = 576.dp,
    icon = 24.dp,
    border = 2.dp,
    cardRadius = 22.dp,
    dialogMax = 448.dp,
)

internal val PhoneLandDims = PhoneDims.copy(
    screenPadV = 8.dp,
    gap = 8.dp,
    gapLarge = 16.dp,
    answerMinH = 52.dp,
    answerPadV = 4.dp,
    answerDisc = 36.dp,
    revealCover = 104.dp,
    stageTimer = 60.dp,
)

internal val TabletDims = PhoneDims.copy(
    screenPadH = 24.dp,
    screenPadV = 24.dp,
    gap = 16.dp,
    gapLarge = 32.dp,
    tapMin = 52.dp,
    buttonPadX = 24.dp,
    answerMinH = 104.dp,
    answerPadV = 16.dp,
    answerPadH = 20.dp,
    answerRadius = 18.dp,
    answerDisc = 52.dp,
    avatar = 42.dp,
    boardRowMinH = 58.dp,
    boardRankCol = 34.dp,
    revealCover = 200.dp,
    stageTimer = 130.dp,
    contentMax = 640.dp,
    dialogMax = 520.dp,
)

internal val TvDims = IndDims(
    screenPadH = 96.dp,
    screenPadV = 54.dp,
    gap = 24.dp,
    gapLarge = 36.dp,
    tapMin = 88.dp,
    buttonPadX = 48.dp,
    buttonRadius = 22.dp,
    answerMinH = 127.dp,
    answerPadV = 20.dp,
    answerPadH = 29.dp,
    answerRadius = 22.dp,
    answerDisc = 61.dp,
    avatar = 50.dp,
    boardRowMinH = 77.dp,
    boardRankCol = 48.dp,
    revealCover = 249.dp,
    stageTimer = 150.dp,
    focusRing = 6.dp,
    focusGap = 4.dp,
    contentMax = 1100.dp,
    icon = 40.dp,
    border = 3.dp,
    cardRadius = 32.dp,
    dialogMax = 900.dp,
)
