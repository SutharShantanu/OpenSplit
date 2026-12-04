# 13 — Compose Mapping and Finance-Flow Audit

**Reference:** Dinoy Expressive Kit, version 0.2.0 (`/tmp/opensplit-dinoy-kit`)  
**Scope:** Analytics, person balances, expense detail, exports, payments, and recurring bills.

## Compose mapping

| Kit pattern | Compose mapping | OpenSplit usage / finding |
|---|---|---|
| Cards and tonal containment | `Card`, `Surface`, app `ExpressiveCard` | Analytics summaries, friend balance, expense detail, and recurring bills use tonal containers. The app wrapper adds the kit's press morph. |
| Stats and financial summaries | app `ExpressiveStatTile`, `ExpressiveValuePill`, `ExpressiveSummaryList` | Used for spending summaries and receipt/expense breakdowns; the person statement uses the existing export sheet and generators. |
| Charts | `Canvas`/layout primitives plus `clickable` and Compose semantics | Cash-flow bars were visual-only. They now select a period, expose each point as a button with its period/value, and show a readable selected-period summary. The bar row scrolls when the 48dp minimum targets do not fit. |
| Selection controls | app `ConnectedChoiceGroup` / Material 3 `ButtonGroup` | Used for analytics period selection, report grouping, scope, and format. |
| Summary and receipt rows | app `ExpressiveSummaryList` | Used by expense detail and report/export summaries with tabular values. |
| Search | Material 3/app search components | Search remains outside this flow's changes. |
| Rotary/time controls | app `ExpressiveRotaryDial`; kit `RotaryDial` and `TimeDial` | Appropriate in the expense amount/tip entry; not introduced into reports or statement review, where discrete, directly labelled controls are clearer. |
| Animated values and motion | app `DigitRoll`, `ExpressiveMotionKit` | Used in financial summaries. Chart selection is immediate and does not add ambient motion. |
| Adaptive layouts | `BoxWithConstraints`, width caps, scroll containers, responsive rows | Analytics keeps its content width capped and chart points scroll horizontally on narrow screens. Person balance content remains capped at a readable width; expense lists and recurring bills link to their existing detail screens. |

## Flow findings and corrections

- **Reporting:** Last-30/90-day exports previously admitted future-dated entries. Expense and settlement rows now use the same bounded rolling date window. Settlement records also follow the selected scope, period, and ordering. The export summary labels its monetary figure as **Expense total** and reports the count of included payments separately, avoiding presenting repayments as spend.
- **Cash-flow chart:** Each period is now selectable by touch and accessibility action. The selected period and compact amount are shown as text; points retain a minimum 48dp width and can be reached by horizontal scrolling.
- **Balance statements:** The friend-balance screen now opens the existing PDF/CSV/JSON export flow with that person's shared expenses, relevant settlements, and groups. Settlement-only statements remain exportable. Expense rows open their existing detail screen.
- **Settlement routing:** The balance action carries payer, payee, and amount when there is a balance in the target group's currency. It avoids applying an amount from one currency to a group in another currency.
- **Recurring bills:** A recurring expense's detail screen now links to the recurring-bills list; recurring rows continue to open the corresponding expense detail. Payment-detection-to-expense/settlement completion remains wired through the existing `paymentId` route callbacks.
- **Accessibility/adaptation:** Chart values are available without relying on colour, each point is a button, and horizontal scrolling preserves target size for twelve-month charts. Statement export has a named, minimum-size toolbar action. These changes do not replace the app-wide font-scale, foldable, or TalkBack audit.

## Verification

- `./gradlew :app:testDebugUnitTest` — passed, including chart-selection coverage and rolling-period boundary checks for old/future records.
- `./gradlew :app:assembleDebug :app:lintDebug` — passed.
- Installed the debug build on the Android 16 emulator and inspected the Insights screen and chart accessibility tree. Period buttons were visible with period/value labels; chart selection updates the selected-period summary. The emulator's pre-existing account data was retained by building with a higher debug version code.

**Remaining note:** This is a focused flow audit, not a claim that every screen conforms to every component in the kit. The shared search field and signed-in navigation shell have since been implemented. Physical foldable posture testing and PDF preview are outside this finance-flow review.


## Current Android implementation

| Guide | Implementation and verification |
| --- | --- |
| Brand and seed palettes | The Sage fallback uses the existing tonal palette generator with one OpenSplit seed for both themes, including the fixed accent roles. System dynamic color and wallpaper-derived colors remain separate user choices. WallpaperColorSchemeTest checks text contrast in both Sage themes. |
| Motion | Add Expense skips its microphone loops when reduced motion is active. The theme observes Android animator-scale changes while the app is open. The bar chart reveals with a spatial spring and snaps when motion is reduced. |
| Screen patterns and platforms | The signed-in Compose shell owns the rail from 600dp. Short windows omit its header. Creation actions stay in the dashboard content. The same rail is available on detail routes, and taller windows can expand it. |
| Accessibility | The cash-flow plot and its axis scroll together when 48dp period targets exceed available width. A 320dp RTL test at 200% font scale scrolls to the twelfth period and selects it. Trend and daily charts expose adjustable range actions. Chart descriptions and hints use Android string resources. |
| Existing projects and review | The dashboard retains its five destinations and compact floating bar. The expense date and time controls edit the existing expense timestamp. A clock dial and keyboard entry serve the same field. |
