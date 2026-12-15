package io.github.formathyun.acortube

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.TimeUnit

/**
 * 구독 자동 확인 (WorkManager 주기 작업). 앱을 닫아 두어도 정해 둔 간격마다 실행된다.
 *
 * 새 영상을 찾으면 다운로드 목록에 넣는다. 안드로이드 12 이상에서는 백그라운드에서 알림 서비스를
 * 못 띄울 수 있어서(배터리 최적화 제외가 아니면), 이 작업이 끝날 때까지(최대 9분) 직접 받고,
 * 다 못 받은 것은 다음 확인 때나 앱을 열 때 이어서 받는다.
 */
class SubsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Downloads.resume()
        Subscriptions.checkEnabled()
        withTimeoutOrNull(WORK_BUDGET_MS) {
            Downloads.items.first { list -> list.none { it.active } }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_BUDGET_MS = 9 * 60 * 1000L   // WorkManager 작업은 10분까지
    }
}

object SubsScheduler {
    private const val NAME = "subscriptions"

    /** 설정·구독 목록에 맞게 주기 작업을 켜거나 끈다. */
    fun apply(context: Context) {
        val wm = WorkManager.getInstance(context)
        val p = Settings.prefs.value
        if (!p.subsAuto || Subscriptions.items.value.none { it.enabled }) {
            wm.cancelUniqueWork(NAME)
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().remove(KEY_SIGNATURE).apply()
            return
        }
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (p.subsWifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        val hours = p.subsInterval.toLong()
        val req = PeriodicWorkRequestBuilder<SubsWorker>(hours, TimeUnit.HOURS)
            .setConstraints(constraints)
            .setInitialDelay(hours, TimeUnit.HOURS)    // 앱을 열 때는 화면에서 따로 확인한다
            .build()
        // 설정이 그대로면 KEEP: 작업이 앱을 깨워 실행될 때(앱 시작)마다 일정을 바꾸면 그 작업이 취소된다
        val signature = "$hours|${p.subsWifiOnly}"
        val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val policy = if (sp.getString(KEY_SIGNATURE, null) == signature) ExistingPeriodicWorkPolicy.KEEP
        else ExistingPeriodicWorkPolicy.UPDATE
        wm.enqueueUniquePeriodicWork(NAME, policy, req)
        sp.edit().putString(KEY_SIGNATURE, signature).apply()
    }

    private const val KEY_SIGNATURE = "subsScheduleSignature"
}

/** 배터리 최적화 제외: 화면이 꺼져 있을 때도 백그라운드에서 알림 서비스로 끝까지 받을 수 있게 */
object Battery {
    fun isIgnoring(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return true
        val pm = context.getSystemService(PowerManager::class.java) ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("BatteryLife") // GitHub 배포 앱: 사용자가 직접 고르는 자동 백업 기능
    fun request(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val direct = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:" + context.packageName))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(direct) }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(AndroidSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
