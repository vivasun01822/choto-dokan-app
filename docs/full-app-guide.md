---
title: Full app guide
description: Every screen, setting and backup in Choto Dokan, plus how the app is built.
lang: en
---

# ছোট দোকান (Choto Dokan): full app guide

One document for the whole app: what it is, every screen and how to use it, settings, backups,
sending invoices, installing, and how the code is built. It describes the app as it is on `main`
on 22 December 2026, after pull request 19 (সেটিংস in the bottom bar).

The app's screens are in Bengali. Each button and screen is named here by its Bengali label in
quotes, exactly as it shows on the phone, with the English meaning beside it.

## Contents

1. [What the app is and who it's for](#what-it-is)
2. [Install and update the APK](#install)
3. [Log in and first-time setup](#login)
4. [Home screen ("হোম")](#home)
5. [Products ("পণ্য")](#products)
6. [Customers and dues ("কাস্টমার")](#customers)
7. [Invoices ("ইনভয়েস")](#invoices)
8. [Invoice PDF, printing and sending to the customer](#pdf)
9. [Report ("রিপোর্ট")](#report)
10. [Calculator ("হিসাব")](#calculator)
11. [Backup and restore ("ব্যাকআপ")](#backup)
12. [Settings ("সেটিংস")](#settings)
13. [Privacy, permissions and internet use](#privacy)
14. [Good to know](#good-to-know)
15. [Technical guide](#technical)

---

<a id="what-it-is"></a>

## 1. What the app is and who it's for

Choto Dokan is an Android app for running one small shop (it was made for a plastic-goods shop)
from one phone. It keeps the product list, makes invoices, tracks what each customer owes
(বাকি), shows today's sales and profit, makes invoice PDFs, and saves everything to backups.

It was designed for one older shop owner:

- **Bengali screens**, large text (18sp and up) and large buttons (56dp and up), every button
  with words on it, few steps for each job.
- **Works offline.** Everything except the optional Google Drive backup works without internet.
  All shop data stays on the phone. There is no account, server or cloud of the app's own.
- **One user, one phone.** One fixed login; no staff accounts, no stock counting.
- **Android 8.0 or newer** (API 26 to 35).

What it does, in short:

| Area | What you can do |
|---|---|
| Products | List, search, add with photo, add by voice, change prices, remove and bring back |
| Customers | List, search, add, see each customer's dues, invoices and payments, take payments |
| Invoices | Make an invoice with discount and part payment, find invoices by date, cancel with a reason |
| Invoice PDF | Share, print, send to the customer's WhatsApp, or send the totals by SMS |
| Home and report | Today's sales, profit and total dues, a sales graph, a report for any period |
| Calculator | A simple calculator with Bengali digits and a history |
| Backup | Backup file, restore, undo a restore, automatic daily and monthly backup to Google Drive |
| Help | Step-by-step tips on each screen the first time it opens |

<a id="install"></a>

## 2. Install and update the APK

The app is not on the Play Store. It is given as an APK file.

**Install**

1. Copy the APK to the phone (WhatsApp, a cable, Google Drive, a memory card) and tap it.
2. If Android asks, allow installing apps from that source (the file manager or browser you used).
3. Tap Install, then open "ছোট দোকান".

**Update**

- Take a backup first ("ব্যাকআপ" → "ব্যাকআপ নিন"), to be safe.
- Install the new APK over the old one. **Do not uninstall first**: uninstalling deletes all
  the app's data on the phone.
- An update installs only if it is signed with the same key as the installed app. Test builds
  (debug APKs) and release builds use different keys, so moving from one to the other needs an
  uninstall: take a backup, uninstall, install, then restore the backup.

**Where APKs come from.** The repository has no GitHub releases yet. Each push builds a debug
APK and a test-signed release APK on GitHub Actions (artifacts `app-debug` and `app-release`).
A real release is built and signed by hand with the owner's own key, following
[08-release-checklist.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/08-release-checklist.md).

<a id="login"></a>

## 3. Log in and first-time setup

**Login ("লগইন").** Enter "ইউজারনেম" (username) and "পাসওয়ার্ড" (password), then tap
"লগইন করুন". The eye button shows or hides the password. The app stays logged in until you tap
"লগ আউট" in "সেটিংস". This version has one fixed login that cannot be changed inside the app;
whoever builds the APK sets it (see the [README](https://github.com/vivasun01822/choto-dokan-app/blob/main/README.md#login)).

**First-time setup.** Do these once, in "সেটিংস":

1. "দোকানের তথ্য" (shop details): name, address and mobile number. They are printed at the top
   of every invoice PDF.
2. "ইনভয়েস PDF সাজান": paper size and what the PDF shows.
3. Optional: turn on "SMS-এ হিসাব পাঠানো" if you want to send invoice totals by SMS.
4. Optional: in "ব্যাকআপ" → "Google Drive-এ অটো ব্যাকআপ", turn on the automatic Drive backup
   (needs a one-time Google setup, see [11.4](#drive-backup)).

Then add your products and regular customers.

**Step-by-step tips.** While tips are on (they are on in a new install), the first time each
screen opens it dims and points at one thing at a time with a short tip. "পরের টিপ" shows the
next tip, "বুঝেছি" closes the last one, Back closes that screen's tips, and
"টিপ আর দেখাবেন না" turns tips off everywhere. They can be turned on again in "সেটিংস".

<a id="home"></a>

## 4. Home screen ("হোম")

The bottom bar has five tabs: "হোম", "পণ্য" (products), "ইনভয়েস" (invoices), "কাস্টমার"
(customers) and "সেটিংস" (settings, the gear). Back on any other tab returns to "হোম".

On "হোম":

| On screen | What it means |
|---|---|
| "নতুন ইনভয়েস" | Start a new invoice |
| "বিক্রির গ্রাফ" | Bar graph of sales. Pick "৭ দিন" (today and the 6 days before), "এই মাস" (the 1st to today) or "তারিখ বাছুন" (your own first and last day). The newest bar is picked first; tap another bar to see its dates and sales above the graph. The period's total is under it. Up to 31 days shows a bar per day; longer ranges a bar per week or per month |
| "আজকের বিক্রি" | Today's sales after discount, with today's invoice count ("আজ … ইনভয়েস") |
| "আজকের লাভ" | Today's profit: sales minus cost price. Shows as "আজকের লোকসান" (loss) when below zero |
| "মোট বাকি" | What all customers owe the shop ("কাস্টমারদের কাছে পাওনা") |
| Tiles | "রিপোর্ট" (report), "হিসাব" (calculator), "ব্যাকআপ" (backup), "সেটিংস" (settings) |

Cancelled invoices never count in sales, profit or dues.

<a id="products"></a>

## 5. Products ("পণ্য")

Open the "পণ্য" tab. Search by name at the top. Each row shows the photo, the name and the price
per unit, for example ৳১২০ / পিস.

**Add or edit.** Tap "নতুন পণ্য", or tap a product to edit it.

| Field | Notes |
|---|---|
| "পণ্যের নাম" | Required, up to 100 characters |
| "বিক্রি দাম (টাকা)" | Sale price, required, up to 2 decimals (১২০ or ১২০.৫০) |
| "কেনা দাম (টাকা)" | Cost price, required so profit is right. Enter ০ if unknown |
| "একক" | Unit: পিস (default), ডজন, সেট, জোড়া or কেজি |
| Photo | Optional: "ছবি তুলুন" (camera) or "গ্যালারি থেকে ছবি নিন" (gallery); "ছবি সরান" removes it |

Tap "সংরক্ষণ করুন" to save. A sale price below the cost price gets a warning but can be saved.
Changing a price never changes invoices already made.

**Voice entry ("বলে লিখুন").** Tap it and say the product in one go, for example
"লাল বালতি একশো বিশ টাকা, কেনা নব্বই টাকা, প্রতি পিস". The app fills in the name, the sale
price, the cost price (when "কেনা", "ক্রয়" or "খরচ" is said with it) and the unit. The words it
heard are shown under the button. Check the fields, fix anything, then tap "সংরক্ষণ করুন";
nothing is saved before that. Voice uses the phone's Google voice typing: it uses the internet
when there is a connection, or the Bengali offline pack when there is none (see
[12.5](#voice-settings)). If voice is not available, type the fields.

**Remove and bring back.** Open the product and tap "তালিকা থেকে সরান". It leaves the list but
stays on old invoices. "সরানো পণ্য দেখুন" lists removed products; open one and tap
"আবার তালিকায় আনুন".

<a id="customers"></a>

## 6. Customers and dues ("কাস্টমার")

Open the "কাস্টমার" tab. Search by name or mobile number. Each row shows "বাকি ৳…" (owes),
"বাকি নেই" (owes nothing) or "কাস্টমার পাবেন ৳…" (the shop owes the customer, after a paid
invoice was cancelled).

**Add.** Tap "নতুন কাস্টমার". Only "নাম" is required; "মোবাইল নম্বর" and "ঠিকানা" are optional.
Tap "সংরক্ষণ করুন". A mobile number is needed later to send invoices to the customer.

**Customer account ("কাস্টমারের হিসাব").** Tap a customer to see the current due
("এখনকার হিসাব"), their invoices (tap one to open it) and their payments ("টাকা জমার হিসাব").
"তথ্য বদলান" edits the customer. "তালিকা থেকে সরান" removes them from the list (invoices and
payments are kept); "সরানো কাস্টমার দেখুন" brings them back.

**Take a payment ("টাকা জমা").**

1. On the customer's account tap "টাকা জমা", or tap "টাকা জমা" on one of their invoices to
   record it against that invoice.
2. Enter "জমার পরিমাণ" (taka) and an optional note.
3. Tap "জমা সংরক্ষণ করুন".

You cannot take more than the customer owes; the screen shows the most you can take.

<a id="invoices"></a>

## 7. Invoices ("ইনভয়েস")

### 7.1 Make an invoice

Tap "নতুন ইনভয়েস" on "হোম" or on the "ইনভয়েস" tab.

1. **Customer.** "কাস্টমার বাছাই করুন" → pick a customer, or "সাধারণ ক্রেতা (নাম ছাড়া)" for a
   walk-in buyer. A walk-in buyer must pay in full; to leave a due, pick a saved customer.
2. **Products.** "পণ্য যোগ করুন" → tap the product. Repeat for each product.
   - "−" and "+" change the quantity by one; tap the number to type one (1 to 99,999, whole
     numbers).
   - "দাম বদলান" changes the price for this invoice only (bargaining). The list price stays.
   - "সরান" removes the line. A line sold below cost is marked with a warning.
3. **Discount.** "ছাড়" in taka, or leave blank.
4. **Payment.** "জমা": what the customer pays now (০ if nothing). "পুরো টাকা জমা" fills the total.
5. Check "উপমোট", "ছাড়", "মোট", "জমা" and "বাকি", then tap "ইনভয়েস তৈরি করুন".

What is not paid is added to the customer's due. Invoice numbers look like ২০২৬-০০১২: the
year, then a 4-digit number that starts again each year. Going back before creating asks
whether to discard the invoice.

### 7.2 Find an invoice (date filter)

The "ইনভয়েস" tab lists invoices by date. The buttons on top choose the days: "আজ" (today),
"গতকাল" (yesterday), "৭ দিন" (last 7 days), "এই মাস" (this month), "গত মাস" (last month),
"সব" (all) or "তারিখ বাছুন" (pick a first and a last day). Slide the row of buttons sideways to
see them all. The card above the list shows how many invoices there are and how much was sold on
those days. The buttons and the card scroll up with the list.

Tap an invoice to open "ইনভয়েস বিস্তারিত" (details): date, customer, lines, totals, later
payments, and the buttons to share, print, send, take a payment or cancel.

### 7.3 Cancel an invoice

Invoices cannot be edited. To correct one, cancel it and make a new one.

1. Open the invoice → "ইনভয়েস বাতিল করুন".
2. Enter "বাতিলের কারণ" (reason, required).
3. Confirm with "হ্যাঁ, বাতিল করুন".

A cancelled invoice is kept and marked "বাতিল" but no longer counts in sales, profit or dues,
and nor do payments made for it. If money was paid, the screen shows how much to hand back
("কাস্টমারকে ফেরত দিতে হবে"). A cancelled invoice cannot be made active again. Invoices are
never deleted.

<a id="pdf"></a>

## 8. Invoice PDF, printing and sending to the customer

### 8.1 Share and print

On "ইনভয়েস বিস্তারিত":

- "PDF শেয়ার করুন" makes a PDF and opens the phone's share menu (WhatsApp, email, Drive and so on).
- "প্রিন্ট করুন" opens the phone's print screen: print to a printer, or save as PDF.

The PDF has the shop details, the invoice number and date, the customer, a table of products
(serial, product, quantity, price, total), the totals and the closing line. A cancelled invoice's
PDF is marked "বাতিল". Long invoices run onto more pages, numbered like "পৃষ্ঠা ১ / ২". The look
is set in "সেটিংস" → "ইনভয়েস PDF সাজান" ([12.2](#pdf-settings)).

<a id="send-to-customer"></a>

### 8.2 Send to the customer's number ("কাস্টমারের নম্বরে পাঠান")

The button shows under the customer's name on the invoice's details when there is a number: the
saved customer's current number, or else the number saved with the sale. It is not shown for a
walk-in sale or a customer with no number. Tap it to open "কাস্টমারকে ইনভয়েস পাঠান":

- **"WhatsApp-এ PDF পাঠান"** (or "WhatsApp Business-এ PDF পাঠান"): WhatsApp opens the customer's
  chat with the PDF attached. Check it and press WhatsApp's own send button.
- **"SMS-এ হিসাব পাঠান"**: the messages app opens addressed to the customer with the shop name,
  invoice number, date, total, paid and due typed in. Press send in the messages app. This choice
  is **off** until "SMS-এ হিসাব পাঠানো" is turned on in "সেটিংস".

**Checking whether the number has WhatsApp.** The first time, the app explains why and asks to
see the phone's contacts ("অনুমতি দিন" / "এখন না"). It only reads them, to see whether WhatsApp
has listed an account for that number; it changes, keeps and sends nothing. Then the dialog says:

- "এই নম্বরে WhatsApp আছে।" when WhatsApp lists the number;
- "এই নম্বরে WhatsApp অ্যাকাউন্ট নেই" (a short message and a note) when the number is saved in
  the contacts but WhatsApp lists no account. WhatsApp is still offered, in case the number was
  saved just now;
- that it could not check, when the number is not saved in the contacts, or contacts permission
  was refused ("কন্টাক্ট দেখার অনুমতি দিন" asks again).

**Limits**

- The app never sends anything by itself. You always press send in WhatsApp or the messages app.
- SMS cannot carry the PDF: only the totals go ("SMS-এ PDF যায় না, শুধু মোট, জমা আর বাকি যায়")
  and normal SMS charges apply.
- Only apps the phone has are offered. Without WhatsApp, or for a number that is not a
  Bangladeshi mobile number (a land line, for example), WhatsApp is not offered and a note says why.
- The WhatsApp check only works for numbers saved in the phone's contacts, and only as well as
  WhatsApp keeps its contact list up to date. A brand-new contact may not show yet.
- For any other way to send the PDF, use "PDF শেয়ার করুন".

<a id="report"></a>

## 9. Report ("রিপোর্ট")

Tap "রিপোর্ট" on "হোম" and choose "আজ" (today, the default), "এই মাস" (this month) or
"তারিখ বাছুন" (a start and end day, both included).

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

<a id="calculator"></a>

## 10. Calculator ("হিসাব")

Tap "হিসাব" on "হোম" for a calculator with Bengali digits. Keys ০ to ৯, ০০, ".", +, −, ×, ÷ and =.
"মুছুন" clears everything; "⌫ কাটুন" removes the last digit or sign. × and ÷ come before + and −
(২ + ৩ × ৪ = ১৪). Answers are rounded to 2 decimals. Each answer is saved with the time;
"হিসাবের ইতিহাস" lists them, newest first, and "সব মুছুন" clears that history only.

<a id="backup"></a>

## 11. Backup and restore ("ব্যাকআপ")

All data lives only on the phone. If the phone is lost or broken, only a backup brings it back.
Open "ব্যাকআপ" from "হোম". It shows when the last backup was taken and whether the Drive auto
backup is on.

### 11.1 Take a backup

1. Tap "ব্যাকআপ নিন".
2. The phone's save screen opens with a name like `choto-dokan-backup-2026-12-19-1830.zip`.
   Choose where to save it (Downloads, Google Drive, a memory card) and save.
3. The app says "ব্যাকআপ সফল হয়েছে" with the number of products, customers, invoices and photos.

A backup holds all products with photos, customers, invoices, payments, the calculator history,
the shop details and the invoice PDF settings. It does not hold the login, the tips setting or
the Drive auto backup's account.

### 11.2 Restore

Restoring **replaces all current data** with the backup's data.

1. Tap "রিস্টোর করুন" and pick the file (from the phone or from Google Drive in the file picker).
2. The app checks the file first. A damaged file, a file that is not a Choto Dokan backup, or a
   backup from a newer app version is refused, and current data stays as it was.
3. "রিস্টোর করবেন?" shows the backup's date and counts. Tap "হ্যাঁ, রিস্টোর করুন".
4. The app closes and opens again by itself and says "রিস্টোর সফল হয়েছে".

Don't close the app while it works. If a restore fails partway, the old data is put back.

### 11.3 Undo a restore ("আগের তথ্য ফিরিয়ে আনুন")

Before every restore the app keeps a copy of the data it replaces. If the wrong file was
restored, open "ব্যাকআপ" and tap "আগের তথ্য ফিরিয়ে আনুন". It shows the copy's time and counts
and asks first. Only the latest copy is kept; bringing it back is itself a restore, so you can
switch back again.

<a id="drive-backup"></a>

### 11.4 Automatic Google Drive backup

"ব্যাকআপ" → "Google Drive-এ অটো ব্যাকআপ". Off until turned on.

- **Turn on:** "অ্যাকাউন্ট বেছে অটো ব্যাকআপ চালু করুন" → pick a Google account → allow Drive
  access on Google's screen.
- **What happens:** every night at 12 AM a daily backup goes to the "Choto Dokan backups" folder in
  that account's Google Drive. On the 1st of each month a monthly backup goes instead. After a
  monthly backup succeeds, the earlier daily backups are moved to Drive's bin (recoverable there
  for 30 days). Monthly backups are kept; delete old ones by hand in Drive if space runs short.
  File names look like `choto-dokan-daily-2026-12-22-0003.zip` and `choto-dokan-monthly-….zip`.
- **"এখনই Drive-এ ব্যাকআপ নিন"** runs one now. **"অ্যাকাউন্ট বদলান"** picks another account
  (or the same one, to give permission again). **"অটো ব্যাকআপ বন্ধ করুন"** stops it; files
  already in Drive stay.
- The screen shows the account, "শেষ দৈনিক ব্যাকআপ", "শেষ মাসিক ব্যাকআপ" and the last problem
  in words (no internet, Drive full, permission needed again, and so on).
- **Restore from Drive:** "রিস্টোর করুন" → in the file picker, Google Drive → Choto Dokan backups
  → the newest file. It is checked and restored like any other backup.

**Limits of the automatic backup**

- Needs internet and Google Play services. Without internet at midnight, the backup is made when
  the phone is next online (an hourly check, up to 4 tries a day).
- Android does not give ordinary apps an exact timer. The backup usually runs within minutes of
  12 AM, but can be later when the phone is idle, in battery saver, or on phones with strict
  battery settings. Force-stopping the app stops its jobs until it is opened again.
- **One-time Google setup is needed** before it can be turned on: the app's package name and
  signing key must be registered in Google Cloud. The steps are on the phone at the bottom of the
  auto backup screen (with this APK's own SHA-1 and a copy button) and in
  [09-google-drive-setup.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/09-google-drive-setup.md). Until then the screen says
  "এই অ্যাপের জন্য Google Drive সংযোগ এখনো তৈরি হয়নি …".
- While the Google Cloud app is in "Testing", only listed test users can sign in and Google may
  ask again about every 7 days; publishing it ("Publish app") stops that.
- A release build signed with a different key needs its own Android client in Google Cloud.

<a id="settings"></a>

## 12. Settings ("সেটিংস")

Open "সেটিংস" from the gear tab in the bottom bar, or from its tile on "হোম". Each card on the
screen has a small picture beside its heading.

### 12.1 Shop details ("দোকানের তথ্য")

| Field | Notes |
|---|---|
| "দোকানের নাম" | Up to 100 characters. Blank prints "ছোট দোকান" |
| "দোকানের ঠিকানা" | Up to 200 characters. Blank leaves it off the PDF |
| "দোকানের মোবাইল নম্বর" | Digits only, up to 15. Blank leaves it off the PDF |

Tap "দোকানের তথ্য সংরক্ষণ করুন". Leaving without saving drops the changes. Changes apply to PDFs
made after saving.

<a id="pdf-settings"></a>

### 12.2 Invoice PDF ("ইনভয়েস PDF সাজান")

| Choice | Default | Notes |
|---|---|---|
| "কাগজের মাপ" | A4 | A4, or A5 (half of A4, for small printers) |
| "কাস্টমারের মোবাইল নম্বর" | On | Print the customer's mobile number |
| "জমা ও বাকির হিসাব" | On | Print paid and due lines; off leaves উপমোট, ছাড় and মোট |
| "নিচে শেষের লেখা" | "কেনাকাটার জন্য ধন্যবাদ" | Closing line, up to 100 characters; blank prints nothing |

"নমুনা দেখুন" shows a sample with your choices; "সংরক্ষণ করুন" keeps them. These choices are
included in backups.

### 12.3 Sending invoices ("কাস্টমারকে ইনভয়েস পাঠানো")

"SMS-এ হিসাব পাঠানো" switch, off by default. On adds "SMS-এ হিসাব পাঠান" to the send dialog
([8.2](#send-to-customer)). WhatsApp needs no setting.

### 12.4 Tips ("ধাপে ধাপে টিপ")

"টিপ দেখান" switch. Turning it on again shows every screen's tips once more.

<a id="voice-settings"></a>

### 12.5 Voice ("বলে লেখা (ভয়েস)")

"বলে লিখুন" uses Google voice typing. To use it without internet, download the Bengali offline
pack once (needs internet once): Phone settings → Languages & input → Google voice typing →
Offline speech recognition → বাংলা (বাংলাদেশ) → Download. "ফোনের ভাষা ও ইনপুট সেটিংস খুলুন"
opens the phone's language settings. Menu names differ a little between phones.

### 12.6 About and log out

"অ্যাপের তথ্য" shows the version (for example "সংস্করণ: ১.০ (১)") and the Bengali font credit.
"লগ আউট" logs out after you confirm. Log out before giving the phone to someone else.

<a id="privacy"></a>

## 13. Privacy, permissions and internet use

| Permission | Used for | When |
|---|---|---|
| Internet | Only the automatic Google Drive backup | Only after it is turned on |
| Contacts (read) | Only to see whether a customer's number has WhatsApp | Asked the first time you send, after an explanation; can be refused |
| (no camera permission) | The phone's own camera app takes product photos | – |
| (no microphone permission) | Google voice typing listens, not the app | – |

- Android's own cloud backup of app data is switched off, so shop data never goes to Google
  unless you use the Drive auto backup or save a backup file there yourself.
- Everything else works offline and sends nothing anywhere.

<a id="good-to-know"></a>

## 14. Good to know

- **Money and numbers.** Amounts take up to 2 decimals; quantities are whole numbers; mobile
  numbers can be typed in Bengali or English digits. Numbers show in Bengali digits.
- **Nothing is deleted.** Products and customers are removed from the list, invoices are
  cancelled. Only the calculator history can be cleared.
- **Prices at the time of sale.** Each invoice keeps the product name, unit, sale price and cost
  price of that day, so later price changes don't change old invoices or reports.
- **Dates** follow the phone's clock. Keep the phone's date and time correct.
- **Large text.** Screens work with the phone's font size raised.

---

<a id="technical"></a>

## 15. Technical guide

### 15.1 Stack

| | |
|---|---|
| Platform | Android native, minSdk 26 (Android 8.0), target and compile SDK 35 |
| Language and UI | Kotlin, XML Views, Material Components, Navigation component. No Compose |
| Architecture | MVVM, single module, single Activity, manual dependency injection (no Hilt) |
| Storage | Room (SQLite) for data, SharedPreferences for settings, files for photos and PDFs |
| Background | WorkManager (Drive auto backup only) |
| Network | None except the Drive auto backup (Drive REST v3 over plain HTTPS, Play services auth for the token) |
| PDF | Android's `PdfDocument` with a bundled Noto Sans Bengali font. No PDF library |
| Version | 1.0 (versionCode 1) |

The decisions behind these are recorded as ADR-01 to ADR-21 in
[02-architecture.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/02-architecture.md). [CLAUDE.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/CLAUDE.md) lists the engineering rules.

### 15.2 Architecture

```
Fragment (XML View)  →  ViewModel (StateFlow<UiState> + one-off events)
                          →  Repository  →  DAO (Room)  →  SQLite
                          →  domain/ (plain Kotlin: money, dates, calculators, validators, parsers)
                          →  local stores (SharedPreferences, ImageStore)
```

- `ChotoDokanApp` (the Application) owns an `AppContainer` that builds the database,
  repositories and stores; a shared `ViewModelFactory` hands them to ViewModels.
- `MainActivity` hosts a `NavHostFragment` with the bottom bar; the nav graph starts on হোম and
  sends to লগইন when there is no session.
- Business logic lives in ViewModels, repositories and `domain/`, never in Fragments or Views.
  `domain/` has no Android imports, so it is unit-tested on the JVM.
- **Money is `Long` paisa** everywhere (৳১২.৫০ = 1250); `MoneyFormatter` and `MoneyParser` are
  the only conversions. Digits are stored in ASCII and shown in Bengali digits with South Asian
  grouping.
- Creating and cancelling an invoice each run in one Room transaction.
- Sending to the customer builds an Android intent for WhatsApp, WhatsApp Business or the SMS
  app (`share/`); the app never sends anything itself.

### 15.3 Data model

Room database `choto_dokan.db`, **version 1**, schema exported to
`app/schemas/com.chotodokan.app.data.db.AppDatabase/1.json`. Full details in
[03-database-schema.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/03-database-schema.md).

| Table | Main columns | Notes |
|---|---|---|
| `products` | name, sale_price_paisa, cost_price_paisa, unit, image_file, is_active | Removed products have `is_active = 0` |
| `customers` | name, phone, address, is_active | Removed customers have `is_active = 0` |
| `invoices` | invoice_number, customer_id (null for walk-in), customer_name/phone snapshots, invoice_date, subtotal/discount/total/paid paisa, status (ACTIVE or CANCELLED), cancelled_at, cancel_reason | Never deleted |
| `invoice_items` | invoice_id, product_id, product_name/unit snapshots, quantity, unit_price_paisa, unit_cost_paisa, line_total_paisa | Snapshots keep old invoices correct after price changes |
| `customer_payments` | customer_id, invoice_id (optional), amount_paisa, paid_at, note | Payments taken later |
| `calculations` | expression, result_text, created_at | Calculator history |

Every table also has `created_at` (and products and customers `updated_at`), in epoch
milliseconds. A customer's due is worked out from invoices and payments, not stored.

Outside the database:

| Where | What |
|---|---|
| `filesDir/product_images/<uuid>.jpg` | Product photos, downscaled to 1024 px, JPEG 80. A missing file shows a placeholder |
| `SettingsStore` (SharedPreferences) | Session, shop details, PDF choices, last backup time |
| `SendSettingsStore` | The SMS switch |
| `GuideStore` | Tips on/off and which screens have shown them |
| `AutoBackupStore` (`choto_dokan_auto_backup`) | Drive account, folder id, last daily and monthly backup times, last problem. Not in backups |
| `filesDir/safety_backup/` | The copy kept before the last restore |

**Schema changes:** bump the version, add a `Migration` to `ALL_MIGRATIONS` with a migration
test, build once and commit the new schema JSON. CI fails if the committed schema is out of
date. Destructive migration is never used.

**Backup file format** (`.zip`): `manifest.json` (format name and version, app and database
version, time, counts, shop details, PDF choices), `database/choto_dokan.db` and
`product_images/*.jpg`. Reading rules, limits and the restore steps are in
[07-backup-restore.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/07-backup-restore.md).

### 15.4 Build and test

Needs JDK 17 and the Android SDK (platform 35).

```
./gradlew assembleDebug        # debug APK, signed with app/debug-test.keystore
./gradlew testDebugUnitTest    # JVM and Robolectric tests (API 26 and 35)
./gradlew lintDebug
./gradlew assembleRelease      # R8-shrunk release APK, needs your own signing key
```

The release key goes in `keystore.properties` (not committed) or the `CHOTO_DOKAN_KEYSTORE…`
environment variables; see [08-release-checklist.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/08-release-checklist.md). Keep that key
safe: Android only installs updates signed with the same key.

The login is a username and a SHA-256 password hash in
`app/src/main/java/com/chotodokan/app/domain/auth/AuthCredentials.kt`. To set the owner's real
password, change the hash there and the test password in `MainActivityFlowTest` and the emulator
scripts (see the [README](https://github.com/vivasun01822/choto-dokan-app/blob/main/README.md#login)).

**Tests:** about 80 Kotlin test files under `app/src/test`, including flow tests for every area
(`InvoiceFlowTest`, `BackupFlowTest`, `DriveBackupFlowTest`, `InvoiceSendFlowTest`,
`GuideFlowTest`, `LayoutAccessibilityTest` and others) and plain unit tests for `domain/`.

**CI** (`.github/workflows/android.yml`, on every push):

1. Unit tests, the Room schema check, lint, the debug APK, a permission check (only the allowed
   permissions), and an R8 release APK signed with a throwaway key (checked to be under 10 MB).
2. Emulator runs on Android 8.0 (API 26) and Android 15 (API 35): install, log in, main flows,
   with a fake speech recogniser and a fake WhatsApp from `testing/` (never shipped), then checks
   on the invoice PDFs (fonts, pages, pictures).
3. The release APK's flows on emulators.

APKs, test reports and screenshots are uploaded as workflow artifacts.

### 15.5 Repository layout

```
choto-dokan-app/
├── app/
│   ├── build.gradle.kts
│   ├── schemas/                      Room schema JSON (committed)
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/chotodokan/app/
│       │   │   ├── ChotoDokanApp.kt, AppContainer.kt, MainActivity.kt, AppRestarter.kt
│       │   │   ├── data/
│       │   │   │   ├── db/           AppDatabase, Migrations
│       │   │   │   ├── entity/       Room entities and relations
│       │   │   │   ├── dao/          Product, Customer, Invoice, Payment, Report, Calculation DAOs
│       │   │   │   ├── repository/   One repository per area, plus Backup
│       │   │   │   ├── local/        SettingsStore, SendSettingsStore, GuideStore, AutoBackupStore, ImageStore
│       │   │   │   ├── backup/       Manifest JSON, AutoBackupRunner and Scheduler
│       │   │   │   └── drive/        DriveClient (REST v3), DriveAuthorizer
│       │   │   ├── domain/           Plain Kotlin: money, Bangla dates and digits, invoice maths,
│       │   │   │                     validators, report periods, chart, voice parser, backup rules
│       │   │   ├── pdf/              Invoice PDF content, renderer, exporter, print adapter
│       │   │   ├── share/            Send to WhatsApp or SMS, WhatsApp account lookup
│       │   │   └── ui/               auth, home, product, customer, invoice, report, calculator,
│       │   │                         backup, settings, guide (tips), common
│       │   └── res/                  layouts, strings.xml (all Bengali text), drawables, navigation, menu
│       └── test/                     JVM and Robolectric tests
├── docs/
│   ├── 01 … 09 *.md                  Developer documents (requirements to Drive setup)
│   ├── en/, bn/                      User guide in English and Bangla
│   ├── index.md                      Website home page
│   ├── _config.yml, _layouts/, assets/  Website settings, page layout and style
│   └── full-app-guide.md             This document
├── testing/                          Fake recogniser and fake WhatsApp for emulator tests
├── third_party/noto-sans-bengali/    Font and its licence (SIL OFL 1.1)
├── .github/workflows/android.yml     CI
├── .github/scripts/                  Emulator, PDF, permission and accessibility checks
├── CLAUDE.md                         Engineering rules
└── README.md
```

### 15.6 Developer documents

| File | About |
|---|---|
| [01-requirements.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/01-requirements.md) | What the owner asked for, and the decisions on open questions (A1 to A22) |
| [02-architecture.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/02-architecture.md) | ADR-01 to ADR-21, allowed dependencies, package layout |
| [03-database-schema.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/03-database-schema.md) | Tables, columns, indexes, queries |
| [04-navigation-and-ui.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/04-navigation-and-ui.md) | Screens, navigation and UI rules |
| [05-milestones.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/05-milestones.md) | Milestones 0 to 11 and their acceptance criteria |
| [06-android-risks.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/06-android-risks.md) | Android version risks |
| [07-backup-restore.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/07-backup-restore.md) | Backup format, restore steps, Drive auto backup |
| [08-release-checklist.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/08-release-checklist.md) | Signing key and release steps |
| [09-google-drive-setup.md](https://github.com/vivasun01822/choto-dokan-app/blob/main/docs/09-google-drive-setup.md) | One-time Google Cloud setup for Drive |

### 15.7 Known gaps

- The README's status section still lists only milestones 0 to 4, and the English and Bangla user
  guides (`docs/en`, `docs/bn`) still say the app has no internet permission and don't cover the
  Drive auto backup. This guide is up to date on both.
- No GitHub release has been made yet; APKs come from CI artifacts or a hand-signed build.
- The `docs/` folder is a GitHub Pages website (Jekyll, Primer theme with the app's own layout in
  `docs/_layouts/default.html` and colours in `docs/assets/css/style.scss`). It goes live once
  Pages is turned on for `main` and `/docs` in the repository's settings.
