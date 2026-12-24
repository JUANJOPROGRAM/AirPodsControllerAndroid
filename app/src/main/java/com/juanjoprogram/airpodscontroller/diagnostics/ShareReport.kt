package com.juanjoprogram.airpodscontroller.diagnostics

import android.content.Context
import android.content.Intent
import com.juanjoprogram.airpodscontroller.R

/** Selector para compartir el registro como texto. */
fun shareReportIntent(context: Context, log: DiagnosticLog): Intent {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_subject))
        .putExtra(Intent.EXTRA_TEXT, log.text())
    return Intent.createChooser(send, context.getString(R.string.share_title))
}
