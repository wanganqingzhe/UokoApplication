package com.uoko.feature.search.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.QuickAction
import com.uoko.core.data.model.SearchGroup
import com.uoko.core.data.model.SearchGroupType
import com.uoko.core.data.model.MediaTag
import com.uoko.core.ui.R
import com.uoko.core.ui.media.ThumbnailLoader
import com.uoko.feature.applist.util.AppQueryHelper
import com.uoko.feature.search.R as FeatureR
import com.uoko.feature.search.databinding.ItemSearchActionBinding
import com.uoko.feature.search.databinding.ItemSearchAppBinding
import com.uoko.feature.search.databinding.ItemSearchHeaderBinding
import com.uoko.feature.search.databinding.ItemSearchMediaBinding
import com.uoko.feature.search.databinding.ItemSearchNoteBinding

sealed class SearchRow {

    data class Header(val title: String, val subtitle: String?) : SearchRow()

    data class Media(val media: IndexedMedia, val isTop: Boolean = false) : SearchRow()

    data class App(val app: AppEntry) : SearchRow()

    data class Action(val action: QuickAction) : SearchRow()

    data class Note(val text: String) : SearchRow()

    companion object {
        fun flatten(groups: List<SearchGroup>): List<SearchRow> = buildList {
            groups.forEach { group ->
                if (group.isEmpty) return@forEach
                add(Header(group.title, group.subtitle))
                group.media.forEach { add(Media(it, group.type == SearchGroupType.TOP)) }
                group.apps.forEach { add(App(it)) }
                group.actions.forEach { add(Action(it)) }
                group.notes.forEach { add(Note(it)) }
            }
        }
    }
}

