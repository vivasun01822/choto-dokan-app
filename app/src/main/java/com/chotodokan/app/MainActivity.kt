package com.chotodokan.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.chotodokan.app.data.local.RestoreNotice
import com.chotodokan.app.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Single activity (ADR-01). Opens on হোম when a session exists, otherwise on the login screen. The four tabs live in the bottom navigation.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val topLevelDestinations = setOf(
        R.id.homeFragment,
        R.id.productListFragment,
        R.id.invoiceListFragment,
        R.id.customerListFragment,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val navHost = supportFragmentManager.findFragmentById(R.id.navHost) as NavHostFragment
        val navController = navHost.navController

        // The graph starts on হোম so the bottom tabs always have হোম as their root.
        // Without a saved session, the login screen replaces it on a fresh start.
        val settings = (application as ChotoDokanApp).container.settingsStore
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

    private fun showRestoreNotice(notice: RestoreNotice?) {
        val message = when (notice ?: return) {
            RestoreNotice.RESTORED -> R.string.restore_notice_done
            RestoreNotice.SAFETY_RESTORED -> R.string.safety_notice_done
            RestoreNotice.ROLLED_BACK -> R.string.restore_notice_rolled_back
            RestoreNotice.FAILED -> R.string.restore_notice_failed
        }
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(R.string.dialog_ok, null)
            .show()
    }

    private fun observeDestinations(navController: NavController) {
        navController.addOnDestinationChangedListener { _, destination, _ ->
            val isLogin = destination.id == R.id.loginFragment
            val isTopLevel = destination.id in topLevelDestinations

            binding.toolbar.isVisible = !isLogin
            binding.toolbarTitle.text = destination.label
            binding.backButton.isVisible = !isLogin && !isTopLevel
            binding.bottomNav.isVisible = isTopLevel
        }
    }
}
