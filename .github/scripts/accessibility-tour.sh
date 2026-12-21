#!/usr/bin/env bash
# Accessibility pass (Milestone 11): with the phone's text size at 1.3×, opens every screen of
# the app (and the main dialogs), scrolls each from top to bottom, takes a picture of every page
# and checks each page with check_ui.py (tap areas at least 56dp, something for TalkBack to read).
# Run on a small phone (480×800, docs/06-android-risks.md R10) to see that every screen still
# fits. The pictures are kept for a person to look over: text cut off, overlapping, unreadable.
# Usage: accessibility-tour.sh <debug-apk> <output-dir>
set -euo pipefail

APK="$1"
OUT="$2"
PKG="com.chotodokan.app"
PASSWORD="123456"   # Must match AuthCredentials (see MainActivityFlowTest).
FONT_SCALE="1.3"
mkdir -p "$OUT"

source "$(dirname "$0")/smoke-lib.sh"

# On a manual run with shots_in_log, every page picture goes into the log at the end (also when a
# check fails), as a smaller JPEG in base64, for a person to look over where the job's files
# cannot be downloaded.
print_all_shots() {
  local png name
  for png in "$OUT"/a11y-*.png; do
    [ -s "$png" ] || continue
    name="$(basename "$png" .png)"
    if command -v convert >/dev/null; then
      convert "$png" -quality 55 "$OUT/$name.jpg" || cp "$png" "$OUT/$name.jpg"
    else
      cp "$png" "$OUT/$name.jpg"
    fi
    echo "=== BEGIN JPG $name.jpg"
    base64 -w 0 "$OUT/$name.jpg"
    echo
    echo "=== END JPG $name.jpg"
  done
}
[ -n "${SHOTS_IN_LOG:-}" ] && trap print_all_shots EXIT

DPI="$(adb shell wm density | tr -d '\r' | grep -o '[0-9]*' | tail -1)"
PROBLEMS="$OUT/problems.txt"
: > "$PROBLEMS"
echo "screen ${SCREEN_W}x${SCREEN_H}, ${DPI} dpi, text size ${FONT_SCALE}x"

# check_page <name>: picture and checks of what is on screen now; problems are collected.
check_page() {
  hide_keyboard
  dump_ui
  cp "$OUT/ui.xml" "$OUT/a11y-$1.xml"
  screenshot "a11y-$1"
  local rc=0
  python3 -I "$(dirname "$0")/check_ui.py" "$OUT/ui.xml" "$PKG" "$DPI" "$1" > "$OUT/check.txt" || rc=$?
  cat "$OUT/check.txt"
  [ "$rc" = 0 ] || grep '^  ' "$OUT/check.txt" >> "$PROBLEMS" || true
}

# tour <name>: checks the screen page by page, scrolling down until it stops moving, then back up.
tour() {
  local page=1 before after
  hide_keyboard
  scroll_to_top
  while :; do
    check_page "$1-$page"
    before="$(md5sum < "$OUT/ui.xml")"
    [ "$page" -ge 6 ] && break
    swipe_pct 75 30 400
    sleep 1
    dump_ui
    after="$(md5sum < "$OUT/ui.xml")"
    [ "$before" = "$after" ] && break
    page=$((page + 1))
  done
  for _ in 1 2 3 4 5 6; do swipe_pct 30 80 150; done
  sleep 1
  # On the slow small phone a quick swipe that starts on a search box can land as a tap and open
  # the keyboard, which then hides the list under it.
  hide_keyboard
}

back() { adb shell input keyevent 4; sleep 1; }

