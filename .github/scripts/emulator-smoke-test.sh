#!/usr/bin/env bash
# Installs the APK on a running emulator, starts capture through the UI, and checks that other
# apps' traffic still works, is recorded, and is decrypted once the Tracap CA is trusted.
set -euo pipefail

APK=$1
OUT=${2:-smoke}
PKG=com.tracap.app
mkdir -p "$OUT"

fail() {
  echo "FAIL: $*"
  adb exec-out screencap -p > "$OUT/failure.png" || true
  adb logcat -d > "$OUT/logcat.txt" || true
  exit 1
}

# Taps the first UI element whose text or description matches $1.
tap() {
  local bounds
  for _ in $(seq 20); do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || true
    bounds=$(adb shell cat /sdcard/ui.xml 2> /dev/null | tr '>' '\n' |
      grep -E "(text|content-desc)=\"[^\"]*$1" | grep -oE 'bounds="\[[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+\]"' | head -1 || true)
    if [ -n "$bounds" ]; then
      read -r x1 y1 x2 y2 <<< "$(echo "$bounds" | grep -oE '[0-9]+' | xargs)"
      adb shell input tap $(((x1 + x2) / 2)) $(((y1 + y2) / 2))
      return
    fi
    sleep 1
  done
  fail "no UI element matching '$1'"
}

wait_for_vpn() {
  for _ in $(seq 20); do
    if adb shell ip addr show tun0 2> /dev/null | grep -q 10.111.222.1; then sleep 2; return; fi
    sleep 1
  done
  fail "the VPN did not start"
}

# adb runs as root here, so switch to the ordinary shell user, whose traffic goes through the VPN.
fetch() {
  local out
  if [ -z "$(adb shell 'ls /system/bin/curl 2> /dev/null')" ]; then
    out=$(adb shell "printf 'GET / HTTP/1.1\r\nHost: example.com\r\nConnection: close\r\n\r\n' | su 2000 toybox nc -w 20 example.com 80 | head -1" || true)
    echo "nc example.com -> $out"
    [[ $out == *" 200 "* ]] || fail "request failed while capturing"
    return
  fi
  out=$(adb shell "su 2000 curl -sS -m 40 -o /dev/null -w '%{http_code} %{size_download}' $* 2>&1" || true)
  echo "curl $* -> $out"
  [[ $out == 200* ]] || fail "request failed while capturing: $*"
}

captured() {
  local db=/data/data/$PKG/databases
  local name
  name=$(adb shell "ls $db" | tr -d '\r' | grep -vE 'wal|shm|journal' | head -1)
  for f in "$name" "$name-wal" "$name-shm"; do adb pull "$db/$f" "$OUT/$f" > /dev/null 2>&1 || true; done
  sqlite3 "$OUT/$name" "SELECT method || ' ' || scheme || '://' || host || path || ' ' || statusCode || ' ' || state || ' ' || COALESCE(appPackage, '-') || ' ' || statusMessage FROM traffic ORDER BY id"
}

adb root > /dev/null
adb wait-for-device
SDK=$(adb shell getprop ro.build.version.sdk | tr -d "\r")
adb install -r "$APK"
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2> /dev/null || true
adb shell appops set $PKG ACTIVATE_VPN allow
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity

tap "Start capture"
wait_for_vpn

echo "== Without the CA installed: everything must keep working"
fetch http://example.com/
[ "$SDK" -ge 29 ] && fetch https://example.com/
captured | tee "$OUT/captured-1.txt"
grep -q "GET http://example.com/ 200 COMPLETE" "$OUT/captured-1.txt" || fail "HTTP was not recorded"
if [ "$SDK" -lt 29 ]; then
  # These images have no curl for the HTTPS checks; make sure stopping works and nothing crashed.
  tap "Stop capture"
  sleep 3
  fetch
  adb logcat -d > "$OUT/logcat.txt"
  if grep "FATAL EXCEPTION" -A 12 "$OUT/logcat.txt" | grep -q "$PKG"; then fail "the app crashed"; fi
  echo "PASS"
  exit
fi
grep -q "CONNECT https://example.com" "$OUT/captured-1.txt" || fail "HTTPS connection was not recorded"

echo "== With the CA installed: HTTPS is decrypted"
tap "Stop capture"
sleep 3
adb pull /data/data/$PKG/files/tracap-ca.p12 "$OUT/ca.p12" > /dev/null
openssl pkcs12 -in "$OUT/ca.p12" -nokeys -passin pass:tracap-local -legacy -out "$OUT/ca.pem" 2> /dev/null ||
  openssl pkcs12 -in "$OUT/ca.p12" -nokeys -passin pass:tracap-local -out "$OUT/ca.pem"
rm "$OUT/ca.p12"
openssl x509 -in "$OUT/ca.pem" -out "$OUT/ca.crt"
hash=$(openssl x509 -in "$OUT/ca.crt" -noout -subject_hash_old)
adb shell mkdir -p /data/misc/user/0/cacerts-added
adb push "$OUT/ca.crt" "/data/misc/user/0/cacerts-added/$hash.0" > /dev/null
adb shell "chown -R system:system /data/misc/user/0/cacerts-added; chmod 755 /data/misc/user/0/cacerts-added; chmod 644 /data/misc/user/0/cacerts-added/$hash.0; restorecon -R /data/misc/user/0"
adb push "$OUT/ca.crt" /data/local/tmp/ca.crt > /dev/null
adb shell am force-stop $PKG
adb shell am start -W -n $PKG/.MainActivity
tap "Start capture"
wait_for_vpn
fetch --cacert /data/local/tmp/ca.crt https://example.com/
# This client does not trust the CA: its first request may fail, later ones must pass through.
adb shell "su 2000 curl -s -m 20 -o /dev/null https://www.wikipedia.org/" || true
fetch https://www.wikipedia.org/
captured | tee "$OUT/captured-2.txt"
grep -q "GET https://example.com/ 200 COMPLETE" "$OUT/captured-2.txt" || fail "HTTPS was not decrypted"

tap "Traffic"
sleep 2
adb exec-out screencap -p > "$OUT/traffic.png"
tap "example.com"
sleep 2
adb exec-out screencap -p > "$OUT/detail.png"
adb shell input keyevent BACK
sleep 1
tap "Settings"
sleep 2
adb exec-out screencap -p > "$OUT/settings.png"
tap "Home"
sleep 1
adb exec-out screencap -p > "$OUT/home.png"
tap "Stop capture"
sleep 3
fetch http://example.com/

adb logcat -d > "$OUT/logcat.txt"
if grep -E "FATAL EXCEPTION" -A 12 "$OUT/logcat.txt" | grep -q "$PKG"; then fail "the app crashed"; fi
echo "PASS"
