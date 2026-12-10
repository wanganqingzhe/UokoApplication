package com.uoko.feature.gallery.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.TrashEntry
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.observeState
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ActivityRecycleBinBinding
import com.uoko.feature.gallery.ui.adapter.TrashEntryAdapter

class RecycleBinActivity : BaseActivity<ActivityRecycleBinBinding>() {

    private val viewModel: RecycleBinViewModel by viewModels {
        VmFactory { RecycleBinViewModel(ServiceLocator.require()) }
    }

    private lateinit var adapter: TrashEntryAdapter

    override fun createBinding(): ActivityRecycleBinBinding =
        ActivityRecycleBinBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        adapter = TrashEntryAdapter(
            onRestore = { entry -> viewModel.restore(entry.id) },
            onPurge = { entry -> confirmPurge(entry) }
        )
        binding.rvTrash.layoutManager = LinearLayoutManager(this)
        binding.rvTrash.adapter = adapter
        binding.btnBack.setOnClickListener { finish() }

        observeState(viewModel.state) { state ->
            adapter.submitList(state.entries)
            binding.tvSubtitle.text = if (state.entries.isEmpty()) {
                getString(R.string.trash_empty)
            } else {
                getString(
                    R.string.trash_subtitle,
                    state.entries.size,
                    FormatUtils.formatFileSize(state.totalBytes)
                )
            }
            binding.emptyState.isVisible = state.isEmpty
            if (state.isEmpty) {
                binding.emptyState.render(
                    icon = com.uoko.core.ui.R.drawable.ic_trash,
                    title = getString(R.string.trash_empty)
                )
            }
        }

        collectEvents(viewModel.events) { message ->
            AppToast.show(this, message)
        }

        viewModel.load()
    }

    private fun confirmPurge(entry: TrashEntry) {
        ConfirmSheet.show(
            context = this,
            title = R.string.trash_purge,
            message = getString(R.string.trash_purge_confirm),
            confirmText = R.string.trash_purge,
            eyebrow = com.uoko.core.ui.R.string.sheet_eyebrow_irreversible,
            danger = true
        ) { viewModel.purge(entry.id) }
    }
}
