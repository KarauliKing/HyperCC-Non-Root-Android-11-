#!/system/bin/sh
# SystemUI-safe, Keyguard-safe, Gallery/FaceID/hoffnung/imo-preserved debloat for Infinix X689 (XOS Android 11)
SAFE_BLOAT="
com.transsnet.store
net.bat.store
com.talpa.hibrowser
com.talpa.share
com.trassion.infinix.xclub
com.transsion.carlcare
com.transsion.phonemaster
com.transsion.beez
com.transsion.compass
com.transsion.health
com.transsion.manualguide
com.transsion.notebook
com.transsion.soundrecorder
com.transsion.filemanagerx
com.transsion.fmradio
com.funbase.xradio
com.transsion.letswitch
com.transsion.datatransfer
com.transsion.wifiplaytogether
com.transsion.magicfont
com.transsion.magicshow
com.transsion.nephilim
com.transsion.hamal
com.transsion.repaircard
com.transsion.chromecustomization
com.transsion.batterylab.icon
com.rlk.weathers
com.rlk.mi
com.zaz.translate
com.idea.questionnaire
com.skyroam.silverhelper
com.infinix
com.reallytek.wg
com.facebook.services
com.facebook.system
com.facebook.appmanager
com.swfp.factory
com.westalgo.factorycamera
com.debug.loggerui
com.mediatek.mdmlsample
com.mediatek.mdmconfig
com.mediatek.lbs.em2.ui
com.mediatek.ygps
com.mediatek.gnssdebugreport
com.transsion.aftersalecalibrationtool
com.transsion.agingfunction
android.autoinstalls.config.transsion.device
"

# Ensure critical SystemUI/XTheme/Core apps stay installed
for keep in com.hoffnung com.gallery20 com.imo.android.imoim com.transsion.faceid com.transsion.XOSLauncher com.transsion.theme.icon; do
    cmd package install-existing "$keep" >/dev/null 2>&1 || true
done

for p in $SAFE_BLOAT; do
    if pm list packages "$p" 2>/dev/null | grep -qx "package:$p"; then
        res=$(pm uninstall -k --user 0 "$p" 2>&1)
        if echo "$res" | grep -q "Success"; then
            echo "UNINSTALLED: $p"
        else
            res2=$(pm disable-user --user 0 "$p" 2>&1)
            echo "DISABLED ($res): $p -> $res2"
        fi
    fi
done

# Persistent disable for secondary bloat components without breaking Face Unlock
for dis in com.transsion.faceidsub com.transsion.smartpanel; do
    if pm list packages "$dis" 2>/dev/null | grep -qx "package:$dis"; then
        pm disable-user --user 0 "$dis" 2>&1 || true
    fi
done
