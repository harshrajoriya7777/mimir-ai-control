package dev.mimir.control.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import dev.mimir.control.MainActivity
import dev.mimir.control.MimirApplication
import dev.mimir.control.R
import dev.mimir.control.data.defaults.Defaults
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MimirWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAll(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val pendingResult = goAsync()
            val app = context.applicationContext as? MimirApplication
            if (app == null) {
                pendingResult.finish()
                return
            }
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val settings = app.settingsStore.settingsFlow.first()
                    val dtServer = settings.servers.firstOrNull { !it.isHermes } ?: Defaults.defaultServers.first()
                    val hmServer = settings.servers.firstOrNull { it.isHermes } ?: Defaults.defaultServers.last()
                    val timeStr = SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date())

                    val dtText = when {
                        dtServer.host.isBlank() && dtServer.tailscaleHost.isBlank() ->
                            "Primary: Set server host @ $timeStr"
                        app.secureVault.hasSshKey() -> {
                            val res = app.sshManager.probeServerReachable(dtServer)
                            res.fold(
                                onSuccess = { (lat, _) -> "Primary: Online (${lat}ms) @ $timeStr" },
                                onFailure = { "Primary: Offline @ $timeStr" }
                            )
                        }
                        else -> "Primary: Import SSH key @ $timeStr"
                    }

                    val hmText = when {
                        hmServer.host.isBlank() && hmServer.tailscaleHost.isBlank() ->
                            "Hermes: Set server host @ $timeStr"
                        app.secureVault.hasSshKey() -> {
                            val res = app.sshManager.probeServerReachable(hmServer)
                            res.fold(
                                onSuccess = { (lat, _) -> "Hermes: Reachable (${lat}ms) @ $timeStr" },
                                onFailure = { "Hermes: Offline @ $timeStr" }
                            )
                        }
                        else -> "Hermes: Import SSH key @ $timeStr"
                    }

                    app.settingsStore.saveWidgetSnapshot(dtText, hmText)
                    val mgr = AppWidgetManager.getInstance(context)
                    val ids = mgr.getAppWidgetIds(ComponentName(context, MimirWidgetProvider::class.java))
                    updateAllSync(context, mgr, ids, dtText, hmText)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "dev.mimir.control.WIDGET_REFRESH"

        fun updateAll(
            context: Context,
            appWidgetManager: AppWidgetManager = AppWidgetManager.getInstance(context),
            appWidgetIds: IntArray = appWidgetManager.getAppWidgetIds(
                ComponentName(context, MimirWidgetProvider::class.java)
            )
        ) {
            if (appWidgetIds.isEmpty()) return
            val app = context.applicationContext as? MimirApplication ?: return
            CoroutineScope(Dispatchers.IO).launch {
                val settings = app.settingsStore.settingsFlow.first()
                updateAllSync(
                    context,
                    appWidgetManager,
                    appWidgetIds,
                    settings.lastDeepTutorWidgetStatus,
                    settings.lastHermesWidgetStatus
                )
            }
        }

        private fun updateAllSync(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray,
            deepTutorText: String,
            hermesText: String
        ) {
            for (widgetId in appWidgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_mimir_status)
                views.setTextViewText(R.id.widget_deeptutor_status, deepTutorText)
                views.setTextViewText(R.id.widget_hermes_status, hermesText)

                val askAllIntent = PendingIntent.getActivity(
                    context,
                    10,
                    Intent(context, MainActivity::class.java).setAction("dev.mimir.control.OPEN_ASK_ALL"),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                views.setOnClickPendingIntent(R.id.widget_ask_all_btn, askAllIntent)

                val refreshIntent = PendingIntent.getBroadcast(
                    context,
                    11,
                    Intent(context, MimirWidgetProvider::class.java).setAction(ACTION_REFRESH),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshIntent)

                appWidgetManager.updateAppWidget(widgetId, views)
            }
        }
    }
}
