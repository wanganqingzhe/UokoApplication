package com.uoko.feature.appmanager.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.uoko.core.common.util.FormatUtils
import com.uoko.core.data.model.AppEntry
import com.uoko.core.data.model.RiskLevel
import com.uoko.core.ui.R as UiR
import com.uoko.feature.appmanager.R
import com.uoko.feature.appmanager.databinding.ItemAppBinding

enum class AppRowAction { OPEN, MORE }

class AppListAdapter(
    private val onAction: (AppEntry, AppRowAction) -> Unit
) : ListAdapter<AppEntry, AppListAdapter.VH>(DIFF) {

    class VH(val binding: ItemAppBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAppBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: VH, position: Int) {
        val app = getItem(position)
        val context = holder.binding.root.context
        with(holder.binding) {
            loadIcon(ivIcon, app.packageName)
            tvName.text = app.appName

            val permissionSummary = app.permissions.size.takeIf { it > 0 }
                ?.let { context.getString(R.string.appmanager_permission_count, it) }
                ?: context.getString(R.string.appmanager_permission_missing)
            tvMeta.text = context.getString(R.string.appmanager_meta, app.category.label, permissionSummary)
            tvSize.isVisible = app.totalBytes > 0L
            if (tvSize.isVisible) tvSize.text = FormatUtils.formatFileSize(app.totalBytes)

            val badges = buildList {
                if (app.riskLevel != RiskLevel.NORMAL) add(app.riskLevel.label)
                app.lifecycleHints.forEach { add(it.label) }
            }
            if (badges.isEmpty()) {
                tvBadge.visibility = View.GONE
            } else {
                tvBadge.visibility = View.VISIBLE
                tvBadge.text = badges.distinct().joinToString(" · ")
                tvBadge.setTextColor(
                    ContextCompat.getColor(
                        context,
                        if (app.riskLevel != RiskLevel.NORMAL) UiR.color.amber else UiR.color.ink_secondary
                    )
                )
            }

            rowApp.tag = "apps.item.open"
            btnMore.tag = "apps.item.more"
            rowApp.contentDescription =
                context.getString(R.string.appmanager_item_open_desc, app.appName)
            btnMore.contentDescription =
                context.getString(R.string.appmanager_item_more_desc, app.appName)

            rowApp.setOnClickListener { onAction(app, AppRowAction.OPEN) }
            btnMore.setOnClickListener { onAction(app, AppRowAction.MORE) }
        }
    }

    private fun loadIcon(target: ImageView, packageName: String) {
        val loaded = runCatching {
            target.context.packageManager.getApplicationIcon(packageName)
        }.getOrNull()
        if (loaded != null) {
            target.setImageDrawable(loaded)
        } else {
            target.setImageResource(UiR.drawable.core_ui_thumb_placeholder)
        }
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<AppEntry>() {
            override fun areItemsTheSame(oldItem: AppEntry, newItem: AppEntry) =
                oldItem.packageName == newItem.packageName

            override fun areContentsTheSame(oldItem: AppEntry, newItem: AppEntry) =
                oldItem.appName == newItem.appName &&
                    oldItem.riskLevel == newItem.riskLevel &&
                    oldItem.lifecycleHints == newItem.lifecycleHints &&
                    oldItem.totalBytes == newItem.totalBytes
        }
    }
}
