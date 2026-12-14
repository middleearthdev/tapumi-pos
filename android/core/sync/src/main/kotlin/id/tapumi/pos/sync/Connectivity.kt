package id.tapumi.pos.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether the tablet has a validated internet connection, for the header only; selling never waits on it. */
class Connectivity(
    context: Context
) {
    private val cm = context.getSystemService(ConnectivityManager::class.java)
    private val state = MutableStateFlow(isOnline(cm.activeNetwork))
    val online: StateFlow<Boolean> = state.asStateFlow()

    init {
        cm.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(
                    network: Network,
                    caps: NetworkCapabilities
                ) {
                    state.value = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                }

                override fun onLost(network: Network) {
                    state.value = false
                }
            }
        )
    }

    private fun isOnline(network: Network?): Boolean =
        cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
}
