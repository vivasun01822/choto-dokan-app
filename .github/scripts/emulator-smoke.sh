#!/usr/bin/env bash
# Milestone 1 device check: install, wrong login, correct login, restart, logout.
# Usage: emulator-smoke.sh <apk> <output-dir>
set -euo pipefail

APK="$1"
OUT="$2"
PKG="com.chotodokan.app"
PASSWORD="123456"   # Must match AuthCredentials (see MainActivityFlowTest).
mkdir -p "$OUT"

log() { echo "== $*"; }

fail() {
  echo "::error::$*"
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  exit 1
}

dump_ui() {
  local tries=0
  until adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; do
    tries=$((tries + 1))
    [ "$tries" -ge 5 ] && fail "uiautomator dump failed"
    sleep 2
  done
  adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null
}

has_id() { dump_ui; grep -q "resource-id=\"$PKG:id/$1\"" "$OUT/ui.xml"; }

has_text() { dump_ui; grep -q "text=\"$1\"" "$OUT/ui.xml"; }

# Emulators can be slow, especially on first start: poll for up to 30 seconds.
wait_id() {
  local i
  for i in $(seq 1 15); do
    has_id "$1" && return 0
    sleep 2
  done
  return 1
}

wait_text() {
  local i
  for i in $(seq 1 15); do
    has_text "$1" && return 0
    sleep 2
  done
  return 1
}

tap_id() {
  dump_ui
  local bounds
  bounds=$(grep -o "resource-id=\"$1\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
    | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
  [ -n "$bounds" ] || fail "view $1 not found on screen"
  set -- $bounds
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 1
}

screenshot() { adb exec-out screencap -p > "$OUT/$1.png"; }

start_app() {
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" >/dev/null
  sleep 2
}

type_login() {
  tap_id "$PKG:id/usernameInput"
  adb shell input text "dokan"
  tap_id "$PKG:id/passwordInput"
  adb shell input text "$1"
  adb shell input keyevent 66   # Enter submits the form.
  sleep 3
}

log "Install"
adb install -r "$APK"
adb logcat -c || true

log "Permissions"
if adb shell dumpsys package "$PKG" | grep -q "android.permission.INTERNET"; then
  fail "INTERNET permission is present"
fi

log "First start shows login"
start_app
wait_id loginButton || fail "login screen not shown on first start"
screenshot 01-login

log "Wrong password shows Bengali error"
type_login "wrong-password"
wait_text "ইউজারনেম বা পাসওয়ার্ড ভুল হয়েছে" || fail "Bengali error message not shown"
has_id loginButton || fail "left the login screen after a wrong password"
screenshot 02-wrong-password

log "Correct login opens home"
start_app
type_login "$PASSWORD"
wait_id bottomNav || fail "home with bottom tabs not shown after login"
has_id loginButton && fail "login screen still shown after correct login"
screenshot 03-home

log "Session survives restart"
start_app
wait_id bottomNav || fail "home not shown after restart"
has_id loginButton && fail "login screen shown after restart"

log "Logout returns to login"
tap_id "$PKG:id/settingsButton"
wait_id logoutButton || fail "settings screen not shown"
tap_id "$PKG:id/logoutButton"
wait_text "হ্যাঁ, লগ আউট করুন" || fail "logout confirmation not shown"
screenshot 04-logout-dialog
tap_id "android:id/button1"
sleep 2
wait_id loginButton || fail "login screen not shown after logout"
screenshot 05-after-logout

log "Logged-out state survives restart"
start_app
wait_id loginButton || fail "login screen not shown after logout and restart"

if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
  adb logcat -d -b crash > "$OUT/crash.txt"
  fail "app crashed during the smoke test"
fi
adb logcat -d > "$OUT/logcat.txt" || true
log "All smoke checks passed"
