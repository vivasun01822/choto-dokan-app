#!/usr/bin/env python3
"""Adds 5,000 invoices dated today to a copy of Choto Dokan's database (CI only, Milestone 8).

Used by emulator-smoke.sh to check on a real device that the home cards and the রিপোর্ট screen
show the right totals and load 5,000 invoices in under a second. After adding the rows it
works out, row by row in Python (not with the app's SQL), what the screens should show for
today and this month, and prints them as KEY=VALUE lines with Bengali digits and ৳, the way
the app formats them.

The fixture: 5,000 invoices spread between the device's local midnight and now, one invoice
every six hours earlier this month (and on the last day of last month, which must not count), three lines each with
a cost, a discount on every sixth, every fourth one for the customer "Rahim" (paying part),
every tenth cancelled, and payments towards some of Rahim's invoices, including towards a
cancelled one (which must not count).

Usage: seed_report_db.py <database> <year> <now-epoch-millis> <utc-offset, e.g. +0600>
"""
import sqlite3
import sys
from datetime import datetime, timedelta, timezone

BANGLA = str.maketrans("0123456789", "০১২৩৪৫৬৭৮৯")
COUNT = 5_000
FIRST_NUMBER = 1001


def group(digits):
    """South Asian grouping: 1234567 -> 12,34,567."""
    if len(digits) <= 3:
        return digits
    head, tail = digits[:-3], digits[-3:]
    parts = []
    while len(head) > 2:
        parts.insert(0, head[-2:])
        head = head[:-2]
    if head:
        parts.insert(0, head)
    return ",".join(parts + [tail])


def money(paisa):
    """Like MoneyFormatter.format: ৳১২,৩৪৫ or ৳১২,৩৪৫.৫০."""
    sign = "-" if paisa < 0 else ""
    taka, rest = divmod(abs(paisa), 100)
    text = sign + "৳" + group(str(taka))
    if rest:
        text += "." + f"{rest:02d}"
    return text.translate(BANGLA)


def count(n):
    return group(str(n)).translate(BANGLA)


def parse_offset(text):
    sign = -1 if text.startswith("-") else 1
    text = text.lstrip("+-")
    return timezone(sign * timedelta(hours=int(text[:2]), minutes=int(text[2:4])))


