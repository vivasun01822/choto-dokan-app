#!/usr/bin/env bash
# Release build check (Milestone 11): the shrunk, signed release APK (R8) installs and every flow
# works, so nothing the app needs was removed: login, shop details on সেটিংস, a product, a
# customer, an invoice with its PDF shared and printed, the cancel screen, home cards, রিপোর্ট,
# হিসাব, a backup saved and restored, logout. The release build has no run-as, so everything is
# checked on screen and in the files the app saves.
# Usage: release-smoke.sh <release-apk> <output-dir>
set -euo pipefail

APK="$1"
OUT="$2"
PKG="com.chotodokan.app"
PASSWORD="123456"   # Must match AuthCredentials (see MainActivityFlowTest).
mkdir -p "$OUT"

source "$(dirname "$0")/smoke-lib.sh"

log "Install the release APK"
adb install -r "$APK"
adb logcat -c || true
# INTERNET is allowed only for the Drive auto backup (ADR-19; the APK's list is checked in the build job).
# Nothing that reads the owner's camera, microphone, files, accounts or location, and nothing that
# changes contacts. READ_CONTACTS is allowed only to look up a customer's WhatsApp account (ADR-21).
if adb shell dumpsys package "$PKG" | grep -E "android.permission.(CAMERA|RECORD_AUDIO|READ_EXTERNAL_STORAGE|WRITE_EXTERNAL_STORAGE|READ_MEDIA_IMAGES|GET_ACCOUNTS|WRITE_CONTACTS|ACCESS_FINE_LOCATION|ACCESS_COARSE_LOCATION)"; then
  fail "a permission the app must not ask for is present"
fi
adb shell dumpsys package "$PKG" | grep -E "versionName|versionCode" | head -2

log "Login"
open_login
type_login "$PASSWORD"
wait_home_or_tip || fail "home not shown after login"
hide_keyboard
# The step-by-step tips (A20) start on home; turn them off from the tip.
guides_off
wait_id bottomNav || fail "home not shown after turning the tips off"
screenshot r01-home

log "সেটিংস: shop details saved and shown again, version shown"
tap_id_scrolling "$PKG:id/settingsButton"
wait_id shopNameInput || fail "settings screen not shown"
focus_field "$PKG:id/shopNameInput"
adb shell input text "Rahman%sPlastic"
focus_field "$PKG:id/shopPhoneInput"
adb shell input text "01711223344"
hide_keyboard
tap_id_scrolling "$PKG:id/saveShopButton"
wait_text "০১৭১১২২৩৩৪৪" || fail "phone not shown in Bengali digits after saving"
start_app
wait_id homeRoot || fail "home not shown after restart"
tap_id_scrolling "$PKG:id/settingsButton"
wait_id shopNameInput || fail "settings screen not shown again"
expect_texts "Rahman Plastic" "০১৭১১২২৩৩৪৪" "সংস্করণ: ১.০ (১)"
screenshot r02-settings
adb shell input keyevent 4
wait_id homeRoot || fail "home not shown after leaving settings"
tap_id "$PKG:id/settingsFragment"
wait_id shopNameInput || fail "settings tab did not open settings"
has_id bottomNav || fail "tabs not shown on the settings tab"
adb shell input keyevent 4
wait_id homeRoot || fail "home not shown after leaving the settings tab"

log "Add a product"
tap_id "$PKG:id/productListFragment"
wait_id newProductButton || fail "product list not shown"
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
tap_id "$PKG:id/saveButton"
wait_text "Bucket" || fail "saved product not listed"
wait_text "৳১২০ / পিস" || fail "price not shown in Bengali"
screenshot r03-products

log "Add a customer"
tap_id "$PKG:id/customerListFragment"
wait_id newCustomerButton || fail "customer list not shown"
tap_id "$PKG:id/newCustomerButton"
wait_id saveButton || fail "customer form not shown"
tap_id_scrolling "$PKG:id/nameInput"
adb shell input text "Rahim"
hide_keyboard
tap_id "$PKG:id/saveButton"
wait_text "Rahim" || fail "saved customer not listed"
screenshot r04-customers

