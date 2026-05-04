package com.cola.callblock

import android.telecom.Call
import android.telecom.CallScreeningService
import android.util.Log

class ScreenerService : CallScreeningService() {

    override fun onScreenCall(callDetails: Call.Details) {
        val direction = callDetails.callDirection
        if (direction != Call.Details.DIRECTION_INCOMING) {
            respondAllow(callDetails)
            return
        }

        val subId = SimRepo.subIdFor(this, callDetails.accountHandle)
        val (master, mode) = Settings.readBlocking(this, subId)

        val number = callDetails.handle?.schemeSpecificPart.orEmpty()
        val (shouldBlock, reason) = when {
            master -> true to "master"
            mode == SimMode.ALL -> true to "all"
            mode == SimMode.UNKNOWN -> (!ContactLookup.isContact(this, number)) to "unknown"
            else -> false to "off"
        }

        Log.i(TAG, "screen sub=$subId reason=$reason number=${number.take(4)}*** block=$shouldBlock")

        if (shouldBlock) {
            BlockLog.append(
                this,
                BlockEntry(
                    timestampMs = System.currentTimeMillis(),
                    subId = subId,
                    number = number.ifEmpty { "(withheld)" },
                    reason = reason,
                )
            )
            respondBlock(callDetails)
        } else {
            respondAllow(callDetails)
        }
    }

    private fun respondBlock(details: Call.Details) {
        val resp = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSilenceCall(true)
            .setSkipCallLog(true)        // keep system call log clean
            .setSkipNotification(true)   // no missed-call notification
            .build()
        respondToCall(details, resp)
    }

    private fun respondAllow(details: Call.Details) {
        respondToCall(details, CallResponse.Builder().build())
    }

    companion object { private const val TAG = "ScreenerService" }
}
