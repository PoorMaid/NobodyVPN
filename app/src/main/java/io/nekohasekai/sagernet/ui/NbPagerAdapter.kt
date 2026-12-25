package io.nekohasekai.sagernet.ui

import android.util.SparseArray
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import java.lang.ref.WeakReference

class NbPagerAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {

    private val created = SparseArray<WeakReference<Fragment>>()

    var onServersConnected: (() -> Unit)? = null

    override fun getItemCount(): Int = 4

    override fun createFragment(position: Int): Fragment {
        val fragment = when (position) {
            0 -> HomeFragment()
            1 -> ConnectFragment()
            2 -> io.nekohasekai.sagernet.nobody.ServersFragment().also { servers ->
                servers.onSwitchToConnect = { onServersConnected?.invoke() }
            }
            else -> AntiLostFragment()
        }
        created.put(position, WeakReference(fragment))
        return fragment
    }

    fun home(): HomeFragment? = created[0]?.get() as? HomeFragment

    fun connect(): ConnectFragment? = created[1]?.get() as? ConnectFragment

    fun servers(): io.nekohasekai.sagernet.nobody.ServersFragment? =
        created[2]?.get() as? io.nekohasekai.sagernet.nobody.ServersFragment
}
