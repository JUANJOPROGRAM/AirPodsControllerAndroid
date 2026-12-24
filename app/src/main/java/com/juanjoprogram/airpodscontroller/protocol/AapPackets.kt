package com.juanjoprogram.airpodscontroller.protocol

/** Construye los paquetes que se envían. Cada llamada devuelve un arreglo nuevo. */
object AapPackets {
    const val OPCODE_BATTERY = 0x04
    const val OPCODE_EAR_DETECTION = 0x06
    const val OPCODE_CONTROL = 0x09
    const val OPCODE_NOTIFICATIONS = 0x0F
    const val OPCODE_INFORMATION = 0x1D
    const val OPCODE_FEATURES = 0x4D

    const val ID_LISTENING_MODE = 0x0D
    const val ID_CONVERSATIONAL_AWARENESS = 0x28
    const val ID_ALLOW_OFF_MODE = 0x34

    fun handshake(): ByteArray =
        bytes(0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    fun enableFeatures(): ByteArray =
        bytes(0x04, 0x00, 0x04, 0x00, 0x4D, 0x00, 0xFF, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00)

    fun requestNotifications(): ByteArray =
        bytes(0x04, 0x00, 0x04, 0x00, 0x0F, 0x00, 0xFF, 0xFF, 0xFF, 0xFF)

    fun controlCommand(id: Int, data1: Int, data2: Int = 0): ByteArray =
        bytes(0x04, 0x00, 0x04, 0x00, OPCODE_CONTROL, 0x00, id, data1, data2, 0x00, 0x00)

    fun setListeningMode(mode: ListeningMode): ByteArray = controlCommand(ID_LISTENING_MODE, mode.code)

    fun allowOffMode(): ByteArray = controlCommand(ID_ALLOW_OFF_MODE, 0x01)

    fun setConversationalAwareness(enabled: Boolean): ByteArray =
        controlCommand(ID_CONVERSATIONAL_AWARENESS, if (enabled) 0x01 else 0x02)

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
}