def seed(db, year, now, day_start, older):
    """[COUNT] invoices from [day_start] to [now], then one invoice at each time in [older]."""
    rahim = db.execute("SELECT id FROM customers WHERE name = 'Rahim'").fetchone()
    if rahim is None:
        sys.exit("customer Rahim not found")
    rahim = rahim[0]
    span = now - day_start
    dates = [day_start + span * i // COUNT for i in range(COUNT)] + older
    for i, date in enumerate(dates):
        lines = []
        for j in range(3):
            quantity = 1 + (i + j) % 3
            price = 1_000 + (i * 37 + j * 113) % 20_000
            cost = price * (60 + (i + j) % 30) // 100
            lines.append((quantity, price, cost))
        subtotal = sum(q * p for q, p, _ in lines)
        discount = 500 if i % 6 == 0 else 0
        total = subtotal - discount
        for_rahim = i % 4 == 3
        paid = total * (i % 3) // 3 if for_rahim else total
        cancelled = i % 10 == 7
        cur = db.execute(
            "INSERT INTO invoices (invoice_number, customer_id, customer_name_snapshot, customer_phone_snapshot,"
            " invoice_date, subtotal_paisa, discount_paisa, total_paisa, paid_paisa, status, cancelled_at,"
            " cancel_reason, note, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?)",
            (
                f"{year}-{FIRST_NUMBER + i}", rahim if for_rahim else None,
                "Rahim" if for_rahim else "সাধারণ ক্রেতা", "01711000000" if for_rahim else None,
                date, subtotal, discount, total, paid,
                "CANCELLED" if cancelled else "ACTIVE", date if cancelled else None,
                "test" if cancelled else None, date,
            ),
        )
        invoice_id = cur.lastrowid
        db.executemany(
            "INSERT INTO invoice_items (invoice_id, product_id, product_name_snapshot, unit_snapshot, quantity,"
            " unit_price_paisa, unit_cost_paisa, line_total_paisa) VALUES (?, NULL, ?, 'পিস', ?, ?, ?, ?)",
            [(invoice_id, f"পণ্য {i}-{j}", q, p, c, q * p) for j, (q, p, c) in enumerate(lines)],
        )
        # Payments towards every other Rahim invoice (i = 7, 15, ...); i = 7, 47, ... are cancelled,
        # so those payments are void. Paid at the sale's own time, so they stay within today.
        if for_rahim and i % 8 == 7 and total - paid >= 2:
            db.execute(
                "INSERT INTO customer_payments (customer_id, invoice_id, amount_paisa, paid_at, note, created_at)"
                " VALUES (?, ?, ?, ?, NULL, ?)",
                (rahim, invoice_id, (total - paid) // 2, date, date),
            )


def totals(db, start, end):
    """The report for [start, end), worked out row by row (A14)."""
    invoices = db.execute(
        "SELECT id, status, discount_paisa, total_paisa, paid_paisa FROM invoices"
        " WHERE invoice_date >= ? AND invoice_date < ?", (start, end),
    ).fetchall()
    active = [row for row in invoices if row[1] == "ACTIVE"]
    status = dict(db.execute("SELECT id, status FROM invoices").fetchall())
    cost = 0
    for row in active:
        for quantity, unit_cost in db.execute(
            "SELECT quantity, unit_cost_paisa FROM invoice_items WHERE invoice_id = ?", (row[0],),
        ):
            cost += quantity * unit_cost
    collected = 0
    for invoice_id, amount, paid_at in db.execute("SELECT invoice_id, amount_paisa, paid_at FROM customer_payments"):
        if start <= paid_at < end and (invoice_id is None or status[invoice_id] == "ACTIVE"):
            collected += amount
    sales = sum(row[3] for row in active)
    return {
        "COUNT": count(len(active)) + "টি",
        "COUNT_ASCII": str(len(active)),
        "SALES": money(sales),
        "DISCOUNT": money(sum(row[2] for row in active)),
        "COST": money(cost),
        "PROFIT": money(sales - cost),
        "PROFIT_IS_LOSS": "1" if sales < cost else "0",
        "DUES_CREATED": money(sum(row[3] - row[4] for row in active)),
        "DUES_COLLECTED": money(collected),
        "CANCELLED_NOTE": f"বাতিল {count(len(invoices) - len(active))}টি ইনভয়েস এই হিসাবে ধরা হয়নি।",
    }


def total_due(db):
    """মোট বাকি: what customers owe, dues above zero only."""
    total = 0
    status = dict(db.execute("SELECT id, status FROM invoices").fetchall())
    for (customer_id,) in db.execute("SELECT id FROM customers").fetchall():
        due = 0
        for t, p, s in db.execute(
            "SELECT total_paisa, paid_paisa, status FROM invoices WHERE customer_id = ?", (customer_id,),
        ):
            if s == "ACTIVE":
                due += t - p
        for invoice_id, amount in db.execute(
            "SELECT invoice_id, amount_paisa FROM customer_payments WHERE customer_id = ?", (customer_id,),
        ):
            if invoice_id is None or status[invoice_id] == "ACTIVE":
                due -= amount
        total += max(due, 0)
    return money(total)


def main():
    path, year, now, offset = sys.argv[1], sys.argv[2], int(sys.argv[3]), parse_offset(sys.argv[4])
    local_now = datetime.fromtimestamp(now / 1000, offset)
    midnight = local_now.replace(hour=0, minute=0, second=0, microsecond=0)
    month_start = midnight.replace(day=1)
    next_month = (month_start + timedelta(days=32)).replace(day=1)
    ms = lambda moment: int(moment.timestamp() * 1000)

    db = sqlite3.connect(path)
    db.execute("PRAGMA foreign_keys=ON")
    older = [ms(month_start - timedelta(hours=6))]
    moment = month_start
    while moment < midnight:
        older.append(ms(moment))
        moment += timedelta(hours=6)
    with db:
        seed(db, year, now, ms(midnight), older)
    for prefix, (start, end) in {
        "TODAY": (ms(midnight), ms(midnight + timedelta(days=1))),
        "MONTH": (ms(month_start), ms(next_month)),
    }.items():
        for key, value in totals(db, start, end).items():
            print(f"{prefix}_{key}={value}")
    today = totals(db, ms(midnight), ms(midnight + timedelta(days=1)))
    print(f"HOME_INVOICES=আজ {today['COUNT']} ইনভয়েস")
    print(f"HOME_DUE={total_due(db)}")
    db.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    db.close()


if __name__ == "__main__":
    main()
