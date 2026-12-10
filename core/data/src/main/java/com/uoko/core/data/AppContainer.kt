package com.uoko.core.data

import android.content.Context
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.dao.AppSnapshotDao
import com.uoko.core.data.db.dao.DuplicateDao
import com.uoko.core.data.db.dao.MediaIndexDao
import com.uoko.core.data.db.dao.OperationDao
import com.uoko.core.data.db.dao.ScanStateDao
import com.uoko.core.data.db.dao.SearchHistoryDao
import com.uoko.core.data.db.dao.TrashDao
import com.uoko.core.data.repository.AppLaunchRepository
import com.uoko.core.data.repository.AppRepository
import com.uoko.core.data.repository.DuplicateRepository
import com.uoko.core.data.repository.EmergencyRepository
import com.uoko.core.data.repository.MediaIndexRepository
import com.uoko.core.data.repository.OperationLogRepository
import com.uoko.core.data.repository.PrivacyRepository
import com.uoko.core.data.repository.SearchRepository
import com.uoko.core.data.repository.SecurityRepository
import com.uoko.core.data.repository.StorageRepository
import com.uoko.core.data.repository.TrashRepository
import com.uoko.core.data.repository.CapabilityRulesRepository
import com.uoko.core.data.repository.VaultRepository
import com.uoko.core.data.scan.ScanCoordinator
import com.uoko.core.data.search.NaturalLanguageParser
import com.uoko.core.data.settings.AppSettings
import com.uoko.core.data.source.AppSource
import com.uoko.core.data.source.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext

    val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val settings: AppSettings = AppSettings(appContext)

    private val database = AppDatabase(appContext)

    private val mediaDao = MediaIndexDao(database)
    private val duplicateDao = DuplicateDao(database)
    private val appDao = AppSnapshotDao(database)
    private val operationDao = OperationDao(database)
    private val trashDao = TrashDao(database)
    private val searchHistoryDao = SearchHistoryDao(database)
    private val scanStateDao = ScanStateDao(database)

    val mediaSource = MediaSource(appContext)
    val appSource = AppSource(appContext)

    val operationLog = OperationLogRepository(operationDao)
    val mediaIndex = MediaIndexRepository(mediaDao, duplicateDao, database)
    val duplicates = DuplicateRepository(mediaDao, duplicateDao)
    val trash = TrashRepository(appContext, trashDao, mediaDao, duplicates, operationLog, settings)
    val apps = AppRepository(appSource, appDao, settings)
    val appLaunch = AppLaunchRepository(appContext)
    val search = SearchRepository(NaturalLanguageParser(), mediaIndex, apps, searchHistoryDao)
    val storage = StorageRepository(appContext)
    val security = SecurityRepository(appContext, appSource)
    val vault = VaultRepository(appContext)
    val capabilityRules = CapabilityRulesRepository(appContext)
    val emergency = EmergencyRepository(appContext)
    val privacy = PrivacyRepository(
        context = appContext,
        settings = settings,
        appSource = appSource,
        mediaIndexRepository = mediaIndex,
        appRepository = apps,
        trashRepository = trash,
        operationLog = operationLog
    )

    val scanner = ScanCoordinator(
        context = appContext,
        mediaSource = mediaSource,
        mediaDao = mediaDao,
        duplicateRepository = duplicates,
        operationLog = operationLog,
        settings = settings,
        scanStateDao = scanStateDao,
        scope = applicationScope
    )

    fun bootstrap() {
        applicationScope.launch {
            runCatching { scanner.refreshFromCache() }
            runCatching { trash.purgeExpired() }
        }
    }
}

object ServiceLocator {

    @Volatile
    private var container: AppContainer? = null

    fun init(context: Context): AppContainer {
        return container ?: synchronized(this) {
            container ?: AppContainer(context).also { container = it }
        }
    }

    fun require(): AppContainer =
        container ?: error("AppContainer 尚未初始化，请确认 Application 已调用 ServiceLocator.init")
}
