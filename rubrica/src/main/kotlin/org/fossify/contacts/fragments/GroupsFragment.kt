package org.fossify.contacts.fragments

import android.content.Context
import android.util.AttributeSet
import org.fossify.commons.helpers.TAB_GROUPS
import org.fossify.contacts.activities.SimpleActivity
import org.fossify.contacts.databinding.FragmentGroupsBinding
import org.fossify.contacts.databinding.FragmentLayoutBinding
import org.fossify.contacts.dialogs.CreateNewGroupDialog
import org.fossify.contacts.interfaces.RefreshContactsListener

class GroupsFragment(context: Context, attributeSet: AttributeSet) : MyViewPagerFragment<MyViewPagerFragment.FragmentLayout>(context, attributeSet) {

    private lateinit var binding: FragmentGroupsBinding

    override fun onFinishInflate() {
        super.onFinishInflate()
        binding = FragmentGroupsBinding.bind(this)
        innerBinding = FragmentLayout(FragmentLayoutBinding.bind(binding.root))
    }

    override fun fabClicked() {
        finishActMode()
        showNewGroupsDialog()
    }

    override fun placeholderClicked() {
        showNewGroupsDialog()
    }

    private fun showNewGroupsDialog() {
        CreateNewGroupDialog(activity as SimpleActivity) {
            (activity as? RefreshContactsListener)?.refreshContacts(TAB_GROUPS)
        }
    }
}
