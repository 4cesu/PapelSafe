package io.github.x4cesu.papelsafe

import androidx.compose.ui.graphics.Color
import io.github.x4cesu.papelsafe.kit.AppColors

/** What makes this app look like itself. Values come from design/DESIGN.md. */
object Brand {
    const val NAME = "PapelSafe"

    /** Ending of backup files. */
    const val FILE_ENDING = "papelsafe"

    val light = AppColors(
        background = Color(0xFFF2F6F8), bar = Color.White, ink = Color(0xFF0D2A39), soft = Color(0xFF4E6672), line = Color(0xFFCBD8DE),
        main = Color(0xFF12435A), onMain = Color.White, highlight = Color(0xFFF2B84B), bad = Color(0xFFA8261C),
    )
    val dark = AppColors(
        background = Color.Black, bar = Color(0xFF0E1A21), ink = Color(0xFFEAF3F7), soft = Color(0xFF9DB3BE), line = Color(0xFF263943),
        main = Color(0xFF8CC7E3), onMain = Color(0xFF04202D), highlight = Color(0xFFF2B84B), bad = Color(0xFFFF9C90),
    )
}
