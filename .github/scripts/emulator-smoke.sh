#!/usr/bin/env bash
# Device check: install, wrong login, correct login, restart (Milestone 1),
# add a product and see it after a restart (Milestone 3), add a customer (Milestone 4),
# sell to them, see the due, cancel the invoice (Milestone 5), logout.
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

# Like tap_id, but scrolls the form up first when the view is below the screen.
tap_id_scrolling() {
  local i
  for i in 1 2 3; do
    has_id "${1#$PKG:id/}" && { tap_id "$1"; return 0; }
    adb shell input swipe 540 1500 540 700 300
    sleep 1
  done
  tap_id "$1"
}

# Hides the on-screen keyboard if it is showing (Back would leave the screen otherwise).
hide_keyboard() {
  if adb shell dumpsys input_method | grep -q "mInputShown=true"; then
    adb shell input keyevent 4
    sleep 1
  fi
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

log "Add a product"
# ASCII text only: adb input cannot type Bengali. Prices are shown with Bengali digits.
tap_id "$PKG:id/productListFragment"
wait_id newProductButton || fail "product list not shown"
screenshot 04-products-empty
tap_id "$PKG:id/newProductButton"
wait_id saveButton || fail "product form not shown"
tap_id_scrolling "$PKG:id/nameInput"
adb shell input text "Bucket"
hide_keyboard
tap_id_scrolling "$PKG:id/salePriceInput"
adb shell input text "120"
hide_keyboard
tap_id_scrolling "$PKG:id/costPriceInput"
adb shell input text "90"
hide_keyboard
screenshot 05-product-form
tap_id "$PKG:id/saveButton"
wait_id newProductButton || fail "did not return to the product list after saving"
wait_text "Bucket" || fail "saved product not listed"
wait_text "৳১২০ / পিস" || fail "price not shown in Bengali"
screenshot 06-product-list

log "Product survives restart"
start_app
wait_id bottomNav || fail "home not shown after restart"
tap_id "$PKG:id/productListFragment"
wait_text "Bucket" || fail "product missing after restart"
tap_id "$PKG:id/homeFragment"
wait_id settingsButton || fail "home not shown"

log "Add a customer"
tap_id "$PKG:id/customerListFragment"
wait_id newCustomerButton || fail "customer list not shown"
tap_id "$PKG:id/newCustomerButton"
wait_id saveButton || fail "customer form not shown"
tap_id_scrolling "$PKG:id/nameInput"
adb shell input text "Rahim"
hide_keyboard
tap_id_scrolling "$PKG:id/phoneInput"
adb shell input text "01711000000"
hide_keyboard
screenshot 07-customer-form
tap_id "$PKG:id/saveButton"
wait_id newCustomerButton || fail "did not return to the customer list after saving"
wait_text "Rahim" || fail "saved customer not listed"
wait_text "০১৭১১০০০০০০" || fail "phone not shown in Bengali digits"
wait_text "বাকি নেই" || fail "due not shown"
screenshot 08-customer-list

log "Customer detail opens"
tap_id "$PKG:id/customerRow"
wait_id editButton || fail "customer detail not shown"
wait_text "এখনকার হিসাব" || fail "due heading not shown on customer detail"
screenshot 09-customer-detail
adb shell input keyevent 4
sleep 1
wait_id newCustomerButton || fail "Back did not return to the customer list"
tap_id "$PKG:id/homeFragment"
wait_id settingsButton || fail "home not shown"

log "New invoice for a customer"
# Rahim buys 2 Buckets (৳২৪০) and pays ৳১০০ now, so ৳১৪০ is left due.
tap_id "$PKG:id/invoiceListFragment"
wait_id newInvoiceButton || fail "invoice list not shown"
screenshot 10-invoices-empty
tap_id "$PKG:id/newInvoiceButton"
wait_id createButton || fail "new invoice screen not shown"
tap_id "$PKG:id/chooseCustomerButton"
wait_id walkInButton || fail "customer picker not shown"
wait_text "Rahim" || fail "customer missing from the picker"
tap_id "$PKG:id/customerRow"
wait_id createButton || fail "did not return to the new invoice after picking the customer"
wait_text "Rahim" || fail "picked customer not shown on the invoice"
tap_id_scrolling "$PKG:id/addProductButton"
wait_id pickList || fail "product picker not shown"
wait_text "Bucket" || fail "product missing from the picker"
tap_id "$PKG:id/productRow"
wait_id createButton || fail "did not return to the new invoice after picking the product"
tap_id_scrolling "$PKG:id/plusButton"
wait_text "২" || fail "quantity did not go up"
tap_id_scrolling "$PKG:id/paidInput"
adb shell input text "100"
hide_keyboard
adb shell input swipe 540 1500 540 700 300
sleep 1
wait_text "মোট: ৳২৪০" || fail "invoice total not shown"
wait_text "বাকি: ৳১৪০" || fail "invoice due not shown"
screenshot 11-new-invoice
tap_id_scrolling "$PKG:id/createButton"
wait_id numberText || fail "invoice details not shown after saving"
wait_text "কাস্টমার: Rahim" || fail "customer not shown on the invoice details"
screenshot 12-invoice-detail
adb shell input keyevent 4
sleep 1
wait_id newInvoiceButton || fail "Back did not return to the invoice list"
wait_text "মোট ৳২৪০" || fail "new invoice not in today's list"
screenshot 13-invoice-list

log "Customer due includes the invoice"
tap_id "$PKG:id/customerListFragment"
wait_text "বাকি ৳১৪০" || fail "customer due did not include the invoice"

log "Cancel the invoice"
tap_id "$PKG:id/invoiceListFragment"
wait_id invoiceRow || fail "invoice not listed"
tap_id "$PKG:id/invoiceRow"
wait_id numberText || fail "invoice details not shown"
tap_id_scrolling "$PKG:id/cancelButton"
wait_id reasonInput || fail "cancel screen not shown"
wait_text "কাস্টমারকে ফেরত দিতে হবে: ৳১০০" || fail "refund amount not shown before cancelling"
tap_id "$PKG:id/reasonInput"
adb shell input text "wrong"
hide_keyboard
tap_id_scrolling "$PKG:id/cancelButton"
wait_text "হ্যাঁ, বাতিল করুন" || fail "cancel confirmation not shown"
screenshot 14-cancel-dialog
tap_id "android:id/button1"
wait_id cancelledBox || fail "invoice not shown as cancelled"
wait_text "কারণ: wrong" || fail "cancel reason not shown"
screenshot 15-cancelled
adb shell input keyevent 4
sleep 1
wait_id newInvoiceButton || fail "Back did not return to the invoice list"
wait_text "বাতিল" || fail "cancelled invoice not kept in the list"

log "Cancelled invoice leaves the due"
tap_id "$PKG:id/customerListFragment"
wait_text "বাকি নেই" || fail "cancelled invoice still counted in the due"
screenshot 16-customer-after-cancel
tap_id "$PKG:id/homeFragment"
wait_id settingsButton || fail "home not shown"

log "Logout returns to login"
tap_id "$PKG:id/settingsButton"
wait_id logoutButton || fail "settings screen not shown"
tap_id "$PKG:id/logoutButton"
wait_text "হ্যাঁ, লগ আউট করুন" || fail "logout confirmation not shown"
screenshot 17-logout-dialog
tap_id "android:id/button1"
sleep 2
wait_id loginButton || fail "login screen not shown after logout"
screenshot 18-after-logout

log "Logged-out state survives restart"
start_app
wait_id loginButton || fail "login screen not shown after logout and restart"

if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
  adb logcat -d -b crash > "$OUT/crash.txt"
  fail "app crashed during the smoke test"
fi
adb logcat -d > "$OUT/logcat.txt" || true
log "All smoke checks passed"
