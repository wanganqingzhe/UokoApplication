package com.uoko.core.common.route

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

object AppActions {

    const val OPEN_SEARCH = "com.uoko.action.OPEN_SEARCH"
    const val OPEN_SETTINGS = "com.uoko.action.OPEN_SETTINGS"
    const val OPEN_RECYCLE_BIN = "com.uoko.action.OPEN_RECYCLE_BIN"
    const val OPEN_OPERATION_LOG = "com.uoko.action.OPEN_OPERATION_LOG"
    const val OPEN_MEDIA_DETAIL = "com.uoko.action.OPEN_MEDIA_DETAIL"
    const val OPEN_DUPLICATE_REVIEW = "com.uoko.action.OPEN_DUPLICATE_REVIEW"
    const val OPEN_APP_DETAIL = "com.uoko.action.OPEN_APP_DETAIL"
    const val OPEN_SECURITY = "com.uoko.action.OPEN_SECURITY"
    const val OPEN_VAULT = "com.uoko.action.OPEN_VAULT"
    const val OPEN_CAPABILITY_CENTER = "com.uoko.action.OPEN_CAPABILITY_CENTER"

    const val OPEN_EMERGENCY_HOME = "com.uoko.action.OPEN_EMERGENCY_HOME"
    const val OPEN_EMERGENCY_SCOPE = "com.uoko.action.OPEN_EMERGENCY_SCOPE"
    const val OPEN_EMERGENCY_LOG = "com.uoko.action.OPEN_EMERGENCY_LOG"
    const val OPEN_EMERGENCY_LOCK = "com.uoko.action.OPEN_EMERGENCY_LOCK"
    const val OPEN_ONBOARDING = "com.uoko.action.OPEN_ONBOARDING"
    const val OPEN_INTRO = "com.uoko.action.OPEN_INTRO"
    const val OPEN_TAB = "com.uoko.action.OPEN_TAB"

    const val EXTRA_MEDIA_ID = "extra_media_id"
    const val EXTRA_GROUP_ID = "extra_group_id"
    const val EXTRA_PACKAGE_NAME = "extra_package_name"
    const val EXTRA_SEARCH_QUERY = "extra_search_query"
    const val EXTRA_TAB = "extra_tab"
    const val EXTRA_CAPABILITY_SECTION = "extra_capability_section"
    const val EXTRA_INTRO_PREVIEW = "extra_intro_preview"

    const val EXTRA_EMERGENCY_APP = "extra_emergency_app"
    const val EXTRA_EMERGENCY_EVIDENCE = "extra_emergency_evidence"
    const val EXTRA_EMERGENCY_DETAIL = "extra_emergency_detail"
    const val EXTRA_EMERGENCY_DEMO = "extra_emergency_demo"

    const val EXTRA_EMERGENCY_PACKAGE = "extra_emergency_package"
    const val EXTRA_EMERGENCY_EVENT_ID = "extra_emergency_event_id"

    object Tabs {
        const val HOME = 0
        const val MEDIA = 1
        const val APPS = 2
        const val PRIVACY = 3
    }

    object Sections {
        const val F08_NOTIFICATIONS = "f08"
        const val F09_INTERFERENCE = "f09"
        const val F10_AUTOMATION = "f10"
        const val F11_INDEX = "f11"
        const val F12_SHARE_CHECK = "f12"
    }

    fun open(context: Context, action: String, configure: Intent.() -> Unit = {}): Boolean {
        val intent = Intent(action).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            configure()
        }
        resolveInApp(context, intent)?.let { (pkg, name) -> intent.setClassName(pkg, name) }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    private fun resolveInApp(context: Context, intent: Intent): Pair<String, String>? = runCatching {
        context.packageManager
            .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .firstOrNull { it.activityInfo.packageName == context.packageName }
            ?.activityInfo
            ?.let { it.packageName to it.name }
    }.getOrNull()

    fun openTab(context: Context, tab: Int): Boolean = open(context, OPEN_TAB) {
        putExtra(EXTRA_TAB, tab)
    }
}
