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
import io.github.mgarmash.filex.data.AccountWipe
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
import io.github.mgarmash.filex.update.ApkSignatureVerifier
import io.github.mgarmash.filex.update.DownloadedUpdateStateManager
import io.github.mgarmash.filex.update.GitHubAppUpdateChecker
import io.github.mgarmash.filex.update.GitHubReleasesClient
import io.github.mgarmash.filex.update.UpdateApkStorage
import io.github.mgarmash.filex.update.UpdateCheckScheduler
import io.github.mgarmash.filex.update.UpdateDownloadScheduler
import io.github.mgarmash.filex.update.WorkManagerUpdateCheckScheduler
import io.github.mgarmash.filex.update.WorkManagerUpdateDownloadScheduler
import io.github.mgarmash.filex.update.UpdateNotifier
import io.github.mgarmash.filex.push.AndroidUnifiedPushGateway
import io.github.mgarmash.filex.push.FilexPushSessionApi
import io.github.mgarmash.filex.push.RoomUnifiedPushStorage
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.push.UnifiedPushController
import io.github.mgarmash.filex.push.UnifiedPushControllerRegistry
import io.github.mgarmash.filex.work.AccountWorkCancellation
import io.github.mgarmash.filex.work.LegacyWorkMigration
import io.github.mgarmash.filex.work.NotificationPollWorker
import io.github.mgarmash.filex.work.OpenFileBus
import io.github.mgarmash.filex.work.AccountConnectionProvider
import io.github.mgarmash.filex.data.syncstore.SyncRunner
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.work.SyncPinExecutor
import io.github.mgarmash.filex.work.SyncScheduler
import io.github.mgarmash.filex.work.TransferExecutor
import io.github.mgarmash.filex.work.WorkManagerTransferScheduler
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okio.Path.Companion.toOkioPath

class AppContainer(private val context: Context) {
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val okHttpClient: OkHttpClient = OkHttpClient.Builder().build()

    val settingsStore = SettingsStore(context)
    val tokenStore = TokenStore(context)
    val database: FilexDatabase
        get() = FilexDatabase.get(context)
    val workManager: WorkManager by lazy { WorkManager.getInstance(context) }
    val syncScheduler: SyncScheduler by lazy {
        SyncScheduler(
            workManager = workManager,
            settingsStore = settingsStore,
            accountIdsProvider = {
                database.accountDao().observeAll().first()
                    .filter { it.serverUrl.isNotBlank() }
                    .map { it.id }
            },
        )
    }
    val accountWorkCancellation: AccountWorkCancellation by lazy { AccountWorkCancellation(workManager) }
    val legacyWorkMigration: LegacyWorkMigration by lazy {
        LegacyWorkMigration(
            workManager = workManager,
            database = database,
            settingsStore = settingsStore,
            syncScheduler = syncScheduler,
            transferScheduler = workManagerScheduler,
        )
    }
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
    val updateNotifier: UpdateNotifier by lazy { UpdateNotifier(context) }
    val apkSignatureVerifier: ApkSignatureVerifier by lazy { ApkSignatureVerifier(context) }
    val updateApkStorage: UpdateApkStorage by lazy { UpdateApkStorage(context.filesDir, context.cacheDir) }
    val downloadedUpdateStateManager: DownloadedUpdateStateManager by lazy {
        DownloadedUpdateStateManager(
            settingsStore = settingsStore,
            apkStorage = updateApkStorage,
            currentVersionName = BuildConfig.VERSION_NAME,
            currentVersionCode = BuildConfig.VERSION_CODE,
            appLog = appLog,
        )
    }
    val githubReleasesClient: GitHubReleasesClient by lazy {
        GitHubReleasesClient(
            okHttp = okHttpClient,
            userAgent = "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})",
        )
    }
    val appUpdateChecker: GitHubAppUpdateChecker by lazy { GitHubAppUpdateChecker(githubReleasesClient) }
    val updateDownloadScheduler: UpdateDownloadScheduler by lazy { WorkManagerUpdateDownloadScheduler(context) }
    val updateCheckScheduler: UpdateCheckScheduler by lazy { WorkManagerUpdateCheckScheduler(context, settingsStore) }
    val openFileBus: OpenFileBus by lazy { OpenFileBus() }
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

    private fun tokenProvider(accountId: AccountId): () -> String? = {
        runBlocking { tokenStore.read(accountId) }
    }

    private fun reportUnauthorized(accountId: AccountId) {
        applicationScope.launch { accountRepository.markUnauthorized(accountId) }
    }

