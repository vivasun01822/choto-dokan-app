#!/usr/bin/env bash
# Helpers shared by the emulator checks (emulator-smoke.sh, release-smoke.sh,
# accessibility-tour.sh). Source it after setting OUT (output folder) and PKG.
# Taps and swipes go through uiautomator dumps and work on any screen size.

# Screen size in pixels, for swipes (pixel_3a is 1080x2220, Nexus S 480x800).
SCREEN_SIZE="$(adb shell wm size | tr -d '\r' | grep -o '[0-9]*x[0-9]*' | tail -1)"
SCREEN_W="${SCREEN_SIZE%x*}"
SCREEN_H="${SCREEN_SIZE#*x}"
# swipe_pct <from %> <to %> [ms]: a vertical swipe down the middle of the screen, in % of its height.
swipe_pct() {
  adb shell input swipe $(( SCREEN_W / 2 )) $(( SCREEN_H * $1 / 100 )) $(( SCREEN_W / 2 )) $(( SCREEN_H * $2 / 100 )) "${3:-300}"
}

log() { echo "== $*"; }

fail() {
  echo "::error::$*"
  if [ -f "$OUT/ui.xml" ]; then
    echo "on screen ($(focused_window)):"
    grep -o 'text="[^"]\+"\|resource-id="[^"]\+"' "$OUT/ui.xml" | head -60 || true
  fi
  adb logcat -d > "$OUT/logcat.txt" 2>/dev/null || true
  # Why the app may have left the screen (a crash, a not-responding app, the system killing it),
  # printed here so it shows in the job's log.
  echo "app crashes, not-responding apps and ended processes in logcat:"
  grep -E "FATAL EXCEPTION|AndroidRuntime|ANR in|am_anr|am_crash|am_kill.*$PKG|has died|Process $PKG .*(died|killed)|lowmemorykiller" \
    "$OUT/logcat.txt" | head -40 || true
  exit 1
}

# One try at a dump of the screen into $OUT/ui.xml. The old file is removed first so a dump that
# silently fails (a freshly booted phone, a busy screen) is not read as the current screen.
try_dump() {
  adb shell rm -f /sdcard/ui.xml
  adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 \
    && adb pull /sdcard/ui.xml "$OUT/ui.xml" >/dev/null 2>&1
}

