package org.duckdns.dorandoran.callaiassistant

import android.content.Intent
import android.os.Build
import android.os.OutcomeReceiver
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.CallEndpointException
import android.telecom.InCallService
import android.util.Log
import androidx.annotation.RequiresApi

class AppInCallService : InCallService() {

    private var endpoints: List<CallEndpoint> = emptyList()

    companion object {
        private const val TAG = "AppInCallService"

        @Volatile
        var instance: AppInCallService? = null
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        InCallManager.setCurrentCall(call)
        syncSpeakerState()
        startInCallActivity()
    }

    override fun onCallRemoved(call: Call) {
        super.onCallRemoved(call)
        InCallManager.setCurrentCall(null)
    }

    /** 안드로이드 13에서만 쓴다. 14부터는 [onCallEndpointChanged]가 대신한다. */
    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onCallAudioStateChanged(audioState: CallAudioState?) {
        super.onCallAudioStateChanged(audioState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) syncSpeakerState()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        InCallManager.updateSpeakerState(callEndpoint.endpointType == CallEndpoint.TYPE_SPEAKER)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(availableEndpoints: List<CallEndpoint>) {
        endpoints = availableEndpoints
    }

    @Suppress("DEPRECATION")
    private fun syncSpeakerState() {
        val on = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val endpoint: CallEndpoint? = currentCallEndpoint
            endpoint?.let { it.endpointType == CallEndpoint.TYPE_SPEAKER }
        } else {
            callAudioState?.let { (it.route and CallAudioState.ROUTE_SPEAKER) != 0 }
        }
        on?.let(InCallManager::updateSpeakerState)
    }

    @Suppress("DEPRECATION")
    fun setSpeakerphone(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            requestSpeakerEndpoint(on)
        } else {
            setAudioRoute(if (on) CallAudioState.ROUTE_SPEAKER else CallAudioState.ROUTE_EARPIECE)
            InCallManager.updateSpeakerState(on)
        }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun requestSpeakerEndpoint(on: Boolean) {
        fun find(type: Int) = endpoints.firstOrNull { it.endpointType == type }
        val endpoint = if (on) {
            find(CallEndpoint.TYPE_SPEAKER)
        } else {
            // 유선 이어폰을 꽂으면 수화기가 목록에 없다.
            find(CallEndpoint.TYPE_EARPIECE) ?: find(CallEndpoint.TYPE_WIRED_HEADSET)
        }
        if (endpoint == null) {
            Log.w(TAG, "No call endpoint for speaker=$on")
            return
        }
        InCallManager.updateSpeakerState(on)
        requestCallEndpointChange(endpoint, mainExecutor, object : OutcomeReceiver<Void, CallEndpointException> {
            override fun onResult(result: Void?) = Unit

            override fun onError(error: CallEndpointException) {
                Log.w(TAG, "Call endpoint change failed: ${error.code}")
                syncSpeakerState()
            }
        })
    }

    private fun startInCallActivity() {
        val intent = Intent(this, InCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }
}
