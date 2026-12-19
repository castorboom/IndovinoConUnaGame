package it.indovinoconuna.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private fun circle(cx: Double, cy: Double, r: Double): String =
    "M${cx - r} ${cy}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0z"

private fun icon(name: String, vararg paths: String, filled: Boolean = false): Lazy<ImageVector> =
    lazy(LazyThreadSafetyMode.NONE) {
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    fill = if (filled) SolidColor(Color.Black) else null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
    }

/** Le icone del sito (src/components/icons.tsx); il colore lo dà la tinta di IndIcon. */
object IndIcons {
    val Info by icon("Info", circle(12.0, 12.0, 10.0), "M12 16L12 12", "M12 8L12.01 8")
    val Heart by icon(
        "Heart",
        "M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z",
    )
    val Stats by icon("Stats", "M12 20v-6M6 20V10M18 20V4")
    val Help by icon("Help", circle(12.0, 12.0, 10.0), "M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3", "M12 17L12.01 17")
    val Close by icon("Close", "M18 6L6 18", "M6 6L18 18")
    val Play by icon("Play", "M6 3L20 12L6 21Z", filled = true)
    val Stop by icon(
        "Stop",
        "M7 5h10a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z",
        filled = true,
    )
    val Square by icon("Square", "M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z")
    val Note by icon("Note", circle(5.5, 17.5, 2.5), circle(17.5, 15.5, 2.5), "M8 17V5l12-2v12")
    val NoteOff by icon("NoteOff", circle(5.5, 17.5, 2.5), circle(17.5, 15.5, 2.5), "M8 17V5l12-2v12", "M3 3L21 21")
    val Volume by icon(
        "Volume",
        "M11 5L6 9L2 9L2 15L6 15L11 19Z",
        "M19.07 4.93a10 10 0 0 1 0 14.14M15.54 8.46a5 5 0 0 1 0 7.07",
    )
    val Thumb by icon(
        "Thumb",
        "M14 9V5a3 3 0 0 0-3-3l-4 9v11h11.28a2 2 0 0 0 2-1.7l1.38-9a2 2 0 0 0-2-2.3zM7 22H4a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2h3",
    )
    val Users by icon(
        "Users",
        "M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2",
        circle(9.0, 7.0, 4.0),
        "M23 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75",
    )
    val Tv by icon(
        "Tv",
        "M4 7h16a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2z",
        "M17 2L12 7L7 2",
    )
    val Phone by icon(
        "Phone",
        "M7 2h10a2 2 0 0 1 2 2v16a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2z",
        "M12 18L12.01 18",
    )
    val Expand by icon(
        "Expand",
        "M8 3H5a2 2 0 0 0-2 2v3m18 0V5a2 2 0 0 0-2-2h-3m0 18h3a2 2 0 0 0 2-2v-3M3 16v3a2 2 0 0 0 2 2h3",
    )
    val Back by icon("Back", "M19 12L5 12", "M12 19L5 12L12 5")
    val Cast by icon(
        "Cast",
        "M2 16.1A5 5 0 0 1 5.9 20M2 12.05A9 9 0 0 1 9.95 20M2 8V6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-6",
        "M2 20L2.01 20",
    )
    val Check by icon("Check", "M5 12.5l4.5 4.5L19 7.5")
}
