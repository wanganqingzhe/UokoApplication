package com.uoko.feature.gallery.ui.adapter

import android.net.Uri
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.model.TrashEntry
import com.uoko.core.ui.media.ThumbnailLoader
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ItemTrashEntryBinding
import java.io.File

class TrashEntryAdapter(
    private val onRestore: (TrashEntry) -> Unit,
    private val onPurge: (TrashEntry) -> Unit
) : ListAdapter<TrashEntry, TrashEntryAdapter.VH>(DIFF) {

    class VH(val binding: ItemTrashEntryBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemTrashEntryBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val entry = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            val file = File(entry.trashPath)
            ThumbnailLoader.load(ivThumb, if (file.exists()) Uri.fromFile(file) else null)

            tvName.text = entry.displayName
            tvMeta.text = context.getString(
                R.string.trash_item_meta,
                entry.daysLeft.toInt().coerceAtLeast(0),
                FormatUtils.formatFileSize(entry.sizeBytes)
            )

            btnRestore.setOnClickListener { onRestore(entry) }
            btnPurge.setOnClickListener { onPurge(entry) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<TrashEntry>() {
            override fun areItemsTheSame(oldItem: TrashEntry, newItem: TrashEntry) =
                oldItem.id == newItem.id

            override fun areContentsTheSame(oldItem: TrashEntry, newItem: TrashEntry) =
                oldItem == newItem
        }
    }
}
