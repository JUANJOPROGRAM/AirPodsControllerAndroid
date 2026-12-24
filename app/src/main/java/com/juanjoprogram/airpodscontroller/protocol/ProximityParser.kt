package com.juanjoprogram.airpodscontroller.protocol

/** Lo que cuenta un anuncio BLE de proximidad, con los lados ya resueltos. */
data class ProximityReading(val battery: BatteryState, val positions: SidePositions)

/**
 * Anuncio BLE de proximidad (datos de fabricante 0x004C): tipo, longitud y 25 bytes, de los
 * que solo se usan los primeros, sin cifrar. Nunca lanza excepciones.
 */
object ProximityParser {
    const val APPLE_COMPANY_ID = 0x004C
    const val TYPE = 0x07
    const val LENGTH = 0x19
    private const val PREFIX = 0x01

    // Posiciones dentro de los datos de fabricante.
    private const val MODEL = 3
    private const val STATUS = 5
    private const val PODS_BATTERY = 6
    private const val FLAGS_AND_CASE = 7

    // Modelo que anuncia la copia con la que se ha medido (el mismo que los AirPods Pro 3).
    private const val CLONE_MODEL_LOW = 0x27
    private const val CLONE_MODEL_HIGH = 0x20

    /** Bytes sin cifrar tras tipo y longitud. */
    const val PUBLIC_BYTES = 9

    // Bits del byte de estado.
    private const val BOTH_IN_CASE = 0x04
    private const val SECONDARY_IN_EAR_BIT = 0x08
    private const val PRIMARY_IN_EAR_BIT = 0x02
    private const val ONE_IN_CASE = 0x10
    private const val LEFT_IS_PRIMARY = 0x20
    private const val SENDER_IN_CASE = 0x40

    /** null si no es un anuncio de estado válido. */
    fun parse(data: ByteArray): ProximityReading? {
        if (data.size < 2 + PUBLIC_BYTES) return null
        if (data.u(0) != TYPE || data.u(1) != LENGTH || data.u(2) != PREFIX) return null

        if (data.u(MODEL) == CLONE_MODEL_LOW && data.u(MODEL + 1) == CLONE_MODEL_HIGH) return parseClone(data)

        val status = data.u(STATUS)
        val leftPrimary = status has LEFT_IS_PRIMARY
        val senderInCase = status has SENDER_IN_CASE
        val bothInCase = status has BOTH_IN_CASE

        // El que emite es el principal; sus datos van en la mitad baja.
        val levels = data.u(PODS_BATTERY)
        val flags = data.u(FLAGS_AND_CASE) shr 4
        val primaryLevel = level(levels and 0x0F)
        val secondaryLevel = level(levels shr 4)
        val primaryCharging = flags has 0x01
        val secondaryCharging = flags has 0x02

        val primaryInCase = bothInCase || senderInCase
        val secondaryInCase = bothInCase || (status has ONE_IN_CASE && !senderInCase)

        // Los bits de oreja se intercambian según el principal y si el emisor está en el estuche.
        val swapped = !leftPrimary xor senderInCase
        val leftInEar = status has if (swapped) SECONDARY_IN_EAR_BIT else PRIMARY_IN_EAR_BIT
        val rightInEar = status has if (swapped) PRIMARY_IN_EAR_BIT else SECONDARY_IN_EAR_BIT

        val leftLevel = if (leftPrimary) primaryLevel else secondaryLevel
        val rightLevel = if (leftPrimary) secondaryLevel else primaryLevel
        val leftCharging = if (leftPrimary) primaryCharging else secondaryCharging
        val rightCharging = if (leftPrimary) secondaryCharging else primaryCharging

        return ProximityReading(
            battery = BatteryState(
                left = battery(leftLevel, leftCharging),
                right = battery(rightLevel, rightCharging),
                caseBattery = battery(level(data.u(FLAGS_AND_CASE) and 0x0F), flags has 0x04),
                primary = if (leftPrimary) Side.LEFT else Side.RIGHT,
            ),
            positions = SidePositions(
                left = position(if (leftPrimary) primaryInCase else secondaryInCase, leftInEar, leftLevel),
                right = position(if (leftPrimary) secondaryInCase else primaryInCase, rightInEar, rightLevel),
            ),
        )
    }

    /**
     * Medido en una copia real: el byte de estado casi no cambia (sigue diciendo «los dos en el
     * estuche» al sacar uno), así que la posición sale de la carga. Ojo: el nivel del izquierdo va
     * en la mitad alta, pero su carga en el bit bajo. Comprobado sacando cada uno por separado. El
     * nivel del estuche desaparece cuando no queda ninguno dentro.
     */
    private fun parseClone(data: ByteArray): ProximityReading {
        val levels = data.u(PODS_BATTERY)
        val flags = data.u(FLAGS_AND_CASE) shr 4
        val leftLevel = level(levels shr 4)
        val rightLevel = level(levels and 0x0F)
        val leftCharging = flags has 0x01
        val rightCharging = flags has 0x02
        val caseLevel = level(data.u(FLAGS_AND_CASE) and 0x0F)
        // Con el estuche a la vista y ninguno cargando no se sabe: pueden estar dentro y llenos.
        val unclear = !leftCharging && !rightCharging && caseLevel != null

        fun side(charging: Boolean) = when {
            charging -> EarPosition.IN_CASE
            unclear -> EarPosition.UNKNOWN
            else -> EarPosition.OUT_OF_EAR
        }
        return ProximityReading(
            battery = BatteryState(
                left = battery(leftLevel, leftCharging),
                right = battery(rightLevel, rightCharging),
                caseBattery = battery(caseLevel, flags has 0x04),
            ),
            positions = SidePositions(side(leftCharging), side(rightCharging)),
        )
    }

    /** Décimas: 0 a 10. El resto (15) es desconocido. */
    private fun level(nibble: Int): Int? = if (nibble <= 10) nibble * 10 else null

    private fun battery(level: Int?, charging: Boolean) =
        level?.let { BudBattery(it, if (charging) ChargeStatus.CHARGING else ChargeStatus.DISCHARGING) }

    private fun position(inCase: Boolean, inEar: Boolean, level: Int?) = when {
        inCase -> EarPosition.IN_CASE
        inEar -> EarPosition.IN_EAR
        level != null -> EarPosition.OUT_OF_EAR
        else -> EarPosition.UNKNOWN
    }

    private infix fun Int.has(mask: Int) = this and mask != 0

    private fun ByteArray.u(index: Int) = this[index].toInt() and 0xFF
}
