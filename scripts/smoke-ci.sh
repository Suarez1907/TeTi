#!/usr/bin/env bash
# CI'da emülatörde: yayımlanmış sürümleri (karşılaştırma) ve bu dalın APK'sını dener.
# Yalnızca bu dalın denemeleri işi başarısız yapar.
set -u
S=signed
fail=0
if [ -f $S/TeTi-v1.3.0.apk ]; then
  SMOKE_OUT=out/released-130-fresh ./scripts/smoke-launch.sh $S/TeTi-v1.3.0.apk || echo "::warning::Yayımlanmış 1.3.0 temiz kurulumda kapandı"
  if [ -f $S/TeTi-v1.2.0.apk ]; then
    SMOKE_OUT=out/released-120-to-130 ./scripts/smoke-launch.sh $S/TeTi-v1.3.0.apk $S/TeTi-v1.2.0.apk || echo "::warning::Yayımlanmış 1.2.0 -> 1.3.0 güncellemesinde kapandı"
  fi
fi
SMOKE_OUT=out/branch-fresh ./scripts/smoke-launch.sh $S/branch.apk || fail=1
if [ -f $S/TeTi-v1.2.0.apk ]; then
  SMOKE_OUT=out/branch-from-120 ./scripts/smoke-launch.sh $S/branch.apk $S/TeTi-v1.2.0.apk || fail=1
fi
if [ -f $S/TeTi-v1.3.0.apk ]; then
  SMOKE_OUT=out/branch-from-130 ./scripts/smoke-launch.sh $S/branch.apk $S/TeTi-v1.3.0.apk || fail=1
fi
exit $fail
