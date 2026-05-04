package com.cola.callblock

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.telecom.PhoneAccountHandle
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat

data class SimInfo(val subId: Int, val slotIndex: Int, val displayName: String)

object SimRepo {
    fun listSims(ctx: Context): List<SimInfo> {
        val granted = ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return emptyList()
        val sm = ctx.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return runCatching {
            sm.activeSubscriptionInfoList.orEmpty().map {
                SimInfo(
                    subId = it.subscriptionId,
                    slotIndex = it.simSlotIndex,
                    displayName = (it.displayName?.toString().orEmpty().ifBlank {
                        it.carrierName?.toString().orEmpty()
                    }).ifBlank { "SIM ${it.simSlotIndex + 1}" }
                )
            }.sortedBy { it.slotIndex }
        }.getOrDefault(emptyList())
    }

    fun subIdFor(ctx: Context, handle: PhoneAccountHandle?): Int {
        if (handle == null) return SubscriptionManager.INVALID_SUBSCRIPTION_ID
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return SubscriptionManager.INVALID_SUBSCRIPTION_ID
        return runCatching { tm.getSubscriptionId(handle) }
            .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
    }
}
