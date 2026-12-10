package com.uoko.feature.gallery.ui.adapter

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.common.util.TimeUtils
import com.uoko.core.data.model.AlbumSummary
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.core.data.model.IndexedMedia
import com.uoko.core.data.model.MediaTag
import com.uoko.core.ui.media.ThumbnailLoader
import com.uoko.core.ui.util.dp
import com.uoko.core.ui.widget.SquareImageView
import com.uoko.core.ui.R as UiR
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.ItemAlbumBinding
import com.uoko.feature.gallery.databinding.ItemDuplicateGroupBinding
import com.uoko.feature.gallery.databinding.ItemMediaGridBinding

class MediaGridAdapter(
    private val onClick: (IndexedMedia) -> Unit
) : ListAdapter<IndexedMedia, MediaGridAdapter.VH>(DIFF) {

    class VH(val binding: ItemMediaGridBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemMediaGridBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val media = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            ThumbnailLoader.load(ivThumb, media.uri, sensitive = media.isSensitive)

            tvTitle.text = media.displayName.substringBeforeLast('.').ifBlank { media.displayName }
            val dateLabel = if (media.takenAt > 0L) {
                FormatUtils.formatTimestamp(media.takenAt, "M/d")
            } else {
                context.getString(UiR.string.state_unknown)
            }
            tvMeta.text = context.getString(
                R.string.gallery_media_meta,
                dateLabel,
                FormatUtils.formatFileSizeCompact(media.sizeBytes)
            )

            val tag = mediaTagLabel(media)
            tvTag.text = tag
            tvTag.visibility = if (tag.isNullOrBlank()) View.GONE else View.VISIBLE

            if (media.isVideo && media.durationMs > 0) {
                tvDuration.visibility = View.VISIBLE
                tvDuration.text = FormatUtils.formatDuration(media.durationMs)
            } else {
                tvDuration.visibility = View.GONE
            }

            ivSensitive.visibility = if (media.isSensitive) View.VISIBLE else View.GONE
            root.setOnClickListener { onClick(media) }
        }
    }

    private fun mediaTagLabel(media: IndexedMedia): String? = when {
        media.isVideo -> media.tags.firstOrNull { it == MediaTag.SCREEN_RECORDING }?.label
            ?: MediaTag.VIDEO.label
        media.tags.contains(MediaTag.SCREENSHOT) -> MediaTag.SCREENSHOT.label
        else -> media.tags.firstOrNull {
            it != MediaTag.PHOTO && it != MediaTag.CAMERA && it != MediaTag.UNKNOWN
        }?.label
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<IndexedMedia>() {
            override fun areItemsTheSame(oldItem: IndexedMedia, newItem: IndexedMedia) =
                oldItem.mediaId == newItem.mediaId

            override fun areContentsTheSame(oldItem: IndexedMedia, newItem: IndexedMedia) =
                oldItem.isSensitive == newItem.isSensitive && oldItem.tags == newItem.tags
        }
    }
}

class DuplicateGroupAdapter(
    private val onReview: (DuplicateGroup) -> Unit,
    private val onDismiss: (DuplicateGroup) -> Unit
) : ListAdapter<DuplicateGroup, DuplicateGroupAdapter.VH>(DIFF) {

    class VH(val binding: ItemDuplicateGroupBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemDuplicateGroupBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val group = getItem(position)
        with(holder.binding) {
            tvKind.text = group.kind.label
            tvSummary.text = root.context.getString(
                R.string.gallery_duplicate_reclaim,
                group.count,
                FormatUtils.formatFileSize(group.reclaimableBytes)
            )
            tvReason.text = group.explain.firstOrNull()?.text().orEmpty()
            bindThumbs(group)
            btnReview.setOnClickListener { onReview(group) }
            btnDismiss.setOnClickListener { onDismiss(group) }
            root.setOnClickListener { onReview(group) }
        }
    }

    private fun ItemDuplicateGroupBinding.bindThumbs(group: DuplicateGroup) {
        layoutThumbs.removeAllViews()
        group.members.take(4).forEach { member ->
            val size = layoutThumbs.dp(56)
            val container = FrameLayout(layoutThumbs.context).apply {
                layoutParams = ViewGroup.MarginLayoutParams(size, size).apply {
                    marginEnd = layoutThumbs.dp(8)
                }
            }
            val image = SquareImageView(layoutThumbs.context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                contentDescription = null
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                ThumbnailLoader.load(this, member.uri, sensitive = member.isSensitive)
            }
            val frame = MaterialCardView(layoutThumbs.context).apply {
                radius = layoutThumbs.dp(12).toFloat()
                cardElevation = 0f
                strokeWidth = 0
                setCardBackgroundColor(
                    ContextCompat.getColor(context, UiR.color.thumb_placeholder)
                )
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
                addView(image)
            }
            container.addView(frame)

            val isKeep = member.mediaId == group.keepMediaId
            val badge = TextView(layoutThumbs.context).apply {
                text = layoutThumbs.context.getString(
                    if (isKeep) R.string.review_keep_badge else R.string.review_remove_badge
                )
                textSize = 9f
                setTextColor(
                    ContextCompat.getColor(
                        layoutThumbs.context,
                        if (isKeep) UiR.color.on_brand_container else UiR.color.ink_secondary
                    )
                )
                background = GradientDrawable().apply {
                    cornerRadius = layoutThumbs.dp(6).toFloat()
                    setColor(
                        ContextCompat.getColor(
                            layoutThumbs.context,
                            if (isKeep) UiR.color.brand_container else UiR.color.overlay_9
                        )
                    )
                }
                val padH = layoutThumbs.dp(5)
                val padV = layoutThumbs.dp(1)
                setPadding(padH, padV, padH, padV)
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.BOTTOM or Gravity.START
                    marginStart = layoutThumbs.dp(3)
                    bottomMargin = layoutThumbs.dp(3)
                }
            }
            container.addView(badge)
            layoutThumbs.addView(container)
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<DuplicateGroup>() {
            override fun areItemsTheSame(oldItem: DuplicateGroup, newItem: DuplicateGroup) =
                oldItem.groupId == newItem.groupId

            override fun areContentsTheSame(oldItem: DuplicateGroup, newItem: DuplicateGroup) =
                oldItem.members.size == newItem.members.size &&
                    oldItem.reclaimableBytes == newItem.reclaimableBytes
        }
    }
}

class AlbumAdapter(
    private val onClick: (AlbumSummary) -> Unit
) : ListAdapter<AlbumSummary, AlbumAdapter.VH>(DIFF) {

    class VH(val binding: ItemAlbumBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAlbumBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val album = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            ThumbnailLoader.load(ivCover, album.coverUri, sensitive = album.isSensitiveHeavy)
            tvName.text = album.bucketName
            tvCount.text = context.getString(R.string.gallery_album_count, album.count)
            tvMeta.text = if (album.latestAt > 0L) {
                context.getString(
                    R.string.gallery_album_meta,
                    TimeUtils.yearOf(album.latestAt),
                    TimeUtils.relativeTimeLabel(album.latestAt)
                )
            } else {
                context.getString(UiR.string.state_unknown)
            }
            ivLock.visibility = if (album.isSensitiveHeavy) View.VISIBLE else View.GONE
            root.setOnClickListener { onClick(album) }
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<AlbumSummary>() {
            override fun areItemsTheSame(oldItem: AlbumSummary, newItem: AlbumSummary) =
                oldItem.bucketId == newItem.bucketId

            override fun areContentsTheSame(oldItem: AlbumSummary, newItem: AlbumSummary) =
                oldItem.count == newItem.count
        }
    }
}
