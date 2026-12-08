package io.github.mgarmash.filex.push

import io.github.mgarmash.filex.FilexApp
import org.unifiedpush.android.connector.FailedReason
import org.unifiedpush.android.connector.PushService
import org.unifiedpush.android.connector.data.PushEndpoint
import org.unifiedpush.android.connector.data.PushMessage

class FilexPushService : PushService() {
    override fun onNewEndpoint(endpoint: PushEndpoint, instance: String) {
        router().onNewEndpoint(
            instance,
            UnifiedPushEndpointData(
                url = endpoint.url,
                p256dh = endpoint.pubKeySet?.pubKey,
                auth = endpoint.pubKeySet?.auth,
                temporary = endpoint.temporary,
            ),
        )
    }

    override fun onMessage(message: PushMessage, instance: String) {
        router().onMessage(instance)
    }

    override fun onRegistrationFailed(reason: FailedReason, instance: String) {
        router().onRegistrationFailed(
            instance,
            when (reason) {
                FailedReason.INTERNAL_ERROR -> PushRegistrationFailureReason.INTERNAL_ERROR
                FailedReason.NETWORK -> PushRegistrationFailureReason.NETWORK
                FailedReason.ACTION_REQUIRED -> PushRegistrationFailureReason.ACTION_REQUIRED
                FailedReason.VAPID_REQUIRED -> PushRegistrationFailureReason.VAPID_REQUIRED
            },
        )
    }

    override fun onUnregistered(instance: String) {
        router().onUnregistered(instance)
    }

    private fun router(): UnifiedPushControllerRegistry =
        eventRouterOverride ?: (application as FilexApp).container.unifiedPushControllerRegistry

    companion object {
        internal var eventRouterOverride: UnifiedPushControllerRegistry? = null
    }
}
