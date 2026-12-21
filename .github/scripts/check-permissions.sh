#!/usr/bin/env bash
# Fails if the APK asks for any permission beyond the ones the app is known to need (ADR-15, ADR-19):
# INTERNET only for the automatic Google Drive backup, plus what WorkManager adds for its schedule,
# and READ_CONTACTS only to look up a customer's WhatsApp account before sending (ADR-21).
# Usage: check-permissions.sh <apk>
set -euo pipefail
APK="$1"
AAPT2="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)aapt2"
"$AAPT2" dump permissions "$APK" | tee "$APK.permissions.txt"
ALLOWED='^(android\.permission\.(INTERNET|ACCESS_NETWORK_STATE|WAKE_LOCK|RECEIVE_BOOT_COMPLETED|FOREGROUND_SERVICE|READ_CONTACTS)|com\.chotodokan\.app\.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION)$'
bad=0
while read -r name; do
  if ! [[ "$name" =~ $ALLOWED ]]; then
    echo "::error::$APK asks for a permission that is not on the allowed list: $name"
    bad=1
  fi
done < <(grep -E "^uses-permission" "$APK.permissions.txt" | sed -E "s/.*name='([^']+)'.*/\1/")
exit "$bad"
