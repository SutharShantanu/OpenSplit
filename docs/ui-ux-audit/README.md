# OpenSplit UI and UX audit

Android · `payment-detection` · [e49bc3a][revision] · 7 December 2026

**Fix the settlement flow first.** OpenSplit already has a recognizable visual language. On an expense detail, a reader can see who paid ₹2,400 and that each of three people owes ₹800. The same clarity breaks down when someone records a payment. The form can change the amount, currency, payment method or direction while the confirmation confidently says the money was sent.

The review follows Figma’s seven principles and its advice on feedback, clear copy, shortcuts and screen sizes. The practical question throughout was whether someone could answer **who owes whom, how much, in which group and currency, and what will happen if I tap this?** [Figma’s UI design principles][figma]

## Findings to fix first

These findings either misrepresent money, prevent recovery, or make an action inaccessible. Monetary examples below use local test data.

| Priority | What happened | Change and acceptance condition |
| --- | --- | --- |
| High · Settlement amount and method | In a USD group with no previous payment method, the form highlighted **Cash**. I entered `12,50`. The form accepted it, wrote **USD 1,250.00** with method **UPI**, then displayed “via UPI Transfer.” The group and currency were absent from the entry screen. The parser strips every comma, and the method selector can highlight its first visible choice while retaining an unavailable method. [Amount parsing][amount] · [Method selector][method] | Show the group and ISO currency beside a persistently labeled amount. Parse valid locale-specific amounts and explain ambiguous separators before enabling Save. Initialize the saved method from the same supported choices the user sees. Test decimal-comma and decimal-point locales, USD Cash, JPY and three-decimal currencies. |
| High · Recording versus transferring money | With an INR payee who had no UPI ID, saving produced **“You paid Rahul”** and **“AMOUNT SENT.”** With a valid ID the handler opens a chooser and immediately submits the ledger entry. A failed repository write left Save disabled and the form locked. On success, **View receipt** and **Back to group** invoke the same navigation callback. [Payment action][pay] · [Write result][write] · [Receipt button][receipt] | Give **Open UPI app** and **Record a payment already made** distinct actions. Returning from a chooser must leave the ledger untouched until payment is confirmed. On a successful ledger write, say “Payment recorded,” show the actual method, and open that record from the receipt button. On failure, restore the editable draft and offer Retry. |
| High · Detected payments | I supplied a detected **₹850 received from Sam**, used its Settle up action, chose the available USD group, selected Cash and saved. OpenSplit recorded **me paying Sam USD 850** and marked the detection Added. Before saving, it called the detected amount “Full Balance.” The handoff carries the number and detection ID but drops direction and currency. [Review card][detect] · [Handoff][handoff] · [Save completion][detectdone] | Keep direction, INR and counterparty visible through review. A credit should start with the user as recipient. Restrict group choices to the source currency or require an explicit conversion. Describe the imported figure as the detected amount. A ₹850 credit must never silently become an $850 debit. |
| High · Balance headlines and breakdowns | The Groups fixture says **“You are owed in total ₹1,800”** above **₹2,100 owed to you** and **₹300 you owe**. With ₹600 on each side, the shared card showed **“All settled up”** and **“Settled.”** In another check, Sam’s **$9** debt in People appeared as **₹9** under Groups → You owe → By Friend. The breakdown borrows a value from another currency, then formats it in the default currency. [Balance headline][hero] · [Currency fallback][fallback] · [Breakdown amount][breakamount] | Lead with “Net balance · INR.” Keep “You owe” and “Owed to you” underneath. Show “All settled” only when no obligations remain in scope. Pass the selected currency into the breakdown and keep the currency attached to each amount. Check offsetting debts, mixed currencies and a zero-net account on the home widget too. |
| High · Personal and group payment history | I opened a group history containing one payment, **Rahul paid Priya ₹500**, as a third member. The screen showed **“Received from Rahul,” +₹500** and included the row under **Received**. The export’s Received filter correctly requires the viewer to be the recipient. Separately, Friend balance can prefill a person’s combined balance across several groups into the first matching group. [History row][historyrow] · [Received total][historytotal] · [Export filter][exportfilter] · [Person settlement][personsettle] | Distinguish payments I sent, payments I received and payments between other members. Show both names for the third case. On the person screen, show the group and its own outstanding amount before recording. A payment between two other members must add zero to my Received total, and the screen and export must agree. |
| High · First-run permissions with large text | In a **320 × 640 dp** render at **200% Compose font scale**, the primer used the available height on its icon, heading and introduction. “Grant All Permissions” and “Not now” both had zero-height visible bounds. The top-bar Skip remained usable. The card cannot scroll. [Permission layout][primer] | Ask for camera when scanning, contacts when picking a contact, and alerts when enabling notifications. If the primer stays, use a scrollable body and keep its actions reachable. Verify the last permission, the grant action and the skip action at the same size. |

