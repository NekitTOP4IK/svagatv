package com.github.andreyasadchy.xtra.svagaplus

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.ui.svaga.SvagaHubUi
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

@AndroidEntryPoint
class SvagaBugReportDialog : DialogFragment() {

    @Inject
    lateinit var authManager: SvagaAuthManager

    private val prettyJson = Json { prettyPrint = true }

    private var diagnostic: SvagaDiagnosticInfo? = null
    private var reporterLogin: String? = null
    private var userComment: String = ""
    private var anonymous: Boolean = false
    private var showPayload: Boolean = false
    private var lastReportId: String? = null
    private var lastSendError: String? = null

    private var titleView: TextView? = null
    private var closeButton: ImageButton? = null
    private var formContainer: LinearLayout? = null
    private var commentInput: EditText? = null
    private var charCountView: TextView? = null
    private var anonContainer: LinearLayout? = null
    private var anonCheck: CheckBox? = null
    private var nickLineView: TextView? = null
    private var payloadToggle: TextView? = null
    private var payloadScroll: ScrollView? = null
    private var payloadText: TextView? = null
    private var sendingContainer: LinearLayout? = null
    private var statusContainer: LinearLayout? = null
    private var statusMessageView: TextView? = null
    private var reportIdCard: LinearLayout? = null
    private var reportIdValue: TextView? = null
    private var statusHintView: TextView? = null
    private var primaryButton: MaterialButton? = null
    private var secondaryButton: MaterialButton? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setStyle(STYLE_NORMAL, com.google.android.material.R.style.ThemeOverlay_Material3_Dialog)
        userComment = savedInstanceState?.getString(STATE_COMMENT).orEmpty()
        anonymous = savedInstanceState?.getBoolean(STATE_ANONYMOUS) ?: false
        showPayload = savedInstanceState?.getBoolean(STATE_SHOW_PAYLOAD) ?: false
        lastReportId = savedInstanceState?.getString(STATE_REPORT_ID)
        lastSendError = savedInstanceState?.getString(STATE_SEND_ERROR)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_COMMENT, userComment)
        outState.putBoolean(STATE_ANONYMOUS, anonymous)
        outState.putBoolean(STATE_SHOW_PAYLOAD, showPayload)
        outState.putString(STATE_REPORT_ID, lastReportId)
        outState.putString(STATE_SEND_ERROR, lastSendError)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val surfaceColor = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorSurface, 0)
        val surfaceVariantColor = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorSurfaceContainerLow, surfaceColor)
        val outlineColor = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOutlineVariant, 0x33888888)
        val onSurface = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurface, 0xFFFFFFFF.toInt())
        val onSurfaceMuted = MaterialColors.getColor(ctx, com.google.android.material.R.attr.colorOnSurfaceVariant, 0xFFAAAAAA.toInt())
        val primaryColor = MaterialColors.getColor(ctx, androidx.appcompat.R.attr.colorPrimary, 0xFF5266EB.toInt())

        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val topBar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16f), dp(10f), dp(8f), dp(8f))
        }
        val title = TextView(ctx).apply {
            TextViewCompat.setTextAppearance(this, com.google.android.material.R.style.TextAppearance_Material3_TitleMedium)
            setTextColor(onSurface)
        }
        titleView = title
        topBar.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = ImageButton(ctx).apply {
            setImageResource(R.drawable.baseline_close_black_36)
            contentDescription = getString(R.string.close)
            background = null
            setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
            setOnClickListener { dismissAllowingStateLoss() }
        }
        closeButton = close
        topBar.addView(close)
        root.addView(topBar)
        root.addView(divider(outlineColor))

        val bodyScroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val bodyWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(14f), dp(16f), dp(14f))
        }

        val form = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val input = EditText(ctx).apply {
            hint = getString(R.string.svaga_bug_comment_hint)
            setText(userComment)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(onSurface)
            setHintTextColor(onSurfaceMuted)
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP or Gravity.START
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            filters = arrayOf(InputFilter.LengthFilter(MAX_COMMENT_LENGTH))
            background = rectBox(surfaceVariantColor, outlineColor, 6f)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    userComment = s?.toString().orEmpty()
                    charCountView?.text = getString(R.string.svaga_bug_comment_counter, userComment.length, MAX_COMMENT_LENGTH)
                    updatePayloadPreview()
                }
            })
        }
        commentInput = input
        form.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val counter = TextView(ctx).apply {
            gravity = Gravity.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
            setPadding(0, dp(4f), 0, dp(10f))
            text = getString(R.string.svaga_bug_comment_counter, userComment.length, MAX_COMMENT_LENGTH)
        }
        charCountView = counter
        form.addView(counter)

        val anonWrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12f))
        }
        val check = CheckBox(ctx).apply {
            text = getString(R.string.svaga_bug_anonymous_title)
            setTextColor(onSurface)
            isChecked = anonymous
            setOnCheckedChangeListener { _, isChecked ->
                anonymous = isChecked
                updateNickLine()
                updatePayloadPreview()
            }
        }
        anonCheck = check
        anonWrap.addView(check)
        val anonHint = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
            setPadding(dp(32f), 0, 0, 0)
            tag = TAG_ANON_HINT
        }
        anonWrap.addView(anonHint)
        anonContainer = anonWrap
        form.addView(anonWrap)

        val disclosureBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = rectBox(surfaceVariantColor, outlineColor, 6f)
        }
        disclosureBox.addView(TextView(ctx).apply {
            text = getString(R.string.svaga_bug_collected_title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(onSurface)
        })
        val bulletResIds = listOf(
            R.string.svaga_bug_collected_device,
            R.string.svaga_bug_collected_network,
            R.string.svaga_bug_collected_requests,
            R.string.svaga_bug_collected_error,
        )
        bulletResIds.forEach { resId ->
            disclosureBox.addView(TextView(ctx).apply {
                text = "• ${getString(resId)}"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(onSurfaceMuted)
                setPadding(0, dp(4f), 0, 0)
            })
        }
        val nickLine = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurface)
            setPadding(0, dp(4f), 0, 0)
        }
        nickLineView = nickLine
        disclosureBox.addView(nickLine)
        disclosureBox.addView(divider(outlineColor), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f)).apply {
            topMargin = dp(8f)
            bottomMargin = dp(8f)
        })
        disclosureBox.addView(TextView(ctx).apply {
            text = getString(R.string.svaga_bug_not_collected)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
        })
        val toggle = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(primaryColor)
            setPadding(0, dp(8f), 0, dp(2f))
            setOnClickListener {
                showPayload = !showPayload
                updatePayloadVisibility()
            }
        }
        payloadToggle = toggle
        disclosureBox.addView(toggle)

        val previewScroll = ScrollView(ctx).apply {
            isVisible = showPayload
            background = rectBox(surfaceColor, outlineColor, 4f)
        }
        val horizontal = HorizontalScrollView(ctx)
        val preview = TextView(ctx).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(onSurface)
            setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
            setTextIsSelectable(true)
        }
        payloadText = preview
        horizontal.addView(preview)
        previewScroll.addView(horizontal)
        payloadScroll = previewScroll
        disclosureBox.addView(previewScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(170f)).apply {
            topMargin = dp(6f)
        })
        form.addView(disclosureBox)

        val sending = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isVisible = false
            setPadding(0, dp(14f), 0, 0)
        }
        sending.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f))
        })
        sending.addView(TextView(ctx).apply {
            text = getString(R.string.svaga_bug_sending)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
            setPadding(0, dp(6f), 0, 0)
        })
        sendingContainer = sending
        form.addView(sending)
        formContainer = form
        bodyWrap.addView(form)

        val status = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            isVisible = false
        }
        val statusMsg = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(onSurfaceMuted)
        }
        statusMessageView = statusMsg
        status.addView(statusMsg)

        val idCard = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            background = rectBox(surfaceVariantColor, outlineColor, 6f)
            isVisible = false
        }
        idCard.addView(TextView(ctx).apply {
            text = getString(R.string.svaga_bug_report_id_label)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val idVal = TextView(ctx).apply {
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(onSurface)
            setTextIsSelectable(true)
        }
        reportIdValue = idVal
        idCard.addView(idVal)
        reportIdCard = idCard
        status.addView(idCard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(12f)
        })

        val hint = TextView(ctx).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(onSurfaceMuted)
            setPadding(0, dp(10f), 0, 0)
        }
        statusHintView = hint
        status.addView(hint)
        statusContainer = status
        bodyWrap.addView(status)

        bodyScroll.addView(bodyWrap)
        root.addView(bodyScroll)
        root.addView(divider(outlineColor))

        val actions = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
        }
        val secondary = SvagaHubUi.rect(MaterialButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle))
        val primary = SvagaHubUi.rect(MaterialButton(ctx))
        actions.addView(secondary)
        actions.addView(primary, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(8f)
        })
        secondaryButton = secondary
        primaryButton = primary
        root.addView(actions)
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val isManual = arguments?.getBoolean(ARG_MANUAL) == true
        val info = if (isManual) {
            SvagaDiagnosticInfo(
                stage = SvagaErrorStage.MANUAL_REPORT,
                kind = SvagaErrorKind.MANUAL,
                userMessage = SvagaDiagnostics.userMessageFor(
                    SvagaErrorKind.MANUAL,
                    SvagaErrorStage.MANUAL_REPORT,
                ),
                network = SvagaDiagnostics.captureNetwork(requireContext()),
                breadcrumbs = SvagaBreadcrumbs.snapshot(),
            )
        } else {
            authManager.lastDiagnostic.value
        }
        if (info == null) {
            dismissAllowingStateLoss()
            return
        }
        diagnostic = info
        reporterLogin = authManager.resolveReporterLogin()

        val login = reporterLogin
        if (login != null) {
            anonContainer?.isVisible = true
            anonContainer?.findViewWithTag<TextView>(TAG_ANON_HINT)?.text =
                getString(R.string.svaga_bug_anonymous_hint, login)
        } else {
            anonymous = false
            anonContainer?.isVisible = false
        }

        updateNickLine()
        updatePayloadVisibility()
        updatePayloadPreview()

        when {
            lastReportId != null -> showSuccess(lastReportId!!)
            lastSendError != null -> showFailed(lastSendError!!)
            else -> showForm(sending = false)
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun showForm(sending: Boolean) {
        titleView?.setText(R.string.svaga_bug_dialog_title)
        formContainer?.isVisible = true
        statusContainer?.isVisible = false
        sendingContainer?.isVisible = sending
        commentInput?.isEnabled = !sending
        anonCheck?.isEnabled = !sending
        payloadToggle?.isEnabled = !sending
        closeButton?.isEnabled = !sending
        primaryButton?.isEnabled = !sending
        secondaryButton?.isEnabled = !sending
        isCancelable = !sending

        secondaryButton?.apply {
            isVisible = true
            setText(R.string.svaga_bug_copy_action)
            setOnClickListener { copyFullReport() }
        }
        primaryButton?.apply {
            setText(R.string.svaga_bug_send_action)
            setOnClickListener { submit() }
        }
    }

    private fun showSuccess(reportId: String) {
        lastReportId = reportId
        lastSendError = null
        titleView?.setText(R.string.svaga_bug_sent_title)
        formContainer?.isVisible = false
        statusContainer?.isVisible = true
        statusMessageView?.setText(R.string.svaga_bug_sent_message)
        reportIdCard?.isVisible = true
        reportIdValue?.text = reportId
        statusHintView?.setText(R.string.svaga_bug_sent_hint)
        statusHintView?.isVisible = true
        closeButton?.isEnabled = true
        isCancelable = true

        secondaryButton?.apply {
            isVisible = true
            isEnabled = true
            setText(R.string.svaga_bug_copy_id_action)
            setOnClickListener { copyText("svaga_report_id", reportId, R.string.svaga_bug_id_copied) }
        }
        primaryButton?.apply {
            isEnabled = true
            setText(R.string.svaga_bug_done_action)
            setOnClickListener { dismissAllowingStateLoss() }
        }
    }

    private fun showFailed(errorMessage: String) {
        lastSendError = errorMessage
        titleView?.setText(R.string.svaga_bug_send_failed_title)
        formContainer?.isVisible = false
        statusContainer?.isVisible = true
        statusMessageView?.text = errorMessage
        reportIdCard?.isVisible = false
        val savedComment = userComment.trim()
        if (savedComment.isNotEmpty()) {
            statusHintView?.text = getString(R.string.svaga_bug_comment_preserved, savedComment)
            statusHintView?.isVisible = true
        } else {
            statusHintView?.isVisible = false
        }
        closeButton?.isEnabled = true
        isCancelable = true

        secondaryButton?.apply {
            isVisible = true
            isEnabled = true
            setText(R.string.svaga_signin_retry)
            setOnClickListener { submit() }
        }
        primaryButton?.apply {
            isEnabled = true
            setText(R.string.svaga_copy_debug)
            setOnClickListener { copyFullReport() }
        }
    }

    private fun submit() {
        val info = diagnostic ?: return
        lastSendError = null
        showForm(sending = true)
        viewLifecycleOwner.lifecycleScope.launch {
            when (val res = authManager.submitBugReport(info, userComment, anonymous)) {
                is SvagaApiCallResult.Ok -> showSuccess(res.value)
                is SvagaApiCallResult.Err -> showFailed(res.info.userMessage)
            }
        }
    }

    private fun updateNickLine() {
        val login = reporterLogin
        val label = when {
            login == null -> getString(R.string.svaga_bug_nick_missing)
            anonymous -> getString(R.string.svaga_bug_nick_hidden)
            else -> "@$login"
        }
        nickLineView?.text = "• ${getString(R.string.svaga_bug_collected_nick, label)}"
    }

    private fun updatePayloadVisibility() {
        payloadScroll?.isVisible = showPayload
        payloadToggle?.setText(
            if (showPayload) R.string.svaga_bug_hide_payload else R.string.svaga_bug_show_payload,
        )
    }

    private fun updatePayloadPreview() {
        val info = diagnostic ?: return
        val obj = authManager.buildBugReportJson(info, userComment, anonymous)
        val hasToken = authManager.currentToken != null
        val headerNote = if (!anonymous && reporterLogin != null && hasToken) {
            "// Authorization: Bearer <attached>\n"
        } else {
            "// Authorization: omitted\n"
        }
        payloadText?.text = headerNote + prettyJson.encodeToString(JsonObject.serializer(), obj)
    }

    private fun copyFullReport() {
        val info = diagnostic ?: return
        val report = authManager.formatDiagnosticReport(info, userComment, anonymous)
        copyText("svaga_debug_report", report, R.string.svaga_debug_copied)
    }

    private fun copyText(label: String, text: String, toastRes: Int) {
        val ctx = context ?: return
        val clipboard = getSystemService(ctx, ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(ctx, toastRes, Toast.LENGTH_LONG).show()
    }

    private fun rectBox(fill: Int, stroke: Int, radiusDp: Float): GradientDrawable = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = dp(radiusDp).toFloat()
        setStroke(dp(1f).coerceAtLeast(1), stroke)
    }

    private fun divider(color: Int): View = View(requireContext()).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1f).coerceAtLeast(1))
        setBackgroundColor(color)
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    override fun onDestroyView() {
        titleView = null
        closeButton = null
        formContainer = null
        commentInput = null
        charCountView = null
        anonContainer = null
        anonCheck = null
        nickLineView = null
        payloadToggle = null
        payloadScroll = null
        payloadText = null
        sendingContainer = null
        statusContainer = null
        statusMessageView = null
        reportIdCard = null
        reportIdValue = null
        statusHintView = null
        primaryButton = null
        secondaryButton = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "SvagaBugReportDialog"
        private const val MAX_COMMENT_LENGTH = 500
        private const val TAG_ANON_HINT = "anon_hint"
        private const val ARG_MANUAL = "manual"
        private const val STATE_COMMENT = "comment"
        private const val STATE_ANONYMOUS = "anonymous"
        private const val STATE_SHOW_PAYLOAD = "show_payload"
        private const val STATE_REPORT_ID = "report_id"
        private const val STATE_SEND_ERROR = "send_error"

        fun showOnce(manager: FragmentManager) {
            if (!manager.isStateSaved && manager.findFragmentByTag(TAG) == null) {
                SvagaBugReportDialog().show(manager, TAG)
            }
        }

        fun showManual(manager: FragmentManager) {
            if (!manager.isStateSaved && manager.findFragmentByTag(TAG) == null) {
                SvagaBugReportDialog().apply {
                    arguments = Bundle().apply { putBoolean(ARG_MANUAL, true) }
                }.show(manager, TAG)
            }
        }
    }
}
