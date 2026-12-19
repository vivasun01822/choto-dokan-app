# 1. Requirements analysis

## 1.1 Purpose
Choto Dokan helps one shop owner (about 60 years old) record products, make invoices, track customer dues and see sales and profit, without the internet and without complex screens.

## 1.2 User profile and design consequences
| User trait | Consequence |
|---|---|
| ~60 years old, limited smartphone experience | Large text, large buttons, every button labelled with words, at most one decision per screen |
| Reads Bengali | All UI, messages, numbers (৳১,২৫০) and PDFs in Bengali |
| Single user, own phone | Simple fixed login, stays logged in until logout |
| May type slowly | Voice entry for products, search instead of scrolling |
| Older/cheap phone | minSdk 26, small APK, low memory use, no background work |

## 1.3 Confirmed decisions
| Topic | Decision |
|---|---|
| Platform | Android native, Kotlin, XML Views, minSdk 26 |
| Architecture | MVVM, Room, Coroutines |
| Backend | None. Fully offline |
| Login | Fixed username and password, single user |
| Stock | Not tracked |
| Prices | Each product has a cost price (কেনা দাম) and a sale price (বিক্রি দাম) |
| Dues | Tracked. An invoice can be part-paid; later payments are recorded per customer |
| Calculation History | A big-button calculator; each finished calculation is saved and listed by date |
| Invoice output | In-app view and PDF (share/print) |
| Voice | Bengali speech recognition to fill product name and price |
| Camera | One photo per product |

## 1.4 Modules
1. **Authentication (লগইন)**: Fixed username/password. Wrong entry shows a clear Bengali message. Session persists until "লগ আউট".
2. **Dashboard (হোম)**: Today's sale, today's profit, total dues; large shortcut buttons: নতুন ইনভয়েস, রিপোর্ট, হিসাব, ব্যাকআপ, সেটিংস.
3. **Product management (পণ্য)**: Add, edit, search, archive (hide) products. Fields: name, sale price, cost price, unit, optional photo. Archived products remain in old invoices.
4. **Voice product entry**: A "বলে লিখুন" button on the product form. Spoken text such as "লাল বালতি একশো বিশ টাকা" fills name and price. The user always reviews before saving. Typing remains available.
5. **Invoice management (ইনভয়েস)**: Create (choose customer or walk-in, add products with quantity, optional discount, amount paid), list, view, share PDF, cancel with reason. Prices and names are snapshotted. No hard delete.
6. **Customer management (কাস্টমার)**: Add, edit, search, archive customers. Show due balance, invoice history, payment history; record a payment (টাকা জমা).
7. **Sales and profit reports (রিপোর্ট)**: Today, this month, custom date range: number of invoices, sales, discount, cost, profit, dues created, dues collected. Active invoices only (definitions in A14).
8. **Calculation history (হিসাব)**: Simple calculator (+ − × ÷, clear, backspace, =). Each "=" result is saved with time; history list with "সব মুছুন" (calculator history only).
9. **Backup and restore (ব্যাকআপ)**: Save everything (database + photos) as one file chosen by the user (phone storage, SD card, Drive app). Restore from such a file with confirmation.
10. **Settings (সেটিংস)**: Shop name, address and phone (for invoice header), logout, app version.

## 1.5 Out of scope (version 1)
Stock/inventory, multiple users or roles, cloud sync, any server or REST API, online payments, barcode scanning, GST/VAT tax rules, SMS sending, multiple shops, English UI.

## 1.6 Non-functional requirements
- Works fully offline; no INTERNET permission.
- Runs on Android 8.0+ phones with 2 GB RAM.
- Cold start < 2 s on a mid-range device; lists stay smooth with 5,000 invoices.
- No data loss on crash: every save is a single database transaction.
- Bengali renders correctly in UI and PDF (including conjuncts).

## 1.7 Ambiguities and proposed defaults
These do not block Milestone 1. Each proposed default is used unless the owner says otherwise.

