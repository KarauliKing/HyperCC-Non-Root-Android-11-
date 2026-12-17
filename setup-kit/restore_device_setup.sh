#!/system/bin/sh
# Restores permissions, listeners, accessibility overlays, default launcher, and gesture navigation on Infinix X689 (Android 11)

# 1. Smart Island (Custom Sync + History Edition) permissions & listeners
pm grant com.agupta07505.smartisland android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true
pm grant com.agupta07505.smartisland android.permission.READ_EXTERNAL_STORAGE 2>/dev/null || true
pm grant com.agupta07505.smartisland android.permission.ACCESS_COARSE_LOCATION 2>/dev/null || true
pm grant com.agupta07505.smartisland android.permission.ACCESS_FINE_LOCATION 2>/dev/null || true
pm grant com.agupta07505.smartisland android.permission.READ_CALENDAR 2>/dev/null || true
appops set com.agupta07505.smartisland WRITE_SETTINGS allow 2>/dev/null || true
appops set com.agupta07505.smartisland GET_USAGE_STATS allow 2>/dev/null || true
appops set com.agupta07505.smartisland SYSTEM_ALERT_WINDOW allow 2>/dev/null || true
cmd notification allow_listener com.agupta07505.smartisland/com.agupta07505.smartisland.service.SmartIslandNotificationListenerService 2>/dev/null || true

# 2. HyperCC v2.6-x689 (Shizuku-free) permissions, DND access, listeners, and HyperOS prefs
pm grant com.example.hypercc android.permission.WRITE_SECURE_SETTINGS 2>/dev/null || true
pm grant com.example.hypercc android.permission.ACCESS_FINE_LOCATION 2>/dev/null || true
appops set com.example.hypercc WRITE_SETTINGS allow 2>/dev/null || true
appops set com.example.hypercc ACCESS_RESTRICTED_SETTINGS allow 2>/dev/null || true
cmd notification allow_listener com.example.hypercc/com.example.hypercc.HyperNotificationListener 2>/dev/null || true
cmd notification allow_dnd com.example.hypercc 2>/dev/null || true
if [ -f /data/local/tmp/hypercc_prefs.xml ]; then
    run-as com.example.hypercc mkdir -p /data/data/com.example.hypercc/shared_prefs 2>/dev/null || true
    run-as com.example.hypercc cp /data/local/tmp/hypercc_prefs.xml /data/data/com.example.hypercc/shared_prefs/hypercc.xml 2>/dev/null || true
fi

# 3. Launcher-iOS permissions & default Home activity
appops set net.adnan120hz.launcher SYSTEM_ALERT_WINDOW allow 2>/dev/null || true
appops set net.adnan120hz.launcher WRITE_SETTINGS allow 2>/dev/null || true
cmd notification allow_listener net.adnan120hz.launcher/net.adnan120hz.launcher.MusicListenerService 2>/dev/null || true
cmd package set-home-activity net.adnan120hz.launcher/.MainActivity 2>/dev/null || true
if [ -f /data/local/tmp/launcher_prefs.xml ]; then
    run-as net.adnan120hz.launcher mkdir -p /data/data/net.adnan120hz.launcher/shared_prefs 2>/dev/null || true
    run-as net.adnan120hz.launcher cp /data/local/tmp/launcher_prefs.xml /data/data/net.adnan120hz.launcher/shared_prefs/launcher_prefs.xml 2>/dev/null || true
fi
# Keep XOSLauncher enabled only for Quickstep Recents/Gestures + XTheme, with popups/listener suppressed
pm enable com.transsion.XOSLauncher >/dev/null 2>&1 || true
appops set com.transsion.XOSLauncher SYSTEM_ALERT_WINDOW ignore 2>/dev/null || true
cmd notification disallow_listener com.transsion.XOSLauncher/com.transsion.xlauncher.popup.NotificationListener 2>/dev/null || true

# 4. Background & Doze protection for core UI apps
for pkg in com.example.hypercc com.agupta07505.smartisland net.adnan120hz.launcher; do
    appops set "$pkg" RUN_IN_BACKGROUND allow 2>/dev/null || true
    appops set "$pkg" RUN_ANY_IN_BACKGROUND allow 2>/dev/null || true
    dumpsys deviceidle whitelist +"$pkg" >/dev/null 2>&1 || true
done

# 5. Bind both Accessibility Services cleanly (append without clobbering user services)
SVC_SI="com.agupta07505.smartisland/com.agupta07505.smartisland.service.SmartIslandOverlayService"
SVC_HCC="com.example.hypercc/com.example.hypercc.ControlCenterService"
CUR_ACC=$(settings get secure enabled_accessibility_services)
if [ -z "$CUR_ACC" ] || [ "$CUR_ACC" = "null" ]; then
    CUR_ACC="$SVC_SI"
fi
case ":$CUR_ACC:" in
    *":$SVC_SI:"*) ;;
    *) CUR_ACC="${CUR_ACC}:${SVC_SI}" ;;
esac
case ":$CUR_ACC:" in
    *":$SVC_HCC:"*) ;;
    *) CUR_ACC="${CUR_ACC}:${SVC_HCC}" ;;
esac
settings put secure enabled_accessibility_services "$CUR_ACC"
settings put secure accessibility_enabled 1

# 6. Enable Gesture Navigation mode
cmd overlay enable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1 || true

# 7. Launch apps so services spin up cleanly
am start -W -n com.agupta07505.smartisland/.MainActivity >/dev/null 2>&1 || true
sleep 1
am start -W -n com.example.hypercc/.MainActivity >/dev/null 2>&1 || true
sleep 1
am start -W -n net.adnan120hz.launcher/.MainActivity >/dev/null 2>&1 || true
sleep 1

echo "=== VERIFY ACCESSIBILITY ==="
dumpsys accessibility | grep -E "Enabled services|Crashed services"
echo "=== VERIFY DEFAULT HOME ==="
cmd package resolve-activity -c android.intent.category.HOME -a android.intent.action.MAIN | grep -E "packageName|name=" | head -n 4
