package com.juanjoprogram.airpodscontroller.update

/** Qué vuelve a intentar el botón de reintento. */
enum class UpdateRetry { CHECK, DOWNLOAD, INSTALL }

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val version: String) : UpdateState

    /** Si [manualUrl] no es null, no se puede comprobar el archivo y solo se ofrece abrir la página. */
    data class Available(
        val version: String,
        val notes: String,
        val sizeBytes: Long,
        val manualUrl: String? = null,
    ) : UpdateState

    /** [progress] va de 0 a 1. */
    data class Downloading(val version: String, val progress: Float) : UpdateState
    data class ReadyToInstall(val version: String) : UpdateState
    data class NeedsPermission(val version: String) : UpdateState
    data class Installing(val version: String) : UpdateState
    data class Failed(val message: String, val retry: UpdateRetry) : UpdateState
}
