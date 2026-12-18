#!/usr/bin/env bash
# Device check: install, wrong login, correct login, restart (Milestone 1),
# add a product and see it after a restart (Milestone 3), add a customer (Milestone 4),
# sell to them, see the due, cancel the invoice (Milestone 5), share and print invoice PDFs,
# including a 50-line invoice added straight to the database (Milestone 6), voice entry with and
# without a speech recogniser (Milestone 7), the home cards and the রিপোর্ট screen before and after
# the cancel, and with 5,000 invoices added straight to the database, loading in under a second
# (Milestone 8), the হিসাব calculator: an answer saved on "=", divide by zero, the history after a
# restart and clearing it (Milestone 9), ব্যাকআপ: a backup saved through the system save screen,
# uninstall, install again, restore through the system file picker, and every row and photo back
# (Milestone 10), logout.
# The PDFs are copied to <output-dir>/pdf/ for check-pdfs.sh.
# Usage: emulator-smoke.sh <apk> <output-dir> [fake-recognizer-apk]
set -euo pipefail

APK="$1"
OUT="$2"
FAKE_RECOGNIZER_APK="${3:-}"
PKG="com.chotodokan.app"
PASSWORD="123456"   # Must match AuthCredentials (see MainActivityFlowTest).
mkdir -p "$OUT"

log() { echo "== $*"; }