    private val thumbnailOkHttpClient: OkHttpClient = okHttpClient.newBuilder()
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("User-Agent", "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
            var request = builder.build()
            if (request.header("Authorization") == null) {
                request.url.fragment?.substringAfter("account=", "")?.takeUnless { it.isEmpty() }?.let { encoded ->
                    val accountId = AccountId(encoded)
                    tokenProvider(accountId)()?.takeUnless { it.isEmpty() }?.let { token ->
                        request = request.newBuilder().header("Authorization", "Bearer $token").build()
                    }
                }
            }
            request = request.newBuilder().url(request.url.newBuilder().fragment(null).build()).build()
            chain.proceed(request)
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

    fun filexClient(accountId: AccountId, baseUrl: String): FilexClient = newFilexClient(baseUrl, tokenProvider(accountId))

    fun mediaPlaybackOkHttpClient(accountId: AccountId): OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            val original = chain.request()
            val builder = original.newBuilder()
                .header("User-Agent", "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})")
            if (original.header("Authorization") == null) {
                tokenProvider(accountId)()?.takeUnless { it.isEmpty() }?.let { token ->
                    builder.header("Authorization", "Bearer $token")
                }
            }
            val response = chain.proceed(builder.build())
            if (response.code == 401) reportUnauthorized(accountId)
            response
        }
        .build()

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
            apiProvider = { accountId ->
                connectionProvider.connection(accountId)?.api
            },
        )
    }

    val notifier: Notifier by lazy { FilexNotifier(context) }

    private val unifiedPushGateway = AndroidUnifiedPushGateway()
    private val unifiedPushControllers = ConcurrentHashMap<AccountId, UnifiedPushController>()

    fun unifiedPushController(accountId: AccountId): UnifiedPushController =
        unifiedPushControllers.computeIfAbsent(accountId) { id ->
            UnifiedPushController(
                accountId = id,
                context = context,
                gateway = unifiedPushGateway,
                storage = RoomUnifiedPushStorage({ database.pushRegistrationDao() }, id),
                apiProvider = {
                    connectionProvider.connection(id)?.api?.let(::FilexPushSessionApi)
                },
                accountProvider = {
                    database.accountDao().get(id)?.let { row ->
                        Account(
                            userId = row.userId,
                            email = row.email,
                            username = row.username,
                            locale = row.locale,
                        )
                    }
                },
                enqueueNotificationPoll = { NotificationPollWorker.enqueueNow(workManager, id) },
                notifyReauthNeeded = { notifier.notifyInstantPushReauth(id) },
                deviceLabel = {
                    val manufacturer = Build.MANUFACTURER.orEmpty().trim()
                    val model = Build.MODEL.orEmpty().trim()
                    val device = listOf(manufacturer, model).filter { it.isNotEmpty() }.joinToString(" ")
                        .ifBlank { "Android device" }
                    "filex Android · $device"
                },
                scope = applicationScope,
            )
        }

    val unifiedPushControllerRegistry: UnifiedPushControllerRegistry by lazy {
        UnifiedPushControllerRegistry(
            accountExists = { accountId ->
                database.accountDao().get(accountId)?.serverUrl?.isNotBlank() == true
            },
            controllerFactory = ::unifiedPushController,
            scope = applicationScope,
        )
    }

    val accountRepository: AccountRepository by lazy {
        AccountRepository(
        settingsStore = settingsStore,
        tokenStore = tokenStore,
        apiFactory = filexClientFactory,
            accountDaoProvider = { database.accountDao() },
        onSignedIn = { accountId, api ->
            try {
                notificationRepository.setSignInBaseline(accountId, api)
            } catch (error: CancellationException) {
                throw error
            } catch (error: IOException) {
                // The next polling run establishes the baseline before showing anything.
            }
            NotificationPollWorker.enqueuePeriodic(workManager, accountId)
            NotificationPollWorker.enqueueNow(workManager, accountId)
            rescheduleSync()
        },
        beforeSignOut = { accountId ->
            try {
                unifiedPushControllerRegistry.unregisterForSignOut(accountId)
            } finally {
                unifiedPushControllers.remove(accountId)
            }
        },
        cancelWork = { accountId -> accountWorkCancellation.cancel(accountId) },
        wipeLocalData = { accountId -> AccountWipe(database, tokenStore, context.filesDir, context.cacheDir).wipeAccount(accountId) },
            scope = applicationScope,
        )
    }

    val pinRepository: PinRepository by lazy { PinRepository(context.filesDir, database) }

    val browseRepository = BrowseRepository(
        remoteEntryDaoProvider = { database.remoteEntryDao() },
        apiProvider = { accountId ->
            connectionProvider.connection(accountId)?.api
        },
    )

    val shareRepository = ShareRepository(
        shareDaoProvider = { database.shareDao() },
        apiProvider = { accountId ->
            connectionProvider.connection(accountId)?.api
        },
    )

    val connectionProvider: AccountConnectionProvider by lazy {
        AccountConnectionProvider(
            accountDaoProvider = { database.accountDao() },
            tokenStore = tokenStore,
            settingsStore = settingsStore,
            okHttp = okHttpClient,
            userAgent = "filex-android/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE})",
            debugBuild = BuildConfig.DEBUG,
            onUnauthorized = ::reportUnauthorized,
            logger = { message: String -> appLog.d("FilexClient", message) },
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
        connectionFactory = connectionProvider,
        bookmarks = { accountId -> RoomUploadBookmarkStore(database.uploadBookmarkDao(), accountId) },
        notifier = transferNotifier,
        localNotifier = notifier,
        openFileBus = openFileBus,
        onUnauthorized = ::reportUnauthorized,
        enqueueCacheSweep = workManagerScheduler::enqueueCacheSweep,
        isForeground = isForeground,
    )


    fun newSyncPinExecutor(): SyncPinExecutor = SyncPinExecutor(
        context = context,
        database = database,
        notifier = notifier,
        runnerFactory = { accountId, listener ->
            connectionProvider.connection(accountId)?.let { connection ->
                SyncRunner(
                    filesDir = context.filesDir,
                    database = database,
                    api = connection.api,
                    uploader = connection.uploader,
                    bookmarks = RoomUploadBookmarkStore(database.uploadBookmarkDao(), accountId),
                    settings = settingsStore,
                    listener = listener,
                )
            }
        },
        onUnauthorized = ::reportUnauthorized,
        syncUpdateNotificationsEnabled = { settingsStore.syncUpdateNotifications.first() },
    )

    suspend fun rescheduleSync() {
        syncScheduler.reschedule(
            interval = settingsStore.syncInterval.first(),
            wifiOnly = settingsStore.wifiOnly.first(),
            chargingOnly = settingsStore.chargingOnly.first(),
        )
    }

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

    private companion object {
        const val THUMBNAIL_DISK_CACHE_BYTES = 200L * 1024L * 1024L
    }
}

