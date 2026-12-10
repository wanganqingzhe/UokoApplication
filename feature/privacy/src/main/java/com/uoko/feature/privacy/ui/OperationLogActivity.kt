package com.uoko.feature.privacy.ui

import android.os.Bundle
import androidx.activity.viewModels
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import com.uoko.core.data.ServiceLocator
import com.uoko.core.ui.base.BaseActivity
import com.uoko.core.ui.dialog.ConfirmSheet
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.collectEvents
import com.uoko.core.ui.widget.AppToast
import com.uoko.core.ui.util.observeState
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.ActivityOperationLogBinding
import com.uoko.feature.privacy.ui.adapter.OperationLogAdapter

class OperationLogActivity : BaseActivity<ActivityOperationLogBinding>() {

    private val viewModel: OperationLogViewModel by viewModels {
        VmFactory { OperationLogViewModel(ServiceLocator.require()) }
    }

    private lateinit var adapter: OperationLogAdapter

    override fun createBinding(): ActivityOperationLogBinding =
        ActivityOperationLogBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        adapter = OperationLogAdapter()
        binding.rvLogs.layoutManager = LinearLayoutManager(this)
        binding.rvLogs.adapter = adapter

        binding.btnBack.setOnClickListener { finish() }
        binding.btnClear.setOnClickListener { confirmClear() }

        observeState(viewModel.state) { state ->
            adapter.submitList(state.records)
            binding.tvSubtitle.text = getString(R.string.log_subtitle, state.records.size)
            binding.btnClear.isVisible = state.records.isNotEmpty()

            binding.emptyState.isVisible = state.isEmpty
            if (state.isEmpty) {
                binding.emptyState.render(
                    icon = com.uoko.core.ui.R.drawable.ic_info,
                    title = getString(R.string.log_empty)
                )
            }
        }

        collectEvents(viewModel.events) { message ->
            AppToast.show(this, message)
        }
    }

    private fun confirmClear() {
        ConfirmSheet.show(
            context = this,
            title = R.string.log_clear,
            message = getString(R.string.privacy_clear_log_confirm),
            confirmText = R.string.log_clear,
            danger = true
        ) { viewModel.clear() }
    }
}
