package id.leafcoder.sholatcuy

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.Manifest
import android.widget.Toast
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)
        }
        layout.addView(TextView(this).apply {
            text = "🕌 SHOLATCUY by Leafcoder Digital"
            textSize = 18f
            gravity = Gravity.CENTER
        })
        layout.addView(Button(this).apply {
            text = "Tambah widget"
            setOnClickListener {
                val manager = getSystemService(AppWidgetManager::class.java)
                if (manager.isRequestPinAppWidgetSupported)
                    manager.requestPinAppWidget(
                        ComponentName(this@MainActivity, SholatWidget::class.java), null, null)
            }
        })
        layout.addView(Button(this).apply {
            text = "📍 Gunakan lokasi saya"
            setOnClickListener {
                if (granted(Manifest.permission.ACCESS_COARSE_LOCATION)) locate()
                else requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            }
        })
        if (Build.VERSION.SDK_INT >= 29) layout.addView(Button(this).apply {
            text = "Izinkan lokasi sepanjang waktu"
            setOnClickListener {
                if (granted(Manifest.permission.ACCESS_COARSE_LOCATION))
                    requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
                else toast("Tekan Gunakan lokasi saya terlebih dahulu")
            }
        })
        setContentView(layout)
    }

    override fun onResume() {
        super.onResume()
        if (granted(Manifest.permission.ACCESS_COARSE_LOCATION)) locate() else update()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code == 1 && granted(Manifest.permission.ACCESS_COARSE_LOCATION)) locate()
    }

    private fun granted(permission: String) =
        checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun update() = sendBroadcast(
        Intent(this, SholatWidget::class.java).setAction("id.leafcoder.sholatcuy.TICK"))

    private fun locate() {
        val manager = getSystemService(LocationManager::class.java)
        val provider = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .firstOrNull { it in manager.getProviders(true) }
        if (provider == null) { toast("Aktifkan layanan lokasi HP"); return }
        try {
            if (Build.VERSION.SDK_INT >= 30)
                manager.getCurrentLocation(provider, null, mainExecutor) {
                    if (it != null) { save(this, it); toast("Lokasi diperbarui") }
                    update()
                }
            else update()
        } catch (_: SecurityException) { update() }
    }
}