# tap_chip <id> <first chip id>: taps a chip in a row that scrolls sideways, swiping the row left
# (at the height of its first chip) until the chip is on screen. Large text can push it off the edge.
tap_chip() {
  local i bounds
  for i in 1 2 3; do
    has_id "$1" && { tap_id "$PKG:id/$1"; return 0; }
    bounds=$(grep -o "resource-id=\"$PKG:id/$2\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
      | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
    [ -n "$bounds" ] || break
    set -- "$1" "$2" $bounds
    adb shell input swipe $(( SCREEN_W * 85 / 100 )) $(( ($4 + $6) / 2 )) $(( SCREEN_W * 15 / 100 )) $(( ($4 + $6) / 2 )) 300
    sleep 1
  done
  tap_id "$PKG:id/$1"
}

log "Install, text size ${FONT_SCALE}x"
adb install -r "$APK"
adb shell settings put system font_scale "$FONT_SCALE"
adb shell settings get system font_scale
adb logcat -c || true

log "লগইন"
open_login
tour login
type_login "$PASSWORD"
wait_home_or_tip || fail "home not shown after login"
hide_keyboard   # Before the first tip opens over home.

log "ধাপে ধাপে টিপ (A20): the first home tips at large text, then off"
wait_id guideText || fail "no tip on the first visit to home"
check_page tip-home-1
print_screenshot a11y-tip-home-1
tap_id "$PKG:id/guideNextButton"
wait_text "টিপ ২ / ৬" || fail "second tip not shown"
check_page tip-home-2
print_screenshot a11y-tip-home-2
guides_off
wait_id bottomNav || fail "home not shown after turning the tips off"

log "Sample data, straight into the database: long Bengali names, a due, a 50-line invoice"
YEAR_NOW_MS="$(( $(adb shell date +%s | tr -d '\r') * 1000 ))"
db_copy_out
sqlite3 "$OUT/db/$DB" <<SQL || fail "could not add the sample data"
INSERT INTO products (name, sale_price_paisa, cost_price_paisa, unit, image_file, is_active, created_at, updated_at)
  VALUES ('শক্ত প্লাস্টিকের অনেক বড় লাল বালতি ঢাকনাসহ', 125050, 99000, 'পিস', NULL, 1, $YEAR_NOW_MS, $YEAR_NOW_MS),
         ('চাল', 7500, 6800, 'কেজি', NULL, 1, $YEAR_NOW_MS, $YEAR_NOW_MS);
INSERT INTO customers (name, phone, address, is_active, created_at, updated_at)
  VALUES ('মোহাম্মদ আব্দুর রহমান চৌধুরী', '01711000000', 'বাড়ি ১২, স্টেশন রোড, কিশোরগঞ্জ সদর, কিশোরগঞ্জ', 1, $YEAR_NOW_MS, $YEAR_NOW_MS);
INSERT INTO invoices (invoice_number, customer_id, customer_name_snapshot, customer_phone_snapshot, invoice_date,
  subtotal_paisa, discount_paisa, total_paisa, paid_paisa, status, cancelled_at, cancel_reason, note, created_at)
  VALUES ('$YEAR-0001', (SELECT id FROM customers LIMIT 1), 'মোহাম্মদ আব্দুর রহমান চৌধুরী', '01711000000', $YEAR_NOW_MS,
  250100, 0, 250100, 100000, 'ACTIVE', NULL, NULL, NULL, $YEAR_NOW_MS);
INSERT INTO invoice_items (invoice_id, product_id, product_name_snapshot, unit_snapshot, quantity,
  unit_price_paisa, unit_cost_paisa, line_total_paisa)
  VALUES ((SELECT id FROM invoices WHERE invoice_number = '$YEAR-0001'), (SELECT id FROM products LIMIT 1),
  'শক্ত প্লাস্টিকের অনেক বড় লাল বালতি ঢাকনাসহ', 'পিস', 2, 125050, 99000, 250100);
SQL
python3 "$(dirname "$0")/seed_invoice_sql.py" "$YEAR-0002" "$YEAR_NOW_MS" | sqlite3 "$OUT/db/$DB" \
  || fail "could not add the 50-line invoice"
db_copy_in
start_app
wait_id homeRoot || fail "home not shown after adding the sample data"

log "হোম"
tour home
print_screenshot a11y-home-1

log "পণ্য: list, a product, the new product form"
tap_id "$PKG:id/productListFragment"
wait_id newProductButton || fail "product list not shown"
tour products
tap_id "$PKG:id/productRow"
wait_id saveButton || fail "product form not shown"
tour product-edit
back
wait_id newProductButton || fail "did not return to the product list"
tap_id "$PKG:id/newProductButton"
wait_id saveButton || fail "new product form not shown"
tour product-new
back
hide_keyboard
wait_id newProductButton || back

log "কাস্টমার: list, details, edit, payment"
tap_id "$PKG:id/customerListFragment"
wait_id newCustomerButton || fail "customer list not shown"
tour customers
tap_id "$PKG:id/customerRow"
wait_id editButton || fail "customer detail not shown"
tour customer-detail
tap_id "$PKG:id/editButton"
wait_id saveButton || fail "customer form not shown"
tour customer-edit
back
wait_id editButton || back
tap_id_scrolling "$PKG:id/payButton"
wait_id amountInput || fail "payment screen not shown"
tour payment
start_app
wait_id homeRoot || fail "home not shown"

log "ইনভয়েস: list, details, cancel screen, new invoice, pickers"
tap_id "$PKG:id/invoiceListFragment"
wait_id newInvoiceButton || fail "invoice list not shown"
tour invoices
# A21: তারিখ বাছুন asks for two days (OK, OK), then shows the two date buttons over the list.
tap_in_row filterCustom filterScroll
wait_dialog_ok "first-day picker"
wait_dialog_ok "last-day picker"
wait_id invoiceStartButton || fail "date buttons not shown for তারিখ বাছুন"
tour invoices-custom
tap_in_row filterToday filterScroll
wait_id newInvoiceButton || fail "invoice list not shown"
tap_id "$PKG:id/invoiceRow"
wait_id numberText || fail "invoice details not shown"
tour invoice-detail
tap_id_scrolling "$PKG:id/cancelButton"
# On a small phone the screen can open scrolled, so wait for its title in the top bar.
wait_text "ইনভয়েস বাতিল" || fail "cancel screen not shown"
scroll_to_top
tour invoice-cancel
start_app
wait_id homeRoot || fail "home not shown"
# ADR-20: the customer's invoice has a number, so it shows "কাস্টমারের নম্বরে পাঠান" and its choices.
tap_id "$PKG:id/invoiceListFragment"
wait_id newInvoiceButton || fail "invoice list not shown"
# Its row is the second; at large text on a small phone it may be below the fold, so scroll the
# list a little at a time until its title line shows.
found=0
for _ in 1 2 3 4 5; do
  if tap_match "ইনভয়েস [^ ]+-০০০১ · [^\"]*"; then found=1; break; fi
  # Start the swipe on the list itself, above the fixed button and below the chips.
  swipe_pct 60 42 400
  sleep 1
done
[ "$found" = 1 ] || fail "the customer's invoice is not in the list"
wait_id numberText || fail "the customer's invoice details not shown"
# At large text on a small phone the fixed buttons fill most of the screen, so scroll the details
# above them in small steps until the button shows.
for _ in 1 2 3 4 5 6 7 8; do
  has_id sendCustomerButton && break
  swipe_pct 32 16 400
  sleep 1
done
tap_id "$PKG:id/sendCustomerButton"
if wait_id smsButton; then
  check_page send-choices
  back
else
  echo "no messages app on this emulator; send choices not shown"
fi
start_app
wait_id homeRoot || fail "home not shown"
tap_id "$PKG:id/invoiceListFragment"
wait_id newInvoiceButton || fail "invoice list not shown"
tap_id "$PKG:id/newInvoiceButton"
wait_id createButton || fail "new invoice screen not shown"
tap_id "$PKG:id/chooseCustomerButton"
wait_id walkInButton || fail "customer picker not shown"
tour pick-customer
tap_id "$PKG:id/customerRow"
wait_id createButton || fail "did not return to the new invoice"
tap_id_scrolling "$PKG:id/addProductButton"
wait_id pickList || fail "product picker not shown"
tour pick-product
tap_id "$PKG:id/productRow"
wait_id createButton || fail "did not return to the new invoice"
tour new-invoice
tap_id_scrolling "$PKG:id/quantityButton"
wait_id dialogInput || fail "quantity dialog not shown"
check_page quantity-dialog
back
start_app
wait_id homeRoot || fail "home not shown"

log "রিপোর্ট, হিসাব, ব্যাকআপ"
open_report
tour report
tap_chip periodCustom periodToday
sleep 1
tour report-custom
back
wait_id homeRoot || back
tap_id_scrolling "$PKG:id/calculatorButton"
# At 1.3x on a small phone the screen scrolls, so the lower keys may be below the fold.
wait_id historyButton || fail "calculator screen not shown"
for key in key1 key2 keyTimes key3 key5 keyEquals; do tap_id_scrolling "$PKG:id/$key"; done
tour calculator
tap_id "$PKG:id/historyButton"
wait_id clearButton || fail "calculator history not shown"
tour calculator-history
start_app
wait_id homeRoot || fail "home not shown"
tap_id_scrolling "$PKG:id/backupButton"
wait_id takeBackupButton || fail "backup screen not shown"
tour backup
back
wait_id homeRoot || back

log "সেটিংস, ইনভয়েস PDF and the logout question"
tap_id_scrolling "$PKG:id/settingsButton"
wait_id shopNameInput || fail "settings screen not shown"
tour settings
tap_id_scrolling "$PKG:id/pdfSettingsButton"
wait_id paperA4 || fail "PDF settings screen not shown"
tour pdf-settings
back
# সেটিংস comes back scrolled to where its button was, so look for the button, not the top field.
wait_id pdfSettingsButton || fail "did not return to settings from the PDF settings"
tap_id_scrolling "$PKG:id/logoutButton"
wait_text "হ্যাঁ, লগ আউট করুন" || fail "logout question not shown"
check_page logout-question
back

adb shell settings put system font_scale 1.0
if adb logcat -d -b crash 2>/dev/null | grep -q "$PKG"; then
  adb logcat -d -b crash > "$OUT/crash.txt"
  fail "app crashed during the accessibility tour"
fi
adb logcat -d > "$OUT/logcat.txt" || true

log "Pages checked: $(ls "$OUT"/a11y-*.png | wc -l)"
if [ -s "$PROBLEMS" ]; then
  echo "::error::accessibility problems at text size ${FONT_SCALE}x:"
  cat "$PROBLEMS"
  exit 1
fi
log "Accessibility tour passed"
