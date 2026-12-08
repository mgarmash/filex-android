package io.github.mgarmash.filex.work

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.model.AccountId
import kotlinx.coroutines.launch

/** Cancellation bridge between a progress notification action and the repository. */
class TransferCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_CANCEL) return
        val id = intent.getLongExtra(EXTRA_TRANSFER_ID, -1L)
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID)?.let(::AccountId)
        if (id < 0 || accountId == null) return
        val pending = goAsync()
        val app = context.applicationContext as FilexApp
        app.container.applicationScope.launch {
            try {
                app.container.transferRepository.cancel(accountId, id)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_CANCEL = "io.github.mgarmash.filex.action.CANCEL_TRANSFER"
        const val EXTRA_ACCOUNT_ID = "account_id"
        const val EXTRA_TRANSFER_ID = "transfer_id"
    }
}