fail() {
  echo "::error::$*"
  if [ -f "$OUT/ui.xml" ]; then
    echo "on screen ($(focused_window)):"
    grep -o 'text="[^"]\+"\|resource-id="[^"]\+"' "$OUT/ui.xml" | head -60 || true
  fi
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

# The window that has focus, e.g. "com.android.intentresolver/...ChooserActivity".
focused_window() { adb shell dumpsys window | grep -m1 "mCurrentFocus" | tr -d '\r'; }

# Polls (30 s) until the focused window matches the extended regular expression $1.
wait_focus() {
  local i
  for i in $(seq 1 15); do
    focused_window | grep -Eq "$1" && return 0
    sleep 2
  done
  echo "focused window: $(focused_window)"
  return 1
}

# Back from another app's screen (share sheet, print preview) to ইনভয়েস বিস্তারিত.
back_to_invoice() {
  local i
  for i in 1 2 3; do
    has_id numberText && return 0
    adb shell input keyevent 4
    sleep 2
  done
  wait_id numberText || fail "did not return to the invoice details"
}

# Copies cache/invoices/$1 out of the app (debug build, so run-as works) to $OUT/pdf/$2.pdf.
pull_pdf() {
  mkdir -p "$OUT/pdf"
  adb exec-out run-as "$PKG" cat "cache/invoices/$1" > "$OUT/pdf/$2.pdf"
  head -c 5 "$OUT/pdf/$2.pdf" | grep -q '%PDF-' || fail "cache/invoices/$1 is not a PDF"
  echo "pulled $1 -> pdf/$2.pdf ($(wc -c < "$OUT/pdf/$2.pdf") bytes)"
}

# Taps "PDF শেয়ার করুন", checks the share sheet opens, closes it and copies the PDF.
share_pdf() {
  local file="$1" label="$2"
  tap_id "$PKG:id/shareButton"
  wait_focus 'Chooser|Resolver|intentresolver' || fail "share sheet not shown"
  screenshot "share-$label"
  back_to_invoice
  pull_pdf "$file" "$label"
}

# The app's database, copied out (debug build, so run-as works) to $OUT/db/ and back. The app is
# stopped first so nothing writes meanwhile.
DB=choto_dokan.db
db_copy_out() {
  mkdir -p "$OUT/db"
  adb shell am force-stop "$PKG"
  sleep 1
  local f
  for f in "$DB" "$DB-wal" "$DB-shm"; do
    adb exec-out run-as "$PKG" cat "databases/$f" > "$OUT/db/$f" 2>/dev/null || true
    [ -s "$OUT/db/$f" ] || rm -f "$OUT/db/$f"
  done
  [ -s "$OUT/db/$DB" ] || fail "could not copy the database out of the app"
}
db_copy_in() {
  rm -f "$OUT/db/$DB-wal" "$OUT/db/$DB-shm"
  adb shell run-as "$PKG" rm -f "databases/$DB-wal" "databases/$DB-shm"
  # run-as cannot read files pushed by adb on every version, so pipe the file in on the device.
  adb push "$OUT/db/$DB" "/data/local/tmp/$DB" >/dev/null
  adb shell "cat /data/local/tmp/$DB | run-as $PKG sh -c 'cat > databases/$DB'"
  adb shell rm -f "/data/local/tmp/$DB"
  local size
  size="$(adb shell run-as "$PKG" wc -c "databases/$DB" | tr -d '\r' | awk '{print $1}')"
  [ "$size" = "$(wc -c < "$OUT/db/$DB")" ] || fail "database copy back failed ($size bytes on the device)"
}

# Waits for each text in turn; scrolls the page up a little between tries for text below the
# bottom of the screen (uiautomator only lists what is on screen), then back to the top.
expect_texts() {
  local text i found
  for text in "$@"; do
    found=0
    for i in $(seq 1 10); do
      if has_text "$text"; then found=1; break; fi
      if [ "$i" -ge 2 ] && [ "$i" -le 4 ]; then adb shell input swipe 540 1400 540 900 300; fi
      sleep 2
    done
    [ "$found" = 1 ] || fail "\"$text\" not shown"
  done
  adb shell input swipe 540 700 540 1600 200
  adb shell input swipe 540 700 540 1600 200
  sleep 1
}

# হোম -> রিপোর্ট (আজ). Back returns to হোম.
open_report() {
  tap_id_scrolling "$PKG:id/reportButton"
  wait_id periodGroup || fail "report screen not shown"
}

# The newest ChotoDokanReport load time for the given period and invoice count (debug builds log it).
report_load_ms() {
  adb logcat -d -s ChotoDokanReport | tr -d '\r' | grep "period=$1 " | grep "invoices=$2 " \
    | tail -1 | grep -o 'loadMs=[0-9]*' | cut -d= -f2
}

# The device's year, for invoice numbers (YYYY-NNNN) and PDF names.
YEAR="$(adb shell date +%Y | tr -d '\r')"

# A freshly booted emulator sometimes shows "<app> isn't responding" for the launcher (API 35).
# Press its "Wait" button (or Back) so it does not cover the app.
dismiss_anr() {
  local i bounds
  for i in 1 2 3; do
    focused_window | grep -q "Not Responding" || return 0
    dump_ui
    bounds=$(grep -o 'text="Wait"[^>]*bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' "$OUT/ui.xml" \
      | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
    if [ -n "$bounds" ]; then
      set -- $bounds
      adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
    else
      adb shell input keyevent 4
    fi
    echo "dismissed a 'not responding' dialog"
    sleep 3
  done
}

start_app() {
  dismiss_anr
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" >/dev/null
  sleep 2
}

# Taps a text field until it has the focus, so typed text cannot land in the field before
# it. Right after the first tap the keyboard is still opening and moves the form, which can
# make the next tap miss (seen once on API 35: the password went into the username field).
focus_field() {
  local i
  for i in 1 2 3; do
    tap_id "$1"
    dump_ui
    grep -o "resource-id=\"$1\"[^>]*" "$OUT/ui.xml" | head -1 | grep -q 'focused="true"' && return 0
    sleep 1
  done
  fail "could not focus $1"
}

type_login() {
  focus_field "$PKG:id/usernameInput"
  adb shell input text "dokan"
  focus_field "$PKG:id/passwordInput"
  adb shell input text "$1"
  adb shell input keyevent 66   # Enter submits the form.
  sleep 3
}

# Row counts of the tables a restore must bring back, as one line, from a database file on this computer.
table_counts() {
  sqlite3 "$1" "SELECT (SELECT COUNT(*) FROM products) || ' products, ' ||
    (SELECT COUNT(*) FROM customers) || ' customers, ' || (SELECT COUNT(*) FROM invoices) || ' invoices, ' ||
    (SELECT COUNT(*) FROM invoice_items) || ' lines, ' || (SELECT COUNT(*) FROM customer_payments) || ' payments, ' ||
    (SELECT COUNT(*) FROM calculations) || ' calculations'"
}

# Like wait_text, for a text that is part of a longer one (a message with numbers or line breaks).
wait_text_part() {
  local i
  for i in $(seq 1 15); do
    dump_ui
    grep -qF "$1" "$OUT/ui.xml" && return 0
    sleep 2
  done
  return 1
}

# Taps the first view whose text matches the extended regular expression $1 (any case),
# or whose content description does when $2 is "desc". Returns 1 when none is on screen.
tap_match() {
  local attr="text" bounds
  [ "${2:-}" = desc ] && attr="content-desc"
  dump_ui
  bounds=$(grep -oiE "$attr=\"($1)\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
    | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
  [ -n "$bounds" ] || return 1
  set -- $bounds
  adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
  sleep 2
}

# The system file screens (DocumentsUI): opens the Downloads folder from the side list.
docs_show_downloads() {
  tap_match "Show roots" desc || return 1
  sleep 1
  tap_match "Downloads|Download"
}

# On the system save screen, saves in Downloads (Recent cannot take a new file).
docs_save() {
  local i
  for i in 1 2 3; do
    dump_ui
    if grep -qiE 'text="save"[^>]*enabled="true"' "$OUT/ui.xml"; then
      tap_match "save" || true
      wait_focus "$PKG" && return 0
    fi
    docs_show_downloads || true
    sleep 2
  done
  return 1
}

# On the system file picker, taps the file named $1, in Recent where it opens or else in Downloads.
docs_pick() {
  local name="${1//./\\.}" i
  for i in 1 2 3 4; do
    tap_match "$name" && return 0
    if [ "$i" -ge 2 ]; then docs_show_downloads || true; fi
    sleep 2
  done
  return 1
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
# A freshly booted emulator is sometimes still busy (API 35): note what was showing, start once more.
if ! wait_id loginButton; then
  echo "login not shown yet; focus: $(focused_window); packages on screen:" \
    "$(grep -o 'package="[^"]*"' "$OUT/ui.xml" | sort -u | tr '\n' ' ')"
  sleep 10
  start_app
  wait_id loginButton || fail "login screen not shown on first start"
fi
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
wait_id homeRoot || fail "home not shown"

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
wait_id homeRoot || fail "home not shown"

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

log "Share the invoice PDF"
wait_id shareButton || fail "PDF share button not shown"
share_pdf "invoice-$YEAR-0001.pdf" active-invoice
adb shell input keyevent 4
sleep 1
wait_id newInvoiceButton || fail "Back did not return to the invoice list"
wait_text "মোট ৳২৪০" || fail "new invoice not in today's list"
screenshot 13-invoice-list

log "Customer due includes the invoice"
tap_id "$PKG:id/customerListFragment"
wait_text "বাকি ৳১৪০" || fail "customer due did not include the invoice"

log "Home cards show today's sale"
# ৳২৪০ sold at a cost of ৳১৮০ (2 × ৳৯০): ৳৬০ profit; ৳১৪০ still owed.
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"
expect_texts "আজকের বিক্রি" "৳২৪০" "আজ ১টি ইনভয়েস" "আজকের লাভ" "৳৬০" "মোট বাকি" "৳১৪০"
screenshot 25-home-cards

log "Report for today"
open_report
expect_texts "১টি" "৳২৪০" "৳১৮০" "৳৬০" "নতুন বাকি পড়েছে" "৳১৪০" "বাকি আদায় (টাকা জমা)"
has_id cancelledNote && fail "cancelled note shown with no cancelled invoice"
screenshot 26-report-today
adb shell input keyevent 4
sleep 1
wait_id homeRoot || fail "Back did not return to home from the report"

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
share_pdf "invoice-$YEAR-0001.pdf" cancelled-invoice
adb shell input keyevent 4
sleep 1
wait_id newInvoiceButton || fail "Back did not return to the invoice list"
wait_text "বাতিল" || fail "cancelled invoice not kept in the list"

log "Cancelled invoice leaves the due"
tap_id "$PKG:id/customerListFragment"
wait_text "বাকি নেই" || fail "cancelled invoice still counted in the due"
screenshot 16-customer-after-cancel
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"

log "Cancelled invoice leaves the home cards and the report"
expect_texts "আজ ০টি ইনভয়েস" "৳০"
has_text "৳২৪০" && fail "cancelled invoice still counted on home"
open_report
expect_texts "এই সময়ে কোনো বিক্রি নেই।" "০টি" "বাতিল ১টি ইনভয়েস এই হিসাবে ধরা হয়নি।"
screenshot 27-report-after-cancel
adb shell input keyevent 4
sleep 1
wait_id homeRoot || fail "Back did not return to home from the report"

log "Add a 50-line invoice to the database"
# adb cannot type Bengali, and 50 products through the form would take too long, so the invoice
# goes straight into the app's database: copy it out, add the rows with sqlite3, copy it back.
db_copy_out
python3 .github/scripts/seed_invoice_sql.py "$YEAR-0900" "$(date +%s%3N)" | sqlite3 "$OUT/db/$DB" \
  || fail "could not add the 50-line invoice"
db_copy_in

log "Open, print and share the 50-line invoice"
start_app
wait_id bottomNav || fail "home not shown after adding the invoice"
tap_id "$PKG:id/invoiceListFragment"
wait_text "সাধারণ ক্রেতা" || fail "50-line invoice not in today's list"
tap_id "$PKG:id/invoiceRow"
wait_text "কাস্টমার: সাধারণ ক্রেতা" || fail "50-line invoice details not shown"
screenshot 17-long-invoice
tap_id "$PKG:id/printButton"
wait_focus 'printspooler' || fail "print screen not shown"
sleep 4   # let the preview render the pages
screenshot 18-print-preview
back_to_invoice
share_pdf "invoice-$YEAR-0900.pdf" fifty-lines
adb shell input keyevent 4
sleep 1
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"

log "Add 5,000 invoices dated today to the database"
# Straight into the database again (copy out, add rows, copy back). The seeder works out what
# the screens should show, row by row, and prints it as KEY=VALUE lines.
db_copy_out
DEVICE_NOW_MS="$(( $(adb shell date +%s | tr -d '\r') * 1000 ))"
DEVICE_OFFSET="$(adb shell date +%z | tr -d '\r')"
python3 -I .github/scripts/seed_report_db.py "$OUT/db/$DB" "$YEAR" "$DEVICE_NOW_MS" "$DEVICE_OFFSET" \
  > "$OUT/report-expected.txt" || fail "could not add the 5,000 invoices"
cat "$OUT/report-expected.txt"
declare -A EXPECT
while IFS='=' read -r key value; do EXPECT[$key]="$value"; done < "$OUT/report-expected.txt"
db_copy_in

log "Home cards with 5,000 invoices"
start_app
wait_id homeRoot || fail "home not shown after adding the invoices"
expect_texts "${EXPECT[TODAY_SALES]}" "${EXPECT[HOME_INVOICES]}" "${EXPECT[TODAY_PROFIT]}" "${EXPECT[HOME_DUE]}"
screenshot 28-home-5000

log "Report for today with 5,000 invoices, in under a second"
adb logcat -c || true
open_report
expect_texts "${EXPECT[TODAY_COUNT]}" "${EXPECT[TODAY_SALES]}" "${EXPECT[TODAY_DISCOUNT]}" "${EXPECT[TODAY_COST]}" \
  "${EXPECT[TODAY_PROFIT]}" "${EXPECT[TODAY_DUES_CREATED]}" "${EXPECT[TODAY_DUES_COLLECTED]}" \
  "${EXPECT[TODAY_CANCELLED_NOTE]}"
screenshot 29-report-today-5000
TODAY_MS="$(report_load_ms TODAY "${EXPECT[TODAY_COUNT_ASCII]}")"
echo "today: ${EXPECT[TODAY_COUNT_ASCII]} invoices loaded in ${TODAY_MS:-?} ms"
[ -n "$TODAY_MS" ] || fail "no load time logged for today"
[ "$TODAY_MS" -lt 1000 ] || fail "today's report took $TODAY_MS ms (limit 1000)"

log "Report for this month"
tap_id "$PKG:id/periodMonth"
expect_texts "${EXPECT[MONTH_COUNT]}" "${EXPECT[MONTH_SALES]}" "${EXPECT[MONTH_COST]}" "${EXPECT[MONTH_PROFIT]}" \
  "${EXPECT[MONTH_DUES_CREATED]}" "${EXPECT[MONTH_DUES_COLLECTED]}" "${EXPECT[MONTH_CANCELLED_NOTE]}"
screenshot 30-report-month-5000
MONTH_MS="$(report_load_ms THIS_MONTH "${EXPECT[MONTH_COUNT_ASCII]}")"
echo "this month: ${EXPECT[MONTH_COUNT_ASCII]} invoices loaded in ${MONTH_MS:-?} ms"
[ -n "$MONTH_MS" ] || fail "no load time logged for this month"
[ "$MONTH_MS" -lt 1000 ] || fail "this month's report took $MONTH_MS ms (limit 1000)"
adb shell input keyevent 4
sleep 1
wait_id homeRoot || fail "Back did not return to home from the report"

log "Voice entry"
# Emulators have no microphone. Without a recogniser the button must say so and typing still works;
# then testing/fake-recognizer stands in for one and "hears"
# "লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন".
# The result box sits under the button, often below the bottom of the screen, and uiautomator
# only lists what is on screen, so the checks scroll the form up a little while they wait.
recognisers() {
  adb shell pm query-activities -a android.speech.action.RECOGNIZE_SPEECH 2>/dev/null \
    | tr -d '\r' | grep -o "packageName=[^ ]*" | cut -d= -f2 | sort -u || true
}
wait_text_scrolling() {
  local i
  for i in $(seq 1 15); do
    has_text "$1" && return 0
    if [ "$i" -le 2 ]; then adb shell input swipe 540 1300 540 900 300; fi
    sleep 2
  done
  return 1
}
open_new_product_form() {
  tap_id "$PKG:id/productListFragment"
  wait_id newProductButton || fail "product list not shown"
  tap_id "$PKG:id/newProductButton"
  wait_id voiceButton || fail "voice button not shown on the product form"
}
# Back from the recogniser's screen (if any) to the product form.
back_to_product_form() {
  local i
  for i in 1 2 3; do
    has_id voiceButton && return 0
    adb shell input keyevent 4
    sleep 2
  done
  wait_id voiceButton || fail "did not return to the product form"
}
# Back from the (unsaved, empty) product form to the list, then to হোম.
leave_product_form() {
  hide_keyboard
  adb shell input keyevent 4
  sleep 1
  wait_id newProductButton || fail "Back did not return to the product list"
  tap_id "$PKG:id/homeFragment"
  wait_id homeRoot || fail "home not shown"
}

OWN_RECOGNISERS="$(recognisers)"
echo "recognisers on this emulator: ${OWN_RECOGNISERS:-(none)}"
if [ -n "$OWN_RECOGNISERS" ]; then
  log "The emulator's own recogniser opens and Back returns to the form"
  open_new_product_form
  tap_id "$PKG:id/voiceButton"
  sleep 4
  echo "focused after tapping: $(focused_window)"
  screenshot 21-voice-own-recognizer
  back_to_product_form
  has_id saveButton || fail "product form gone after the recogniser"
  leave_product_form
  # Switch them off for the checks below (switched back on at the end).
  for p in $OWN_RECOGNISERS; do adb shell pm disable-user --user 0 "$p" || true; done
  sleep 2
fi

if [ -n "$(recognisers)" ]; then
  echo "could not switch off this emulator's recogniser; skipped the no-recogniser and fake checks"
else
  log "No recogniser: the button says so"
  open_new_product_form
  tap_id "$PKG:id/voiceButton"
  wait_text_scrolling "এই ফোনে ভয়েস চালু নেই, হাতে লিখুন" || fail "no-voice message not shown"
  has_id saveButton || fail "left the product form after tapping the voice button"
  screenshot 22-voice-unavailable
  leave_product_form

  if [ -n "$FAKE_RECOGNIZER_APK" ]; then
    log "Fake recogniser fills name, sale price, cost price and unit; the owner checks and saves"
    adb install -r "$FAKE_RECOGNIZER_APK"
    open_new_product_form
    tap_id "$PKG:id/voiceButton"
    wait_text_scrolling "শুনেছি: “লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি ডজন”" || fail "heard text not shown"
    wait_text_scrolling "লাল বালতি" || fail "voice did not fill the product name"
    wait_text_scrolling "১২০" || fail "voice did not fill the sale price"
    wait_text_scrolling "৯০" || fail "voice did not fill the cost price"
    wait_text_scrolling "বসানো হয়েছে: নাম, বিক্রি দাম, কেনা দাম আর একক (ডজন)। দেখে নিন, ঠিক থাকলে সংরক্ষণ করুন।" \
      || fail "filled message not shown"
    adb logcat -d -s FakeRecognizer | tail -3
    adb logcat -d -s FakeRecognizer | grep -q "language=bn-BD preferOffline=true" \
      || fail "recogniser was not asked for bn-BD, offline preferred"
    screenshot 23-voice-filled
    tap_id_scrolling "$PKG:id/saveButton"
    wait_id newProductButton || fail "did not return to the product list after saving the voice product"
    wait_text "লাল বালতি" || fail "voice product not listed"
    wait_text "৳১২০ / ডজন" || fail "voice product not saved with its unit"
    screenshot 24-voice-product-list
    adb uninstall com.chotodokan.fakerecognizer >/dev/null || true
    tap_id "$PKG:id/homeFragment"
    wait_id homeRoot || fail "home not shown"
  else
    echo "no fake recogniser APK given; skipped the filled-form check"
  fi
fi
for p in $OWN_RECOGNISERS; do adb shell pm enable --user 0 "$p" >/dev/null || true; done

log "হিসাব: 12 × 35 = 420 is saved, listed in the history, kept after a restart, then cleared"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown before হিসাব"
tap_id_scrolling "$PKG:id/calculatorButton"
wait_id keyEquals || fail "calculator screen not shown"
for key in key1 key2 keyTimes key3 key5; do tap_id "$PKG:id/$key"; done
wait_text "১২ × ৩৫" || fail "typed calculation not shown"
tap_id "$PKG:id/keyEquals"
wait_text "৪২০" || fail "answer ৪২০ not shown"
wait_text "উত্তর ইতিহাসে জমা হয়েছে" || fail "saved line not shown"
screenshot 31-calculator-answer
for key in key5 keyDivide key0 keyEquals; do tap_id "$PKG:id/$key"; done
wait_text "শূন্য (০) দিয়ে ভাগ করা যায় না" || fail "divide by zero message not shown"
screenshot 32-calculator-divide-by-zero
tap_id "$PKG:id/historyButton"
wait_text "১২ × ৩৫ = ৪২০" || fail "answer not in the history"
wait_text "মোট ১টি হিসাব, নতুনটি উপরে" || fail "history count not shown"
screenshot 33-calculator-history

start_app
wait_id homeRoot || fail "home not shown after restart"
tap_id_scrolling "$PKG:id/calculatorButton"
wait_id historyButton || fail "calculator screen not shown after restart"
tap_id "$PKG:id/historyButton"
wait_text "১২ × ৩৫ = ৪২০" || fail "history lost after restart"
tap_id "$PKG:id/clearButton"
wait_text "হ্যাঁ, সব মুছুন" || fail "clear confirmation not shown"
screenshot 34-calculator-clear-dialog
tap_id "android:id/button1"
wait_id emptyText || fail "history not empty after clearing"
wait_text "এখনো কোনো হিসাব নেই। হিসাব করে = চাপুন, উত্তর এখানে জমা থাকবে।" || fail "empty history text not shown"
screenshot 35-calculator-history-cleared
adb shell input keyevent 4
sleep 1
adb shell input keyevent 4
wait_id homeRoot || fail "Back did not return to home from হিসাব"

log "ব্যাকআপ: save a backup in Downloads through the system save screen"
# A photo file for the backup to carry: the emulator has no camera, so it goes straight into the
# app's photo folder (debug build, so run-as works).
PHOTO=0f8fad5b-d9cb-469f-a165-70867728950e.jpg
printf 'choto dokan smoke photo' > "$OUT/smoke-photo.jpg"
adb push "$OUT/smoke-photo.jpg" /data/local/tmp/smoke-photo.jpg >/dev/null
adb shell "cat /data/local/tmp/smoke-photo.jpg | run-as $PKG sh -c 'mkdir -p files/product_images && cat > files/product_images/$PHOTO'"
adb shell rm -f /data/local/tmp/smoke-photo.jpg
# What the database holds now, to compare after the restore.
db_copy_out
BEFORE_BACKUP="$(table_counts "$OUT/db/$DB")"
echo "before the backup: $BEFORE_BACKUP"
adb shell 'rm -f /sdcard/Download/choto-dokan-backup-*.zip'

start_app
wait_id homeRoot || fail "home not shown before ব্যাকআপ"
tap_id_scrolling "$PKG:id/backupButton"
wait_id takeBackupButton || fail "backup screen not shown"
wait_text "এখনো কোনো ব্যাকআপ নেওয়া হয়নি" || fail "no-backup-yet line not shown"
screenshot 36-backup-screen
tap_id "$PKG:id/takeBackupButton"
wait_focus 'documentsui' || fail "system save screen not shown"
screenshot 37-backup-save-screen
docs_save || fail "could not press Save on the system save screen"
wait_focus "$PKG" || fail "did not return to the app after saving"
wait_text_part "ব্যাকআপ সফল হয়েছে। ফাইলে আছে" || fail "backup success message not shown"
wait_text_part "শেষ ব্যাকআপ: " || fail "last backup line not shown"
screenshot 38-backup-done

BACKUP_NAME="$(adb shell ls /sdcard/Download/ | tr -d '\r' | grep -E '^choto-dokan-backup-[0-9]{4}-[0-9]{2}-[0-9]{2}-[0-9]{4}\.zip$' | tail -1)"
[ -n "$BACKUP_NAME" ] || fail "no choto-dokan-backup-YYYY-MM-DD-HHmm.zip in Downloads"
adb pull "/sdcard/Download/$BACKUP_NAME" "$OUT/$BACKUP_NAME" >/dev/null || fail "could not copy the backup off the emulator"
echo "saved $BACKUP_NAME ($(wc -c < "$OUT/$BACKUP_NAME") bytes)"
python3 -I - "$OUT/$BACKUP_NAME" "$PHOTO" "$OUT/backup-db" <<'PY' || fail "the backup file is not what docs/07 describes"
import json, sys, zipfile
path, photo, db_out = sys.argv[1:4]
with zipfile.ZipFile(path) as z:
    names = z.namelist()
    print("entries:", len(names), names[:3])
    assert names[0] == "manifest.json" and names[1] == "database/choto_dokan.db", names[:2]
    assert "product_images/" + photo in names, "photo missing"
    assert z.read("product_images/" + photo) == b"choto dokan smoke photo"
    m = json.loads(z.read("manifest.json"))
    print("manifest:", m)
    assert m["format"] == "choto-dokan-backup" and m["formatVersion"] == 1 and m["dbVersion"] >= 1
    assert m["counts"]["images"] == sum(1 for n in names if n.startswith("product_images/"))
    open(db_out, "wb").write(z.read("database/choto_dokan.db"))
PY
[ "$(table_counts "$OUT/backup-db")" = "$BEFORE_BACKUP" ] \
  || fail "the backup's database ($(table_counts "$OUT/backup-db")) differs from the app's ($BEFORE_BACKUP)"

log "Uninstall, install again: the app is empty"
adb uninstall "$PKG" >/dev/null
adb install "$APK" >/dev/null
# Files saved in Downloads stay after an uninstall; put it back if this emulator removed it.
if ! adb shell ls "/sdcard/Download/$BACKUP_NAME" >/dev/null 2>&1; then
  echo "the backup was removed with the app; copying it back to Downloads"
  adb push "$OUT/$BACKUP_NAME" "/sdcard/Download/$BACKUP_NAME" >/dev/null
  adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d "file:///sdcard/Download/$BACKUP_NAME" >/dev/null || true
  sleep 3
fi
start_app
wait_id loginButton || fail "login not shown after installing again"
type_login "$PASSWORD"
wait_id bottomNav || fail "home not shown after logging in again"
# The keyboard can stay up after logging in, and then home cannot scroll to the backup button.
hide_keyboard
tap_id "$PKG:id/productListFragment"
wait_id newProductButton || fail "product list not shown after installing again"
has_text "Bucket" && fail "old products still there after uninstalling"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"

log "রিস্টোর: pick the backup, confirm, the app restarts with every row and photo back"
hide_keyboard
tap_id_scrolling "$PKG:id/backupButton"
wait_id restoreButton || fail "backup screen not shown after installing again"
tap_id "$PKG:id/restoreButton"
wait_focus 'documentsui' || fail "system file picker not shown"
screenshot 39-restore-picker
docs_pick "$BACKUP_NAME" || fail "could not pick $BACKUP_NAME in the system file picker"
wait_focus "$PKG" || fail "did not return to the app after picking the backup"
wait_text "রিস্টোর করবেন?" || fail "restore question not shown"
wait_text_part "বর্তমান সব তথ্য মুছে এই ব্যাকআপের তথ্য আসবে। নিশ্চিত?" || fail "restore question text not shown"
wait_text "হ্যাঁ, রিস্টোর করুন" || fail "restore yes button not shown"
screenshot 40-restore-question
tap_id "android:id/button1"
# The app closes itself and starts again, then says how it went.
wait_text "রিস্টোর সফল হয়েছে। ব্যাকআপের সব তথ্য ফিরে এসেছে।" || fail "restore notice not shown after the restart"
screenshot 41-restore-done
tap_id "android:id/button1"
wait_id homeRoot || fail "home not shown after the restore"
expect_texts "${EXPECT[TODAY_SALES]}" "${EXPECT[HOME_INVOICES]}"
screenshot 42-home-after-restore
tap_id "$PKG:id/productListFragment"
wait_text "Bucket" || fail "product not back after the restore"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"
adb exec-out run-as "$PKG" cat "files/product_images/$PHOTO" > "$OUT/restored-photo.jpg"
cmp -s "$OUT/smoke-photo.jpg" "$OUT/restored-photo.jpg" || fail "photo not back after the restore"
db_copy_out
AFTER_RESTORE="$(table_counts "$OUT/db/$DB")"
echo "after the restore: $AFTER_RESTORE"
[ "$AFTER_RESTORE" = "$BEFORE_BACKUP" ] || fail "rows after the restore ($AFTER_RESTORE) differ from before the backup ($BEFORE_BACKUP)"
start_app
wait_id homeRoot || fail "home not shown after the restore check"

log "আগের তথ্য ফিরিয়ে আনুন: the empty shop from before the restore comes back"
hide_keyboard
tap_id_scrolling "$PKG:id/backupButton"
wait_id restoreButton || fail "backup screen not shown after the restore"
tap_id_scrolling "$PKG:id/safetyRestoreButton"
wait_text "আগের তথ্য ফিরিয়ে আনবেন?" || fail "safety copy question not shown"
wait_text "হ্যাঁ, ফিরিয়ে আনুন" || fail "safety copy yes button not shown"
screenshot 43-safety-question
tap_id "android:id/button1"
wait_text "আগের তথ্য ফিরে এসেছে। রিস্টোরের আগে যা ছিল, সব আবার অ্যাপে আছে।" || fail "safety copy notice not shown after the restart"
screenshot 44-safety-done
tap_id "android:id/button1"
wait_id homeRoot || fail "home not shown after bringing back the safety copy"
tap_id "$PKG:id/productListFragment"
wait_id newProductButton || fail "product list not shown after bringing back the safety copy"
has_text "Bucket" && fail "restored products still there after bringing back the safety copy"
tap_id "$PKG:id/homeFragment"
wait_id homeRoot || fail "home not shown"
db_copy_out
AFTER_SAFETY="$(table_counts "$OUT/db/$DB")"
echo "after bringing back the safety copy: $AFTER_SAFETY"
[ "$AFTER_SAFETY" = "0 products, 0 customers, 0 invoices, 0 lines, 0 payments, 0 calculations" ] \
  || fail "rows after bringing back the safety copy ($AFTER_SAFETY) are not the empty shop from before the restore"
start_app
wait_id homeRoot || fail "home not shown after the safety copy check"

log "Logout returns to login"
tap_id_scrolling "$PKG:id/settingsButton"
wait_id logoutButton || fail "settings screen not shown"
tap_id "$PKG:id/logoutButton"
wait_text "হ্যাঁ, লগ আউট করুন" || fail "logout confirmation not shown"
screenshot 19-logout-dialog
tap_id "android:id/button1"
sleep 2
wait_id loginButton || fail "login screen not shown after logout"
screenshot 20-after-logout

log "Logged-out state survives restart"
start_app
wait_id loginButton || fail "login screen not shown after logout and restart"

if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
  adb logcat -d -b crash > "$OUT/crash.txt"
  fail "app crashed during the smoke test"
fi
adb logcat -d > "$OUT/logcat.txt" || true
log "All smoke checks passed"
