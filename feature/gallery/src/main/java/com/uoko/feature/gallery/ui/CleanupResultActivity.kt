package com.uoko.feature.gallery.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.core.view.isVisible
import com.uoko.core.common.route.AppActions
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.ServiceLocator
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.observeState
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ActivityCleanupResultBinding

class CleanupResultActivity : BaseActivity<ActivityCleanupResultBinding>() {

    private val viewModel: CleanupResultViewModel by viewModels {
        VmFactory { CleanupResultViewModel(ServiceLocator.require()) }
    }

    override fun createBinding(): ActivityCleanupResultBinding =
        ActivityCleanupResultBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        val batchId = intent.getStringExtra(GalleryExtras.EXTRA_BATCH_ID).orEmpty()

        binding.btnViewTrash.setOnClickListener {
            AppActions.open(this, AppActions.OPEN_RECYCLE_BIN)
        }
        binding.btnUndo.setOnClickListener { viewModel.undo() }
        binding.btnDone.setOnClickListener { finish() }

        observeState(viewModel.state) { state ->
            if (state.loading) return@observeState
            binding.tvFreed.text = getString(
                R.string.cleanup_freed,
                FormatUtils.formatFileSize(state.freedBytes)
            )
            binding.tvCount.text = getString(R.string.cleanup_count, state.count)
            binding.tvNote.text = getString(R.string.cleanup_note, state.days)

            binding.btnUndo.isEnabled = !state.undone && state.count > 0
            binding.btnUndo.isVisible = state.count > 0
            binding.btnViewTrash.isVisible = state.count > 0
        }

        collectEvents(viewModel.events) { message ->
            AppToast.show(this, message)
        }

        if (batchId.isBlank()) {
            binding.tvFreed.text = getString(R.string.cleanup_failed, 0)
            binding.tvCount.text = ""
            binding.tvNote.text = getString(R.string.review_empty)
            binding.btnUndo.isVisible = false
            binding.btnViewTrash.isVisible = false
        } else {
            viewModel.load(batchId)
        }
    }
}
