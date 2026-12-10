package com.uoko.feature.gallery.ui

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.fragment.app.viewModels
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.chip.Chip
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.data.model.ScanError
import com.uoko.core.ui.base.BaseFragment
import com.uoko.core.ui.base.VmFactory
import com.uoko.core.ui.util.observeState
import com.uoko.feature.gallery.R
import com.uoko.feature.gallery.databinding.FragmentGalleryBinding
import com.uoko.feature.gallery.ui.adapter.AlbumAdapter
import com.uoko.feature.gallery.ui.adapter.DuplicateGroupAdapter
import com.uoko.feature.gallery.ui.adapter.MediaGridAdapter

class GalleryFragment : BaseFragment<FragmentGalleryBinding>() {

    private val viewModel: GalleryViewModel by viewModels {
        VmFactory { GalleryViewModel(ServiceLocator.require()) }
    }

    private lateinit var mediaAdapter: MediaGridAdapter
    private lateinit var duplicateAdapter: DuplicateGroupAdapter
    private lateinit var albumAdapter: AlbumAdapter

    private val chipIndex = mutableMapOf<Int, GalleryTab>()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        val granted = ServiceLocator.require().mediaSource.hasPermission()
        viewModel.setPermissionState(granted)
        if (granted) viewModel.startScan()
    }

    override fun createBinding(inflater: LayoutInflater, container: ViewGroup?): FragmentGalleryBinding =
        FragmentGalleryBinding.inflate(inflater, container, false)

    override fun onViewReady(savedInstanceState: Bundle?) {
        setupTabs()
        setupRecyclerViews()

        binding.topBar.btnTopAction.setOnClickListener {
            AppActions.open(requireContext(), AppActions.OPEN_SETTINGS)
        }
        binding.cardSearch.setOnClickListener { openSearch() }
        binding.btnGrant.setOnClickListener { requestPermission() }
        binding.btnScan.setOnClickListener { toggleScan() }
        binding.btnScanRetry.setOnClickListener { viewModel.startScan() }
        binding.btnReviewDuplicates.setOnClickListener { viewModel.selectTab(GalleryTab.DUPLICATES) }
        binding.tvIndexStatus.setOnClickListener {
            val state = viewModel.state.value
            if (state.hasPermission && !state.isScanning) viewModel.startScan()
        }

        observeState(viewModel.state) { render(it) }
    }

    private fun setupTabs() {
        binding.chipGroupTabs.removeAllViews()
        chipIndex.clear()
        GalleryTab.entries.forEachIndexed { index, tab ->
            val chip = LayoutInflater.from(requireContext())
                .inflate(com.uoko.core.ui.R.layout.core_ui_chip_filter, binding.chipGroupTabs, false) as Chip
            chip.id = View.generateViewId()
            chip.text = getString(tab.labelRes)
            chip.isChecked = index == 0
            chipIndex[chip.id] = tab
            binding.chipGroupTabs.addView(chip)
        }
        binding.chipGroupTabs.setOnCheckedStateChangeListener { _, checkedIds ->
            checkedIds.firstOrNull()?.let { id -> chipIndex[id]?.let(viewModel::selectTab) }
        }
    }

    private fun setupRecyclerViews() {
        mediaAdapter = MediaGridAdapter { media -> openDetail(media.mediaId) }
        binding.rvMedia.apply {
            layoutManager = GridLayoutManager(requireContext(), 3)
            adapter = mediaAdapter
            setHasFixedSize(false)
        }

        duplicateAdapter = DuplicateGroupAdapter(
            onReview = { group ->
                AppActions.open(requireContext(), AppActions.OPEN_DUPLICATE_REVIEW) {
                    putExtra(AppActions.EXTRA_GROUP_ID, group.groupId)
                }
            },
            onDismiss = { group -> viewModel.dismissGroup(group.groupId) }
        )
        binding.rvDuplicates.apply {
            layoutManager = LinearLayoutManager(requireContext())
            adapter = duplicateAdapter
        }

        albumAdapter = AlbumAdapter { album -> openSearch(album.bucketName) }
        binding.rvAlbums.apply {
            layoutManager = GridLayoutManager(
                requireContext(),
                resources.getInteger(R.integer.album_columns)
            )
            adapter = albumAdapter
        }
    }

    private fun render(state: GalleryUiState) {
        binding.tvIndexStatus.text = if (state.hasIndex) {
            getString(
                R.string.gallery_index_status,
                state.lastIndexedLabel.ifBlank { getString(R.string.gallery_update_just_now) }
            )
        } else {
            getString(R.string.gallery_index_none)
        }

        binding.tvIndexBadge.text = getString(
            if (state.hasIndex) R.string.gallery_index_ok else R.string.gallery_index_none_badge
        )
        binding.tvIndexBadge.setBackgroundResource(
            if (state.hasIndex) com.uoko.core.ui.R.drawable.core_ui_bg_badge_aqua
            else com.uoko.core.ui.R.drawable.core_ui_bg_badge_amber
        )
        binding.tvIndexBadge.setTextColor(
            ContextCompat.getColor(
                requireContext(),
                if (state.hasIndex) com.uoko.core.ui.R.color.on_aqua_container
                else com.uoko.core.ui.R.color.on_amber_container
            )
        )
        binding.tvUpdateLabel.text = getString(
            R.string.gallery_stats_update,
            state.lastIndexedLabel.ifBlank { getString(R.string.gallery_update_just_now) }
        )

        binding.tvStatsMedia.text = state.stats.mediaCount.toString()
        binding.tvStatsShots.text = state.stats.screenshotCount.toString()

        val recentMedia = state.media.firstOrNull()
        binding.tvRecentLabel.text = when {
            recentMedia != null -> getString(
                R.string.gallery_recent_item,
                recentMedia.displayName.substringBeforeLast('.').ifBlank { recentMedia.displayName },
                recentMedia.bucketName.ifBlank { getString(R.string.gallery_album_unknown) }
            )
            state.albums.isNotEmpty() -> getString(
                R.string.gallery_recent_album,
                state.albums.first().bucketName
            )
            else -> getString(R.string.gallery_recent_empty)
        }

        binding.cardPermission.visibility = if (state.showPermissionCard) View.VISIBLE else View.GONE
        binding.cardScanError.visibility = if (state.showScanError) View.VISIBLE else View.GONE
        if (state.showScanError) {
            binding.tvScanError.text =
                getString(R.string.gallery_scan_failed, errorLabel(state.scan.error))
        }
        binding.progress.visibility =
            if (state.loading || state.isScanning) View.VISIBLE else View.GONE
        binding.btnScan.setImageResourceCompat(
            if (state.isScanning) com.uoko.core.ui.R.drawable.ic_pause
            else R.drawable.ic_add
        )

        mediaAdapter.submitList(state.media)
        duplicateAdapter.submitList(state.duplicates)
        albumAdapter.submitList(state.albums)

        val showMedia = state.tab != GalleryTab.DUPLICATES && state.tab != GalleryTab.ALBUMS &&
            state.media.isNotEmpty()
        val showDuplicates = state.tab == GalleryTab.DUPLICATES && state.duplicates.isNotEmpty()
        val showAlbums = state.tab == GalleryTab.ALBUMS && state.albums.isNotEmpty()

        binding.rvMedia.visibility = if (showMedia) View.VISIBLE else View.GONE
        binding.rvDuplicates.visibility = if (showDuplicates) View.VISIBLE else View.GONE
        binding.rvAlbums.visibility = if (showAlbums) View.VISIBLE else View.GONE

        binding.emptyState.visibility = if (state.showEmpty) View.VISIBLE else View.GONE
        if (state.showEmpty) {
            binding.emptyState.render(
                icon = com.uoko.core.ui.R.drawable.ic_media,
                title = emptyText(state.tab),
                description = if (!state.hasIndex) getString(R.string.gallery_index_empty) else null,
                actionText = if (!state.hasIndex) getString(R.string.gallery_empty_action_scan) else null,
                onAction = { viewModel.startScan() }
            )
        }

        renderSection(state.tab)
        syncChip(state.tab)
    }

    private fun renderSection(tab: GalleryTab) {
        binding.sectionContent.tvSectionEyebrow.text = getString(
            when (tab) {
                GalleryTab.ALL -> R.string.gallery_eyebrow_all
                GalleryTab.DUPLICATES -> R.string.gallery_eyebrow_duplicates
                GalleryTab.SCREENSHOTS -> R.string.gallery_eyebrow_screenshots
                GalleryTab.SENSITIVE -> R.string.gallery_eyebrow_sensitive
                GalleryTab.VIDEOS -> R.string.gallery_eyebrow_videos
                GalleryTab.ALBUMS -> R.string.gallery_eyebrow_albums
            }
        )
        binding.sectionContent.tvSectionTitle.setText(
            when (tab) {
                GalleryTab.ALL -> R.string.gallery_section_all
                GalleryTab.DUPLICATES -> R.string.gallery_section_duplicates
                GalleryTab.SCREENSHOTS -> R.string.gallery_section_screenshots
                GalleryTab.SENSITIVE -> R.string.gallery_section_sensitive
                GalleryTab.VIDEOS -> R.string.gallery_section_videos
                GalleryTab.ALBUMS -> R.string.gallery_section_albums
            }
        )
        binding.sectionContent.tvSectionAction.apply {
            text = getString(R.string.gallery_section_albums_action)
            visibility = if (tab == GalleryTab.ALBUMS || tab == GalleryTab.ALL) {
                View.VISIBLE
            } else {
                View.GONE
            }
            setOnClickListener { viewModel.selectTab(GalleryTab.ALBUMS) }
        }
    }

    private fun syncChip(tab: GalleryTab) {
        val target = chipIndex.entries.firstOrNull { it.value == tab }?.key ?: return
        if (binding.chipGroupTabs.checkedChipId != target) {
            binding.chipGroupTabs.check(target)
        }
    }

    private fun errorLabel(error: ScanError?): String = when (error) {
        ScanError.PERMISSION_DENIED -> getString(R.string.gallery_error_permission)
        ScanError.MEDIA_QUERY_FAILED -> getString(R.string.gallery_error_media)
        ScanError.DATABASE_FAILED -> getString(R.string.gallery_error_database)
        ScanError.STORAGE_FULL -> getString(R.string.gallery_error_storage)
        else -> getString(R.string.gallery_error_unknown)
    }

    private fun emptyText(tab: GalleryTab): String = getString(
        when (tab) {
            GalleryTab.ALL -> R.string.gallery_empty_all
            GalleryTab.DUPLICATES -> R.string.gallery_empty_duplicates
            GalleryTab.SCREENSHOTS -> R.string.gallery_empty_screenshots
            GalleryTab.SENSITIVE -> R.string.gallery_empty_sensitive
            GalleryTab.VIDEOS -> R.string.gallery_empty_videos
            GalleryTab.ALBUMS -> R.string.gallery_empty_albums
        }
    )

    private fun toggleScan() {
        if (viewModel.state.value.isScanning) viewModel.pauseScan() else viewModel.startScan()
    }

    private fun openSearch(query: String? = null) {
        AppActions.open(requireContext(), AppActions.OPEN_SEARCH) {
            query?.let { putExtra(AppActions.EXTRA_SEARCH_QUERY, it) }
        }
    }

    private fun openDetail(mediaId: Long) {
        AppActions.open(requireContext(), AppActions.OPEN_MEDIA_DETAIL) {
            putExtra(AppActions.EXTRA_MEDIA_ID, mediaId)
        }
    }

    private fun requestPermission() {
        val permissions = ServiceLocator.require().mediaSource.requiredPermissions()
        if (permissions.isEmpty()) return
        permissionLauncher.launch(permissions)
    }

    private fun android.widget.FrameLayout.setImageResourceCompat(iconRes: Int) {
        (getChildAt(0) as? android.widget.ImageView)?.setImageResource(iconRes)
    }
}
