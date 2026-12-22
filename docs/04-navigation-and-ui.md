# 4. Navigation and UI

## 4.1 Screen map
```mermaid
flowchart TD
  L[লগইন] --> H
  subgraph Bottom navigation
    H[হোম]
    P[পণ্য]
    I[ইনভয়েস]
    C[কাস্টমার]
    S[সেটিংস]
  end
  H --> NI[নতুন ইনভয়েস]
  H --> R[রিপোর্ট]
  H --> K[হিসাব - ক্যালকুলেটর]
  H --> B[ব্যাকআপ ও রিস্টোর]
  H --> S
  K --> KH[হিসাবের ইতিহাস]
  P --> PF[পণ্য যোগ / সম্পাদনা]
  PF --> V[বলে লিখুন - ভয়েস]
  PF --> CAM[ছবি তুলুন]
  I --> NI
  I --> ID[ইনভয়েস বিস্তারিত]
  NI --> SP[পণ্য বাছাই]
  NI --> SC[কাস্টমার বাছাই]
  NI --> ID
  ID --> PDF[PDF শেয়ার / প্রিন্ট]
  ID --> X[ইনভয়েস বাতিল]
  ID --> PAY2[টাকা জমা]
  SC --> CF2[নতুন কাস্টমার]
  C --> CF[কাস্টমার যোগ / সম্পাদনা]
  C --> CD[কাস্টমার বিস্তারিত]
  CD --> PAY[টাকা জমা]
  CD --> ID
  S --> L
```

