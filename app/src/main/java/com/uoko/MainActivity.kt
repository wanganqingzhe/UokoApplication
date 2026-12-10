package com.uoko

import android.content.Intent
import android.os.Bundle
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.uoko.core.common.route.AppActions
import com.uoko.core.ui.base.BaseActivity
import com.uoko.databinding.ActivityMainBinding
import com.uoko.feature.appmanager.ui.AppManagerFragment
import com.uoko.feature.emergency.watch.EmergencyWatchdog
import com.uoko.feature.gallery.ui.GalleryFragment
import com.uoko.feature.home.ui.HomeFragment
import com.uoko.feature.home.ui.HomeHost
import com.uoko.feature.privacy.ui.PrivacyFragment
import kotlin.math.abs

class MainActivity : BaseActivity<ActivityMainBinding>(), HomeHost {

    private var syncingFromPager = false

    override fun createBinding(): ActivityMainBinding = ActivityMainBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.viewPager.adapter = MainPagerAdapter()
        binding.viewPager.isUserInputEnabled = true
        binding.viewPager.offscreenPageLimit = 3
        binding.viewPager.setPageTransformer { page, position ->
            val distance = abs(position)
            page.alpha = 1f - (distance * 0.25f).coerceIn(0f, 1f)
            page.translationY = distance * 8f * resources.displayMetrics.density
        }

        binding.bottomNav.setOnItemSelectedListener { item ->
            if (!syncingFromPager) {
                binding.viewPager.setCurrentItem(tabOf(item.itemId), true)
            }
            true
        }

        binding.viewPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    val itemId = itemIdOf(position)
                    if (binding.bottomNav.selectedItemId != itemId) {
                        syncingFromPager = true
                        binding.bottomNav.selectedItemId = itemId
                        syncingFromPager = false
                    }
                }
            }
        )


        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val safe = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.updatePadding(
                left = safe.left,
                top = safe.top,
                right = safe.right,
                bottom = safe.bottom
            )
            insets
        }

        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        runCatching { EmergencyWatchdog.sync(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun switchTab(tab: Int) {
        select(tab)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == AppActions.OPEN_TAB) {
            select(intent.getIntExtra(AppActions.EXTRA_TAB, AppActions.Tabs.HOME))
        }
    }

    private fun select(tab: Int) {
        val index = tab.coerceIn(0, AppActions.Tabs.PRIVACY)
        val current = binding.viewPager.currentItem
        if (current != index) {
            binding.viewPager.setCurrentItem(index, true)
        }
        val itemId = itemIdOf(index)
        if (binding.bottomNav.selectedItemId != itemId) {
            binding.bottomNav.selectedItemId = itemId
        }
    }

    private fun tabOf(itemId: Int): Int = when (itemId) {
        R.id.tab_media -> AppActions.Tabs.MEDIA
        R.id.tab_apps -> AppActions.Tabs.APPS
        R.id.tab_privacy -> AppActions.Tabs.PRIVACY
        else -> AppActions.Tabs.HOME
    }

    private fun itemIdOf(tab: Int): Int = when (tab) {
        AppActions.Tabs.MEDIA -> R.id.tab_media
        AppActions.Tabs.APPS -> R.id.tab_apps
        AppActions.Tabs.PRIVACY -> R.id.tab_privacy
        else -> R.id.tab_home
    }

    private inner class MainPagerAdapter : FragmentStateAdapter(this) {

        override fun getItemCount(): Int = 4

        override fun createFragment(position: Int): Fragment = when (position) {
            AppActions.Tabs.MEDIA -> GalleryFragment()
            AppActions.Tabs.APPS -> AppManagerFragment()
            AppActions.Tabs.PRIVACY -> PrivacyFragment()
            else -> HomeFragment()
        }
    }
}
