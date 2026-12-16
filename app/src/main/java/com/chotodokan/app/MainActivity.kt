package com.chotodokan.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.chotodokan.app.databinding.ActivityMainBinding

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
        val loggedIn = (application as ChotoDokanApp).container.settingsStore.isLoggedIn()
        if (savedInstanceState == null && !loggedIn) {
            navController.navigate(R.id.action_global_login)
        }

        binding.bottomNav.setupWithNavController(navController)
        // Same path as the system back key, so a screen can ask first (নতুন ইনভয়েস with unsaved lines).
        binding.backButton.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        observeDestinations(navController)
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
