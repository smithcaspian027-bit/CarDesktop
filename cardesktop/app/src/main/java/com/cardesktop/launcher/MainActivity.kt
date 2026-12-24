package com.cardesktop.launcher

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.cardesktop.launcher.databinding.ActivityMainBinding
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val handler = Handler(Looper.getMainLooper())
    private var wallpaperMode = false

    private val timeRunnable = object : Runnable {
        override fun run() {
            updateTime()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupUI()
        setupDock()
        updateTime()
        handler.post(timeRunnable)
    }

    private fun setupUI() {
        binding.leafBtn.setOnClickListener { openAllApps() }
        binding.leafBtn.setOnLongClickListener {
            toggleWallpaperMode()
            true
        }
        binding.btnAllApps.setOnClickListener { openAllApps() }
        binding.window1.setOnClickListener {
            Toast.makeText(this, "选择应用放入窗口1（后续完善）", Toast.LENGTH_SHORT).show()
        }
        binding.window2.setOnClickListener {
            Toast.makeText(this, "选择应用放入窗口2（后续完善）", Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupDock() {
        val apps = getLaunchableApps().take(8)
        binding.dockApps.layoutManager = LinearLayoutManager(this)
        binding.dockApps.adapter = DockAdapter(apps) { app ->
            launchApp(app.packageName)
        }
    }

    private fun getLaunchableApps(): List<AppInfo> {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map {
                AppInfo(
                    name = it.loadLabel(pm).toString(),
                    packageName = it.activityInfo.packageName,
                    icon = it.loadIcon(pm)
                )
            }
            .filter { it.packageName != packageName }
            .sortedBy { it.name }
    }

    private fun launchApp(packageName: String) {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) startActivity(intent)
        else Toast.makeText(this, "无法打开应用", Toast.LENGTH_SHORT).show()
    }

    private fun openAllApps() {
        val apps = getLaunchableApps()
        Toast.makeText(this, "共 ${apps.size} 个应用（全部应用页后续完善）", Toast.LENGTH_SHORT).show()
    }

    private fun toggleWallpaperMode() {
        wallpaperMode = !wallpaperMode
        if (wallpaperMode) {
            binding.windowArea.visibility = View.GONE
            binding.widgetBar.visibility = View.GONE
            binding.dock.visibility = View.GONE
            binding.islandText.text = "壁纸模式"
            Toast.makeText(this, "进入壁纸模式，长按叶子退出", Toast.LENGTH_SHORT).show()
        } else {
            binding.windowArea.visibility = View.VISIBLE
            binding.widgetBar.visibility = View.VISIBLE
            binding.dock.visibility = View.VISIBLE
            binding.islandText.text = "CarDesktop"
            Toast.makeText(this, "退出壁纸模式", Toast.LENGTH_SHORT).show()
        }
    }

    private fun updateTime() {
        val now = Date()
        val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFormat = SimpleDateFormat("M月d日 E", Locale.CHINA)
        binding.timeText.text = timeFormat.format(now)
        binding.bigClock.text = timeFormat.format(now)
        binding.dateText.text = dateFormat.format(now)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timeRunnable)
    }

    data class AppInfo(
        val name: String,
        val packageName: String,
        val icon: android.graphics.drawable.Drawable
    )
}
