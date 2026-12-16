package com.chotodokan.app.ui.home

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentHomeBinding

/** Placeholder home with the নতুন ইনভয়েস shortcut. Dashboard cards arrive with reports (M8). */
class HomeFragment : Fragment(R.layout.fragment_home) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val binding = FragmentHomeBinding.bind(view)
        binding.newInvoiceButton.setOnClickListener {
            findNavController().navigate(R.id.action_global_new_invoice)
        }
        binding.settingsButton.setOnClickListener {
            findNavController().navigate(R.id.action_home_to_settings)
        }
    }
}
