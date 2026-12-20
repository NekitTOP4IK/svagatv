package com.github.andreyasadchy.xtra.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.preference.EditTextPreference
import androidx.preference.Preference
import com.github.andreyasadchy.xtra.R
import com.github.andreyasadchy.xtra.devtools.DevTools
import com.github.andreyasadchy.xtra.svagaplus.SvagaAliasManager
import com.github.andreyasadchy.xtra.svagaplus.SvagaAuthDialog
import com.github.andreyasadchy.xtra.svagaplus.SvagaAuthException
import com.github.andreyasadchy.xtra.svagaplus.SvagaAuthManager
import com.github.andreyasadchy.xtra.svagaplus.SvagaBackendSwitcher
import com.github.andreyasadchy.xtra.svagaplus.SvagaDiagnosticInfo
import com.github.andreyasadchy.xtra.svagaplus.SvagaPlusApi
import com.github.andreyasadchy.xtra.svagaplus.SvagaWebSession
import com.github.andreyasadchy.xtra.ui.svaga.SvagaHubActivity
import com.github.andreyasadchy.xtra.util.getAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class SvagaSettingsFragment : MaterialPreferenceFragment() {

    @Inject
    lateinit var authManager: SvagaAuthManager

    @Inject
    lateinit var aliasManager: SvagaAliasManager

    @Inject
    lateinit var backendSwitcher: SvagaBackendSwitcher

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.svaga_preferences, rootKey)

        findPreference<Preference>("svaga_account_status")?.setOnPreferenceClickListener {
            SvagaAuthDialog.showOnce(childFragmentManager)
            true
        }

        findPreference<Preference>("svaga_hub")?.setOnPreferenceClickListener {
            startActivity(SvagaHubActivity.intent(requireContext()))
            true
        }

        findPreference<Preference>("svaga_tg_banner")?.setOnPreferenceClickListener {
            SvagaAuthDialog.showOnce(childFragmentManager, SvagaAuthDialog.linkTelegram())
            true
        }

        findPreference<Preference>("svaga_paste_token")?.setOnPreferenceClickListener {
            showPasteTokenDialog()
            true
        }

        findPreference<Preference>("svaga_account_logout")?.setOnPreferenceClickListener {
            // The site keeps its own viewer token in localStorage after Telegram linking.
            SvagaWebSession.clearSiteData(authManager.getViewerConnectUrl())
            authManager.logout()
            Toast.makeText(requireContext(), "Свага+: выполнен выход", Toast.LENGTH_SHORT).show()
            true
        }

        findPreference<Preference>("svaga_manage_aliases")?.setOnPreferenceClickListener {
            showManageAliasesDialog()
            true
        }

        findPreference<EditTextPreference>(SvagaPlusApi.PREF_SVAGA_BACKEND_URL)?.setOnPreferenceChangeListener { pref, newValue ->
            val applied = backendSwitcher.switchTo(newValue as? String)
            if (applied == null) {
                Toast.makeText(requireContext(), R.string.svaga_backend_url_invalid, Toast.LENGTH_LONG).show()
            } else {
                (pref as EditTextPreference).text = applied
            }
            false
        }

        findPreference<Preference>("svaga_dev_tools")?.apply {
            isVisible = DevTools.isAvailable
            setOnPreferenceClickListener {
                DevTools.openMenu(requireContext())
                true
            }
        }
    }

    override fun onResume() {
        super.onResume()
        findPreference<EditTextPreference>(SvagaPlusApi.PREF_SVAGA_BACKEND_URL)?.text = backendSwitcher.currentUrl
        // Telegram may have been linked on the site or in the extension meanwhile.
        val account = authManager.account.value
        if (account != null && !account.telegramLinked) {
            lifecycleScope.launch { authManager.refreshAccount() }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            listView.updatePadding(bottom = insets.bottom)
            WindowInsetsCompat.CONSUMED
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                authManager.account.collectLatest { account ->
                    val statusPref = findPreference<Preference>("svaga_account_status")
                    val logoutPref = findPreference<Preference>("svaga_account_logout")
                    findPreference<Preference>("svaga_hub")?.isVisible = account != null && account.twitchLogin.isNotBlank()
                    findPreference<Preference>("svaga_tg_banner")?.isVisible =
                        account != null && account.twitchLogin.isNotBlank() && !account.telegramLinked
                    if (account != null && account.twitchLogin.isNotBlank()) {
                        val tgLabel = getString(
                            if (account.telegramLinked) R.string.svaga_tg_linked_yes else R.string.svaga_tg_linked_no
                        )
                        statusPref?.title = "@${account.twitchLogin}"
                        statusPref?.summary = getString(R.string.svaga_account_connected_summary, account.twitchLogin, tgLabel)
                        logoutPref?.isVisible = true
                    } else {
                        statusPref?.title = getString(R.string.svaga_account_connect)
                        statusPref?.summary = getString(
                            if (authManager.reconnectNeeded.value) {
                                R.string.svaga_account_reconnect_summary
                            } else {
                                R.string.svaga_account_disconnected_summary
                            }
                        )
                        logoutPref?.isVisible = false
                    }
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                aliasManager.aliases.collectLatest { map ->
                    findPreference<Preference>("svaga_manage_aliases")?.summary =
                        getString(R.string.svaga_manage_aliases_summary, map.size)
                }
            }
        }
    }

    private fun showPasteTokenDialog() {
        val ctx = requireContext()
        val pad = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 18f, resources.displayMetrics).toInt()
        val input = EditText(ctx).apply {
            hint = "JWT viewer_token…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        val box = LinearLayout(ctx).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(input, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        ctx.getAlertDialogBuilder()
            .setTitle(R.string.svaga_paste_token_title)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val raw = input.text?.toString().orEmpty()
                if (raw.isNotBlank()) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = authManager.saveAndHydrateToken(raw)
                        res.onSuccess { acc ->
                            Toast.makeText(ctx, "Подключён @${acc.twitchLogin}", Toast.LENGTH_SHORT).show()
                        }.onFailure { err ->
                            showTokenErrorDialog(err)
                        }
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showTokenErrorDialog(error: Throwable) {
        val ctx = context ?: return
        val info: SvagaDiagnosticInfo? = (error as? SvagaAuthException)?.info
        val builder = ctx.getAlertDialogBuilder()
            .setTitle(R.string.svaga_paste_token_error_title)
            .setMessage(info?.userMessage ?: error.message ?: "Ошибка токена")
            .setPositiveButton(R.string.close, null)
        if (info != null) {
            builder.setNeutralButton(R.string.svaga_copy_debug) { _, _ ->
                val clipboard = getSystemService(ctx, ClipboardManager::class.java) ?: return@setNeutralButton
                clipboard.setPrimaryClip(ClipData.newPlainText("svaga_debug_report", authManager.formatDiagnosticReport(info)))
                Toast.makeText(ctx, R.string.svaga_debug_copied, Toast.LENGTH_SHORT).show()
            }
        }
        builder.show()
    }

    private fun showManageAliasesDialog() {
        val ctx = requireContext()
        val entries = aliasManager.getAllAliasesSnapshot().entries.sortedBy { it.key }
        val items = entries.map { "${it.value} (@${it.key})" }.toTypedArray()

        val builder = ctx.getAlertDialogBuilder()
            .setTitle(R.string.svaga_manage_aliases_title)

        if (items.isNotEmpty()) {
            builder.setItems(items) { _, which ->
                val selected = entries.getOrNull(which) ?: return@setItems
                aliasManager.removeAlias(selected.key)
                Toast.makeText(ctx, "Удалён алиас @${selected.key}", Toast.LENGTH_SHORT).show()
            }
        } else {
            builder.setMessage("Список алиасов пока пуст. Нажмите на сообщение зрителя в чате, чтобы задать ему кастомный ник.")
        }

        builder
            .setPositiveButton("Экспорт JSON") { _, _ ->
                val clipboard = getSystemService(ctx, ClipboardManager::class.java)
                clipboard?.setPrimaryClip(ClipData.newPlainText("svaga_aliases", aliasManager.exportAliasesJson()))
                Toast.makeText(ctx, "Алиасы скопированы в буфер обмена", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Импорт из буфера") { _, _ ->
                val clipboard = getSystemService(ctx, ClipboardManager::class.java)
                val raw = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                val count = aliasManager.importAliasesJson(raw)
                Toast.makeText(ctx, "Импортировано алиасов: $count", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }
}
