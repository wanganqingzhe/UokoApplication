package com.uoko.feature.gallery.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.ui.media.ThumbnailLoader
import com.uoko.core.ui.R as UiR
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ItemDuplicateMemberBinding

data class DuplicateMemberRow(
    val media: IndexedMedia,
    val isKeep: Boolean,
    val selected: Boolean
)

class DuplicateMemberAdapter(
    private val onToggle: (Long) -> Unit
) : ListAdapter<DuplicateMemberRow, DuplicateMemberAdapter.VH>(DIFF) {

    class VH(val binding: ItemDuplicateMemberBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemDuplicateMemberBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val row = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            ThumbnailLoader.load(ivThumb, row.media.uri, sensitive = row.media.isSensitive)

            tvName.text = row.media.displayName
            tvMeta.text = buildString {
                append(FormatUtils.formatFileSize(row.media.sizeBytes))
                append(" · ")
                append(TimeUtils.formatDateTime(row.media.takenAt).ifBlank { "时间未知" })
                if (row.media.width > 0 && row.media.height > 0) {
                    append(" · ")
                    append("${row.media.width}×${row.media.height}")
                }
            }

            if (row.isKeep) {
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = context.getString(R.string.review_keep_badge)
                tvBadge.setTextColor(ContextCompat.getColor(context, UiR.color.aqua))
                cbSelect.visibility = View.GONE
            } else {
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = context.getString(R.string.review_remove_badge)
                tvBadge.setTextColor(ContextCompat.getColor(context, UiR.color.ink_secondary))
                cbSelect.visibility = View.VISIBLE
                cbSelect.isChecked = row.selected
            }

            cardMember.strokeColor = ContextCompat.getColor(
                context,
                if (!row.isKeep && row.selected) UiR.color.brand else UiR.color.divider
            )
            root.setOnClickListener { if (!row.isKeep) onToggle(row.media.mediaId) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<DuplicateMemberRow>() {
            override fun areItemsTheSame(oldItem: DuplicateMemberRow, newItem: DuplicateMemberRow) =
                oldItem.media.mediaId == newItem.media.mediaId

            override fun areContentsTheSame(oldItem: DuplicateMemberRow, newItem: DuplicateMemberRow) =
                oldItem == newItem
        }
    }
}
