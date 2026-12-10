package com.uoko.feature.search.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.inputmethod.EditorInfo
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.QuickAction
import com.uoko.core.data.model.RelaxSuggestion
import com.uoko.core.data.model.SearchChip
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.observeState
import com.uoko.feature.search.R
import com.uoko.feature.search.databinding.ActivitySearchBinding
import com.uoko.feature.search.ui.adapter.SearchResultAdapter
import com.uoko.feature.search.ui.adapter.SearchRow

class SearchActivity : BaseActivity<ActivitySearchBinding>() {

    private val viewModel: SearchViewModel by viewModels {
        VmFactory { SearchViewModel(ServiceLocator.require()) }
    }

    private lateinit var adapter: SearchResultAdapter
    private var chipSignature: String = ""

    override fun createBinding(): ActivitySearchBinding = ActivitySearchBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        adapter = SearchResultAdapter(
            onMediaClick = { media ->
                AppActions.open(this, AppActions.OPEN_MEDIA_DETAIL) {
                    putExtra(AppActions.EXTRA_MEDIA_ID, media.mediaId)
                }
            },
            onAppClick = { app ->
                AppActions.open(this, AppActions.OPEN_APP_DETAIL) {
                    putExtra(AppActions.EXTRA_PACKAGE_NAME, app.packageName)
                }
            },
            onActionClick = ::handleAction
        )
        binding.rvResults.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.topBar.btnTopAction.setOnClickListener {
            AppActions.open(this, AppActions.OPEN_SETTINGS)
        }
        binding.tvSubmit.setOnClickListener { submit() }
        binding.btnClear.setOnClickListener {
            binding.etQuery.setText("")
            viewModel.clearResults()
        }
        binding.btnCheckPermission.setOnClickListener {
            AppActions.open(this, AppActions.OPEN_SETTINGS)
        }
        binding.etQuery.doAfterTextChanged { text ->
            binding.btnClear.visibility = if (text.isNullOrEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        }
        binding.etQuery.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                submit()
                true
            } else {
                false
            }
        }

        setupQuickChips()

        observeState(viewModel.state) { state ->
            renderChips(state.chips)
            if (state.showIdle) {
                binding.etQuery.setText(state.raw)
                renderRecent(state.recent)
            }
            renderResults(state)
        }

        intent.getStringExtra(AppActions.EXTRA_SEARCH_QUERY)?.let { preset ->
            binding.etQuery.setText(preset)
            binding.etQuery.setSelection(preset.length)
            viewModel.submit(preset)
        } ?: run {
            binding.etQuery.requestFocus()
        }
    }

    private fun submit() {
        val query = binding.etQuery.text?.toString().orEmpty()
        if (query.isBlank()) return
        hideKeyboard()
        viewModel.submit(query)
    }


    private fun renderChips(chips: List<SearchChip>) {
        val signature = chips.joinToString("|") { "${it.kind}:${it.label}" }
        binding.scrollChips.visibility = if (chips.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        if (signature == chipSignature) return
        chipSignature = signature
        binding.chipGroupFilters.removeAllViews()
        chips.forEach { chip ->
            binding.chipGroupFilters.addView(
                buildChip(chip.label, closable = true, active = true) { viewModel.removeChip(chip) }
            )
        }
    }

    private fun renderRecent(recent: List<String>) {
        binding.chipGroupRecent.removeAllViews()
        if (recent.isEmpty()) {
            binding.chipGroupRecent.addView(
                buildChip(getString(R.string.search_recent_empty), closable = false) { }
            )
            return
        }
        recent.forEach { keyword ->
            binding.chipGroupRecent.addView(
                buildChip(keyword, closable = false) {
                    binding.etQuery.setText(keyword)
                    viewModel.submit(keyword)
                }
            )
        }
    }

    private fun renderResults(state: SearchUiState) {
        binding.progress.visibility = if (state.searching) android.view.View.VISIBLE else android.view.View.GONE
        binding.scrollIdle.visibility = if (state.showIdle) android.view.View.VISIBLE else android.view.View.GONE

        val showEmpty = state.showEmpty || state.showError
        val rows = SearchRow.flatten(state.groups)
        adapter.submitList(if (showEmpty) emptyList() else rows)
        val hasRows = state.searched && !showEmpty && rows.isNotEmpty()
        binding.rvResults.visibility =
            if (hasRows) android.view.View.VISIBLE else android.view.View.GONE

        val resultCount = rows.filterIsInstance<SearchRow.Media>()
            .map { it.media.mediaId }.toSet().size +
            rows.filterIsInstance<SearchRow.App>()
                .map { it.app.packageName }.toSet().size
        binding.tvResultCount.text = getString(R.string.search_result_count, resultCount)
        binding.resultHeader.visibility =
            if (hasRows) android.view.View.VISIBLE else android.view.View.GONE
        binding.tvAdjustFooter.visibility =
            if (hasRows) android.view.View.VISIBLE else android.view.View.GONE

        binding.layoutEmpty.visibility =
            if (showEmpty) android.view.View.VISIBLE else android.view.View.GONE
        if (!showEmpty) return

        if (state.showError) {
            binding.emptyState.render(
                icon = com.uoko.core.ui.R.drawable.ic_info,
                title = getString(R.string.search_error_title),
                description = getString(R.string.search_error_desc),
                actionText = getString(R.string.search_retry),
                onAction = { viewModel.retry() }
            )
            binding.tvRelaxTitle.visibility = android.view.View.GONE
            binding.chipGroupRelax.visibility = android.view.View.GONE
            binding.btnCheckPermission.visibility = android.view.View.GONE
            return
        }

        binding.chipGroupRelax.visibility = android.view.View.VISIBLE
        binding.btnCheckPermission.visibility = android.view.View.VISIBLE
        binding.emptyState.render(
            icon = com.uoko.core.ui.R.drawable.ic_search,
            title = getString(R.string.search_empty_title),
            description = getString(R.string.search_empty_desc)
        )
        binding.tvRelaxTitle.visibility =
            if (state.relaxations.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        binding.chipGroupRelax.removeAllViews()
        state.relaxations.forEach { suggestion ->
            binding.chipGroupRelax.addView(
                buildChip(suggestion.label, closable = false, active = true) { viewModel.applyRelaxation(suggestion) }
            )
        }
    }

    private fun setupQuickChips() {
        val quick = listOf(
            R.string.search_quick_1,
            R.string.search_quick_2,
            R.string.search_quick_3,
            R.string.search_quick_4
        ).map(::getString)
        quick.forEach { text ->
            binding.chipGroupQuick.addView(
                buildChip(text, closable = false) {
                    binding.etQuery.setText(text)
                    viewModel.submit(text)
                }
            )
        }
    }

    private fun buildChip(
        text: String,
        closable: Boolean,
        active: Boolean = false,
        onClick: () -> Unit
    ): Chip {
        val chip = LayoutInflater.from(this).inflate(
            com.uoko.core.ui.R.layout.core_ui_chip_filter,
            binding.chipGroupFilters,
            false
        ) as Chip
        chip.text = text
        chip.isCheckable = active
        chip.isChecked = active
        chip.isCloseIconVisible = closable
        chip.setCloseIconTint(
            android.content.res.ColorStateList.valueOf(
                ContextCompat.getColor(
                    this,
                    if (active) com.uoko.core.ui.R.color.white
                    else com.uoko.core.ui.R.color.ink_tertiary
                )
            )
        )
        chip.setOnClickListener { onClick() }
        if (closable) {
            chip.setOnCloseIconClickListener { onClick() }
        }
        return chip
    }

    private fun handleAction(action: QuickAction) {
        when (action) {
            QuickAction.OPEN_DUPLICATES ->
                AppActions.open(this, AppActions.OPEN_DUPLICATE_REVIEW)
            QuickAction.RECYCLE_BIN ->
                AppActions.open(this, AppActions.OPEN_RECYCLE_BIN)
            QuickAction.VIEW_APPS ->
                AppActions.openTab(this, AppActions.Tabs.APPS)
            QuickAction.SCAN_MEDIA ->
                AppActions.openTab(this, AppActions.Tabs.MEDIA)
        }
        finish()
    }

    private fun hideKeyboard() {
        val imm = getSystemService(android.content.Context.INPUT_METHOD_SERVICE)
            as? android.view.inputmethod.InputMethodManager
        imm?.hideSoftInputFromWindow(binding.etQuery.windowToken, 0)
    }
}
