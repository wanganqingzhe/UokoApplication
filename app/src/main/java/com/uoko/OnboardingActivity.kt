package com.uoko

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import com.uoko.core.data.ServiceLocator
import com.uoko.core.ui.base.BaseActivity
import com.uoko.databinding.ActivityOnboardingBinding

class OnboardingActivity : BaseActivity<ActivityOnboardingBinding>() {

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        renderPermissionState()
    }

    override fun createBinding(): ActivityOnboardingBinding =
        ActivityOnboardingBinding.inflate(layoutInflater)

    override fun onViewReady(savedInstanceState: Bundle?) {
        binding.btnStart.setOnClickListener { complete() }
        binding.btnGrant.setOnClickListener { requestMediaPermission() }
        renderPermissionState()
    }

    private fun requestMediaPermission() {
        val permissions = ServiceLocator.require().mediaSource.requiredPermissions()
        if (permissions.isEmpty()) {
            renderPermissionState()
            return
        }
        mediaPermissionLauncher.launch(permissions)
    }

    private fun renderPermissionState() {
        val granted = ServiceLocator.require().mediaSource.hasPermission()
        binding.tvPermissionState.isVisible = true
        binding.tvPermissionState.setText(
            if (granted) R.string.onboarding_permission_granted
            else R.string.onboarding_permission_denied
        )
        binding.btnGrant.isEnabled = !granted
    }

    private fun complete() {
        ServiceLocator.require().settings.setOnboardingDone()
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }
}
