package com.lightpak.app

import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.view.WindowCompat
import com.lightpak.app.ui.MainScreen
import com.lightpak.app.vm.MainViewModel
import io.github.robinpcrd.cupertino.theme.CupertinoTheme
import com.lightpak.app.vpn.LightPakVpnService
import com.lightpak.app.vpn.VpnState
import com.lightpak.app.vpn.XrayController

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private lateinit var vpnPermissionLauncher: ActivityResultLauncher<Intent>

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)

        vpnPermissionLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
                if (result.resultCode == RESULT_OK) {
                    startVpnService()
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
        if (VpnState.connected.value) {
            // 显式 STOP action，交给服务的 onStartCommand 统一收尾并复位状态。
            val intent = Intent(this, LightPakVpnService::class.java).apply {
                action = LightPakVpnService.ACTION_STOP
            }
            startService(intent)
            vm.appendLog("VPN 已断开")
            return
        }
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            startVpnService()
        }
    }

    private fun startVpnService() {
        val intent = Intent(this, LightPakVpnService::class.java).apply {
            action = LightPakVpnService.ACTION_START
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
        vm.appendLog("正在连接 VPN…")
    }
}
