/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */
package org.fcitx.fcitx5.android.ui.main.settings

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.R
import org.fcitx.fcitx5.android.data.prefs.AppPrefs
import org.fcitx.fcitx5.android.input.keyboard.SpaceLongPressBehavior
import org.fcitx.fcitx5.android.utils.toast
import org.fcitx.fcitx5.android.voice.VoiceModelCatalog
import org.fcitx.fcitx5.android.voice.VoiceModelLoadMode
import org.fcitx.fcitx5.android.voice.VoiceModelManager
import org.fcitx.fcitx5.android.voice.VoiceModelPreloader
import org.fcitx.fcitx5.android.voice.VoiceModelSpec
import java.util.Locale

class VoiceModelsFragment : Fragment() {

    private lateinit var enableSwitch: SwitchCompat
    private lateinit var enableSummary: TextView
    private lateinit var loadModeSummary: TextView
    private lateinit var loadModeButton: Button
    private lateinit var keyboardMethodSummary: TextView
    private lateinit var keyboardMethodButton: Button
    private lateinit var endDelayButton: Button
    private lateinit var importButton: Button
    private lateinit var permissionButton: Button
    private lateinit var statusText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var modelList: LinearLayout

    private lateinit var modelPicker: ActivityResultLauncher<Array<String>>
    private lateinit var permissionLauncher: ActivityResultLauncher<String>
    private var importing = false
    private var importGeneration = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        modelPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importModel(uri)
        }
        permissionLauncher =
            registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                val ctx = context ?: return@registerForActivityResult
                ctx.toast(
                    if (granted) R.string.voice_models_permission_granted
                    else R.string.voice_permission_denied_hint
                )
                refreshPermissionButton()
            }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View = inflater.inflate(R.layout.fragment_voice_models, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        enableSwitch = view.findViewById(R.id.voice_models_enable_switch)
        enableSummary = view.findViewById(R.id.voice_models_enable_summary)
        loadModeSummary = view.findViewById(R.id.voice_models_load_mode_summary)
        loadModeButton = view.findViewById(R.id.voice_models_load_mode_button)
        keyboardMethodSummary = view.findViewById(R.id.voice_models_keyboard_method_summary)
        keyboardMethodButton = view.findViewById(R.id.voice_models_keyboard_method_button)
        endDelayButton = view.findViewById(R.id.voice_models_end_delay_button)
        importButton = view.findViewById(R.id.voice_models_import_button)
        permissionButton = view.findViewById(R.id.voice_models_permission_button)
        statusText = view.findViewById(R.id.voice_models_status)
        progressBar = view.findViewById(R.id.voice_models_progress)
        modelList = view.findViewById(R.id.voice_models_list)

        importButton.setOnClickListener {
            if (!importing) modelPicker.launch(arrayOf("*/*"))
        }
        permissionButton.setOnClickListener {
            if (!hasMicPermission()) permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
        enableSwitch.setOnCheckedChangeListener { _, checked ->
            val pref = AppPrefs.getInstance().internal.voiceInputEnabled
            if (pref.getValue() != checked) {
                pref.setValue(checked)
                VoiceModelPreloader.onVoiceSettingsChanged(requireContext().applicationContext)
            }
            refreshVoiceControls()
        }
        loadModeButton.setOnClickListener { showLoadModeDialog() }
        keyboardMethodButton.setOnClickListener { showKeyboardMethodDialog() }
        endDelayButton.setOnClickListener { showEndDelayDialog() }
        refreshVoiceControls()
        refreshPermissionButton()
        rebuildCards()
    }

    override fun onResume() {
        super.onResume()
        if (::permissionButton.isInitialized) refreshPermissionButton()
        if (::enableSwitch.isInitialized) refreshVoiceControls()
    }

    private fun refreshVoiceControls() {
        val ctx = context ?: return
        val prefs = AppPrefs.getInstance()
        val enabled = prefs.internal.voiceInputEnabled.getValue()
        if (enableSwitch.isChecked != enabled) enableSwitch.isChecked = enabled
        enableSummary.text = ctx.getString(
            if (enabled) R.string.voice_models_enable_summary_on
            else R.string.voice_models_enable_summary_off
        )
        val loadMode = prefs.internal.voiceModelLoadMode.getValue()
        loadModeButton.text = ctx.getString(
            R.string.voice_models_load_mode_current,
            ctx.getString(loadModeLabel(loadMode))
        )
        loadModeSummary.text = ctx.getString(
            when (loadMode) {
                VoiceModelLoadMode.Off -> R.string.voice_models_load_mode_summary_off
                VoiceModelLoadMode.Smart -> R.string.voice_models_load_mode_summary_smart
                VoiceModelLoadMode.Resident -> R.string.voice_models_load_mode_summary_resident
            }
        )
        val behavior = prefs.keyboard.spaceKeyLongPressBehavior.getValue()
        val keyboardReady = behavior == SpaceLongPressBehavior.VoiceInput
        keyboardMethodButton.text = ctx.getString(
            R.string.voice_models_keyboard_method_current,
            ctx.getString(behavior.stringRes)
        )
        keyboardMethodSummary.text = ctx.getString(
            if (keyboardReady) R.string.voice_models_keyboard_method_summary_on
            else R.string.voice_models_keyboard_method_summary_off
        )
        val delayIndex = endDelayIndex(prefs.internal.voiceInputEndDelayMs.getValue())
        endDelayButton.text = ctx.getString(
            R.string.voice_models_end_delay_current,
            getString(END_DELAY_LABELS[delayIndex])
        )
    }

    private fun endDelayIndex(value: Int): Int =
        END_DELAY_VALUES.indexOf(value).let { if (it >= 0) it else END_DELAY_DEFAULT_INDEX }

    private fun showEndDelayDialog() {
        val ctx = context ?: return
        val pref = AppPrefs.getInstance().internal.voiceInputEndDelayMs
        val labels = END_DELAY_LABELS.map { getString(it) }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle(R.string.voice_models_end_delay_dialog)
            .setSingleChoiceItems(labels, endDelayIndex(pref.getValue())) { dialog, which ->
                pref.setValue(END_DELAY_VALUES[which])
                dialog.dismiss()
                refreshVoiceControls()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun loadModeLabel(mode: VoiceModelLoadMode): Int = when (mode) {
        VoiceModelLoadMode.Off -> R.string.voice_models_load_mode_off
        VoiceModelLoadMode.Smart -> R.string.voice_models_load_mode_smart
        VoiceModelLoadMode.Resident -> R.string.voice_models_load_mode_resident
    }

    private fun showLoadModeDialog() {
        val ctx = context ?: return
        val pref = AppPrefs.getInstance().internal.voiceModelLoadMode
        val modes = VoiceModelLoadMode.values()
        val labels = modes.map { getString(loadModeLabel(it)) }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle(R.string.voice_models_load_mode_dialog)
            .setSingleChoiceItems(labels, modes.indexOf(pref.getValue())) { dialog, which ->
                val selected = modes[which]
                if (selected != pref.getValue()) {
                    pref.setValue(selected)
                    VoiceModelPreloader.onVoiceSettingsChanged(requireContext().applicationContext)
                }
                dialog.dismiss()
                refreshVoiceControls()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showKeyboardMethodDialog() {
        val ctx = context ?: return
        val pref = AppPrefs.getInstance().keyboard.spaceKeyLongPressBehavior
        val behaviors = SpaceLongPressBehavior.values()
        val labels = behaviors.map { getString(it.stringRes) }.toTypedArray()
        AlertDialog.Builder(ctx)
            .setTitle(R.string.voice_models_keyboard_method_dialog)
            .setSingleChoiceItems(labels, behaviors.indexOf(pref.getValue())) { dialog, which ->
                pref.setValue(behaviors[which])
                dialog.dismiss()
                refreshVoiceControls()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            requireContext(),
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    private fun refreshPermissionButton() {
        val granted = hasMicPermission()
        permissionButton.setText(
            if (granted) R.string.voice_models_permission_granted
            else R.string.voice_models_permission_grant
        )
        permissionButton.isEnabled = !granted
        permissionButton.alpha = if (granted) 0.6f else 1f
    }

    private fun importModel(uri: Uri) {
        if (importing) return
        importing = true
        importGeneration += 1
        val generation = importGeneration
        importButton.isEnabled = false
        val ctx = requireContext()
        val appCtx = ctx.applicationContext
        statusText.visibility = View.VISIBLE
        statusText.text = ctx.getString(R.string.voice_models_importing_progress, 0)
        progressBar.visibility = View.VISIBLE
        progressBar.progress = 0
        var lastReported = -1
        val onProgress: (Int) -> Unit = { percent ->
            if (percent != lastReported) {
                lastReported = percent
                activity?.runOnUiThread {
                    if (!isAdded || view == null || !importing || generation != importGeneration) {
                        return@runOnUiThread
                    }
                    progressBar.progress = percent
                    statusText.text = ctx.getString(R.string.voice_models_importing_progress, percent)
                }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val spec = withContext(Dispatchers.IO) {
                    VoiceModelManager.importArchive(appCtx, uri, onProgress)
                }
                if (!isAdded) return@launch
                progressBar.progress = 100
                progressBar.visibility = View.GONE
                statusText.visibility = View.VISIBLE
                statusText.text = ctx.getString(
                    R.string.voice_models_imported,
                    ctx.getString(spec.nameRes)
                )
                rebuildCards()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isAdded) return@launch
                progressBar.visibility = View.GONE
                statusText.visibility = View.GONE
                AlertDialog.Builder(ctx)
                    .setTitle(R.string.voice_models_import_failed_title)
                    .setMessage(e.message ?: ctx.getString(R.string.voice_import_corrupt))
                    .setPositiveButton(android.R.string.ok, null)
                    .show()
            } finally {
                importing = false
                importButton.isEnabled = true
                progressBar.visibility = View.GONE
            }
        }
    }

    private fun rebuildCards() {
        val ctx = requireContext()
        modelList.removeAllViews()
        val activeId = VoiceModelManager.activeModel(ctx)?.id
        if (VoiceModelManager.installedModels(ctx).isEmpty()) {
            modelList.addView(
                textView(
                    ctx,
                    getString(R.string.voice_models_none_installed),
                    13f,
                    color = secondaryColor(ctx)
                ).apply {
                    setPadding(0, 0, 0, dp(ctx, 8))
                }
            )
        }
        addGroupHeader(
            ctx,
            R.string.voice_models_group_offline,
            R.string.voice_models_group_offline_desc
        )
        VoiceModelCatalog.models.filter { !it.isStreaming }.forEach { spec ->
            modelList.addView(buildCard(ctx, spec, activeId))
        }
        addGroupHeader(
            ctx,
            R.string.voice_models_group_streaming,
            R.string.voice_models_group_streaming_desc
        )
        VoiceModelCatalog.models.filter { it.isStreaming }.forEach { spec ->
            modelList.addView(buildCard(ctx, spec, activeId))
        }
    }

    private fun addGroupHeader(ctx: Context, titleRes: Int, descRes: Int) {
        modelList.addView(
            textView(ctx, getString(titleRes), 16f, bold = true, color = primaryColor(ctx)).apply {
                setPadding(0, dp(ctx, 4), 0, dp(ctx, 4))
            }
        )
        modelList.addView(
            textView(ctx, getString(descRes), 13f, color = secondaryColor(ctx)).apply {
                setLineSpacing(0f, 1.15f)
                setPadding(0, 0, 0, dp(ctx, 10))
            }
        )
    }

    private fun buildCard(ctx: Context, spec: VoiceModelSpec, activeId: String?): View {
        val installed = VoiceModelManager.isInstalled(ctx, spec)
        val active = installed && activeId == spec.id
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_voice_model_card)
            elevation = dp(ctx, 1).toFloat()
            setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 14))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(ctx, 12) }
        }

        card.addView(
            textView(ctx, getString(spec.nameRes), 17f, bold = true, color = cardPrimaryColor())
        )
        card.addView(
            textView(ctx, getString(spec.descriptionRes), 14f, color = cardPrimaryColor()).apply {
                setLineSpacing(0f, 1.15f)
                setPadding(0, dp(ctx, 6), 0, 0)
            }
        )
        card.addView(
            textView(
                ctx,
                getString(
                    R.string.voice_models_install_size,
                    formatBytes(spec.archiveSizeBytes),
                    formatBytes(spec.installedSizeBytes)
                ),
                13f,
                color = cardSecondaryColor()
            ).apply { setPadding(0, dp(ctx, 8), 0, 0) }
        )
        card.addView(
            textView(
                ctx,
                getString(R.string.voice_models_accuracy, getString(spec.accuracyRes)),
                13f,
                bold = true,
                color = cardPrimaryColor()
            ).apply { setPadding(0, dp(ctx, 6), 0, 0) }
        )
        card.addView(
            textView(ctx, getString(spec.accuracyDetailRes), 13f, color = cardSecondaryColor()).apply {
                setLineSpacing(0f, 1.15f)
                setPadding(0, dp(ctx, 2), 0, 0)
            }
        )

        val statusRes = when {
            active -> R.string.voice_models_status_active
            installed -> R.string.voice_models_status_installed
            else -> R.string.voice_models_status_not_installed
        }
        card.addView(
            textView(ctx, getString(statusRes), 13f, bold = true, color = accentColor(ctx)).apply {
                setPadding(0, dp(ctx, 8), 0, 0)
            }
        )

        val linkRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(ctx, 8), 0, 0)
        }
        linkRow.addView(
            actionButton(ctx, getString(R.string.voice_models_open_download)) {
                openDownloadPage(ctx, spec)
            },
            rowButtonParams(ctx)
        )
        linkRow.addView(
            actionButton(ctx, getString(R.string.voice_models_copy_link)) {
                copyLink(ctx, spec)
            },
            rowButtonParams(ctx)
        )
        card.addView(linkRow)

        if (installed) {
            val actionRow = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(ctx, 4), 0, 0)
            }
            if (!active) {
                actionRow.addView(
                    actionButton(ctx, getString(R.string.voice_models_set_active)) {
                        VoiceModelManager.setActive(ctx, spec)
                        rebuildCards()
                    },
                    rowButtonParams(ctx)
                )
            }
            actionRow.addView(
                actionButton(ctx, getString(R.string.voice_models_delete)) {
                    confirmDelete(ctx, spec)
                },
                rowButtonParams(ctx)
            )
            if (actionRow.childCount > 0) card.addView(actionRow)
        }
        return card
    }

    private fun confirmDelete(ctx: Context, spec: VoiceModelSpec) {
        AlertDialog.Builder(ctx)
            .setTitle(R.string.voice_models_delete_title)
            .setMessage(getString(R.string.voice_models_delete_message, getString(spec.nameRes)))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.voice_models_delete) { _, _ ->
                val appCtx = ctx.applicationContext
                viewLifecycleOwner.lifecycleScope.launch {
                    val deleted = withContext(Dispatchers.IO) {
                        VoiceModelManager.delete(appCtx, spec)
                    }
                    if (deleted) ctx.toast(R.string.voice_models_deleted)
                    rebuildCards()
                }
            }
            .show()
    }

    private fun openDownloadPage(ctx: Context, spec: VoiceModelSpec) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(spec.downloadUrl)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            copyLink(ctx, spec)
            ctx.toast(R.string.voice_models_no_browser)
        }
    }

    private fun copyLink(ctx: Context, spec: VoiceModelSpec) {
        val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(
            ClipData.newPlainText(ctx.getString(spec.nameRes), spec.downloadUrl)
        )
        ctx.toast(R.string.voice_models_link_copied)
    }

    private fun rowButtonParams(ctx: Context) = LinearLayout.LayoutParams(
        0,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        1f
    ).apply { marginEnd = dp(ctx, 4) }

    private fun actionButton(ctx: Context, label: String, action: () -> Unit): Button =
        Button(ctx).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4))
            setOnClickListener { action() }
        }

    private fun textView(
        ctx: Context,
        value: CharSequence,
        sizeSp: Float,
        bold: Boolean = false,
        color: Int? = null
    ): TextView = TextView(ctx).apply {
        text = value
        textSize = sizeSp
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setTextColor(color ?: primaryColor(ctx))
    }

    private fun colorAttr(ctx: Context, attr: Int, fallback: Int): Int {
        val tv = TypedValue()
        if (!ctx.theme.resolveAttribute(attr, tv, true)) return fallback
        return if (tv.resourceId != 0) ContextCompat.getColor(ctx, tv.resourceId) else tv.data
    }

    private fun primaryColor(ctx: Context): Int =
        colorAttr(ctx, android.R.attr.textColorPrimary, 0xDE000000.toInt())

    private fun secondaryColor(ctx: Context): Int =
        colorAttr(ctx, android.R.attr.textColorSecondary, 0x99000000.toInt())

    // Model cards intentionally use a white background in both light and dark themes,
    // so their text colors are fixed dark instead of following the theme.
    private fun cardPrimaryColor(): Int = 0xDE000000.toInt()

    private fun cardSecondaryColor(): Int = 0x99000000.toInt()

    private fun accentColor(ctx: Context): Int =
        colorAttr(ctx, android.R.attr.colorAccent, 0xFF1976D2.toInt())

    private fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private fun formatBytes(bytes: Long): String {
        val mib = bytes / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", mib)
    }

    companion object {
        private val END_DELAY_VALUES = listOf(0, 500, 1000, 1500, 2000, 3000)
        private const val END_DELAY_DEFAULT_INDEX = 2
        private val END_DELAY_LABELS = listOf(
            R.string.voice_models_end_delay_0,
            R.string.voice_models_end_delay_0_5,
            R.string.voice_models_end_delay_1,
            R.string.voice_models_end_delay_1_5,
            R.string.voice_models_end_delay_2,
            R.string.voice_models_end_delay_3
        )
    }
}