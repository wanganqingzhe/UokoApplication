package com.uoko

import android.animation.ValueAnimator
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.view.WindowCompat
import com.uoko.core.data.ServiceLocator
import com.uoko.databinding.ActivitySplashBinding

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private var routed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT

        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (savedInstanceState != null) {
            route()
            return
        }
        playIntro()
    }

    private fun playIntro() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            binding.logoView.settle()
            binding.tvBrand.alpha = 1f
            binding.tvTagline.alpha = 1f
            binding.root.alpha = 0f
            binding.root.animate().alpha(1f).setDuration(REDUCED_MS).withEndAction { route() }.start()
            return
        }

        binding.logoView.play(LOGO_MS) { fadeInCopy() }
    }

    private fun fadeInCopy() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = COPY_MS
            addUpdateListener { anim ->
                val alpha = anim.animatedValue as Float
                binding.tvBrand.alpha = alpha
                binding.tvTagline.alpha = alpha
            }
            doOnEnd { route() }
            start()
        }
    }

    private fun route() {
        if (routed) return
        routed = true
        val settings = ServiceLocator.require().settings.current
        val next = when {
            settings.onboardingDone -> Intent(this, MainActivity::class.java)
            settings.introDone -> Intent(this, OnboardingActivity::class.java)
            else -> Intent(this, IntroActivity::class.java)
        }
        next.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        startActivity(next)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
        finish()
    }

    private companion object {
        const val LOGO_MS = 760L
        const val COPY_MS = 240L

        const val REDUCED_MS = 180L
    }
}
