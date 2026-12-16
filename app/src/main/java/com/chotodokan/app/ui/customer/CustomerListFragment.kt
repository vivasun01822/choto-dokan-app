package com.chotodokan.app.ui.customer

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import com.chotodokan.app.R
import com.chotodokan.app.databinding.FragmentPlaceholderBinding

/** Placeholder tab for Milestone 1. Replaced by the real screen in a later milestone. */
class CustomerListFragment : Fragment(R.layout.fragment_placeholder) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        FragmentPlaceholderBinding.bind(view).placeholderText.setText(R.string.placeholder_customers)
    }
}
