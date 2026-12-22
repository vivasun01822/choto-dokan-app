---
title: Choto Dokan user guide
lang: en
---

[বাংলা](../bn/) · [Home](../)

# Choto Dokan (ছোট দোকান) user guide

Choto Dokan is an Android app for running a small shop from one phone. It keeps the product list,
makes invoices, tracks what each customer owes (বাকি), shows today's sales and profit, and saves
everything to a backup file.

- Works fully offline. The app has no internet permission and no account. All data stays on the phone.
- Bengali screens, large text and large buttons.
- Android 8.0 or newer.

The app's screens are in Bengali. This guide gives each button's Bengali label in quotes, so you can
find it on the screen.

## Contents

1. [Install and log in](#install)
2. [First-time setup](#setup)
3. [Home screen](#home)
4. [Products](#products)
5. [Customers and dues](#customers)
6. [Invoices](#invoices)
7. [Invoice PDF: share and print](#pdf)
8. [Report](#report)
9. [Calculator](#calculator)
10. [Backup and restore](#backup)
11. [Settings](#settings)
12. [Good to know](#good-to-know)

## 1. Install and log in {#install}

The app is given as an APK file, not through the Play Store.

1. Copy the APK to the phone and tap it.
2. If Android asks, allow installing apps from this source (the file manager or browser you used).
3. Tap Install, then open "ছোট দোকান".

To update, install the new APK over the old one. Do not uninstall first: uninstalling deletes all data.
Take a backup before updating, to be safe.

**Login.** Enter the "ইউজারনেম" (username) and "পাসওয়ার্ড" (password), then tap "লগইন করুন".
The eye button shows or hides the password. The app stays logged in until you tap "লগ আউট" on
"সেটিংস". This version has one fixed login that cannot be changed inside the app; the person who
builds the app sets it (see the README).

## 2. First-time setup {#setup}

Do these once, on "সেটিংস" (from the home screen):

1. **Shop details** ("দোকানের তথ্য"): enter the shop name, address and mobile number and tap
   "দোকানের তথ্য সংরক্ষণ করুন". They are printed at the top of every invoice PDF.
2. **Invoice PDF** ("ইনভয়েস PDF সাজান"): choose the paper size and what the PDF shows.
   See [Settings](#settings).
3. **Offline voice** (optional): download the Bengali offline speech pack so voice entry works
   without internet. The steps are in [Settings](#settings).

Then add your products and regular customers.

## 3. Home screen {#home}

The home screen ("হোম") shows today's figures and the main actions.

| On screen | What it means |
|---|---|
| "বিক্রির গ্রাফ" | A bar graph of sales. Pick "৭ দিন" (today and the 6 days before), "এই মাস" (the 1st to today) or "তারিখ বাছুন" (your own first and last day). The newest bar is picked at first; tap another bar to see its dates and sales above the graph. The period's total is under it. Up to 31 days show a bar a day; longer ranges a bar a week, or a month |
| "আজকের বিক্রি" | Today's sales after discount, with today's invoice count |
| "আজকের লাভ" | Today's profit: sales minus cost price. Shown as "আজকের লোকসান" in red when below zero |
| "মোট বাকি" | Total all customers owe the shop |

Buttons: "নতুন ইনভয়েস" (new invoice), "রিপোর্ট" (report), "হিসাব" (calculator), "ব্যাকআপ" (backup)
and "সেটিংস" (settings).

The tabs at the bottom open "হোম", "পণ্য" (products), "ইনভয়েস" (invoices), "কাস্টমার" (customers) and "সেটিংস" (settings).

Cancelled invoices are never counted in sales, profit or dues.

## 4. Products {#products}

Open the "পণ্য" tab. Search by name in the box at the top. Each row shows the photo, name and price
per unit, for example ৳১২০ / পিস.

### Add or edit a product

Tap "নতুন পণ্য", or tap a product to edit it.

| Field | Notes |
|---|---|
| "পণ্যের নাম" | Required, up to 100 characters |
| "বিক্রি দাম (টাকা)" | Sale price. Required. Up to 2 decimals, for example ১২০ or ১২০.৫০ |
| "কেনা দাম (টাকা)" | Cost price. Required so profit is right. Enter ০ if you don't know it |
| "একক" | Unit: পিস (default), ডজন, সেট, জোড়া or কেজি |
| Photo | Optional: "ছবি তুলুন" (camera) or "গ্যালারি থেকে ছবি নিন" (gallery); "ছবি সরান" removes it |

Tap "সংরক্ষণ করুন" to save. If the sale price is below the cost price the form warns you, but lets you save.
Changing a price does not change invoices already made.

### Voice entry ("বলে লিখুন")

Tap "বলে লিখুন" and say the product in one go, for example:

> লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি পিস

The app fills in what it heard: the name, the sale price, the cost price (when you say "কেনা",
"ক্রয়" or "খরচ" with it) and the unit (after "প্রতি" or next to a price). Words like "পাঁচ কেজি চাল"
stay in the name. The words it heard are shown under the button. Check the fields, type anything
missing, then tap "সংরক্ষণ করুন". Nothing is saved until you tap it.

Voice uses the phone's Google voice typing. Without internet it needs the Bengali offline pack
(see [Settings](#settings)). If voice is not available, type the fields by hand.

### Remove a product

Open the product and tap "তালিকা থেকে সরান". It leaves the list but stays on old invoices.
"সরানো পণ্য দেখুন" lists removed products; open one and tap "আবার তালিকায় আনুন" to bring it back.

## 5. Customers and dues {#customers}

Open the "কাস্টমার" tab. Search by name or mobile number. Each row shows what the customer owes:
"বাকি ৳…", "বাকি নেই", or "কাস্টমার পাবেন ৳…" when the shop owes the customer money (after a
cancelled invoice that was paid).

### Add a customer

Tap "নতুন কাস্টমার". Only "নাম" is required. "মোবাইল নম্বর" and "ঠিকানা" can be left blank.
Tap "সংরক্ষণ করুন".

### Customer account ("কাস্টমারের হিসাব")

Tap a customer to see:

- the current due ("এখনকার হিসাব"),
- their invoices (tap one to open it),
- their payments ("টাকা জমার হিসাব").

"তথ্য বদলান" edits the customer. "তালিকা থেকে সরান" removes them from the list; their invoices and
payments are kept, and "সরানো কাস্টমার দেখুন" brings them back.

### Take a payment ("টাকা জমা")

1. On the customer's account tap "টাকা জমা". You can also tap "টাকা জমা" on one of their invoices
   to record the payment against that invoice.
2. Enter "জমার পরিমাণ" (in taka) and an optional note.
3. Tap "জমা সংরক্ষণ করুন".

You cannot take more than the customer owes; the screen shows the most you can take.

## 6. Invoices {#invoices}

### Make an invoice

Tap "নতুন ইনভয়েস" on the home screen or on the "ইনভয়েস" tab.

1. **Customer.** Tap "কাস্টমার বাছাই করুন" and pick a customer, or "সাধারণ ক্রেতা (নাম ছাড়া)" for a
   walk-in buyer. A walk-in buyer must pay in full; to leave a due, pick a saved customer.
2. **Products.** Tap "পণ্য যোগ করুন" and tap the product being sold. Repeat for each product.
   - "−" and "+" change the quantity by one. Tap the number to type a quantity (1 to 99,999,
     whole numbers).
   - "দাম বদলান" changes the price for this invoice only (for bargaining). The product list price stays.
   - "সরান" removes the line.
   - A line sold below cost price is marked with a warning.
3. **Discount.** Enter "ছাড়" in taka, or leave it blank.
4. **Payment.** Enter what the customer paid now in "জমা". Enter ০ if nothing was paid.
   "পুরো টাকা জমা" fills in the full total.
5. Check "উপমোট", "ছাড়", "মোট", "জমা" and "বাকি", then tap "ইনভয়েস তৈরি করুন".

Whatever is not paid is added to the customer's due. Invoice numbers look like ২০২৬-০০১২
(year, then a number that starts again each year).

If you go back before creating the invoice, the app asks whether to discard it.

### Find an invoice

The "ইনভয়েস" tab lists invoices by date: "আজ" (today), "গতকাল" (yesterday), "৭ দিন" (the last 7 days), "এই মাস"
(this month), "গত মাস" (last month), "সব" (all) or "তারিখ বাছুন" (pick the first and the last day). Slide the row
of buttons sideways to see them all. The card above the list shows how many invoices and how much was sold on those days.
Tap an invoice to open "ইনভয়েস বিস্তারিত" (details): date, customer, lines, totals, payments made later,
and the buttons to share, print, take a payment or cancel.

### Cancel an invoice

An invoice cannot be edited after it is made. To correct one, cancel it and make a new one.

1. Open the invoice and tap "ইনভয়েস বাতিল করুন".
2. Enter "বাতিলের কারণ" (reason, required).
3. Confirm with "হ্যাঁ, বাতিল করুন".

A cancelled invoice is kept and marked "বাতিল", but no longer counts in sales or dues. Payments made
for it no longer count either. If money was paid, the screen shows how much to hand back to the
customer ("কাস্টমারকে ফেরত দিতে হবে"). A cancelled invoice cannot be made active again.

## 7. Invoice PDF: share and print {#pdf}

On an invoice's details:

- "PDF শেয়ার করুন" makes a PDF and opens the phone's share menu (WhatsApp, email, Drive and so on).
- "প্রিন্ট করুন" opens the phone's print screen. You can print to a printer or save as PDF.

The PDF has the shop details at the top, the invoice number and date, the customer, a table of products
(serial, product, quantity, price, total), the totals, and the closing line. A cancelled invoice's PDF
is marked "বাতিল". Long invoices continue onto more pages, numbered "পৃষ্ঠা ১ / ২".

To change the paper size or what the PDF shows, see [Settings](#settings).

### Send to the customer's number

When the customer has a mobile number, "কাস্টমারের নম্বরে পাঠান" appears under their name on the
invoice's details. It is not shown for a walk-in sale or a customer without a number. Tap it and pick:

- "WhatsApp-এ PDF পাঠান" (or "WhatsApp Business-এ PDF পাঠান"): WhatsApp opens the customer's chat with
  the PDF attached. Check it and press WhatsApp's send button.
- "SMS-এ হিসাব পাঠান": the messages app opens addressed to the customer, with the shop name, invoice
  number, date, total, paid and due typed in. A text message cannot carry the PDF. This is off until
  you turn on "SMS-এ হিসাব পাঠানো" in Settings.

Only the apps the phone has are offered, and a note says what is missing: no WhatsApp on this phone, or
a number that is not a mobile number (such as a land line), which has no WhatsApp.

Whether the number has a WhatsApp account is read from the phone's contacts. The first time, the app
explains this and asks to see the contacts ("অনুমতি দিন" / "এখন না"); it only looks, and changes, keeps
or sends nothing. Then:

- "এই নম্বরে WhatsApp আছে।" when WhatsApp lists the number.
- "এই নম্বরে WhatsApp অ্যাকাউন্ট নেই" as a short message, and a note, when the number is saved in the
  contacts but WhatsApp lists no account. WhatsApp is still offered, in case the number was just saved.
- When the number is not saved in the contacts, the app cannot tell, and the note says so. The app itself sends nothing: you always press send in
WhatsApp or the messages app.

## 8. Report {#report}

Tap "রিপোর্ট" on the home screen and choose a period:

- "আজ" (today, the default),
- "এই মাস" (this calendar month),
- "তারিখ বাছুন" (pick a start and end day; both days are included).

| Line | Meaning |
|---|---|
| "ইনভয়েস" | Number of invoices |
| "বিক্রি (ছাড়ের পরে)" | Sales after discount |
| "ছাড় দেওয়া হয়েছে" | Total discount given |
| "কেনা দাম (খরচ)" | Cost of the goods sold |
| "লাভ" / "লোকসান" | Sales minus cost |
| "নতুন বাকি পড়েছে" | Dues left unpaid on invoices in this period |
| "বাকি আদায় (টাকা জমা)" | Payments received in this period, also for older invoices |

Cancelled invoices are left out, and a note says how many.

## 9. Calculator {#calculator}

Tap "হিসাব" on the home screen for a simple calculator with Bengali digits.

- Keys: ০ to ৯, ০০, ".", +, −, ×, ÷ and =. "মুছুন" clears everything; "⌫ কাটুন" removes the last digit or sign.
- × and ÷ are done before + and −, so ২ + ৩ × ৪ = ১৪.
- Answers are rounded to 2 decimals.
- Each answer is saved with the time. "হিসাবের ইতিহাস" shows past calculations, newest first.
  "সব মুছুন" clears that history only; it does not touch invoices, customers or products.

## 10. Backup and restore {#backup}

All data lives only on this phone. If the phone is lost or broken, only a backup can bring the data back.
Take a backup regularly and keep the file off the phone, for example on Google Drive or a memory card.

Open "ব্যাকআপ" from the home screen. It shows when the last backup was taken.

### Take a backup

1. Tap "ব্যাকআপ নিন".
2. The phone's save screen opens with a name like `choto-dokan-backup-2026-12-19-1830.zip`.
   Choose where to save it (Downloads, Google Drive, a memory card) and save.
3. The app says "ব্যাকআপ সফল হয়েছে" with the number of products, customers, invoices and photos.

The backup holds all products with their photos, customers, invoices, payments, the calculator
history, the shop details and the invoice PDF settings. It does not hold the login.

### Restore a backup

Restoring **replaces all current data** on the phone with the backup's data.

1. Tap "রিস্টোর করুন" and pick the backup file.
2. The app checks the file first. A file that is damaged, is not a Choto Dokan backup, or comes from
   a newer app version is refused, and the current data stays as it was.
3. The app asks "রিস্টোর করবেন?" and shows the backup's date and counts. Tap "হ্যাঁ, রিস্টোর করুন".
4. The app closes and opens again by itself, then says "রিস্টোর সফল হয়েছে".

Don't close the app while it works. If the restore fails partway, the old data is put back.

### Undo a restore ("আগের তথ্য ফিরিয়ে আনুন")

Before every restore, the app keeps a copy of the data it is replacing. If you restored the wrong file,
open "ব্যাকআপ" and tap "আগের তথ্য ফিরিয়ে আনুন". The app shows the copy's time and counts, and
asks before replacing. Only the latest copy is kept. Bringing it back is itself a restore, so you can
switch back again the same way.

## 11. Settings {#settings}

Open "সেটিংস" from the bar at the bottom of the screen (the gear), or from its tile on the home screen.

### Shop details ("দোকানের তথ্য")

| Field | Notes |
|---|---|
| "দোকানের নাম" | Up to 100 characters. Blank prints "ছোট দোকান" |
| "দোকানের ঠিকানা" | Up to 200 characters. Blank leaves it off the PDF |
| "দোকানের মোবাইল নম্বর" | Digits only, up to 15. Blank leaves it off the PDF |

Tap "দোকানের তথ্য সংরক্ষণ করুন". Leaving the screen without saving drops the changes.
Changes apply to PDFs made after saving; a PDF already shared does not change.

### Invoice PDF ("ইনভয়েস PDF সাজান")

| Choice | Default | Notes |
|---|---|---|
| "কাগজের মাপ" (paper size) | A4 | A4, or A5 (half of A4, for small printers). Text size is the same on both |
| "কাস্টমারের মোবাইল নম্বর" | On | Print the customer's mobile number |
| "জমা ও বাকির হিসাব" | On | Print paid and due lines. Off leaves only উপমোট, ছাড় and মোট |
| "নিচে শেষের লেখা" (closing line) | "কেনাকাটার জন্য ধন্যবাদ" | Any text up to 100 characters. Blank prints nothing |

"নমুনা দেখুন" shows a sample invoice with your choices before saving. Tap "সংরক্ষণ করুন" to keep them.
Leaving without saving drops the changes. The choices apply to PDFs made after saving and are included
in backups.

### Step-by-step tips ("ধাপে ধাপে টিপ")

While "টিপ দেখান" is on (it is on when the app is new), the first time you open a screen it
dims and points at one thing at a time with a short tip. Tap "পরের টিপ" for the next one and
"বুঝেছি" on the last. Back closes that screen's tips. "টিপ আর দেখাবেন না" on any tip turns
them off everywhere. Turning "টিপ দেখান" on again shows every screen's tips once more.

### Offline voice ("ইন্টারনেট ছাড়া বলে লেখা")

"বলে লিখুন" uses the phone's Google voice typing. To use it without internet, download the Bengali
offline pack once (this needs internet once):

Phone settings → Languages & input → Google voice typing → Offline speech recognition →
বাংলা (বাংলাদেশ) → Download.

"ফোনের ভাষা ও ইনপুট সেটিংস খুলুন" opens the phone's language settings. Menu names differ a little
between phones.

### About and log out

"অ্যাপের তথ্য" shows the app version (for example "সংস্করণ: ১.০ (১)") and the Bengali font credit.
"লগ আউট" logs out after you confirm. Log out before giving the phone to someone else.

## 12. Good to know {#good-to-know}

- **Money and numbers.** Amounts take up to 2 decimals. Quantities are whole numbers. Mobile numbers
  can be typed in Bengali or English digits.
- **Nothing is deleted.** Products and customers are removed from the list, not deleted. Invoices are
  cancelled, not deleted. The calculator history is the only thing you can clear.
- **Prices at the time of sale.** Each invoice keeps the price and cost price of the day it was made,
  so later price changes do not change old invoices or reports.
- **Dates** follow the phone's date and time. Keep the phone's clock correct.
- **Large text.** The screens are built for large text and work with the phone's font size raised.
