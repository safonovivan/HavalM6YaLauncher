package com.haval.yamlauncher

import java.math.BigDecimal

object M6FmProtocol {
    fun mhz(freqKhz: Int): String {
        val value = BigDecimal(freqKhz).divide(BigDecimal(100))
        return value.stripTrailingZeros().toPlainString()
    }
}
