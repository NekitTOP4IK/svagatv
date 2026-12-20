package com.github.andreyasadchy.xtra.svagaplus

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.os.Bundle
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.ui.svaga.SvagaHubUi
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class SvagaCrashPromptDialog : DialogFragment() {

    @Inject
    lateinit var authManager: SvagaAuthManager

    private var crashInfo: SvagaDiagnosticInfo? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, com.google.android.material.R.style.ThemeOverlay_Material3_Dialog)
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val ctx = requireContext()
        val info = SvagaCrashReporter.readPendingCrash(ctx)
        crashInfo = info
        val exceptionLabel = info?.exceptionClass ?: "Exception"
        return MaterialAlertDialogBuilder(ctx, com.google.android.material.R.style.ThemeOverlay_Material3_Dialog)
            .setTitle(R.string.svaga_crash_prompt_title)
            .setMessage(getString(R.string.svaga_crash_prompt_message, exceptionLabel))
            .setNegativeButton(R.string.svaga_crash_prompt_later) { _, _ ->
                SvagaCrashReporter.clearPendingCrash(ctx)
            }
            .setPositiveButton(R.string.svaga_report_error) { _, _ ->
                val target = crashInfo ?: return@setPositiveButton
                SvagaCrashReporter.clearPendingCrash(ctx)
                authManager.recordDiagnostic(target)
                SvagaBugReportDialog.showOnce(parentFragmentManager)
            }
            .create()
            .apply {
                setOnShowListener {
                    (getButton(AlertDialog.BUTTON_POSITIVE) as? MaterialButton)?.let(SvagaHubUi::rect)
                    (getButton(AlertDialog.BUTTON_NEGATIVE) as? MaterialButton)?.let(SvagaHubUi::rect)
                }
            }
    }

    override fun onCancel(dialog: DialogInterface) {
        super.onCancel(dialog)
        context?.let(SvagaCrashReporter::clearPendingCrash)
    }

    companion object {
        private const val TAG = "SvagaCrashPromptDialog"

        fun showIfNeeded(fragmentManager: FragmentManager, context: Context): Boolean {
            if (!SvagaCrashReporter.hasPendingCrash(context)) return false
            if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(TAG) != null) return false
            SvagaCrashPromptDialog().show(fragmentManager, TAG)
            return true
        }
    }
}
