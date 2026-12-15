package io.github.formathyun.acortube

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AcortubeApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        Settings.init(this)
        Notifier.ensureChannels(this)
        Engine.start(this)
        Downloads.init(this)
        Subscriptions.init(this)
        // 구독 자동 확인 설정이나 켜진 구독이 바뀌면 백그라운드 작업 일정을 다시 맞춘다
        scope.launch {
            combine(
                Settings.prefs.map { Triple(it.subsAuto, it.subsInterval, it.subsWifiOnly) }.distinctUntilChanged(),
                Subscriptions.items.map { list -> list.any { it.enabled } }.distinctUntilChanged(),
            ) { a, b -> a to b }.collect { SubsScheduler.apply(this@AcortubeApp) }
        }
    }
}
