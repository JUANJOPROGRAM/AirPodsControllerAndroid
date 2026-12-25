package com.juanjoprogram.airpodscontroller.ui

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.juanjoprogram.airpodscontroller.R
import com.juanjoprogram.airpodscontroller.service.ModeTileService

/** Cómo poner el control en los Ajustes rápidos. */
@Composable
internal fun ControlSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var result by rememberSaveable { mutableStateOf<Int?>(null) }
    val footer = stringResource(R.string.control_footer)

    Column(modifier) {
        SectionTitle(stringResource(R.string.control_title))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            IosGroup {
                IosRow(
                    title = stringResource(R.string.control_add),
                    titleColor = AirPodsColors.Blue,
                    value = result?.let { stringResource(it) },
                    onClick = { requestControl(context) { result = it } },
                )
            }
            SectionFooter(footer)
        } else {
            SectionFooter("$footer ${stringResource(R.string.control_footer_manual)}")
        }
    }
}

/** Pide al sistema añadir el azulejo; [onResult] recibe el texto a mostrar, si hay. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun requestControl(context: Context, onResult: (Int?) -> Unit) {
    val manager = context.getSystemService(StatusBarManager::class.java) ?: return
    manager.requestAddTileService(
        ComponentName(context, ModeTileService::class.java),
        context.getString(R.string.tile_label),
        Icon.createWithResource(context, R.drawable.ic_headphones),
        context.mainExecutor,
    ) { onResult(addResultText(it)) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@StringRes
private fun addResultText(code: Int): Int? = when (code) {
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED -> R.string.control_added
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> R.string.control_already_added
    // El usuario dijo que no: no hace falta avisarle.
    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> null
    else -> R.string.control_add_failed
}
