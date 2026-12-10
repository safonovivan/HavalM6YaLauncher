package com.haval.yamlauncher

data class CarState(
    val doorFrontLeft: Boolean = false,
    val doorFrontRight: Boolean = false,
    val doorRearLeft: Boolean = false,
    val doorRearRight: Boolean = false,
    val trunkOpen: Boolean = false,
    val ambientTemp: Int? = null,

    // Новые поля для OBD
    val speed: Int = 0,
    val engineTemp: Int = 0,
    val powerState: Int = 0, // 0=OFF, 1=ACC, 2=IGN, 3=RUN
    val gear: String = "P",  // НОВОЕ
    val transTemp: Int = Int.MIN_VALUE,  // НОВОЕ
    val voltage: Float = 0f  // НОВОЕ
)