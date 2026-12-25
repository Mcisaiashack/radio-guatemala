package com.israelchoxom.radiogt

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Revisa cada ~12 h (con red, aunque la app esté cerrada) si hay versión nueva y avisa con una notificación. */
class UpdateWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        val ctx = applicationContext
        val v = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName.orEmpty()
        val (tag, _) = Update.check(v) ?: return Result.success()
        val prefs = ctx.getSharedPreferences("radio", 0)
        if (prefs.getString("notified", "") == tag) return Result.success() // ya avisé de esta versión
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) return Result.success()
        nm.createNotificationChannel(NotificationChannel("updates", "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_INSTALL, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        try {
            nm.notify(
                1, NotificationCompat.Builder(ctx, "updates").setSmallIcon(android.R.drawable.stat_sys_download_done)
                    .setContentTitle("Radio Guatemala $tag").setContentText("Hay una versión nueva. Toca para actualizar.")
                    .setContentIntent(open).setAutoCancel(true).build()
            )
            prefs.edit().putString("notified", tag).apply()
        } catch (_: SecurityException) { // sin permiso de notificaciones
        }
        return Result.success()
    }

    companion object {
        const val EXTRA_INSTALL = "install"

        fun schedule(ctx: Context) = WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "update-check", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(12, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
        )
    }
}