![Two captures from the same USD fixture. On the left the editable amount reads 12,50 and Cash is selected. On the right the confirmation says $1,250.00 via UPI Transfer.](record-payment.png)

*One settlement before and after Save. The test repository captured the same amount and method shown on the confirmation.*

## Visual critique through Figma’s seven principles

| Principle | Where the design helps or gets in the way | Design direction |
| --- | --- | --- |
| **Hierarchy** | In Group detail, **₹9,300 group total spending** sits beside a prominent Settle up button. My **₹300 debt** was visible in the previous screen’s group row. Filtering and exporting each get a top and bottom control. The primary expense action is a small plus. [Group actions][gactions] · [Spending card][gspend] | Lead the group with my position and the named person I can pay or collect from. Give **Add expense** a visible label. Keep total group spending as context and put each secondary action in one predictable location. |
| **Progressive disclosure** | On the first manual-entry viewport I saw amount, description, category, date, time, notes, receipt and repeat. Payer, participants, split and Save were farther down. New expenses open on AI entry when available, including a prefilled amount. “All” appears in the category picker and I successfully saved it as the category of a ₹900 expense. [Entry mode][entrymode] · [Form layout][form] · [Categories][category] | Put amount, description, payer and a compact split summary first, with Save within reach. An equal lunch split should fit this path. Expand for different shares, receipt, date or recurrence. Keep AI and scanning as shortcuts and take a detected amount straight to review. Reserve “All” for filtering lists. |
| **Consistency** | The five labeled dashboard destinations work well. The same plus means a four-action Create menu on Groups and direct Add expense inside a group. The method menu offers UPI even on a non-INR group. Copy also moves between Settle up, Record Payment and Save Settlement inside one flow. [Dashboard menu][fab] · [Group payment options][gmethod] | Give the same glyph the same immediate effect wherever possible. Put a visible name on a multi-action menu. Use “Settle up” to enter the flow and “Record payment” for the ledger action. Offer methods applicable to the group. |
| **Contrast** | The sage palette and fixed-width amounts make the ledger easy to scan. Positive and negative People rows use words as well as color in both theme samples. The editable settlement placeholder measured **2.01:1** in the light render, sampling the solid glyph interior (**#AAB0A2**) against the field surface (**#F1F5EA**). Android recommends at least **3:1** for large text. [Amount styling][placeholder] · [Android contrast guidance][android] | Keep the existing financial colors. Increase contrast for the editable zero and retain a visible field label after typing. Measure the resulting foreground against its actual surface in light, dark and wallpaper themes. |
| **Accessibility** | The settlement amount’s merged Compose node exposed an editable value and “0.00,” with no amount or currency label. The visible title is a separate node. Elsewhere, swipe rows expose accessibility actions and chart bars expose spoken values and selection. [Amount field][textfield] · [Swipe actions][swipe] · [Chart bars][bars] | Give the editable field a name such as “Amount in US dollars.” Check focus order through payer, recipient, amount, method and Save. Validate with TalkBack on a device, including an error and a changed currency. |
| **Proximity** | In the Groups list, member count, currency and date are grouped immediately beneath the name, with the personal debt on another line. In Insights, the spend basis sits in a small badge while the large headline says “Total Spent.” In the fixture the same ₹4,781.20 appears again immediately in Month summary. [Group row][grow] · [Insights headline][insights] | Pair each group name with my balance on the first line. Pair an Insights number with what it actually measures, e.g. **“Your share this month.”** Use the next card for the change and its cause. |
| **Alignment and available space** | Amounts align well along the trailing edge of expense rows. On People, the floating Add friend button covered part of Sam’s amount in the initial phone viewport. At **1000 × 740 dp**, the rail and list/detail panes worked, but the global Create button and the open group’s Add expense button both appeared as green plus signs on the detail side. [Floating actions][floating] · [Two-pane layout][panes] | Reserve space for financial values. On wide screens anchor each action to its owning pane, or collapse to one labeled action when a group is open. Test the last visible row with long names and the largest supported amounts. |

![Current phone renders of Groups, Goa Trip detail and manual expense entry showing the net and gross amounts, repeated controls and the order of form fields.](daily-split.png)

![At 200% text the small phone shows only the upper part of the permissions card. On the wide layout the selected group is visible beside the list, with two separate plus actions over its lower edge.](window-sizes.png)

## The rest of the user journey

| Surface | Critique and recommended change |
| --- | --- |
| **Welcome, sign-in and recovery** | The first slide uses a recognizable dinner example, and Skip works. The final slide asks users to choose **Create account** or **I have an account**, but both open the same Google screen. One slide says AI uses your own key and the next promotes built-in AI. Terms and Privacy are plain text at agreement time. Use one Google action, describe the built-in option accurately and make both policies readable there. An expired password-reset link should offer a recovery path accessible to a signed-out user. [Welcome actions][welcome] · [AI copy][aicopy] · [Agreement][terms] · [Reset error][reset] |
| **First group, members and invites** | New group explains when currency locks and how to invite someone afterward. On a failed creation the sheet has already closed, and the view model calls completion without checking the repository result. The UI can say “Created” when the group does not exist. Keep the name and selections until success, offer Retry, then open the group with **Add people** available. [Create callback][create] · [Group write][createwrite] |
| **People, QR and shortcuts** | My invite, Scan theirs, link sharing and pasting provide good alternatives to a camera. The launcher/widget **Scan QR** action opened **My invite** in the fixture. Opening a friend link accepts it immediately, while a group link previews the invitation. Route Scan QR to the scanner and show the inviter’s identity with an explicit Add friend action on incoming links. [Shortcut routing][scanroute] · [QR tabs][qr] · [Friend acceptance][accept] |
| **Expense detail, receipts, recurrence and deletion** | The payer and participant rows explain a split clearly. The delete dialog says “This cannot be undone,” then offers Undo, and Recently deleted explains a 90-day recovery window. “History” shows the latest five edits without saying so. Recurring bills report Paused or Stopped before the write result. Use **Move to recently deleted**, reserve permanent language for purge, label partial history, and display recurrence changes after confirmation. [Deletion][delete] · [Recovery][restore] · [Edit history][edits] · [Recurring actions][recurring] |
| **Activity, search and notifications** | Date-grouped activity rows and expense drill-downs are useful. With an active filter and a blank search, an empty feed can say **“No Activity Yet”** instead of explaining that nothing matches. Global search finds a payment but opens its group. Settings always labels Notifications **On**, and the switch called **Payment requests** controls the category for recorded settlements. Show active filters with Clear, take a payment result to its record, and derive notification labels from the effective settings. [Filtered empty state][emptyactivity] · [Payment search result][search] · [Settings status][notifications] · [Notification category][notifytype] |
| **Insights and budgets** | The period, group and basis summary is useful. “Monthly budgets” compares the selected period’s category totals against a single monthly limit even when Year or All Time is selected. A year of reasonable spending can therefore appear over budget. Keep monthly limits bound to a named month, or calculate and label a matching period allowance. Identify converted totals as estimates where fixed rates are used. [Budget display][budget] · [Period totals][period] · [Conversion rates][rates] |
| **Settings, support, import and export** | Preferences are searchable. The profile block spends much of the first viewport on AI status, model names and a second route to AI settings. Move provider detail inside AI and give a real sync problem higher priority. CSV import already previews counts, destination and member matches. Settings restore applies the selected file immediately. Use the import preview pattern for restore to show which preferences will change. Preserve the bug-report email review and the updater’s retry/browser fallback. [AI in Settings][settingsai] · [CSV preview][csv] · [Restore][backup] · [Bug report][bug] · [Update recovery][update] |
| **Appearance, account security and payment details** | Appearance exposes system, light and dark themes, wallpaper colors, haptics and reduced motion in one place. Keep that grouping. The UPI receiving address lives under Account & Security, while the most relevant explanation appears after someone tries to pay. Surface the address under payment details, and explain a missing address before launching the payment flow. [Appearance][appearance] · [UPI address][address] |
| **Offline and interrupted work** | The offline banner promises that changes are saved locally. The expense form can say both “Couldn’t save” and “Changes will sync.” A draft survives rotation, but closing a partially completed sheet navigates away immediately. Distinguish **draft**, **queued on this device**, **synced** and **failed**. Keep an unsaved draft or confirm discard for meaningful edits. [Offline banner][offline] · [Save error][saveerror] · [Sheet dismissal][dismiss] |

## Verification and next iteration

The review used the current Compose implementation and **16 fresh light-theme renders** from the repository’s ten screen-fixture tests. **Thirteen additional local checks** exercised normal expense creation, settlement entry and failure, a detected credit, third-party history, a mixed-currency breakdown, friend navigation, the QR shortcut, dark People, large text and tablet group detail. An assertion that reproduced a defect counts as evidence of the defect. All amounts, users and writes in these checks were fixtures. [Screen-fixture suite][fixtures]

The Device panel could not start the emulator. This was a heuristic review with rendered Android screens and Compose interactions. Physical-device TalkBack and keyboard traversal, live Google/UPI flows, camera scanning, notification delivery, dynamic wallpaper colors and real-user task times remain unverified.

1. **Correct the money flows first.** Re-run the specific cases above. The entry field, saved record, confirmation, history and export should agree on parties, amount, currency, method and group.
2. **Simplify the everyday split.** Ask a first-time user to add a ₹900 lunch equally for three, change who paid, and explain their own share. Observe where they scroll, pause or leave the form. Check that a correction preserves the draft.
3. **Check comprehension and reachability on devices.** Ask someone with offsetting debts to name both people and the amounts owed. Repeat the payment and permissions tasks with TalkBack and large text. On a tablet, ask what each visible add action will create before they tap.

[figma]: https://www.figma.com/resource-library/ui-design-principles/
[android]: https://developer.android.com/guide/topics/ui/accessibility/apps
[revision]: https://github.com/SutharShantanu/OpenSplit/tree/e49bc3a3935573ad39668ca9935bf7a432438a6c
[amount]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L110
[method]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L403
[pay]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L132
[write]: ../../app/src/main/java/com/opensplit/ui/viewmodel/SettleUpViewModel.kt#L105
[receipt]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L673
[detect]: ../../app/src/main/java/com/opensplit/ui/screens/PaymentDetectionScreen.kt#L167
[handoff]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L214
[detectdone]: ../../app/src/main/java/com/opensplit/ui/navigation/OpenSplitNavGraph.kt#L364
[hero]: ../../app/src/main/java/com/opensplit/ui/components/HeroBalanceMotif.kt#L138
[fallback]: ../../app/src/main/java/com/opensplit/ui/screens/BalanceSheets.kt#L141
[breakamount]: ../../app/src/main/java/com/opensplit/ui/screens/BalanceSheets.kt#L403
[historyrow]: ../../app/src/main/java/com/opensplit/ui/screens/SettlementHistoryScreen.kt#L467
[historytotal]: ../../app/src/main/java/com/opensplit/ui/screens/SettlementHistoryScreen.kt#L160
[exportfilter]: ../../app/src/main/java/com/opensplit/ui/screens/SettlementHistoryScreen.kt#L730
[personsettle]: ../../app/src/main/java/com/opensplit/ui/screens/PersonBalanceScreen.kt#L195
[primer]: ../../app/src/main/java/com/opensplit/ui/screens/PermissionPrimerScreen.kt#L64
[gactions]: ../../app/src/main/java/com/opensplit/ui/screens/GroupDetailScreen.kt#L135
[gspend]: ../../app/src/main/java/com/opensplit/ui/screens/GroupDetailScreen.kt#L327
[entrymode]: ../../app/src/main/java/com/opensplit/ui/screens/AddExpenseScreen.kt#L296
[form]: ../../app/src/main/java/com/opensplit/ui/screens/AddExpenseScreen.kt#L1156
[category]: ../../app/src/main/java/com/opensplit/ui/components/CategoryChipRow.kt#L98
[fab]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L239
[gmethod]: ../../app/src/main/java/com/opensplit/ui/screens/GroupDetailScreen.kt#L346
[placeholder]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L340
[textfield]: ../../app/src/main/java/com/opensplit/ui/screens/SettleUpScreen.kt#L318
[swipe]: ../../app/src/main/java/com/opensplit/ui/components/SwipeActionRow.kt#L129
[bars]: ../../app/src/main/java/com/opensplit/ui/components/AnalyticsCharts.kt#L343
[grow]: ../../app/src/main/java/com/opensplit/ui/screens/GroupsScreen.kt#L1030
[insights]: ../../app/src/main/java/com/opensplit/ui/screens/AnalyticsScreen.kt#L600
[floating]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L557
[panes]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L677
[welcome]: ../../app/src/main/java/com/opensplit/ui/screens/auth/WelcomeScreen.kt#L178
[aicopy]: ../../app/src/main/java/com/opensplit/ui/screens/auth/WelcomeScreen.kt#L381
[terms]: ../../app/src/main/java/com/opensplit/ui/screens/auth/WelcomeScreen.kt#L575
[reset]: ../../app/src/main/java/com/opensplit/ui/screens/SetNewPasswordScreen.kt#L124
[create]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L620
[createwrite]: ../../app/src/main/java/com/opensplit/ui/viewmodel/MainViewModel.kt#L302
[scanroute]: ../../app/src/main/java/com/opensplit/ui/screens/MainDashboard.kt#L198
[qr]: ../../app/src/main/java/com/opensplit/ui/components/FriendQrSheet.kt#L72
[accept]: ../../app/src/main/java/com/opensplit/ui/screens/AcceptFriendScreen.kt#L42
[delete]: ../../app/src/main/java/com/opensplit/ui/screens/ExpenseDetailScreen.kt#L160
[restore]: ../../app/src/main/java/com/opensplit/ui/screens/RecentlyDeletedScreen.kt#L160
[edits]: ../../app/src/main/java/com/opensplit/ui/screens/ExpenseDetailScreen.kt#L731
[recurring]: ../../app/src/main/java/com/opensplit/ui/screens/RecurringExpensesScreen.kt#L207
[emptyactivity]: ../../app/src/main/java/com/opensplit/ui/screens/ActivityScreen.kt#L405
[search]: ../../app/src/main/java/com/opensplit/ui/components/GlobalSearchSheet.kt#L438
[notifications]: ../../app/src/main/java/com/opensplit/ui/screens/AccountScreen.kt#L978
[notifytype]: ../../app/src/main/java/com/opensplit/domain/model/NotificationType.kt#L7
[budget]: ../../app/src/main/java/com/opensplit/ui/screens/AnalyticsScreen.kt#L1125
[period]: ../../app/src/main/java/com/opensplit/ui/viewmodel/AnalyticsViewModel.kt#L375
[rates]: ../../app/src/main/java/com/opensplit/util/CurrencyFormatter.kt#L12
[settingsai]: ../../app/src/main/java/com/opensplit/ui/screens/AccountScreen.kt#L832
[csv]: ../../app/src/main/java/com/opensplit/ui/screens/GroupCsvImportCard.kt#L151
[backup]: ../../app/src/main/java/com/opensplit/ui/screens/DataBackupSettings.kt#L265
[bug]: ../../app/src/main/java/com/opensplit/ui/screens/BugReportSettings.kt#L117
[update]: ../../app/src/main/java/com/opensplit/ui/components/UpdateSheet.kt#L199
[appearance]: ../../app/src/main/java/com/opensplit/ui/screens/AppearanceSettings.kt#L96
[address]: ../../app/src/main/java/com/opensplit/ui/screens/SecuritySettings.kt#L132
[offline]: ../../app/src/main/java/com/opensplit/ui/components/OfflineBanner.kt#L76
[saveerror]: ../../app/src/main/java/com/opensplit/ui/screens/AddExpenseScreen.kt#L1952
[dismiss]: ../../app/src/main/java/com/opensplit/ui/screens/AddExpenseScreen.kt#L150
[fixtures]: ../../app/src/test/java/com/opensplit/ui/ReadmeScreenshotsTest.kt#L107
