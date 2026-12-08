package io.github.mgarmash.filex

import android.app.Activity
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.data.Wipe
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.logging.AppLog
import io.github.mgarmash.filex.data.migration.AccountMigrationManager
import io.github.mgarmash.filex.data.repo.AccountRepository
import io.github.mgarmash.filex.data.repo.BrowseRepository
import io.github.mgarmash.filex.data.repo.DiagnosticsRepository
import io.github.mgarmash.filex.data.repo.FilexApiFactory
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.data.repo.PinRepository
import io.github.mgarmash.filex.data.repo.RoomUploadBookmarkStore
import io.github.mgarmash.filex.data.repo.ShareRepository
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.data.repo.WorkStateSummary
import io.github.mgarmash.filex.data.secure.TokenStore
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.notify.FilexNotifier
import io.github.mgarmash.filex.notify.Notifier
import io.github.mgarmash.filex.notify.TransferNotifier
import io.github.mgarmash.filex.push.AndroidUnifiedPushGateway
import io.github.mgarmash.filex.push.FilexPushSessionApi
import io.github.mgarmash.filex.push.RoomUnifiedPushStorage
import io.github.mgarmash.filex.push.UnifiedPushController
import io.github.mgarmash.filex.work.NotificationPollWorker
import io.github.mgarmash.filex.work.OpenFileBus
import io.github.mgarmash.filex.work.ServerConnectionFactory
import io.github.mgarmash.filex.data.syncstore.SyncRunner
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.work.SyncPinExecutor
import io.github.mgarmash.filex.work.SyncScheduler
import io.github.mgarmash.filex.work.TransferExecutor
import io.github.mgarmash.filex.work.WorkManagerTransferScheduler
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okio.Path.Companion.toOkioPath

