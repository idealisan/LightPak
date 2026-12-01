package com.lightpak.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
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
        requestNotificationPermissionIfNeeded()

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
            stopService(Intent(this, LightPakVpnService::class.java))
            VpnState.connected.value = false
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

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        ) return
        ActivityCompat.requestPermissions(
            this,
            arrayOf(Manifest.permission.POST_NOTIFICATIONS),
            1001,
        )
    }
}
