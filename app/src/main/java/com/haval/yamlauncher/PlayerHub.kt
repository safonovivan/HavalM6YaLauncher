package com.haval.yamlauncher

object PlayerHub {
    @Volatile
    var controller: PlayerController? = null
}
