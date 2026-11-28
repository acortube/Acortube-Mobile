package io.github.formathyun.acortube

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build

/**
 * 0.1.9 에서 패키지 이름을 io.github.formathyun.tubeget → io.github.formathyun.acortube 로 바꿔서
 * 예전 앱(TubeGet / Acortube 0.1.8 까지)이 휴대폰에 따로 남아 있을 수 있다. 그걸 찾아 지우기 화면을 연다.
 */
object OldApp {
    const val PACKAGE = "io.github.formathyun.tubeget"

    fun isInstalled(context: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) {
            context.packageManager.getPackageInfo(PACKAGE, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(PACKAGE, 0)
        }
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** 시스템의 '앱 삭제' 확인 창을 연다 (삭제는 사용자가 직접 누른다) */
    fun uninstall(context: Context) {
        @Suppress("DEPRECATION")
        val intent = Intent(Intent.ACTION_DELETE, Uri.parse("package:$PACKAGE"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }.onFailure {
            // 삭제 화면을 못 열면 앱 정보 화면으로
            runCatching {
                context.startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$PACKAGE"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }
}
