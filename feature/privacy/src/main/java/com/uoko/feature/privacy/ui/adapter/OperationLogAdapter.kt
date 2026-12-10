package com.uoko.feature.privacy.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.OperationRecord
import com.uoko.core.ui.R as UiR
import com.uoko.feature.privacy.R
import com.uoko.feature.privacy.databinding.ItemOperationLogBinding

class OperationLogAdapter : ListAdapter<OperationRecord, OperationLogAdapter.VH>(DIFF) {

    class VH(val binding: ItemOperationLogBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemOperationLogBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val record = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            tvType.text = record.typeLabel
            tvTime.text = TimeUtils.formatDateTime(record.createdAt)
            tvSummary.text = record.summary

            val meta = buildList {
                if (record.affectedCount > 0) add(context.getString(UiR.string.unit_items, record.affectedCount))
                if (record.freedBytes > 0) add(FormatUtils.formatFileSize(record.freedBytes))
                record.detail?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
            tvMeta.visibility = if (meta.isEmpty()) View.GONE else View.VISIBLE
            tvMeta.text = meta.joinToString(" · ")

            when {
                record.undone -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = context.getString(R.string.log_undone)
                    tvStatus.setTextColor(ContextCompat.getColor(context, UiR.color.ink_tertiary))
                }

                record.undoable -> {
                    tvStatus.visibility = View.VISIBLE
                    tvStatus.text = context.getString(R.string.log_undoable)
                    tvStatus.setTextColor(ContextCompat.getColor(context, UiR.color.brand))
                }

                else -> tvStatus.visibility = View.GONE
            }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<OperationRecord>() {
            override fun areItemsTheSame(oldItem: OperationRecord, newItem: OperationRecord) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: OperationRecord, newItem: OperationRecord) =
                oldItem.undone == newItem.undone && oldItem.summary == newItem.summary
        }
    }
}
