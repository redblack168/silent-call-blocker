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

        val number = callDetails.handle?.schemeSpecificPart
        val shouldBlock = when {
            master -> true
            mode == SimMode.ALL -> true
            mode == SimMode.UNKNOWN -> !ContactLookup.isContact(this, number)
            else -> false
        }

        Log.i(TAG, "screen sub=$subId master=$master mode=$mode number=${number?.take(4)}*** block=$shouldBlock")

        if (shouldBlock) respondBlock(callDetails) else respondAllow(callDetails)
    }

    private fun respondBlock(details: Call.Details) {
        val resp = CallResponse.Builder()
            .setDisallowCall(true)
            .setRejectCall(true)
            .setSilenceCall(true)
            .setSkipCallLog(false)
            .setSkipNotification(true)
            .build()
        respondToCall(details, resp)
    }

    private fun respondAllow(details: Call.Details) {
        respondToCall(details, CallResponse.Builder().build())
    }

    companion object { private const val TAG = "ScreenerService" }
}
