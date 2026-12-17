#!/usr/bin/env python3
"""Prints SQL that adds one 50-line walk-in invoice to Choto Dokan's database (CI only).

Used by emulator-smoke.sh to check the invoice PDF on a real device: pagination of a long
invoice and Bengali conjuncts and vowel signs drawn by the platform. Item names are chosen to
cover many conjuncts (ক্ষ, স্ত্র, শ্র, জ্ঞ, দ্ম, ন্দ, ষ্ট, ক্র, র্দ্র, জ্জ্ব, ...), reph, ya-phala and
vowel signs above and below the line, plus one long name that wraps to several lines.

Usage: seed_invoice_sql.py <invoice-number> <epoch-millis>
"""
import sys

NAMES = [
    "ক্ষীরের সন্দেশ", "স্ত্রীর শাড়ি", "শ্রীমঙ্গলের চা", "জ্ঞানের বই", "পদ্মার ইলিশ",
    "মিষ্টান্ন", "রক্তচন্দন", "স্প্রে বোতল", "স্ক্রু ড্রাইভার", "আর্দ্রতা মাপক",
    "উজ্জ্বল বাতি", "কৃষ্ণচূড়া চারা", "সৌন্দর্য সাবান", "দাঁতের ব্রাশ", "কাঁচের গ্লাস",
    "দ্রুত চার্জার", "হ্যাঙ্গার", "ট্রাঙ্ক", "পুষ্টিকর দুধ", "রাষ্ট্রীয় পতাকা",
    "স্বাস্থ্য পানীয়", "শক্ত প্লাস্টিকের অনেক বড় বালতি যার নাম ইচ্ছা করেই দীর্ঘ রাখা হয়েছে যাতে দুই তিন লাইনে ভেঙে যায়",
    "বিস্কুট", "ক্লিপ", "ম্লান রঙের তোয়ালে", "চন্দ্রমল্লিকা", "যুক্তাক্ষর ঙ্ক ঙ্গ ঞ্চ ঞ্জ",
    "ত্রিফলা", "দ্বিতীয় খাতা", "ক্যারম বোর্ড", "আম্রপালি আম", "গ্রীষ্মের ফ্যান",
    "স্মার্ট বাল্ব", "সর্ষের তেল", "ধ্রুপদী ক্যাসেট", "শ্মশ্রু ক্রিম", "লক্ষ্মী পেঁচা",
    "উদ্ভিদ সার", "বৃষ্টির ছাতা", "ব্যাটারি", "স্টিলের চামচ", "নিত্যপ্রয়োজনীয় ঝুড়ি",
    "অক্ষর কার্ড", "ঐতিহ্যবাহী নকশি কাঁথা", "ঔষধি গুল্ম", "সূক্ষ্ম সুতা", "হৃদয় লকেট",
    "ক্ষুদ্র ব্যবসার খাতা", "জ্যৈষ্ঠের লিচু", "সম্প্রীতি চাদর",
]
UNITS = ["পিস", "ডজন", "সেট", "জোড়া", "কেজি"]

def q(text):
    return "'" + text.replace("'", "''") + "'"

def main():
    number, now = sys.argv[1], int(sys.argv[2])
    assert len(NAMES) == 50, len(NAMES)
    lines = []
    for i, name in enumerate(NAMES):
        quantity = 1 + i % 3
        price = 2_500 + i * 1_275            # paisa; some lines have paisa (e.g. ৳৩৭.৭৫)
        lines.append((name, UNITS[i % len(UNITS)], quantity, price, quantity * price))
    subtotal = sum(l[4] for l in lines)
    discount = 5_000
    total = subtotal - discount
    print("PRAGMA foreign_keys=ON;")
    print("BEGIN;")
    print(
        "INSERT INTO invoices (invoice_number, customer_id, customer_name_snapshot, customer_phone_snapshot,"
        " invoice_date, subtotal_paisa, discount_paisa, total_paisa, paid_paisa, status, cancelled_at,"
        " cancel_reason, note, created_at) VALUES "
        f"({q(number)}, NULL, {q('সাধারণ ক্রেতা')}, NULL, {now}, {subtotal}, {discount}, {total}, {total},"
        f" 'ACTIVE', NULL, NULL, NULL, {now});"
    )
    for name, unit, quantity, price, line_total in lines:
        print(
            "INSERT INTO invoice_items (invoice_id, product_id, product_name_snapshot, unit_snapshot, quantity,"
            " unit_price_paisa, unit_cost_paisa, line_total_paisa) VALUES "
            f"((SELECT id FROM invoices WHERE invoice_number = {q(number)}), NULL, {q(name)}, {q(unit)},"
            f" {quantity}, {price}, 0, {line_total});"
        )
    print("COMMIT;")
    print("PRAGMA wal_checkpoint(TRUNCATE);")

if __name__ == "__main__":
    main()
