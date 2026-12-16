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
  end
  H --> NI[নতুন ইনভয়েস]
  H --> R[রিপোর্ট]
  H --> K[হিসাব - ক্যালকুলেটর]
  H --> B[ব্যাকআপ ও রিস্টোর]
  H --> S[সেটিংস]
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
  C --> CF[কাস্টমার যোগ / সম্পাদনা]
  C --> CD[কাস্টমার বিস্তারিত]
  CD --> PAY[টাকা জমা]
  CD --> ID
  S --> L
```

- Bottom navigation has exactly four tabs, each with icon **and** text: হোম, পণ্য, ইনভয়েস, কাস্টমার.
- Secondary screens open full-screen with a labelled back button ("← ফিরে যান") in the toolbar; system back works everywhere.
- Login is shown only when not logged in; after login it is removed from the back stack.
- Until the dashboard milestone, হোম is a placeholder with one "সেটিংস" button, and সেটিংস holds only "লগ আউট" (with confirmation). Since M3 the পণ্য tab works and since M4 the কাস্টমার tab; ইনভয়েস still shows a short "শীঘ্রই আসছে"-style message.
- পণ্য (M3): list → পণ্য যোগ / সম্পাদনা (a secondary screen, tabs hidden). "সরানো পণ্য দেখুন" opens the archived list (same screen, no search); tapping a row there opens the form with "আবার তালিকায় আনুন".
- কাস্টমার (M4): list → কাস্টমারের হিসাব (detail) → "তথ্য বদলান" (form) or "টাকা জমা" (payment); "নতুন কাস্টমার" opens the form directly. All three are secondary screens (tabs hidden). "সরানো কাস্টমার দেখুন" opens the archived list (same screen, no search); tapping a row there opens the detail, and "তথ্য বদলান" → "আবার তালিকায় আনুন" brings them back. "টাকা জমা" is shown only while the customer owes something. The payment screen takes an optional invoice (used from ইনভয়েস বিস্তারিত in M5). The link from a customer's invoice row to ইনভয়েস বিস্তারিত comes with that screen in M5.

## 4.2 Screens
| Screen | Content | Primary action |
|---|---|---|
| হোম | Cards: আজকের বিক্রি, আজকের লাভ, মোট বাকি. Big buttons below | নতুন ইনভয়েস |
| পণ্য list | Search box, list rows with photo (or placeholder), name, "৳১২০ / পিস"; "সরানো পণ্য দেখুন" | নতুন পণ্য |
| পণ্য form | Photo, "ছবি তুলুন", "গ্যালারি থেকে ছবি নিন", "ছবি সরান"; name, বিক্রি দাম, কেনা দাম, unit buttons; "তালিকা থেকে সরান" (with confirmation) or "আবার তালিকায় আনুন"; "বলে লিখুন" comes in M7 | সংরক্ষণ করুন |
| ইনভয়েস list | Date filter (আজ / এই মাস / সব), rows: number, customer, total, status | নতুন ইনভয়েস |
| নতুন ইনভয়েস | Customer line, items list with − / + quantity, subtotal, ছাড়, মোট, জমা, বাকি | ইনভয়েস তৈরি করুন |
| ইনভয়েস বিস্তারিত | Full invoice view; বাতিল badge if cancelled | PDF শেয়ার |
| কাস্টমার list | Search (name or phone), rows with name, phone and "বাকি ৳…" / "বাকি নেই" / "কাস্টমার পাবেন ৳…"; "সরানো কাস্টমার দেখুন" | নতুন কাস্টমার |
| কাস্টমার বিস্তারিত | Name, phone, address, due; invoices (number, date, total, বাকি ছিল, "বাতিল"); payments (date, amount, note, invoice, a line when a cancelled invoice voids it); "তথ্য বদলান" | টাকা জমা |
| কাস্টমার form | Name, মোবাইল নম্বর, ঠিকানা; "তালিকা থেকে সরান" (with confirmation) or "আবার তালিকায় আনুন" | সংরক্ষণ করুন |
| টাকা জমা | "সর্বোচ্চ জমা নেওয়া যাবে: ৳…", amount, note | জমা সংরক্ষণ করুন |
| রিপোর্ট | Period chips, totals table | — |
| হিসাব | Display + 4×5 big keys; link to ইতিহাস | = |
| ব্যাকআপ | Last backup date, two big buttons | ব্যাকআপ নিন / রিস্টোর করুন |
| সেটিংস | Shop name, address, phone, version, লগ আউট | সংরক্ষণ করুন |

## 4.3 UI rules
- Body text ≥ 18sp, list titles ≥ 20sp, headings/amounts ≥ 24sp. Respect system font scale; layouts tested at 1.3×.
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
