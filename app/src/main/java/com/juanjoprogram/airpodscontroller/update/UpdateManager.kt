package com.juanjoprogram.airpodscontroller.update

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.StringRes
import com.juanjoprogram.airpodscontroller.AirPodsApp
import com.juanjoprogram.airpodscontroller.R
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val Context.updateManager: UpdateManager
    get() = (applicationContext as AirPodsApp).updateManager

/** Todas las funciones públicas se llaman desde el hilo principal, que es el único que cambia de fase. */
@MainThread
class UpdateManager(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val client = GitHubClient()
    private val inspector = ApkInspector(context)
    private val installer = ApkInstaller(context)
    private val prefs = UpdatePrefs(context)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    val installedVersion: String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    private var job: Job? = null
    private var release: ReleaseInfo? = null
    private var verifiedApk: File? = null
    private var sessionId: Int? = null
    private var pendingConfirmation: Intent? = null
    private var reportCheckErrors = false

    fun checkAutomatically() {
        val current = _state.value
        if (current != UpdateState.Idle && current !is UpdateState.UpToDate) return
        val elapsed = System.currentTimeMillis() - prefs.lastCheckMillis
        if (elapsed in 0 until CHECK_INTERVAL_MS) return
        startCheck(manual = false)
    }

    fun check() {
        when (_state.value) {
            // Si ya había una búsqueda silenciosa, ahora sus errores se muestran.
            UpdateState.Checking -> reportCheckErrors = true
            is UpdateState.Downloading, is UpdateState.Installing -> Unit
            else -> startCheck(manual = true)
        }
    }

    fun downloadAndInstall() {
        val info = release ?: return
        if (!info.installable) return
        when (val current = _state.value) {
            is UpdateState.Available -> download(info)
            is UpdateState.ReadyToInstall -> install(info)
            is UpdateState.NeedsPermission ->
                if (canInstall()) install(info) else openInstallSettings()
            is UpdateState.Failed -> when (current.retry) {
                UpdateRetry.DOWNLOAD -> download(info)
                UpdateRetry.INSTALL -> install(info)
                UpdateRetry.CHECK -> Unit
            }
            else -> Unit
        }
    }

    fun cancel() {
        val info = release ?: return
        when (_state.value) {
            is UpdateState.Downloading, is UpdateState.ReadyToInstall, is UpdateState.NeedsPermission -> {
                job?.cancel()
                _state.value = available(info)
            }
            is UpdateState.Installing -> {
                job?.cancel()
                sessionId?.let(installer::abandon)
                sessionId = null
                pendingConfirmation = null
                prefs.clearExpectedUpdate()
                _state.value = UpdateState.ReadyToInstall(info.version.toString())
            }
            else -> Unit
        }
    }

    fun onResume() {
        when (_state.value) {
            is UpdateState.NeedsPermission -> if (canInstall()) release?.let(::install)
            is UpdateState.Installing -> pendingConfirmation?.let {
                pendingConfirmation = null
                startSystemActivity(it)
            }
            else -> Unit
        }
    }

    internal fun onInstallStatus(intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        // El proceso pudo recrearse: entonces no hay sesión anotada, pero la confirmación sigue valiendo.
        val expected = sessionId
        if (expected != null && id != expected) return
        // Mientras se prepara una sesión nueva, lo que llegue es de una anterior ya descartada.
        if (expected == null && _state.value is UpdateState.Installing) return

        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val current = _state.value
            if (current !is UpdateState.Installing && current != UpdateState.Idle) return
            val confirmation = confirmationIntent(intent) ?: return
            if (isAppVisible()) startSystemActivity(confirmation) else pendingConfirmation = confirmation
            return
        }

        val installing = _state.value as? UpdateState.Installing
        sessionId = null
        pendingConfirmation = null
        if (status == PackageInstaller.STATUS_SUCCESS) {
            if (installing != null) _state.value = UpdateState.UpToDate(installing.version)
            return
        }
        prefs.clearExpectedUpdate()
        if (installing == null) return
        Log.w(TAG, "Instalación fallida: $status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
        val rejected = status == PackageInstaller.STATUS_FAILURE_CONFLICT ||
            status == PackageInstaller.STATUS_FAILURE_INVALID ||
            status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
        if (rejected) verifiedApk?.delete()
        fail(installMessage(status), if (rejected) UpdateRetry.CHECK else UpdateRetry.INSTALL)
    }

    private fun startCheck(manual: Boolean) {
        job?.cancel()
        reportCheckErrors = manual
        val previous = _state.value
        _state.value = UpdateState.Checking
        job = scope.launch {
            try {
                val found = withContext(Dispatchers.IO) { ReleaseParser.parse(client.latestRelease()) }
                val installed = Version.parse(installedVersion)
                if (found != null && installed != null && found.version > installed) {
                    release = found
                    _state.value = available(found)
                } else {
                    // La espera solo cuenta si no hay nada nuevo: una versión pendiente se avisa siempre.
                    prefs.lastCheckMillis = System.currentTimeMillis()
                    release = null
                    withContext(Dispatchers.IO) { updatesDir(context).deleteRecursively() }
                    _state.value = UpdateState.UpToDate(installedVersion)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo buscar actualizaciones", e)
                // Si el servidor respondió, se respeta la espera; sin conexión se reintenta al abrir.
                if ((e as? UpdateException)?.problem != NetworkProblem.OFFLINE) {
                    prefs.lastCheckMillis = System.currentTimeMillis()
                }
                if (reportCheckErrors) {
                    fail(errorMessage(e), UpdateRetry.CHECK)
                } else {
                    _state.value = previous
                }
            }
        }
    }

    private fun download(info: ReleaseInfo) {
        val apk = info.apk ?: return
        val sha256 = apk.sha256 ?: return
        val version = info.version.toString()
        job?.cancel()
        verifiedApk = null
        _state.value = UpdateState.Downloading(version, 0f)
        job = scope.launch {
            try {
                val (file, check) = withContext(Dispatchers.IO) {
                    val directory = updatesDir(context)
                    val target = File(directory, "update-$version.apk")
                    directory.mkdirs()
                    directory.listFiles()?.forEach { if (it != target) it.delete() }
                    // Si ya se descargó y coincide, no se vuelve a bajar.
                    if (!DownloadRules.matches(target, apk.sizeBytes, sha256)) {
                        fetch(info.version, apk, sha256, target)
                    }
                    ensureActive()
                    val check = inspector.check(target)
                    if (check.problem != null) target.delete()
                    target to check
                }
                val problem = check.problem
                if (problem != null) {
                    fail(context.getString(problemMessage(problem)), UpdateRetry.CHECK)
                    return@launch
                }
                verifiedApk = file
                _state.value = UpdateState.ReadyToInstall(version)
                install(info)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo descargar la actualización", e)
                fail(errorMessage(e), UpdateRetry.DOWNLOAD)
            }
        }
    }

    private fun CoroutineScope.fetch(version: Version, apk: ApkAsset, sha256: String, target: File) {
        val directory = target.parentFile ?: throw UpdateException(NetworkProblem.STORAGE)
        // La copia de la sesión de instalación necesita otro tanto de espacio.
        if (directory.usableSpace < apk.sizeBytes * 2) throw UpdateException(NetworkProblem.STORAGE)
        val part = File.createTempFile("update-", ".part", directory)
        try {
            var shownPercent = 0
            client.download(apk.url, part, apk.sizeBytes) { written ->
                ensureActive()
                val percent = (written * 100 / apk.sizeBytes).toInt()
                if (percent != shownPercent) {
                    shownPercent = percent
                    _state.update {
                        if (isActive && it is UpdateState.Downloading && it.version == version.toString()) {
                            it.copy(progress = percent / 100f)
                        } else {
                            it
                        }
                    }
                }
            }
            if (!DownloadRules.matches(part, apk.sizeBytes, sha256)) {
                throw ChecksumException()
            }
            target.delete()
            if (!part.renameTo(target)) throw UpdateException(NetworkProblem.STORAGE)
        } finally {
            part.delete()
        }
    }

    private fun install(info: ReleaseInfo) {
        val version = info.version.toString()
        val apk = verifiedApk?.takeIf { it.isFile } ?: return download(info)
        if (!canInstall()) {
            val wasReady = _state.value is UpdateState.ReadyToInstall
            _state.value = UpdateState.NeedsPermission(version)
            // Solo se abre Ajustes sin otra pulsación si la app sigue en pantalla.
            if (wasReady && isAppVisible()) openInstallSettings()
            return
        }
        job?.cancel()
        sessionId = null
        pendingConfirmation = null
        _state.value = UpdateState.Installing(version)
        job = scope.launch {
            try {
                val check = withContext(Dispatchers.IO) { inspector.check(apk) }
                val problem = check.problem
                if (problem != null) {
                    apk.delete()
                    fail(context.getString(problemMessage(problem)), UpdateRetry.CHECK)
                    return@launch
                }
                val id = withContext(Dispatchers.IO) { installer.prepare(apk) }
                sessionId = id
                prefs.expectUpdate(check.versionCode)
                installer.commit(id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No se pudo iniciar la instalación", e)
                sessionId?.let(installer::abandon)
                sessionId = null
                prefs.clearExpectedUpdate()
                val message = if (e is IOException) {
                    R.string.update_error_storage
                } else {
                    R.string.update_error_install
                }
                fail(context.getString(message), UpdateRetry.INSTALL)
            }
        }
    }

    private fun available(info: ReleaseInfo) = UpdateState.Available(
        version = info.version.toString(),
        notes = info.notes,
        sizeBytes = info.apk?.sizeBytes ?: 0L,
        manualUrl = if (info.installable) null else info.pageUrl,
    )

    private fun fail(message: String, retry: UpdateRetry) {
        _state.value = UpdateState.Failed(message, retry)
    }

    private fun canInstall() = context.packageManager.canRequestPackageInstalls()

    private fun openInstallSettings() {
        startSystemActivity(
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", context.packageName, null),
            ),
        )
    }

    private fun startSystemActivity(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            Log.w(TAG, "No se pudo abrir la pantalla del sistema", e)
            sessionId?.let(installer::abandon)
            sessionId = null
            fail(context.getString(R.string.update_error_system_screen), UpdateRetry.INSTALL)
        }
    }

    private fun isAppVisible(): Boolean {
        val process = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(process)
        return process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    @Suppress("DEPRECATION")
    private fun confirmationIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }

    private fun errorMessage(error: Exception): String = when {
        error is ChecksumException -> context.getString(R.string.update_error_checksum)
        error is InvalidReleaseException -> context.getString(R.string.update_error_invalid)
        error is UpdateException -> when (error.problem) {
            NetworkProblem.OFFLINE -> context.getString(R.string.update_error_offline)
            NetworkProblem.RATE_LIMIT -> context.getString(R.string.update_error_rate_limit)
            NetworkProblem.NO_RELEASES -> context.getString(R.string.update_error_no_releases)
            NetworkProblem.HTTP -> context.getString(R.string.update_error_http, error.httpCode)
            NetworkProblem.INVALID_RESPONSE -> context.getString(R.string.update_error_invalid)
            NetworkProblem.BLOCKED_HOST -> context.getString(R.string.update_error_host)
            NetworkProblem.STORAGE -> context.getString(R.string.update_error_storage)
        }
        error is IOException -> context.getString(R.string.update_error_storage)
        else -> context.getString(R.string.update_error_unknown)
    }

    @StringRes
    private fun problemMessage(problem: ApkProblem): Int = when (problem) {
        ApkProblem.UNREADABLE -> R.string.update_error_apk_unreadable
        ApkProblem.WRONG_PACKAGE -> R.string.update_error_apk_package
        ApkProblem.NOT_NEWER -> R.string.update_error_apk_not_newer
        ApkProblem.WRONG_SIGNER -> R.string.update_error_apk_signer
    }

    private fun installMessage(status: Int): String = context.getString(
        when (status) {
            PackageInstaller.STATUS_FAILURE_ABORTED -> R.string.update_error_aborted
            PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.update_error_blocked
            PackageInstaller.STATUS_FAILURE_CONFLICT -> R.string.update_error_conflict
            PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.update_error_storage
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.update_error_incompatible
            PackageInstaller.STATUS_FAILURE_INVALID -> R.string.update_error_apk_unreadable
            else -> R.string.update_error_install
        },
    )

    private class ChecksumException : Exception()

    private companion object {
        const val TAG = "UpdateManager"
        const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000
    }
}
