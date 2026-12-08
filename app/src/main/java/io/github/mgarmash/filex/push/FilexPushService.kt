package io.github.mgarmash.filex.push

import io.github.mgarmash.filex.FilexApp
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.INSTANCE_DEFAULT
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

class FilexPushService : PushService() {
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        if (instance != INSTANCE_DEFAULT) return
        controller().onNewEndpoint(
            UnifiedPushEndpointData(
                url = endpoint.url,
                p256dh = endpoint.pubKeySet?.pubKey,
                auth = endpoint.pubKeySet?.auth,
                temporary = endpoint.temporary,
            ),
        )
    }

    override fun onMessage(message: PushMessage, instance: String) {
        if (instance != INSTANCE_DEFAULT) return
        controller().onMessage()
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        if (instance != INSTANCE_DEFAULT) return
        controller().onRegistrationFailed(
            when (reason) {
                FailedReason.INTERNAL_ERROR -> PushRegistrationFailureReason.INTERNAL_ERROR
                FailedReason.NETWORK -> PushRegistrationFailureReason.NETWORK
                FailedReason.ACTION_REQUIRED -> PushRegistrationFailureReason.ACTION_REQUIRED
                FailedReason.VAPID_REQUIRED -> PushRegistrationFailureReason.VAPID_REQUIRED
            },
        )
    }

    override fun onUnregistered(instance: String) {
        if (instance != INSTANCE_DEFAULT) return
        controller().onUnregistered()
    }

    private fun controller(): UnifiedPushController = (application as FilexApp).container.unifiedPushController
}
