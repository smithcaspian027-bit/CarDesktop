# BatteryOverlay / 电流与性能悬浮窗

**中文说明**

一个面向 Android 设备的轻量级悬浮监测工具。目标运行环境为 Android 10–17，并重点测试鸿蒙系统中的卓易通 Android 运行环境。

## 功能
- 电池电流：优先读取 Android BatteryManager 的 CURRENT_NOW，按设备报告的方向显示正负 mA；设备读数方向可能因厂商而异，需在目标设备实测。
- CPU：读取系统可访问的 /proc/stat 计算近似总 CPU 使用率。
- 内存：显示 Android ActivityManager 可报告的内存占用比例。
- FPS：普通第三方应用无法可靠读取其他应用或整个系统的真实帧率，本版本显示“--”，不伪造数据。
- 悬浮窗：启停、锁定点击穿透、位置复位、大小、透明度、X/Y 位置、预设颜色、HSV 自定义颜色、刷新间隔 0.5–5 秒。
- 日志：查看、刷新、复制。
- 四项显示顺序：支持循环调整顺序；四项作为同一个悬浮窗整体移动。

## 权限与兼容性
需要用户手动授予“显示在其他应用上层”权限。Android 10–17 为目标兼容范围，但 Android 版本、厂商 ROM 和卓易通容器对悬浮窗、前台服务、电池电流传感器的限制可能不同。不能保证每台设备均支持全部能力。

本项目不要求 Root、不要求账号、不要求网络权限。FPS 数据采集暂未实现。

## 构建
使用 JDK 17 和 Android SDK 35，执行：
`gradle assembleDebug`

输出：`app/build/outputs/apk/debug/app-debug.apk`

---

**English**

BatteryOverlay is a lightweight Android floating monitor targeting Android 10–17, with special real-device validation planned for HarmonyOS 卓易通 (ZhuoyiTong).

Features include battery current (mA), approximate CPU usage, Android-reported memory usage, a movable combined overlay, click-through lock, reset position, size/opacity/XY controls, preset and HSV colors, 0.5–5 second refresh interval, ordering controls, and copyable diagnostic logs.

FPS is intentionally shown as “--” in this initial build: ordinary third-party apps cannot reliably read another app's or the whole system's true frame rate. Battery current sign/orientation is hardware/vendor-dependent and must be verified on the target device.

No root, account, or network permission is required. Overlay permission must be granted manually. Android 10–17 compatibility is a target, not a guarantee; OEM ROMs and app containers may impose restrictions.
