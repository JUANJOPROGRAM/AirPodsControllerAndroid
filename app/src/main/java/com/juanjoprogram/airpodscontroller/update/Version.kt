package com.juanjoprogram.airpodscontroller.update

/** Versión numérica: "v1.2.3" o "1.2". Las etiquetas con sufijos ("-beta") no son válidas. */
data class Version(private val parts: List<Int>) : Comparable<Version> {
    override fun compareTo(other: Version): Int {
        for (i in 0 until PARTS) {
            val result = parts[i].compareTo(other.parts[i])
            if (result != 0) return result
        }
        return 0
    }

    override fun toString(): String =
        parts.take(if (parts[3] == 0) 3 else PARTS).joinToString(".")

    companion object {
        private const val PARTS = 4
        private val PATTERN = Regex("""[vV]?(\d{1,9}(?:\.\d{1,9}){0,3})""")

        fun parse(text: String): Version? {
            val numbers = PATTERN.matchEntire(text.trim())?.groupValues?.get(1) ?: return null
            val parts = numbers.split('.').map { it.toInt() }
            return Version(parts + List(PARTS - parts.size) { 0 })
        }
    }
}