| # | Question | Proposed default |
|---|---|---|
| A1 | Can the password be changed? | Fixed in v1 (as required). Can be added to Settings later without schema change. |
| A2 | Fractional quantities (e.g. 1.5 kg)? | Whole numbers only. Plastic goods are sold by piece, dozen or set. |
| A3 | Cancelling an invoice that was (part-)paid | Invoice is excluded from reports and dues; the paid amount is shown as "ফেরত দিতে হবে/ফেরত" on the cancelled invoice. No automatic refund record. |
| A4 | Can an invoice be edited after saving? | No. Cancel and create a new one (keeps history honest). |
| A5 | Walk-in customers and dues | Walk-in (সাধারণ ক্রেতা) invoices must be fully paid; dues need a saved customer. |
| A6 | Invoice number format | `YYYY-NNNN`, restarting each year, shown with Bengali digits. |
| A7 | Selling below cost | Allowed, with a warning colour on the line. |
| A8 | Sale price changes in the invoice | The sale price can be changed per line (bargaining); cost is copied from the product. |
| A9 | A later payment (টাকা জমা) was recorded against an invoice, and that invoice is then cancelled | **Decided by the owner (M2 review):** the payment is cancelled with the invoice. It stays in the database and in the customer's payment history, marked as void, and no longer reduces the due. The owner hands that money back in person; the cancel screen (M5) shows the amount to return (paid at the sale + later payments towards that invoice). Payments not linked to an invoice are unaffected. |
| A10 | Is the cost price (কেনা দাম) required? | **Decided by the owner (M3 review):** yes, both prices are required so profit reports (M8) are never silently wrong; ০ is accepted, and the message says "জানা না থাকলে ০ লিখুন". Selling below cost shows a warning on the form but is allowed (as A7). |
| A11 | Units | **Decided by the owner (M3 review):** chosen from large buttons: পিস (default), ডজন, সেট, জোড়া, কেজি. A product saved with another unit keeps it as an extra choice. More units can be added without a schema change. |
| A12 | Invoice PDF header before the shop info screen exists (M6 to M11) | **Decided by the owner (M6, 2026-12-16):** the header says "ছোট দোকান" with no address or phone line until the shop info screen in M11 fills them in. |
| A13 | What voice entry fills in (M7) | **Decided by the owner (2026-12-17, "Fill more by voice"):** voice fills the name, the বিক্রি দাম, the কেনা দাম and the unit, each only when it is spoken; the photo is always taken or picked by hand. A price is বিক্রি দাম unless কেনা / ক্রয় / খরচ is said with it ("কেনা নব্বই টাকা", "নব্বই টাকায় কেনা"); a second amount with no such word is not guessed. A unit (পিস, ডজন, সেট, জোড়া, কেজি) is taken only next to a price, after প্রতি, or after একক; "পাঁচ কেজি চাল" keeps the quantity in the name. What was heard replaces only the fields it fills; a part that was not heard leaves the field as it was. Nothing is saved until the owner taps "সংরক্ষণ করুন". The button is always shown, also when editing a product; on a phone with no speech recogniser it says "এই ফোনে ভয়েস চালু নেই, হাতে লিখুন". The words heard are shown under the button so the owner can compare. |
| A14 | What the report and the home cards count (M8) | **Decided by the owner (17 Dec 2026, M8 review: keep as proposed):** বিক্রি is what customers were charged, after the discount; ছাড় is shown on its own line. কেনা দাম (খরচ) is the cost price saved with each line at the sale × quantity. লাভ = বিক্রি − কেনা দাম; below zero it is shown as লোকসান, in words and in red. নতুন বাকি পড়েছে is what was left unpaid at the sale on the period's active invoices. বাকি আদায় (টাকা জমা) is the টাকা জমা received in the period, by the payment's own date, also towards older invoices; money paid at the sale is not counted again, and a payment towards an invoice that was later cancelled does not count (A9). Cancelled invoices are left out of every number and their count is shown in a note ("বাতিল ২টি ইনভয়েস এই হিসাবে ধরা হয়নি।"). Periods: আজ (the default), এই মাস (the whole calendar month) and তারিখ বাছুন (a start and an end day, both included, starting on the 1st of this month to today; days after today cannot be picked; picking a start after the end moves the end along, and the other way round). Days follow the phone's time zone. হোম shows আজকের বিক্রি (with today's invoice count), আজকের লাভ (or লোকসান) and মোট বাকি, which adds up only what customers owe (a customer the shop owes money to is not subtracted); its buttons are নতুন ইনভয়েস, রিপোর্ট and সেটিংস until হিসাব (M9) and ব্যাকআপ (M10) exist; since M9 হিসাব sits between রিপোর্ট and সেটিংস. |
| A15 | How the হিসাব calculator works (M9) | **Decided by the owner (17 Dec 2026, M9 review: keep as proposed):** × and ÷ are worked out before + and − (2 + 3 × 4 = 14); otherwise left to right. The answer is rounded to 2 decimal places (half up, like money: 10 ÷ 3 = ৩.৩৩); inside one calculation nothing is rounded early (10 ÷ 3 × 3 = ১০). A typed number takes up to 12 digits before the point and 2 after it; one calculation takes up to 20 numbers; an answer of 15 digits or more says "উত্তর অনেক বড়, দেখানো যায় না". Keys: ০ to ৯, ০০, দশমিক (.), + − × ÷, =, "মুছুন" (clears all) and "⌫ কাটুন" (removes the last digit or sign). A second sign in a row replaces the first; a sign first starts from ০. After "=": a sign carries on from the answer as shown, a digit starts a new calculation, ⌫ clears. "=" with no full calculation ("১২" or "১২ +") does nothing and saves nothing; pressing "=" again saves nothing more. Each answer is saved once, with the time, and the screen says "উত্তর ইতিহাসে জমা হয়েছে" under it; a calculation that failed (ভাগ by ০: "শূন্য (০) দিয়ে ভাগ করা যায় না", or too large) is not saved. Digits are Bengali with lakh/crore commas (১,২৫,০০০) on the screen and in the history. হিসাবের ইতিহাস lists "১২ × ৩৫ = ৪২০" with the date and time, newest first, with the count; rows are not tapped. "সব মুছুন" asks "হিসাবের পুরো ইতিহাস মুছে ফেলবেন? …" ("হ্যাঁ, সব মুছুন" / "না") and clears only the calculator history. |
| A16 | How backup and restore work (M10) | **Decided by the owner (18 Dec 2026, M10 review: add a button to bring back the safety copy, keep the rest as proposed):** "ব্যাকআপ নিন" opens the phone's own save screen with the name `choto-dokan-backup-YYYY-MM-DD-HHmm.zip`; the owner picks the place (Downloads, Google Drive, a memory card). The backup holds the whole database (products, customers, invoices with their lines, টাকা জমা, the হিসাব history), every product photo, and the shop's name, address and phone (from M11's settings) so the invoice PDF header comes back too; the login session and the last-backup time are not in it. On success the screen says "ব্যাকআপ সফল হয়েছে। ফাইলে আছে পণ্য ১২০টি, কাস্টমার ৩৫ জন, ইনভয়েস ৯০০টি, ছবি ১১০টি।" and shows "শেষ ব্যাকআপ: <date, time>"; a half-written file is deleted where the place allows it. "রিস্টোর করুন" opens the phone's file picker; the picked file is checked **before** anything is asked, so the question shows what the file holds: "বর্তমান সব তথ্য মুছে এই ব্যাকআপের তথ্য আসবে। নিশ্চিত?" with the backup's date and its counts of products, customers, invoices and photos ("হ্যাঁ, রিস্টোর করুন" / "না"). A file that is not a backup, is damaged, or comes from a newer app version is refused with a message that ends "বর্তমান তথ্য যেমন ছিল তেমনই আছে।". Extra unknown files inside a backup are skipped; a file name that points outside its folder refuses the whole file. Before replacing, the current data is copied to a safety copy inside the app (only the latest kept), with the time it was made and the shop details of that moment; it is put back if the replace fails. The owner asked on 2026-12-18 for a button to bring it back: once a restore has kept a copy, the ব্যাকআপ screen says "শেষ রিস্টোরের আগে ফোনে যে তথ্য ছিল, তার একটা কপি রাখা আছে (<date, time>)। …" and shows "আগের তথ্য ফিরিয়ে আনুন". The copy is checked like a backup file, then the question "আগের তথ্য ফিরিয়ে আনবেন?" shows its time and counts ("হ্যাঁ, ফিরিয়ে আনুন" / "না"); bringing it back is a restore like any other, so the data it replaces becomes the new safety copy and the owner can go back again. After the restart the app says "আগের তথ্য ফিরে এসেছে। রিস্টোরের আগে যা ছিল, সব আবার অ্যাপে আছে।". After the replace the app closes and opens again by itself, and says "রিস্টোর সফল হয়েছে। ব্যাকআপের সব তথ্য ফিরে এসেছে।", or, if the replace failed, that the old data was put back. Invoice PDFs made before the restore are deleted. While a backup or restore runs, a line under the buttons says what is happening, both buttons are off and Back does nothing. |
| A17 | The shop details and the rest of সেটিংস (M11) | **Decided by the owner (19 Dec 2026, M11 review: keep the defaults):** দোকানের নাম, ঠিকানা and মোবাইল নম্বর are all optional; whatever is left blank is left off the PDF, and a blank name prints "ছোট দোকান" (A12). The name takes up to 100 characters, the address up to 200 (up to 3 lines on screen), the phone the same rules as a customer's phone (digits only, up to 15, Bengali or English digits; spaces, dashes, brackets and a leading + are dropped) and is shown and printed in Bengali digits. "দোকানের তথ্য সংরক্ষণ করুন" saves and stays on সেটিংস with "দোকানের তথ্য সংরক্ষণ হয়েছে"; leaving without saving drops the changes without asking, as the product and customer forms do. Changes reach only PDFs made after saving (a PDF already shared is not changed). The details travel in the backup (A16). সেটিংস also shows how to download the Bengali offline speech pack with a button that opens the phone's language and input settings, the version ("সংস্করণ: ১.০ (১)"), a line on what the app does, the Bengali font's credit, and "লগ আউট" at the bottom. The first release is version 1.0 (version code 1). |
| A18 | The ইনভয়েস PDF choices (M11, asked for by the owner on 2026-12-19) | **Decided by the owner (19 Dec 2026, M11 review: keep the defaults):** a page of its own, opened from সেটিংস with "ইনভয়েস PDF সাজান", with four choices: paper A4 (default) or A5; the customer's mobile number printed (default on); জমা ও বাকি printed (default on; off leaves উপমোট, ছাড় and মোট); the closing line, "কেনাকাটার জন্য ধন্যবাদ" by default, any words up to 100 characters, or blank for none. Text is the same size on both papers. "নমুনা দেখুন" shows a made-up invoice with the choices before saving. Nothing changes until "সংরক্ষণ করুন"; leaving without saving drops the changes without asking. Choices reach only PDFs made after saving and travel in the backup. |