log "New invoice, PDF shared and printed"
tap_id "$PKG:id/invoiceListFragment"
wait_id newInvoiceButton || fail "invoice list not shown"
tap_id "$PKG:id/newInvoiceButton"
wait_id createButton || fail "new invoice screen not shown"
tap_id "$PKG:id/chooseCustomerButton"
wait_text "Rahim" || fail "customer missing from the picker"
tap_id "$PKG:id/customerRow"
wait_id createButton || fail "did not return to the new invoice after picking the customer"
tap_id_scrolling "$PKG:id/addProductButton"
wait_text "Bucket" || fail "product missing from the picker"
tap_id "$PKG:id/productRow"
wait_id createButton || fail "did not return to the new invoice after picking the product"
tap_id_scrolling "$PKG:id/paidInput"
adb shell input text "100"
hide_keyboard
tap_id_scrolling "$PKG:id/createButton"
wait_id numberText || fail "invoice details not shown after saving"
wait_text "কাস্টমার: Rahim" || fail "customer not shown on the invoice details"
screenshot r05-invoice
tap_id "$PKG:id/shareButton"
wait_focus 'Chooser|Resolver|intentresolver' || fail "share sheet not shown"
screenshot r06-share
back_to_invoice
tap_id "$PKG:id/printButton"
wait_focus 'printspooler' || fail "print screen not shown"
sleep 3
screenshot r07-print
back_to_invoice
tap_id_scrolling "$PKG:id/cancelButton"
wait_id reasonInput || fail "cancel screen not shown"
screenshot r08-cancel-screen
adb shell input keyevent 4
wait_id shareButton || fail "Back did not return to the invoice details"
adb shell input keyevent 4
wait_id newInvoiceButton || fail "Back did not return to the invoice list"

log "Home cards and রিপোর্ট"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"
expect_texts "আজকের বিক্রি" "৳১২০"
open_report
expect_texts "১টি" "৳১২০"
screenshot r09-report
adb shell input keyevent 4
wait_id homeRoot || fail "Back did not return to home from the report"

log "হিসাব: 12 × 35 = 420"
tap_id_scrolling "$PKG:id/calculatorButton"
wait_id keyEquals || fail "calculator screen not shown"
for key in key1 key2 keyTimes key3 key5 keyEquals; do tap_id "$PKG:id/$key"; done
wait_text "৪২০" || fail "answer ৪২০ not shown"
tap_id "$PKG:id/historyButton"
wait_text "১২ × ৩৫ = ৪২০" || fail "answer not in the history"
screenshot r10-calculator-history
adb shell input keyevent 4
sleep 1
adb shell input keyevent 4
wait_id homeRoot || fail "Back did not return to home from হিসাব"

log "ব্যাকআপ saved in Downloads, then restored"
adb shell 'rm -f /sdcard/Download/choto-dokan-backup-*.zip'
tap_id_scrolling "$PKG:id/backupButton"
wait_id takeBackupButton || fail "backup screen not shown"
tap_id "$PKG:id/takeBackupButton"
wait_focus 'documentsui' || fail "system save screen not shown"
docs_save || fail "could not press Save on the system save screen"
wait_focus "$PKG" || fail "did not return to the app after saving"
wait_text_part "ব্যাকআপ সফল হয়েছে। ফাইলে আছে" || fail "backup success message not shown"
screenshot r11-backup-done
BACKUP_NAME="$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep -E '^choto-dokan-backup-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{4}\.zip$' | tail -1)"
[ -n "$BACKUP_NAME" ] || fail "no backup file in Downloads"
adb pull "/sdcard/Download/$BACKUP_NAME" "$OUT/$BACKUP_NAME" >/dev/null || fail "could not copy the backup off the emulator"
python3 -I - "$OUT/$BACKUP_NAME" <<'PY' || fail "the release build's backup file is not what docs/07 describes"
import json, sys, zipfile
with zipfile.ZipFile(sys.argv[1]) as z:
    names = z.namelist()
    assert names[0] == "manifest.json" and names[1] == "database/choto_dokan.db", names[:2]
    m = json.loads(z.read("manifest.json"))
    print("manifest:", m)
    assert m["format"] == "choto-dokan-backup" and m["formatVersion"] == 1
    assert m["counts"]["products"] == 1 and m["counts"]["customers"] == 1 and m["counts"]["invoices"] == 1
    assert m["shop"]["name"] == "Rahman Plastic"
PY
tap_id_scrolling "$PKG:id/restoreButton"
wait_focus 'documentsui' || fail "system file picker not shown"
docs_pick "$BACKUP_NAME" || fail "could not pick $BACKUP_NAME in the system file picker"
wait_focus "$PKG" || fail "did not return to the app after picking the backup"
wait_text "রিস্টোর করবেন?" || fail "restore question not shown"
tap_id "android:id/button1"
wait_text "রিস্টোর সফল হয়েছে। ব্যাকআপের সব তথ্য ফিরে এসেছে।" || fail "restore notice not shown after the restart"
screenshot r12-restore-done
tap_id "android:id/button1"
wait_id homeRoot || fail "home not shown after the restore"
tap_id "$PKG:id/productListFragment"
wait_text "Bucket" || fail "product not there after the restore"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"

log "Logout"
tap_id_scrolling "$PKG:id/settingsButton"
wait_id shopNameInput || fail "settings screen not shown"
tap_id_scrolling "$PKG:id/logoutButton"
wait_text "হ্যাঁ, লগ আউট করুন" || fail "logout confirmation not shown"
tap_id "android:id/button1"
wait_id loginButton || fail "login screen not shown after logout"
screenshot r13-after-logout

if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
  adb logcat -d -b crash > "$OUT/crash.txt"
  fail "the release build crashed"
fi
adb logcat -d > "$OUT/logcat.txt" || true
log "All release checks passed"
