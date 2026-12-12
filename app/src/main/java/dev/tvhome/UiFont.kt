package dev.tvhome

import android.content.Context
import android.graphics.Typeface

/**
 * Typefaces from the bundled Outfit variable font (SIL OFL 1.1,
 * see docs/licenses/outfit-OFL.txt). The font ships with a `wght` axis, so the
 * real weights are used instead of Skia's synthetic bold, which looks smeared
 * at TV sizes.
 */
object UiFont {

    private const val FILE = "fonts/outfit.ttf"

    private var regular: Typeface? = null
    private var medium: Typeface? = null
    private var bold: Typeface? = null

    /** 400 */
    fun regular(context: Context): Typeface {
        regular?.let { return it }
        val face = load(context, 400)
        regular = face
        return face
    }

    /** 500 — for secondary lines that must stay readable on photos */
    fun medium(context: Context): Typeface {
        medium?.let { return it }
        val face = load(context, 520)
        medium = face
        return face
    }

    /** 700 */
    fun bold(context: Context): Typeface {
        bold?.let { return it }
        val face = load(context, 700)
        bold = face
        return face
    }

    private fun load(context: Context, weight: Int): Typeface {
        val variable = runCatching {
            Typeface.Builder(context.assets, FILE)
                .setFontVariationSettings("'wght' $weight")
                .build()
        }.getOrNull()
        if (variable != null) return variable
        return runCatching { Typeface.createFromAsset(context.assets, FILE) }
            .getOrDefault(Typeface.create("sans-serif", Typeface.NORMAL))
    }
}