dump_ui() {
  local tries=0
  until try_dump; do
    tries=$((tries + 1))
    [ "$tries" -ge 5 ] && fail "uiautomator dump failed"
    sleep 2
  done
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

# Like tap_id, but scrolls the page up first when the view is below the screen, until the view
# shows or the page stops moving (long pages on a small phone with large text). With the keyboard
# up, the swipe stays in the upper part of the screen, above the keyboard. It never presses Back:
# when the keyboard has already gone, Back would leave the screen (on the login screen, the app).
tap_id_scrolling() {
  local i before
  # Up to 40 steps: "ইনভয়েস বাতিল করুন" sits at the end of a 50-line invoice's details.
  for i in $(seq 1 40); do
    has_id "${1#$PKG:id/}" && { tap_id "$1"; return 0; }
    before="$(md5sum < "$OUT/ui.xml")"
    if keyboard_shown; then swipe_pct 40 12 300; else swipe_pct 68 32 300; fi
    sleep 1
    dump_ui
    [ "$(md5sum < "$OUT/ui.xml")" = "$before" ] && break   # at the bottom already
  done
  tap_id "$1"
}

keyboard_shown() { adb shell dumpsys input_method | grep -q "mInputShown=true"; }

# Hides the on-screen keyboard if it is showing (Back would leave the screen otherwise).
hide_keyboard() {
  if keyboard_shown; then
    adb shell input keyevent 4
    sleep 1
  fi
}

screenshot() { adb exec-out screencap -p > "$OUT/$1.png"; }

# Prints a picture taken with screenshot into the log as base64 PNG, for a visual check where
# the job's files cannot be downloaded (decode the text between the BEGIN/END lines with base64 -d).
print_screenshot() {
  [ -s "$OUT/$1.png" ] || return 0
  echo "=== BEGIN PNG $1.png"
  base64 -w 0 "$OUT/$1.png"
  echo
  echo "=== END PNG $1.png"
}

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
# The details may be scrolled down (ইনভয়েস বাতিল করুন is at the end of the page), so look for
# the PDF buttons fixed at the bottom rather than the number at the top.
back_to_invoice() {
  local i
  for i in 1 2 3; do
    has_id shareButton && return 0
    adb shell input keyevent 4
    sleep 2
  done
  wait_id shareButton || fail "did not return to the invoice details"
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
  # The copy is checked: every file the same size as on the phone, and SQLite's quick_check "ok".
  # Once (API 35, 2026-12-20) the copy read as "database disk image is malformed" while the app
  # itself ran normally, and the same step passed on the same build in the other run; so a bad
  # copy is made again, up to three times, before the check fails.
  local f try size ok
  for try in 1 2 3; do
    ok=1
    for f in "$DB" "$DB-wal" "$DB-shm"; do
      rm -f "$OUT/db/$f"
      size="$(adb shell run-as "$PKG" wc -c "databases/$f" 2>/dev/null | tr -d '\r' | awk '{print $1}')"
      [ -n "$size" ] && [ "$size" != 0 ] || continue
      adb exec-out run-as "$PKG" cat "databases/$f" > "$OUT/db/$f" 2>/dev/null || true
      if [ "$(wc -c < "$OUT/db/$f")" != "$size" ]; then
        echo "copy $try of $f: $(wc -c < "$OUT/db/$f") bytes here, $size on the phone"
        ok=0
      fi
    done
    [ -s "$OUT/db/$DB" ] || ok=0
    if [ "$ok" = 1 ] && [ "$(sqlite3 "$OUT/db/$DB" 'PRAGMA quick_check' 2>&1)" = "ok" ]; then
      return 0
    fi
    echo "copy $try of the database is not usable here: $(sqlite3 "$OUT/db/$DB" 'PRAGMA quick_check' 2>&1 | head -3)"
    sleep 2
  done
  fail "could not copy a usable database out of the app"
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
    scroll_to_top   # The screen may still be scrolled down from an earlier step.
    for i in $(seq 1 10); do
      if has_text "$text"; then found=1; break; fi
      if [ "$i" -ge 2 ] && [ "$i" -le 8 ]; then swipe_pct 63 41 300; fi   # long pages such as সেটিংস
      sleep 2
    done
    [ "$found" = 1 ] || fail "\"$text\" not shown"
  done
  scroll_to_top
}

scroll_to_top() {
  swipe_pct 32 72 200
  swipe_pct 32 72 200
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

# A freshly booted emulator sometimes shows "<app> isn't responding" for the launcher (API 35),
# focused or not. For another app, press "Close app": pressing "Wait" lets it come back again and
# again on a slow emulator. For Choto Dokan itself press "Wait", so a slow start is not killed.
dismiss_anr() {
  local i button bounds
  for i in 1 2 3 4 5; do
    bounds=""
    if try_dump && grep -q 'resource-id="android:id/aerr_wait"' "$OUT/ui.xml"; then
      button="aerr_close"
      grep -q 'text="ছোট দোকান isn' "$OUT/ui.xml" && button="aerr_wait"
      bounds=$(grep -o "resource-id=\"android:id/$button\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
        | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
    fi
    if [ -n "$bounds" ]; then
      set -- $bounds
      adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
      echo "answered a 'not responding' dialog: $button"
    elif focused_window | grep -q "Not Responding"; then
      adb shell input keyevent 4
      echo "dismissed a 'not responding' dialog with Back"
    else
      return 0
    fi
    sleep 3
  done
}

start_app() {
  dismiss_anr
  adb shell am force-stop "$PKG"
  adb shell am start -W -n "$PKG/.MainActivity" >/dev/null
  sleep 2
}

# Starts the app and waits for the login screen, up to three times: a freshly booted emulator is
# sometimes still busy or shows a "not responding" dialog for another app (API 35).
open_login() {
  local i
  for i in 1 2 3; do
    start_app
    wait_id loginButton && return 0
    echo "login not shown yet (try $i); focus: $(focused_window)"
    screenshot "login-not-shown-$i"
    sleep 10
  done
  fail "login screen not shown"
}

# Taps a text field until it has the focus, so typed text cannot land in the field before
# it. Right after the first tap the keyboard is still opening and moves the form, which can
# make the next tap miss (seen once on API 35: the password went into the username field).
focus_field() {
  local i
  for i in 1 2 3; do
    tap_id_scrolling "$1"
    dump_ui
    grep -o "resource-id=\"$1\"[^>]*" "$OUT/ui.xml" | head -1 | grep -q 'focused="true"' && return 0
    sleep 1
  done
  fail "could not focus $1"
}

type_login() {
  dismiss_anr
  focus_field "$PKG:id/usernameInput"
  adb shell input text "dokan"
  focus_field "$PKG:id/passwordInput"
  adb shell input text "$1"
  dismiss_anr   # A dialog over the form would take the Enter key.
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

# Like wait_text_part, but scrolls the page down a little at a time until the text shows (the
# text may sit below the fold on a small phone or when wrapped chips make a card taller).
wait_text_part_scrolling() {
  local i
  sleep 2
  for i in $(seq 1 8); do
    dump_ui
    grep -qF "$1" "$OUT/ui.xml" && return 0
    swipe_pct 63 41 300
    sleep 1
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

# Right after logging in on a fresh install: home, or the first home tip already over it (A20; a
# dump then lists only the tip's window). Polls for up to 30 seconds.
wait_home_or_tip() {
  local i
  for i in $(seq 1 15); do
    dump_ui
    grep -q "resource-id=\"$PKG:id/\(bottomNav\|guideText\)\"" "$OUT/ui.xml" && return 0
    sleep 2
  done
  return 1
}

# The step-by-step tips (A20) open by themselves the first time each screen opens, while they
# are on (a fresh install has them on). guides_off waits (about 20 s at most) for a tip and presses
# "টিপ আর দেখাবেন না", which turns them off everywhere. Fails when no tip shows.
guides_off() {
  local i
  for i in $(seq 1 10); do
    if has_id guideOffButton; then
      tap_id "$PKG:id/guideOffButton"
      sleep 1
      has_id guideOffButton && fail "tip still shown after turning the tips off"
      return 0
    fi
    sleep 2
  done
  fail "no tip shown on the first visit to home after installing"
}

# tap_in_row <id> <row id>: taps a chip in a row that slides sideways (the ইনভয়েস date filter,
# A21), swiping the row left, then right, at its own height until the chip is on screen.
tap_in_row() {
  local i bounds y from to
  for i in 1 2 3 4 5 6 7 8; do
    has_id "$1" && { tap_id "$PKG:id/$1"; return 0; }
    bounds=$(grep -o "resource-id=\"$PKG:id/$2\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
      | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
    [ -n "$bounds" ] || fail "row $2 not found on screen"
    set -- "$1" "$2" $bounds
    y=$(( ($4 + $6) / 2 ))
    if [ "$i" -le 4 ]; then from=85; to=15; else from=15; to=85; fi
    adb shell input swipe $(( SCREEN_W * from / 100 )) "$y" $(( SCREEN_W * to / 100 )) "$y" 300
    sleep 1
  done
  tap_id "$PKG:id/$1"
}

# wait_dialog_ok: waits for a system dialog (the date picker) and presses its OK button.
wait_dialog_ok() {
  local i
  for i in $(seq 1 10); do
    dump_ui
    if grep -q 'resource-id="android:id/button1"' "$OUT/ui.xml"; then
      tap_id "android:id/button1"
      return 0
    fi
    sleep 1
  done
  fail "${1:-dialog} not shown"
}

# Android's own "allow?" window for a permission (API 26: packageinstaller, newer: permissioncontroller).
# Taps its Allow button; when it cannot be found on screen, grants the permission with pm instead.
allow_permission() {
  local i bounds
  for i in $(seq 1 10); do
    dump_ui
    bounds=$(grep -oE "resource-id=\"com\.android\.(packageinstaller|permissioncontroller):id/permission_allow_button\"[^>]*bounds=\"\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]\"" "$OUT/ui.xml" \
      | head -1 | grep -o 'bounds="[^"]*"' | grep -o '[0-9]\+' | tr '\n' ' ') || true
    if [ -n "$bounds" ]; then
      screenshot permission-window
      set -- $bounds
      adb shell input tap $(( ($1 + $3) / 2 )) $(( ($2 + $4) / 2 ))
      sleep 2
      return 0
    fi
    sleep 2
  done
  echo "Android's permission window not found; granting READ_CONTACTS with pm"
  adb shell pm grant "$PKG" android.permission.READ_CONTACTS
}

# Saves a contact with a name and a mobile number on the phone (no account: the phone's own
# contacts) and puts its raw contact id in ADDED_CONTACT. Each step's answer goes into the log.
add_contact() {
  local name="$1" number="$2" out
  out=$(adb shell content insert --uri content://com.android.contacts/raw_contacts --bind starred:i:0 2>&1) \
    || { echo "$out"; fail "could not add a contact"; }
  echo "raw contact insert: ${out:-ok}"
  ADDED_CONTACT=$(adb shell content query --uri content://com.android.contacts/raw_contacts --projection _id \
    | tr -d '\r' | grep -oE "_id=[0-9]+" | tail -1 | cut -d= -f2 || true)
  [ -n "$ADDED_CONTACT" ] || fail "could not find the new contact"
  out=$(adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:"$ADDED_CONTACT" \
    --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:"$name" 2>&1) \
    || { echo "$out"; fail "could not name the contact"; }
  out=$(adb shell content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:"$ADDED_CONTACT" \
    --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:"$number" --bind data2:i:2 2>&1) \
    || { echo "$out"; fail "could not give the contact its number"; }
  adb shell content query --uri content://com.android.contacts/data --projection raw_contact_id:mimetype:data1 \
    --where "raw_contact_id=$ADDED_CONTACT" | tr -d '\r' || true
}
