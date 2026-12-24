package com.alfifi.tvtracker.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.alfifi.tvtracker.core.notifications.NotificationTestSender
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Debug-only trigger for the emulator notification proof (`scripts/emu.sh notify`): sends the
 * app's own test notification through the real renderer, channel and tray without any
 * user-facing button in the release UI.
 */
class DebugNotifyReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val entryPoint = EntryPointAccessors.fromApplication(
            context.applicationContext,
            DebugNotifyEntryPoint::class.java,
        )
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                entryPoint.notificationTestSender().send()
            } finally {
                pending.finish()
            }
        }
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DebugNotifyEntryPoint {
    fun notificationTestSender(): NotificationTestSender
}
