#!/usr/bin/env bash
# Açılış duman testi: APK'yı emülatöre kurar, açar, 40 sn bekler; çökme/ANR varsa başarısız olur.
# Kullanım: smoke-launch.sh <yeni.apk> [eski.apk]   (eski verilirse önce onu kurup güncelleme yolunu dener)
set -u
NEW_APK="$1"
OLD_APK="${2:-}"
PKG=com.teti.iptv
OUT="${SMOKE_OUT:-smoke-out}"
mkdir -p "$OUT"

adb uninstall "$PKG" >/dev/null 2>&1 || true
adb logcat -c || true

launch() {
  adb shell am start -W -n "$PKG/.MainActivity" || true
}

if [ -n "$OLD_APK" ]; then
  echo "== Eski sürüm kuruluyor: $OLD_APK"
  adb install -r "$OLD_APK"
  launch
  sleep 15
  adb shell am force-stop "$PKG"
  echo "== Yeni sürüme güncelleniyor: $NEW_APK"
  if ! adb install -r "$NEW_APK"; then
    echo "::warning::Güncelleme kurulamadı (imza farkı?); temiz kuruluma geçiliyor."
    adb uninstall "$PKG" || true
    adb install "$NEW_APK"
  fi
else
  echo "== Temiz kurulum: $NEW_APK"
  adb install -r "$NEW_APK"
fi

adb logcat -c || true
launch
alive=0
for i in $(seq 1 40); do
  sleep 1
  if adb shell pidof "$PKG" >/dev/null 2>&1; then alive=$((alive + 1)); else echo "== $i. saniyede süreç yok"; break; fi
done
adb logcat -d -v threadtime > "$OUT/logcat.txt" || true
adb shell dumpsys activity exit-info "$PKG" > "$OUT/exit-info.txt" 2>&1 || true
adb exec-out screencap -p > "$OUT/screen.png" 2>/dev/null || true

echo "== Çökme / ANR satırları"
grep -nE "FATAL EXCEPTION|AndroidRuntime|ANR in|am_crash|am_anr|Process: $PKG|has died|Force finishing|StrictMode" "$OUT/logcat.txt" | head -120 || true
echo "== exit-info"
head -80 "$OUT/exit-info.txt" || true

if [ "$alive" -lt 40 ] || grep -qE "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt"; then
  echo "::error::Uygulama açıldıktan sonra kapandı (ayakta kalma: ${alive}/40 sn)."
  exit 1
fi
echo "Uygulama 40 sn ayakta kaldı."