class AppContainer(private val context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val unauthorizedInterceptor = UnauthorizedInterceptor()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(unauthorizedInterceptor)
        .build()

    val settingsStore = SettingsStore(context)
    val tokenStore = TokenStore(context)
    val database: FilexDatabase
        get() = FilexDatabase.get(context)
    val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    val syncScheduler: SyncScheduler by lazy { SyncScheduler(workManager, settingsStore) }
    val appLog: AppLog by lazy {
        AppLog(
            logEventDaoProvider = { database.logEventDao() },
            scope = applicationScope,
            debugBuild = BuildConfig.DEBUG,
        )
    }
    val accountMigrationManager: AccountMigrationManager by lazy {
        AccountMigrationManager(
            database = database,
            settingsStore = settingsStore,
            tokenStore = tokenStore,
            filesDir = context.filesDir,
            cacheDir = context.cacheDir,
        )
    }

    val transferNotifier: TransferNotifier by lazy { TransferNotifier(context) }
    val openFileBus: OpenFileBus by lazy { OpenFileBus() }
    val bookmarkStore: RoomUploadBookmarkStore by lazy {
        // TODO(T-22): construct bookmark stores for explicit accounts.
        RoomUploadBookmarkStore(database.uploadBookmarkDao(), LEGACY_ACCOUNT_ID)
    }
    val workManagerScheduler: WorkManagerTransferScheduler by lazy { WorkManagerTransferScheduler(context) }

    private val startedActivities = AtomicInteger(0)
    val isForeground: () -> Boolean = { startedActivities.get() > 0 }
    val activityVisibilityCallbacks = object : ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            startedActivities.incrementAndGet()
        }
        override fun onActivityStopped(activity: Activity) {
            startedActivities.decrementAndGet()
        }
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private val storedTokenProvider: () -> String? = {
        runBlocking {
            // TODO(T-21): resolve tokens for explicit account connections.
            tokenStore.read(LEGACY_ACCOUNT_ID)
        }
    }

    private val thumbnailOkHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("User-Agent", "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
            if (original.header("Authorization") == null) {
                storedTokenProvider()?.takeUnless { it.isEmpty() }?.let { token ->
                    builder.header("Authorization", "Bearer $token")
                }
            }
            chain.proceed(builder.build())
        }
        .build()

    val imageLoader: ImageLoader by lazy {
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { thumbnailOkHttpClient }))
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("thumbs").toOkioPath())
                    .maxSizeBytes(THUMBNAIL_DISK_CACHE_BYTES)
                    .build()
            }
            .build()
    }

    val filexClientFactory: FilexApiFactory = { baseUrl, tokenProvider ->
        newFilexClient(baseUrl, tokenProvider)
    }

    fun filexClient(baseUrl: String): FilexClient = newFilexClient(baseUrl, storedTokenProvider)

    private fun httpDebugLoggingEnabled(): Boolean =
        BuildConfig.DEBUG && runBlocking { settingsStore.diagnosticsHttpLogging.first() }

    private fun newFilexClient(baseUrl: String, tokenProvider: () -> String?): FilexClient = FilexClient(
        FilexClient.Config(
            baseUrl = baseUrl,
            tokenProvider = tokenProvider,
            userAgent = "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})",
            okHttp = okHttpClient,
            debugLogging = httpDebugLoggingEnabled(),
            logger = { message -> appLog.d("FilexClient", message) },
        ),
    )

    val notificationRepository: NotificationRepository by lazy {
        NotificationRepository(
            notifStateDaoProvider = { database.notifStateDao() },
            shownNotificationDaoProvider = { database.shownNotificationDao() },
            settingsStore = settingsStore,
            apiProvider = {
                accountRepository.serverUrl.value?.let { baseUrl -> filexClient(baseUrl) }
            },
        )
    }

    val notifier: Notifier by lazy { FilexNotifier(context) }

    val unifiedPushController: UnifiedPushController = UnifiedPushController(
        context = context,
        gateway = AndroidUnifiedPushGateway(),
        // TODO(T-21): scope push controllers to explicit account instances.
            storage = RoomUnifiedPushStorage({ database.pushRegistrationDao() }, LEGACY_ACCOUNT_ID),
        apiProvider = {
            accountRepository.serverUrl.value?.let { baseUrl -> FilexPushSessionApi(filexClient(baseUrl)) }
        },
        accountProvider = {
            when (val state = accountRepository.authState.value) {
                is io.github.mgarmash.filex.data.repo.AuthState.SignedIn -> state.account
                is io.github.mgarmash.filex.data.repo.AuthState.Reauthenticate -> state.account
                io.github.mgarmash.filex.data.repo.AuthState.SignedOut -> null
            }
        },
        enqueueNotificationPoll = { NotificationPollWorker.enqueueNow(workManager) },
        notifyReauthNeeded = { notifier.notifyInstantPushReauth() },
        deviceLabel = {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            val device = listOf(manufacturer, model).filter { it.isNotEmpty() }.joinToString(" ")
                .ifBlank { "Android device" }
            "filex Android · $device"
        },
        scope = applicationScope,
    )

    val accountRepository: AccountRepository by lazy {
        AccountRepository(
        settingsStore = settingsStore,
        tokenStore = tokenStore,
        apiFactory = filexClientFactory,
            tokenProvider = storedTokenProvider,
            legacyAccountDaoProvider = { database.accountDao() },
        onSignedIn = { api ->
            try {
                notificationRepository.setSignInBaseline(api)
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                // The next polling run establishes the baseline before showing anything.
            }
            NotificationPollWorker.enqueuePeriodic(workManager)
            NotificationPollWorker.enqueueNow(workManager)
        },
        beforeSignOut = {
            unifiedPushController.unregisterForSignOut()
        },
        cancelWork = {
            withContext(Dispatchers.IO) {
                workManager.cancelAllWork().result.get()
            }
        },
        wipeLocalData = { Wipe.wipeAll(context) },
            scope = applicationScope,
        )
    }

    val pinRepository: PinRepository by lazy { PinRepository(context.filesDir, database) }

    val browseRepository = BrowseRepository(
        remoteEntryDaoProvider = { database.remoteEntryDao() },
        apiProvider = {
            accountRepository.serverUrl.value?.let { baseUrl -> filexClient(baseUrl) }
        },
    )

    val shareRepository = ShareRepository(
        shareDaoProvider = { database.shareDao() },
        apiProvider = {
            accountRepository.serverUrl.value?.let { baseUrl -> filexClient(baseUrl) }
        },
    )

    val connectionFactory: ServerConnectionFactory by lazy {
        ServerConnectionFactory(
            settingsStore = settingsStore,
            tokenProvider = storedTokenProvider,
            okHttp = okHttpClient,
            userAgent = "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})",
            debugBuild = BuildConfig.DEBUG,
            logger = { message -> appLog.d("FilexClient", message) },
        )
    }

    val transferRepository: TransferRepository by lazy {
        TransferRepository(
            context = context,
            db = database,
            settingsStore = settingsStore,
            scheduler = workManagerScheduler,
        )
    }

    val diagnosticsRepository = DiagnosticsRepository(
        context = context,
        databaseProvider = { database },
        settingsStore = settingsStore,
        workStateProvider = ::loadWorkStateSummaries,
        appVersionName = BuildConfig.VERSION_NAME,
        appVersionCode = BuildConfig.VERSION_CODE,
        buildType = BuildConfig.BUILD_TYPE,
    )

    fun newTransferExecutor(): TransferExecutor = TransferExecutor(
        context = context,
        database = database,
        connectionFactory = connectionFactory,
        bookmarks = bookmarkStore,
        notifier = transferNotifier,
        localNotifier = notifier,
        openFileBus = openFileBus,
        onUnauthorized = accountRepository::onUnauthorizedResponse,
        enqueueCacheSweep = workManagerScheduler::enqueueCacheSweep,
        isForeground = isForeground,
    )


    fun newSyncPinExecutor(): SyncPinExecutor = SyncPinExecutor(
        context = context,
        database = database,
        notifier = notifier,
        runnerFactory = { listener ->
            connectionFactory.current()?.let { connection ->
                SyncRunner(
                    filesDir = context.filesDir,
                    database = database,
                    api = connection.api,
                    uploader = connection.uploader,
                    bookmarks = bookmarkStore,
                    settings = settingsStore,
                    listener = listener,
                )
            }
        },
        onUnauthorized = accountRepository::onUnauthorizedResponse,
        syncUpdateNotificationsEnabled = { settingsStore.syncUpdateNotifications.first() },
    )

    private suspend fun loadWorkStateSummaries(): List<WorkStateSummary> = withContext(Dispatchers.IO) {
        val query = WorkQuery.Builder.fromStates(
            listOf(
                WorkInfo.State.ENQUEUED,
                WorkInfo.State.RUNNING,
                WorkInfo.State.BLOCKED,
                WorkInfo.State.CANCELLED,
                WorkInfo.State.FAILED,
                WorkInfo.State.SUCCEEDED,
            ),
        ).build()
        workManager.getWorkInfos(query).get().map { info ->
            WorkStateSummary(
                id = info.id.toString(),
                state = info.state.name,
                runAttemptCount = info.runAttemptCount,
                nextScheduleTimeMillis = info.nextScheduleTimeMillis,
                tags = info.tags.toList(),
            )
        }
    }

    init {
        unauthorizedInterceptor.listener = { accountRepository.onUnauthorizedResponse() }
    }

    private companion object {
        const val THUMBNAIL_DISK_CACHE_BYTES = 200L * 1024L * 1024L
    }
}

private class UnauthorizedInterceptor : Interceptor {
    @Volatile
    var listener: (() -> Unit)? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        if (response.code == 401) {
            listener?.invoke()
        }
        return response
    }
}
