package com.haval.yamlauncher

import android.content.Context
import android.graphics.Typeface

object Fonts {

    private val cache = HashMap<String, Typeface>()

    fun of(ctx: Context, weight: Int, optical: Int = 14): Typeface {
        val key = "$weight-$optical"
        cache[key]?.let { return it }

        val typeface = try {
            Typeface.Builder(ctx.assets, "fonts/Inter.ttf")
                .setFontVariationSettings("'wght' $weight, 'opsz' $optical")
                .build()
        } catch (t: Throwable) {
            Typeface.create("sans-serif", if (weight >= 600) Typeface.BOLD else Typeface.NORMAL)
        }
        cache[key] = typeface
        return typeface
    }
}
