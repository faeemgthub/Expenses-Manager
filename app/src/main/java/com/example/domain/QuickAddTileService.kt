package com.example.domain

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.MainActivity
import com.example.R
import com.example.widget.TodaySpendWidgetProvider
import com.example.widget.WidgetRoute

/**
 * Android Quick Settings tile that opens Expense Manager directly into the Add Expense sheet
 * (behind PIN lock if configured, respecting lock-screen security via unlockAndRun).
 */
class QuickAddTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        tile.label = getString(R.string.tile_quick_add_label)
        tile.contentDescription = getString(R.string.shortcut_add_expense_long)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_widget_add)
        tile.state = Tile.STATE_INACTIVE
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        super.onClick()
        val launchAction = Runnable {
            val intent = Intent(this, MainActivity::class.java).apply {
                action = ACTION_QUICK_SETTINGS_ADD_EXPENSE
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(TodaySpendWidgetProvider.EXTRA_WIDGET_ROUTE, WidgetRoute.ADD_EXPENSE)
                putExtra(TodaySpendWidgetProvider.EXTRA_QUICK_ADD_MODE, "EXPENSE")
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    REQUEST_CODE_TILE_ADD,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
        if (isLocked) {
            unlockAndRun(launchAction)
        } else {
            launchAction.run()
        }
    }

    companion object {
        const val ACTION_QUICK_SETTINGS_ADD_EXPENSE = "com.example.action.QUICK_SETTINGS_ADD_EXPENSE"
        private const val REQUEST_CODE_TILE_ADD = 9104
    }
}
