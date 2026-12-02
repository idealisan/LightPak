package com.lightpeak.app

import android.content.Intent
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import com.lightpeak.app.ui.MainScreen
import com.lightpeak.app.vm.MainViewModel
import com.lightpeak.app.vpn.XrayController
import io.github.robinpcrd.cupertino.theme.CupertinoTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private lateinit var vpnPermissionLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        vpnPermissionLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    vm.setVpnEnabled(true)
                    vm.appendLog("正在连接 VPN…")
                } else {
                    vm.appendLog("VPN 权限未授予")
                }
            }

        XrayController.onLog = { line -> vm.appendLog(line) }

        setContent {
            CupertinoTheme {
                MainScreen(vm = vm, onToggleVpn = ::toggleVpn)
            }
        }
    }

    private fun toggleVpn() {
        if (vm.config.value.servers.isEmpty()) {
            vm.noServerAlert.value = true
            return
        }
        if (!vm.config.value.global.tunEnabled) {
            val prepareIntent = VpnService.prepare(this)
            if (prepareIntent != null) {
                vpnPermissionLauncher.launch(prepareIntent)
                return
            }
            vm.setVpnEnabled(true)
            vm.appendLog("正在连接 VPN…")
        } else {
            vm.setVpnEnabled(false)
            vm.appendLog("VPN 已关闭")
        }
    }
}
