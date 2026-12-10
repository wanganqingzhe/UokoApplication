package com.uoko

import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.uoko.core.common.route.AppActions
import com.uoko.core.data.ServiceLocator
import com.uoko.core.ui.base.BaseActivity
import com.uoko.databinding.ActivityIntroBinding
import com.uoko.core.ui.R as CoreR
import com.uoko.databinding.ItemIntroPageBinding
import kotlin.math.abs
import kotlin.math.roundToInt

class IntroActivity : BaseActivity<ActivityIntroBinding>() {

    private data class IntroPage(
        val eyebrow: Int,
        val title: Int,
        val desc: Int,
        val bullets: List<Int>,
        val icon: Int,
        val gradient: Int,
        val accent: Int
    )

    private val pages = listOf(
        IntroPage(
            eyebrow = R.string.intro_p1_eyebrow,
            title = R.string.intro_p1_title,
            desc = R.string.intro_p1_desc,
            bullets = listOf(R.string.intro_p1_b1, R.string.intro_p1_b2, R.string.intro_p1_b3),
            icon = CoreR.drawable.ic_media,
            gradient = CoreR.drawable.core_ui_bg_gradient_violet,
            accent = CoreR.color.brand
        ),
        IntroPage(
            eyebrow = R.string.intro_p2_eyebrow,
            title = R.string.intro_p2_title,
            desc = R.string.intro_p2_desc,
            bullets = listOf(R.string.intro_p2_b1, R.string.intro_p2_b2, R.string.intro_p2_b3),
            icon = CoreR.drawable.ic_apps,
            gradient = CoreR.drawable.core_ui_bg_gradient_blue,
            accent = CoreR.color.aqua
        ),
        IntroPage(
            eyebrow = R.string.intro_p3_eyebrow,
            title = R.string.intro_p3_title,
            desc = R.string.intro_p3_desc,
            bullets = listOf(R.string.intro_p3_b1, R.string.intro_p3_b2, R.string.intro_p3_b3),
            icon = CoreR.drawable.core_ui_ic_shield,
            gradient = CoreR.drawable.core_ui_bg_gradient_emergency,
            accent = CoreR.color.amber
        )
    )

    private val dots = mutableListOf<View>()

    private val preview: Boolean
        get() = intent.getBooleanExtra(AppActions.EXTRA_INTRO_PREVIEW, false)

    override fun createBinding(): ActivityIntroBinding = ActivityIntroBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.viewPager.adapter = IntroAdapter()
        binding.viewPager.offscreenPageLimit = 1
        binding.viewPager.setPageTransformer { page, position ->
            page.alpha = 1f - (abs(position) * 0.7f).coerceIn(0f, 1f)
        }
        binding.viewPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) = renderState(position)
            }
        )

        binding.btnNext.setOnClickListener {
            val next = binding.viewPager.currentItem + 1
            if (next < pages.size) {
                binding.viewPager.setCurrentItem(next, true)
            } else {
                continueToOnboarding()
            }
        }

        buildDots()
        renderState(binding.viewPager.currentItem)
    }

    private fun buildDots() {
        binding.dotGroup.removeAllViews()
        dots.clear()
        pages.indices.forEach { index ->
            val dot = View(this)
            dot.layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply {
                marginStart = dp(if (index == 0) 0 else 6)
            }
            dot.setBackgroundResource(R.drawable.bg_intro_dot_inactive)
            binding.dotGroup.addView(dot)
            dots += dot
        }
    }

    private fun renderState(index: Int) {
        dots.forEachIndexed { position, dot ->
            val active = position == index
            val params = dot.layoutParams as LinearLayout.LayoutParams
            params.width = dp(if (active) 18 else 6)
            params.height = dp(6)
            params.marginStart = dp(if (position == 0) 0 else 6)
            dot.layoutParams = params
            dot.setBackgroundResource(
                if (active) R.drawable.bg_intro_dot_active else R.drawable.bg_intro_dot_inactive
            )
        }

        val isLast = index == pages.lastIndex
        binding.btnNext.setText(
            when {
                preview && isLast -> R.string.intro_finish
                isLast -> R.string.intro_start
                else -> R.string.intro_next
            }
        )
    }

    private fun continueToOnboarding() {
        if (preview) {
            finish()
            return
        }
        ServiceLocator.require().settings.setIntroDone()
        startActivity(Intent(this, OnboardingActivity::class.java))
        finish()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class IntroAdapter : RecyclerView.Adapter<IntroHolder>() {

        override fun getItemCount(): Int = pages.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): IntroHolder =
            IntroHolder(
                ItemIntroPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            )

        override fun onBindViewHolder(holder: IntroHolder, position: Int) {
            holder.bind(pages[position])
        }
    }

    private class IntroHolder(
        private val binding: ItemIntroPageBinding
    ) : RecyclerView.ViewHolder(binding.root) {

        fun bind(page: IntroPage) {
            val context = binding.root.context
            binding.hero.setBackgroundResource(page.gradient)
            binding.icon.setImageResource(page.icon)
            binding.icon.imageTintList =
                ColorStateList.valueOf(ContextCompat.getColor(context, CoreR.color.ink))
            binding.tvEyebrow.setText(page.eyebrow)
            binding.tvEyebrow.setTextColor(ContextCompat.getColor(context, page.accent))
            binding.tvTitle.setText(page.title)
            binding.tvDesc.setText(page.desc)

            val rows = listOf(binding.tvBullet1, binding.tvBullet2, binding.tvBullet3)
            rows.forEachIndexed { index, text ->
                val textRes = page.bullets.getOrNull(index)
                val row = text.parent as? View
                row?.isVisible = textRes != null
                text.isVisible = textRes != null
                if (textRes != null) text.setText(textRes)
            }
        }
    }
}
