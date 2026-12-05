---
name: battery-and-android-vitals-hygiene
description: Audits Android Vitals metrics, background battery drain, WorkManager execution constraints, PowerManager wake lock timeouts, ForegroundService lifecycle hygiene, and camera/sensor power consumption. Use when auditing long-running batch jobs, background tasks, wake locks, or preparing for Google Play Vitals release criteria.
metadata:
  author: ScanPro Team
  keywords:
  - android-vitals
  - battery-drain
  - wakelocks
  - workmanager
  - foreground-service
  - play-store-quality
  - power-management
---

# Battery & Android Vitals Hygiene Audit Skill

This skill provides protocols for auditing background execution, power management, and preventing Google Play Vitals threshold violations (Excessive Wake Locks and Background Battery Drain).

---

## 1. Google Play Android Vitals Core Thresholds

### The Invariants
1. **Excessive Partial Wake Locks**: Less than **0.10%** of battery sessions should experience wake locks held for longer than 1 hour combined.
2. **Excessive Background Battery Drain**: Less than **0.70%** of battery sessions should exceed 1 hour of background CPU execution in a 24-hour window.
3. **Excessive Background Wi-Fi Scans / Wakeups**: Less than **0.10%** of sessions should trigger more than 4 background wakeups per hour.

Violating these thresholds results in Google Play penalizing the app's organic search ranking, displaying a warning on the store listing ("This app may use more battery than similar apps"), or disqualifying it from promotion.

---

## 2. WakeLock Safety & Timeout Enforcements

### Audit Rules
- [ ] **Mandatory Timeouts**: `wakeLock.acquire()` must NEVER be invoked without an explicit timeout argument:
  ```kotlin
  // FORBIDDEN
  wakeLock.acquire()

  // MANDATORY
  val maxTimeoutMs = 10 * 60 * 1000L // 10 minutes maximum
  wakeLock.acquire(maxTimeoutMs)
  ```
- [ ] **Guaranteed Release in Finally**:
  - Always pair wake lock acquisition with release in a `finally` block:
    ```kotlin
    try {
        doLongOperation()
    } finally {
        if (wakeLock.isHeld) {
            wakeLock.release()
        }
    }
    ```
- [ ] **Prefer WorkManager**: Do not use manual `WakeLock`s for background persistence; use `WorkManager` which manages wake locks cooperatively with the Android OS battery saver and Doze mode.

---

## 3. WorkManager & Background Task Constraints

### Audit Rules
- [ ] **Battery & Network Constraints**:
  - Heavy batch jobs (PDF batch compression, OCR rebuilds, automatic cloud backups) must specify battery and device idle constraints:
    ```kotlin
    val constraints = Constraints.Builder()
        .setRequiresBatteryNotLow(true)
        .setRequiresDeviceIdle(isMaintenanceTask)
        .build()
    ```
- [ ] **Expedited Jobs vs Foreground Services**:
  - For user-initiated immediate background work (e.g. finishing a scan after pressing Home), use `setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)` or promote to `ForegroundService` with a visible user notification.
- [ ] **Backoff & Retry Limits**:
  - All workers must configure exponential backoff policies (`BackoffPolicy.EXPONENTIAL`) with maximum retry limits (e.g. max 3 attempts) to prevent continuous failure-retry battery loops.

---

## 4. Hardware Sensors & Camera Lifecycle Power Safety

### Audit Rules
- [ ] **Lifecycle-Bound Camera Unbinding**:
  - In `CameraScannerScreen.kt`, ensure CameraX bindings are bound directly to `LifecycleOwner`. When the screen navigates away or moves to `ON_STOP`, verify camera sessions unbind immediately to turn off the physical image sensor and ISP hardware.
- [ ] **Torch / Flash Safety**:
  - If the camera torch is enabled during scanning, ensure it is automatically extinguished upon `onPause()` / `onStop()` or when the user leaves the scanner route.
- [ ] **Location Provider Disconnection**:
  - When extracting GPS coordinates for photo metadata (`FileInfoScreen`), release the `LocationListener` immediately after acquiring a single fix. Never maintain continuous high-accuracy GPS tracking in the background.
