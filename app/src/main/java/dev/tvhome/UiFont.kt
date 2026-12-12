package dev.tvhome

import android.content.Context
import android.graphics.Typeface

/**
 * Typeface helper. Uses the bundled Outfit font (SIL OFL 1.1, see
 * docs/licenses/outfit-OFL.txt) and falls back to the platform family.
 */
object UiFont {

    private var regular: Typeface? = null
    private var bold: Typeface? = null

    fun regular(context: Context): Typeface {
        regular?.let { return it }
        val loaded = runCatching {
            Typeface.createFromAsset(context.assets, "fonts/outfit.ttf")
        }.getOrNull()
        val face = loaded ?: Typeface.create("sans-serif", Typeface.NORMAL)
        regular = face
        return face
    }

    fun bold(context: Context): Typeface {
        bold?.let { return it }
        val face = Typeface.create(regular(context), Typeface.BOLD)
        bold = face
        return face
    }
}
