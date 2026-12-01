// "앱이 스스로 문서를 기기 밖으로 보내지 않는다"를 보장하기 위해 설치된 앱에 INTERNET 권한이 없는지 검증
package io.github.binseo771117.nanumpdf

import android.Manifest
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoInternetPermissionTest {

    @Test
    fun appDoesNotRequestNetworkPermissions() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toList()

        assertFalse("INTERNET 권한이 매니페스트에 들어갔다: $requested", Manifest.permission.INTERNET in requested)
        assertFalse(
            "ACCESS_NETWORK_STATE 권한이 들어갔다: $requested",
            Manifest.permission.ACCESS_NETWORK_STATE in requested,
        )
    }
}