- Since A20, হোম has a "বিক্রির গ্রাফ" card between "নতুন ইনভয়েস" and আজকের বিক্রি: chips "৭ দিন" (default), "এই মাস" and "তারিখ বাছুন" (with "শুরু: …" and "শেষ: …" date buttons, as on রিপোর্ট), the picked bar's date and sales (the newest at first), a bar graph (tap a bar to pick it), and the period's total ("এই সময়ে কোনো বিক্রি নেই।" when there were none). Up to 31 days give a bar a day, up to 26 weeks a bar a week, longer a bar a month. The graph is a custom view drawn to the card's width; its height is kept to a share of the screen.
- ধাপে ধাপে টিপ (A20): while the tips are on (default), the first visit to a screen darkens it and points, one view at a time, at what to do there, in a card with "টিপ ১ / ৬", the tip, "পরের টিপ" (last: "বুঝেছি") and "টিপ আর দেখাবেন না". Every screen after login has tips (`ui/guide/GuideTours.kt`). সেটিংস has the switch "টিপ দেখান" under "ধাপে ধাপে টিপ".
- Bottom navigation has exactly five tabs, each with icon **and** text: হোম, পণ্য, ইনভয়েস, কাস্টমার, সেটিংস (সেটিংস since A22; before that it was only a button on হোম). The সেটিংস tile on হোম stays and opens the same tab. Back from any tab other than হোম returns to হোম. ইনভয়েস PDF, opened from সেটিংস, is a secondary screen (tabs hidden) and Back returns to the সেটিংস tab.
- Secondary screens open full-screen with a labelled back button ("← ফিরে যান") in the toolbar; system back works everywhere.
- Login is shown only when not logged in; after login it is removed from the back stack.
- Since M8, হোম shows "নতুন ইনভয়েস" on top, then the cards আজকের বিক্রি (with "আজ ৩টি ইনভয়েস"), আজকের লাভ (আজকের লোকসান in red when below zero) and মোট বাকি ("কাস্টমারদের কাছে পাওনা"), then "রিপোর্ট", "হিসাব" (since M9), "ব্যাকআপ" (since M10) and "সেটিংস"; the page scrolls on small screens and the numbers update while it is open. সেটিংস held only "লগ আউট" (with confirmation) until M11; since M11 it shows the shop details (দোকানের নাম, ঠিকানা, মোবাইল নম্বর, with "দোকানের তথ্য সংরক্ষণ করুন"), a button "ইনভয়েস PDF সাজান" to its own ইনভয়েস PDF page (paper size A4 or A5, the customer's mobile number and the জমা ও বাকি lines on or off, the closing line, "নমুনা দেখুন" for a made-up invoice in the print preview, and "সংরক্ষণ করুন" at the bottom), the note and button for the Bengali offline speech pack, the version and app information, and "লগ আউট" at the bottom; the page scrolls. Since M3 the পণ্য tab works, since M4 the কাস্টমার tab and since M5 the ইনভয়েস tab.
- রিপোর্ট (M8, a secondary screen): chips আজ / এই মাস / তারিখ বাছুন (default আজ; the choice and the picked days survive process death). তারিখ বাছুন shows "শুরু: ০১/১২/২০২৬" and "শেষ: ১৭/১২/২০২৬" buttons that open the system date picker (no future days). Under the period line ("১৭/১২/২০২৬ তারিখের হিসাব" or "০১/১২/২০২৬ থেকে ১৭/১২/২০২৬ পর্যন্ত হিসাব") a table: ইনভয়েস, বিক্রি (ছাড়ের পরে), ছাড় দেওয়া হয়েছে, কেনা দাম (খরচ), লাভ or লোকসান (in red), নতুন বাকি পড়েছে, বাকি আদায় (টাকা জমা); a note for cancelled invoices left out, "এই সময়ে কোনো বিক্রি নেই।" when empty, and one line explaining লাভ and বাকি আদায় (A14).
- পণ্য (M3): list → পণ্য যোগ / সম্পাদনা (a secondary screen, tabs hidden). "সরানো পণ্য দেখুন" opens the archived list (same screen, no search); tapping a row there opens the form with "আবার তালিকায় আনুন".
- হিসাব (M9, a secondary screen): the calculator and, from its "হিসাবের ইতিহাস" button, the history. What is on the display survives process death; each answer is saved once on "=" (A15).
- কাস্টমার (M4): list → কাস্টমারের হিসাব (detail) → "তথ্য বদলান" (form) or "টাকা জমা" (payment); "নতুন কাস্টমার" opens the form directly. All three are secondary screens (tabs hidden). "সরানো কাস্টমার দেখুন" opens the archived list (same screen, no search); tapping a row there opens the detail, and "তথ্য বদলান" → "আবার তালিকায় আনুন" brings them back. "টাকা জমা" is shown only while the customer owes something. The payment screen takes an optional invoice (used from ইনভয়েস বিস্তারিত). Since M5, tapping an invoice row on কাস্টমারের হিসাব opens ইনভয়েস বিস্তারিত.
- ইনভয়েস (M5): list (আজ / গতকাল / ৭ দিন / এই মাস / গত মাস / সব / তারিখ বাছুন, A21; default আজ, kept across process death) → ইনভয়েস বিস্তারিত → "ইনভয়েস বাতিল করুন" (cancel screen) or "টাকা জমা" (payment towards this invoice, shown only while something is left on it). "নতুন ইনভয়েস" (list or হোম) opens the new invoice screen, which opens পণ্য বাছাই and কাস্টমার বাছাই (both reuse the search lists; কাস্টমার বাছাই also has "সাধারণ ক্রেতা (নাম ছাড়া)" and "নতুন কাস্টমার"). After saving, the new invoice's details open and Back goes to the list, not the finished form. Leaving a started new invoice (Back or "← ফিরে যান") asks "ইনভয়েসটি এখনো তৈরি হয়নি। বাদ দিয়ে বের হতে চান?". All of these are secondary screens (tabs hidden).
- New invoice details: the customer starts as সাধারণ ক্রেতা (walk-in), who must pay the full total, so জমা is hidden for them. For a saved customer জমা must be typed (০ allowed), with a "পুরো টাকা জমা" shortcut. Picking a product twice adds one to its quantity. The quantity button opens a number dialog (১ to ৯৯,৯৯৯); "দাম বদলান" changes the price for this invoice only and warns when it is below the cost price. Field errors appear after the first "ইনভয়েস তৈরি করুন". The draft survives process death.
- Cancel: the screen shows the total and the cash to hand back (A9), needs a reason (up to ২০০ characters), then asks "হ্যাঁ, বাতিল করুন" / "না". A cancelled invoice stays in the list and on its detail screen in red with "বাতিল", the date, the reason and the amount to hand back.

## 4.2 Screens
| Screen | Content | Primary action |
|---|---|---|
| হোম | নতুন ইনভয়েস on top; বিক্রির গ্রাফ (A20: ৭ দিন / এই মাস / তারিখ বাছুন); cards: আজকের বিক্রি, আজকের লাভ (or লোকসান), মোট বাকি; then রিপোর্ট, সেটিংস (M8) | নতুন ইনভয়েস |
| পণ্য list | Search box, list rows with photo (or placeholder), name, "৳১২০ / পিস"; "সরানো পণ্য দেখুন" | নতুন পণ্য |
| পণ্য form | Photo, "ছবি তুলুন", "গ্যালারি থেকে ছবি নিন", "ছবি সরান"; name, বিক্রি দাম, কেনা দাম, unit buttons; "তালিকা থেকে সরান" (with confirmation) or "আবার তালিকায় আনুন"; "বলে লিখুন" (M7) with a hint, then a box showing "শুনেছি: “…”" and what was filled (name, বিক্রি দাম, কেনা দাম, unit) or why nothing was | সংরক্ষণ করুন |
| ইনভয়েস list | Date filter in one row of chips that slides sideways (আজ / গতকাল / ৭ দিন / এই মাস / গত মাস / সব / তারিখ বাছুন, A21); at the top of the list, scrolling away with the rows: for তারিখ বাছুন the শুরু and শেষ buttons, a card with the count and sales total of the days shown (cancelled counted apart) and the days themselves; an empty list offers "সব ইনভয়েস দেখুন"; rows: number and date, customer (or সাধারণ ক্রেতা), total, "বাতিল" in red | নতুন ইনভয়েস |
| নতুন ইনভয়েস | Customer line ("কাস্টমার বাছাই করুন"), items with দাম / unit, "দাম বদলান", − quantity +, line total, "সরান"; ছাড়, জমা, "পুরো টাকা জমা"; উপমোট, ছাড়, মোট, জমা, বাকি | ইনভয়েস তৈরি করুন |
| পণ্য বাছাই / কাস্টমার বাছাই | Search list; for customers also "সাধারণ ক্রেতা (নাম ছাড়া)" and "নতুন কাস্টমার" | tap a row |
| ইনভয়েস বিস্তারিত | Number, date, customer and phone as sold, lines (name, quantity × price, total), উপমোট, ছাড়, মোট, জমা, বিক্রির সময় বাকি, later payments towards it; বাতিল box (date, reason, amount to hand back) | টাকা জমা; ইনভয়েস বাতিল করুন; PDF শেয়ার করুন (system share sheet with the PDF, e.g. WhatsApp) and প্রিন্ট করুন (system print screen, A4), also for a cancelled invoice; both disabled with "PDF তৈরি হচ্ছে…" while the PDF is made; "কাস্টমারের নম্বরে পাঠান" under the customer, only when there is a number (ADR-20): WhatsApp / WhatsApp Business with the PDF, or SMS with the totals (only when turned on in সেটিংস), whichever the phone has, with a note on what is missing |
| ইনভয়েস বাতিল | Total, cash to hand back, reason | ইনভয়েস বাতিল করুন (then confirm) |
| কাস্টমার list | Search (name or phone), rows with name, phone and "বাকি ৳…" / "বাকি নেই" / "কাস্টমার পাবেন ৳…"; "সরানো কাস্টমার দেখুন" | নতুন কাস্টমার |
| কাস্টমার বিস্তারিত | Name, phone, address, due; invoices (number, date, total, বাকি ছিল, "বাতিল"); payments (date, amount, note, invoice, a line when a cancelled invoice voids it); "তথ্য বদলান" | টাকা জমা |
| কাস্টমার form | Name, মোবাইল নম্বর, ঠিকানা; "তালিকা থেকে সরান" (with confirmation) or "আবার তালিকায় আনুন" | সংরক্ষণ করুন |
| টাকা জমা | "সর্বোচ্চ জমা নেওয়া যাবে: ৳…", amount, note | জমা সংরক্ষণ করুন |
| রিপোর্ট | Period chips (আজ / এই মাস / তারিখ বাছুন), start and end day buttons, totals table, cancelled note (M8) | — |
| হিসাব | Display (the calculation, or "১২ × ৩৫ =" over the answer; an error in words; "উত্তর ইতিহাসে জমা হয়েছে"), "হিসাবের ইতিহাস" button, 4×5 big keys: মুছুন, ⌫ কাটুন, ÷, × / ৭ ৮ ৯ − / ৪ ৫ ৬ + / ১ ২ ৩ . / ০ ০০ = (M9, A15) | = |
| হিসাবের ইতিহাস | "মোট ৩টি হিসাব, নতুনটি উপরে", rows "১২ × ৩৫ = ৪২০" with date and time, the empty text | সব মুছুন (then confirm) |
| ব্যাকআপ | Last backup date ("শেষ ব্যাকআপ: …" or "এখনো কোনো ব্যাকআপ নেওয়া হয়নি"), what a backup holds and where to keep it, two big buttons, after a restore the time of the safety copy and "আগের তথ্য ফিরিয়ে আনুন", a progress line while working, the result or the reason it failed below (M10, A16) | ব্যাকআপ নিন / রিস্টোর করুন; the restore question "রিস্টোর করবেন?" with the backup's date and counts: হ্যাঁ, রিস্টোর করুন / না |
| সেটিংস | Shop name, address, phone; a button to ইনভয়েস PDF; offline voice note with a button to the phone's language settings; version and app information; লগ আউট (M11) | দোকানের তথ্য সংরক্ষণ করুন |
| ইনভয়েস PDF | কাগজের মাপ (A4 / A5); কাস্টমারের মোবাইল নম্বর and জমা ও বাকির হিসাব on or off; নিচে শেষের লেখা; নমুনা দেখুন (M11) | সংরক্ষণ করুন |

## 4.3 UI rules
- Body text ≥ 18sp, list titles ≥ 20sp, headings/amounts ≥ 24sp. Respect system font scale; layouts tested at 1.3×. One exception: the words under the bottom tabs are 15sp (each sits under its picture), asked for by the owner on 2026-12-22 because five tabs at 18sp looked crowded (A22).
- Touch targets ≥ 56dp high; primary buttons full-width, 64dp high.
- Every button has text. Icons only accompany text.
- One primary action per screen, placed at the bottom within thumb reach.
- High contrast (WCAG AA), no information by colour alone (cancelled = red **and** "বাতিল" label).
- Numeric inputs use the number keyboard; amounts shown as ৳ with Bengali digits.
- Destructive or irreversible actions (cancel invoice, restore, logout) need a confirmation dialog with plain-language buttons ("হ্যাঁ, বাতিল করুন" / "না").
- Every save shows a Snackbar/Toast in Bengali, e.g. "পণ্য সংরক্ষণ হয়েছে".
- Empty states explain what to do: "এখনো কোনো পণ্য নেই। নিচের বোতাম চাপুন।"
- No swipe-only gestures, no long-press-only actions, no hidden overflow menus for core tasks.

## 4.4 Bengali glossary
| Concept | Bengali |
|---|---|
| Product | পণ্য |
| Customer | কাস্টমার |
| Invoice | ইনভয়েস |
| Sale price / Cost price | বিক্রি দাম / কেনা দাম |
| Quantity | পরিমাণ |
| Subtotal / Discount / Total | উপমোট / ছাড় / মোট |
| Paid / Due | জমা / বাকি |
| Profit | লাভ |
| Save / Cancel / Edit | সংরক্ষণ করুন / বাতিল / সম্পাদনা |
| Search | খুঁজুন |
| Walk-in customer | সাধারণ ক্রেতা |
| Backup / Restore | ব্যাকআপ / রিস্টোর |
| Login / Logout | লগইন / লগ আউট |
| Today / This month | আজ / এই মাস |

## 4.5 Message examples
| Situation | Message |
|---|---|
| Wrong password | ইউজারনেম বা পাসওয়ার্ড ভুল হয়েছে |
| Empty required field | পণ্যের নাম লিখুন |
| Invoice saved | ইনভয়েস তৈরি হয়েছে |
| Database error | সংরক্ষণ করা যায়নি, আবার চেষ্টা করুন |
| Voice not available | এই ফোনে ভয়েস চালু নেই, হাতে লিখুন |
| Photo missing | ছবি পাওয়া যায়নি |
| Backup done | ব্যাকআপ সফল হয়েছে |

## 4.6 Look and layout (2026-12-20, asked for by the owner: smoother, modern, easy, 100% responsive)
One design for every screen, set in `themes.xml`, `colors.xml` and a few drawables, so new screens get it for free:
- **Colours:** teal for actions, a soft grey-green page background (`app_background`), white cards, rows and boxes on it with round corners (16dp) and a light edge. Every Material 3 colour role is set, so nothing falls back to the library's purple (chips, the selected tab, dialogs, switches). Red stays only for বাতিল, errors and destructive buttons, always with words.
- **Toolbar:** the screen's name at title size (22sp), up to two lines and never broken inside a word; "← ফিরে যান" is compact so the name has room.
- **Lists:** each row is a white card with a small gap (`bg_row_card`), the whole card is the touch target.
- **Fixed buttons at the bottom:** on a white bar with a thin line above (`bg_bottom_bar`). At most one row of two buttons side by side (secondary left, main right) plus, where needed, one full-width button, so the page keeps room on a small phone; a button's words may wrap onto a second line at large text, and the two stay the same height.
- **ইনভয়েস বিস্তারিত:** customer, lines and totals in white boxes; "প্রিন্ট করুন" and "PDF শেয়ার করুন" side by side at the bottom, "টাকা জমা" under them; "ইনভয়েস বাতিল করুন" moved to the end of the page as a red-edged button (it still asks before cancelling).
- **হোম:** "নতুন ইনভয়েস" with a + sign; today's sales card in soft teal; রিপোর্ট, হিসাব, ব্যাকআপ and সেটিংস as four tiles, two to a row, a picture over the word.
- **Choice chips** (৭ দিন / এই মাস / তারিখ বাছুন on হোম, the রিপোর্ট periods) wrap onto a second line instead of running off the screen; the ইনভয়েস date filter has seven chips, so it is one row that slides sideways with a faded edge, and the chosen chip slides into view (A21); the chosen one is filled teal with white words.
- **Text boxes:** white with round corners; the box's name stays short ("ঠিকানা", "জমা (টাকা)") and the rest ("না থাকলে খালি রাখুন", "কিছু না দিলে ০ লিখুন") is shown under the box, so large text never cuts the name with "…".
- **রিপোর্ট table:** the name and the amount each get a share of the width, so a big amount can no longer squeeze the name into a narrow column.
- **Dialogs:** white, and long answers ("হ্যাঁ, লগ আউট করুন") wrap instead of being cut.
- **Small touches (2026-12-21):** a small picture beside আজকের বিক্রি, আজকের লাভ and মোট বাকি; a picture above the empty-list text; "বাতিল" on an invoice row as a pale red pill (still in words); phone numbers and invoice dates in grey so names and amounts stand out; the picked-dates buttons on হোম open and close smoothly.
- **সেটিংস as a tab (A22, 2026-12-21):** a gear in the bottom bar opens সেটিংস with the tabs still shown and no "← ফিরে যান"; each card's heading has a small teal picture (shop, page, bulb, speech bubble, microphone, i) and "লগ আউট" a door picture beside its words. Nothing on the page works differently. The tab words are 15sp, the pictures 24dp and the bar 72dp high (owner, 2026-12-22: less crowded).
- **Sizes:** every rule in 4.3 still holds (text ≥ 18sp except the bottom tab words, touch ≥ 56dp, words on every button, text grows with the phone's text size). On wide screens (≥ 600dp, ≥ 840dp: tablets, a phone turned sideways) the side margin grows (`values-w600dp`, `values-w840dp`) so forms and lists don't stretch edge to edge.
- **Checked on:** the CI large-text tour (480×800 phone at 1.3× text, API 26 and 35) with every page's picture; a manual run with `shots_in_log` prints the pictures into the log.