class SearchResultAdapter(
    private val onMediaClick: (IndexedMedia) -> Unit,
    private val onAppClick: (AppEntry) -> Unit,
    private val onActionClick: (QuickAction) -> Unit
) : ListAdapter<SearchRow, RecyclerView.ViewHolder>(DIFF) {

    override fun getItemViewType(position: Int): Int = when (getItem(position)) {
        is SearchRow.Header -> TYPE_HEADER
        is SearchRow.Media -> TYPE_MEDIA
        is SearchRow.App -> TYPE_APP
        is SearchRow.Action -> TYPE_ACTION
        is SearchRow.Note -> TYPE_NOTE
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderHolder(ItemSearchHeaderBinding.inflate(inflater, parent, false))
            TYPE_MEDIA -> MediaHolder(ItemSearchMediaBinding.inflate(inflater, parent, false))
            TYPE_APP -> AppHolder(ItemSearchAppBinding.inflate(inflater, parent, false))
            TYPE_ACTION -> ActionHolder(ItemSearchActionBinding.inflate(inflater, parent, false))
            else -> NoteHolder(ItemSearchNoteBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row = getItem(position)) {
            is SearchRow.Header -> (holder as HeaderHolder).bind(row)
            is SearchRow.Media -> (holder as MediaHolder).bind(row.media, row.isTop)
            is SearchRow.App -> (holder as AppHolder).bind(row.app)
            is SearchRow.Action -> (holder as ActionHolder).bind(row.action)
            is SearchRow.Note -> (holder as NoteHolder).bind(row.text)
        }
    }

    inner class HeaderHolder(private val binding: ItemSearchHeaderBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(row: SearchRow.Header) {
            binding.tvTitle.text = row.title
            if (row.subtitle.isNullOrBlank()) {
                binding.tvSubtitle.visibility = View.GONE
            } else {
                binding.tvSubtitle.visibility = View.VISIBLE
                binding.tvSubtitle.text = row.subtitle
            }
        }
    }

    inner class MediaHolder(private val binding: ItemSearchMediaBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(media: IndexedMedia, isTop: Boolean) {
            val context = binding.root.context
            ThumbnailLoader.load(binding.ivThumb, media.uri, sensitive = media.isSensitive)

            binding.tvName.text = media.displayName.ifBlank {
                context.getString(FeatureR.string.search_unnamed_media)
            }

            val type = context.getString(
                if (media.isVideo) FeatureR.string.search_media_type_video
                else FeatureR.string.search_media_type_photo
            )
            val year = if (media.takenAt > 0L) {
                TimeUtils.yearOf(media.takenAt).toString()
            } else {
                context.getString(R.string.state_unknown)
            }
            binding.tvTypeYear.text =
                context.getString(FeatureR.string.search_media_type_year, type, year)

            binding.tvLocation.text = media.bucketName.ifBlank {
                context.getString(FeatureR.string.search_location_unknown)
            }

            val basis = buildList {
                media.tags
                    .filter { it != MediaTag.PHOTO && it != MediaTag.CAMERA && it != MediaTag.UNKNOWN }
                    .take(2)
                    .forEach { add(it.label) }
                if (media.bucketName.isNotBlank()) add(media.bucketName)
            }.joinToString("、")
            binding.tvMeta.text = if (basis.isBlank()) {
                context.getString(FeatureR.string.search_match_basis_none)
            } else {
                context.getString(FeatureR.string.search_match_basis, basis)
            }

            binding.tvRelevance.visibility = if (isTop) View.VISIBLE else View.GONE
            binding.root.setOnClickListener { onMediaClick(media) }
        }
    }

    inner class AppHolder(private val binding: ItemSearchAppBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(app: AppEntry) {
            val icon = runCatching {
                AppQueryHelper.loadAppIcon(binding.root.context, app.packageName)
            }.getOrNull()
            if (icon != null) binding.ivIcon.setImageDrawable(icon)
            else binding.ivIcon.setImageResource(R.drawable.ic_apps)
            binding.tvName.text = app.appName
            binding.tvMeta.text = buildString {
                append(app.category.label)
                append(" · ")
                if (app.sensitivePermissions.isEmpty()) {
                    append("未授予高敏感权限")
                } else {
                    append("已授予")
                    append(app.sensitivePermissions.joinToString("、") { it.label })
                    append("权限")
                }
            }
            binding.root.setOnClickListener { onAppClick(app) }
        }
    }

    inner class ActionHolder(private val binding: ItemSearchActionBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(action: QuickAction) {
            binding.tvTitle.text = action.title
            binding.ivIcon.setImageResource(iconOf(action))
            binding.root.setOnClickListener { onActionClick(action) }
        }

        private fun iconOf(action: QuickAction): Int = when (action) {
            QuickAction.OPEN_DUPLICATES -> R.drawable.ic_trash
            QuickAction.VIEW_APPS -> R.drawable.ic_apps
            QuickAction.SCAN_MEDIA -> R.drawable.ic_scan
            QuickAction.RECYCLE_BIN -> R.drawable.ic_restore
        }
    }

    inner class NoteHolder(private val binding: ItemSearchNoteBinding) :
        RecyclerView.ViewHolder(binding.root) {
        fun bind(text: String) {
            binding.tvNote.text = "· $text"
        }
    }

    private companion object {
        const val TYPE_HEADER = 0
        const val TYPE_MEDIA = 1
        const val TYPE_APP = 2
        const val TYPE_ACTION = 3
        const val TYPE_NOTE = 4

        val DIFF = object : DiffUtil.ItemCallback<SearchRow>() {
            override fun areItemsTheSame(oldItem: SearchRow, newItem: SearchRow): Boolean =
                when {
                    oldItem is SearchRow.Header && newItem is SearchRow.Header -> oldItem.title == newItem.title
                    oldItem is SearchRow.Media && newItem is SearchRow.Media -> oldItem.media.mediaId == newItem.media.mediaId
                    oldItem is SearchRow.App && newItem is SearchRow.App -> oldItem.app.packageName == newItem.app.packageName
                    oldItem is SearchRow.Action && newItem is SearchRow.Action -> oldItem.action == newItem.action
                    oldItem is SearchRow.Note && newItem is SearchRow.Note -> oldItem.text == newItem.text
                    else -> false
                }

            override fun areContentsTheSame(oldItem: SearchRow, newItem: SearchRow): Boolean =
                oldItem == newItem
        }
    }
}
