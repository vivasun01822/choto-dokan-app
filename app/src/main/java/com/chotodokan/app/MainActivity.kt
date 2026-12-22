package com.chotodokan.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.chotodokan.app.data.local.RestoreNotice
import com.chotodokan.app.databinding.ActivityMainBinding
import com.chotodokan.app.ui.guide.GuideController
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Single activity (ADR-01). Opens on হোম when a session exists, otherwise on the login screen. The five tabs live in the bottom
 * navigation: হোম, পণ্য, ইনভয়েস, কাস্টমার and, since A22, সেটিংস.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    /** The step-by-step tips (A20): each screen's tips the first time it opens, while they are on. */
    private lateinit var guide: GuideController

    private val topLevelDestinations = setOf(
        R.id.homeFragment,
        R.id.productListFragment,
        R.id.invoiceListFragment,
        R.id.customerListFragment,
        R.id.settingsFragment,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHost = supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment
        val navController = navHost.navController

        // The graph starts on হোম so the bottom tabs always have হোম as their root.
        // Without a saved session, the login screen replaces it on a fresh start.
        val container = (application as ChotoDokanApp).container
        val settings = container.settingsStore
        guide = GuideController(this, container.guideStore)
        guide.attach()
        val loggedIn = settings.isLoggedIn()
        if (savedInstanceState == null && !loggedIn) {
            navController.navigate(R.id.action_global_login)
        }
        // A restore (M10) restarts the app; say how it went once the new start is showing.
        if (savedInstanceState == null) showRestoreNotice(settings.takeRestoreNotice())

        binding.bottomNav.setupWithNavController(navController)
        // Same path as the system back key, so a screen can ask first (নতুন ইনভয়েস with unsaved lines).
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        observeDestinations(navController)
    }

    /**
     * Opens one of the bottom tabs the same way a tap on it does (হোম's সেটিংস tile uses this), so the
     * tab is marked and Back from it returns to হোম.
     */
    fun openTab(tabId: Int) {
        binding.bottomNav.selectedItemId = tabId
    }

    private fun showRestoreNotice(notice: RestoreNotice?) {
        val message = when (notice ?: return) {
            RestoreNotice.RESTORED -> R.string.restore_notice_done
            RestoreNotice.SAFETY_RESTORED -> R.string.safety_notice_done
            RestoreNotice.ROLLED_BACK -> R.string.restore_notice_rolled_back
            RestoreNotice.FAILED -> R.string.restore_notice_failed
        }
        // No tips over the notice; they start once it is closed.
        guide.paused = true
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_ok, null)
            .setOnDismissListener { guide.paused = false }
            .show()
    }

    private fun observeDestinations(navController: NavController) {
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val isLogin = destination.id == R.id.loginFragment
            val isTopLevel = destination.id in topLevelDestinations

            binding.toolbar.isVisible = !isLogin
            // Show or hide "← ফিরে যান" first, so the name is laid out for the width it really has
            // (a long name then takes its second line instead of being cut).
            binding.backButton.isVisible = !isLogin && !isTopLevel
            binding.toolbarTitle.text = destination.label
            binding.toolbarTitle.requestLayout()
            binding.bottomNav.isVisible = isTopLevel
        }
    }
}
