#!/usr/bin/env bash
# Checks the invoice PDFs that emulator-smoke.sh copied off the device (Milestone 6):
# - each opens without errors in three independent PDF engines (qpdf, Poppler, MuPDF);
# - every font is embedded, so other phones and printers show the same Bengali glyphs;
# - the shop's name and address from সেটিংস head the invoice (Milestone 11);
# - the one-line invoices have 1 page and the 50-line invoice has at least 2;
# - page pictures are printed into the log as base64 PNG for a visual check of the Bengali
#   conjuncts (decode the text between the BEGIN/END lines with `base64 -d`).
# Usage: check-pdfs.sh <smoke-output-dir>
set -euo pipefail

DIR="$1/pdf"
PICS="$1/pdf-pages"
mkdir -p "$PICS"
status=0

err() { echo "::error::$*"; status=1; }

pages_of() { pdfinfo "$1" | awk '/^Pages:/ {print $2}'; }

print_png() {
  echo "=== BEGIN PNG $(basename "$1")"
  base64 -w 0 "$1"
  echo
  echo "=== END PNG $(basename "$1")"
}

for pdf in "$DIR"/*.pdf; do
  name="$(basename "$pdf" .pdf)"
  echo "==== $name"
  # qpdf exit 3 = warnings only. Android 8's PDF writer repeats /Type in font dictionaries,
  # which qpdf warns about and every viewer ignores; exit 2 is a real error.
  rc=0; qpdf --check "$pdf" || rc=$?
  [ "$rc" = 0 ] || [ "$rc" = 3 ] || err "$name: qpdf found problems"
  pdfinfo "$pdf" || err "$name: Poppler cannot read it"
  mutool draw -q -F png -o "$PICS/$name-mupdf-%d.png" -r 30 "$pdf" || err "$name: MuPDF cannot draw it"
  rm -f "$PICS/$name"-mupdf-*.png
  pdffonts "$pdf" | tee "$PICS/$name-fonts.txt"
  if awk 'NR > 2 && $(NF-4) != "yes"' "$PICS/$name-fonts.txt" | grep -q .; then
    err "$name: a font is not embedded"
  fi
  echo "-- text (pdftotext)"
  pdftotext -layout "$pdf" - | head -80 || true
done

# The shop's details saved on সেটিংস head the invoice (Milestone 11; ASCII, typed by the smoke test).
active_text="$(pdftotext -layout "$DIR/active-invoice.pdf" -)"
grep -qF "Rahman Plastic" <<<"$active_text" || err "shop name not printed on the invoice"
grep -qF "Station Road" <<<"$active_text" || err "shop address not printed on the invoice"

# ইনভয়েস PDF settings (Milestone 11): A4 until changed; then A5 with the owner's own closing line,
# for the sample (one page) and for the 50-line invoice (more pages than on A4).
size_of() { pdfinfo "$1" | awk '/^Page size:/ {print $3 "x" $5}'; }
[ "$(size_of "$DIR/active-invoice.pdf")" = "595x842" ] || err "invoice should be A4 before the PDF settings change"
[ "$(size_of "$DIR/sample-a5.pdf")" = "420x595" ] || err "sample should be A5"
[ "$(size_of "$DIR/fifty-lines-a5.pdf")" = "420x595" ] || err "invoice should be A5 after saving A5"
[ "$(pages_of "$DIR/sample-a5.pdf")" = "1" ] || err "sample should have 1 page"
grep -qF "Thank you for shopping" <<<"$(pdftotext -layout "$DIR/sample-a5.pdf" -)" || err "own closing line not on the sample"
a5_text="$(pdftotext -layout "$DIR/fifty-lines-a5.pdf" -)"
grep -qF "Thank you for shopping" <<<"$a5_text" || err "own closing line not on the A5 invoice"
a5_pages="$(pages_of "$DIR/fifty-lines-a5.pdf")"
echo "50-line invoice on A5: $a5_pages pages"
[ "$a5_pages" -gt "$(pages_of "$DIR/fifty-lines.pdf")" ] || err "A5 should need more pages than A4"

[ "$(pages_of "$DIR/active-invoice.pdf")" = "1" ] || err "one-line invoice should have 1 page"
[ "$(pages_of "$DIR/cancelled-invoice.pdf")" = "1" ] || err "cancelled one-line invoice should have 1 page"
long_pages="$(pages_of "$DIR/fifty-lines.pdf")"
echo "50-line invoice: $long_pages pages"
[ "$long_pages" -ge 2 ] || err "50-line invoice did not paginate"

# Page pictures: grey, small enough for the log.
pdftoppm -gray -png -r 60 -f 1 -l 1 "$DIR/active-invoice.pdf" "$PICS/active"
pdftoppm -gray -png -r 60 -f 1 -l 1 "$DIR/cancelled-invoice.pdf" "$PICS/cancelled"
pdftoppm -gray -png -r 60 "$DIR/fifty-lines.pdf" "$PICS/fifty"
pdftoppm -gray -png -r 60 "$DIR/sample-a5.pdf" "$PICS/sample-a5"
pdftoppm -gray -png -r 60 -f 1 -l 1 "$DIR/fifty-lines-a5.pdf" "$PICS/fifty-a5"
pdftoppm -gray -png -r 60 -f "$a5_pages" -l "$a5_pages" "$DIR/fifty-lines-a5.pdf" "$PICS/fifty-a5-last"
# Close-ups of the item table at 130 dpi, where conjuncts can be checked.
pdftoppm -gray -png -r 130 -f 1 -l 1 -x 0 -y 250 -W 1075 -H 560 "$DIR/fifty-lines.pdf" "$PICS/fifty-closeup-a"
pdftoppm -gray -png -r 130 -f 1 -l 1 -x 0 -y 800 -W 1075 -H 560 "$DIR/fifty-lines.pdf" "$PICS/fifty-closeup-b"
pdftoppm -gray -png -r 130 -f 2 -l 2 -x 0 -y 60 -W 1075 -H 700 "$DIR/fifty-lines.pdf" "$PICS/fifty-closeup-c"
pdftoppm -gray -png -r 130 -f 1 -l 1 -x 0 -y 0 -W 1075 -H 560 "$DIR/cancelled-invoice.pdf" "$PICS/cancelled-closeup"
for png in "$PICS"/*.png; do print_png "$png"; done

# Screens from the smoke test, shrunk, for a look at the buttons, share sheet and print preview.
for shot in "$1"/12-invoice-detail.png "$1"/share-*.png "$1"/18-print-preview.png "$1"/18a-pdf-settings.png "$1"/18b-pdf-sample-preview.png; do
  [ -f "$shot" ] || continue
  small="$PICS/screen-$(basename "$shot")"
  convert "$shot" -resize 30% -colorspace Gray "$small"
  print_png "$small"
done

exit $status
