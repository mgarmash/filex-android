package io.github.mgarmash.filex.push

import io.github.mgarmash.filex.model.AccountId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Routes UnifiedPush instance events to the one account that owns the registration instance. */
class UnifiedPushControllerRegistry(
    private val accountExists: suspend (AccountId) -> Boolean,
    private val controllerFactory: (AccountId) -> UnifiedPushController,
    private val scope: CoroutineScope,
) {
    fun controller(accountId: AccountId): UnifiedPushController = controllerFactory(accountId)

    fun onNewEndpoint(instance: String, endpoint: UnifiedPushEndpointData) =
        route(instance) { it.onNewEndpoint(endpoint) }

    fun onMessage(instance: String) =
        route(instance) { it.onMessage() }

    fun onRegistrationFailed(instance: String, reason: PushRegistrationFailureReason) =
        route(instance) { it.onRegistrationFailed(reason) }

    fun onUnregistered(instance: String) =
        route(instance) { it.onUnregistered() }

    suspend fun unregisterForSignOut(accountId: AccountId) {
        controllerFactory(accountId).unregisterForSignOut()
    }

    private fun route(instance: String, event: (UnifiedPushController) -> Unit) {
        val accountId = UnifiedPushInstances.accountIdFor(instance) ?: return
        scope.launch {
            if (accountExists(accountId)) {
                event(controllerFactory(accountId))
            }
        }
    }
}
