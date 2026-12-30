# Bug Tracker

The single source of truth for **bugs found, in-progress, and resolved** in this codebase. Investment decisions are driven by this app's analysis — every bug here may be silently distorting a recommendation, so document the *why* and *blast radius*, not just the fix.

> Older one-off bug fixes (pre-2026-05) are listed in [CLAUDE.md → "Critical Bug Fixes Applied"](CLAUDE.md). New entries go here.

## How to add an entry

1. **Found a bug?** Add to "Open Bugs" with a new ID (`B-NNN`, monotonically increasing). Write the symptom, root cause if known, and blast radius — *which analysis output gets distorted*. Severity follows the rubric below.
2. **Fixing it?** Move to "In Progress", note the assignee/branch.
3. **Fixed?** Move to "Resolved" with the fix summary, files changed, verification command/output, and any caveats. Keep the entry forever — future-you needs the context.
4. **Decided not to fix?** Move to "Won't Fix" with the reason. Don't delete entries.

## Severity rubric

| Severity | Meaning | Examples |
|---|---|---|
| **P0** | Silently corrupts an investment-decision input. Wrong data flowing into multibagger / holdings / DCF / accuracy. | NSE field rename returning all-null; DB cleanup throwing; lookup returning wrong stock |
| **P1** | Degrades a feature noticeably but doesn't poison decisions. User can see the gap. | ML retrain failing weekly; one report section blank; sector trainer not updating |
| **P2** | Cosmetic, intermittent, or affects a non-decision path. Logs noise; rate-limit retries. | 429 retries; duplicate log lines; FII/DII deals returning 0 on a known-empty day |

## Status legend

`OPEN` `IN_PROGRESS` `BLOCKED` `RESOLVED` `WONT_FIX`

---

## Data-loss notice - 2026-09-06

**This ledger was accidentally truncated to zero bytes on 2026-09-06** by a tooling mistake while
adding B-085: a file was opened for writing (which truncates immediately) and the write then threw
on an encoding error, so the open succeeded and the content never arrived. The file was restored
from the last commit (`e6db0fc`). Everything written to BUGS.md **after that commit and before the
truncation is gone** - it was never committed and no editor backup or dangling git blob survived.

**Entries referenced elsewhere in the repo but not present below.** Their substance survives in the
CLAUDE.md gotchas and SPEC sections that cite them; the ledger entry itself does not. Where enough
detail survives to write an accurate entry it has been **reconstructed** and marked as such - a
reconstruction is a summary from cross-references, not the original text, and it will be missing
verification output and file-line links.

| ID | Status | Where its substance survives |
|---|---|---|
| B-074 | Reconstructed below | CLAUDE.md Gotcha 94 |
| B-076 | Reconstructed below | CLAUDE.md (SPEC 13/14/15/16 restoration; TokenManagementService cron) |
| B-077 | Reconstructed below | CLAUDE.md Gotcha 96, SPEC 8.2 |
| B-079 | Reconstructed below | CLAUDE.md Gotcha 98 |
| B-081 | Reconstructed below | SPEC 32.6, CLAUDE.md Gotcha 101 |
| B-082 | Reconstructed below | CLAUDE.md Gotcha 101 |
| B-083 | Reconstructed below | `AnnualFundamentalsEntity` (the fix is in the code) |
| B-084 | Reconstructed below | `FundamentalsHistoryService.copyFigures` (the fix is in the code) |
| B-013, B-023, B-052, B-056, B-068, B-069, B-070 | **Not recovered** | Cited in CLAUDE.md gotchas; may predate this loss |
| B-075, B-078, B-080, C-002 | **Not recovered** | No surviving reference; existence not confirmed |

**The lesson, which belongs in a ledger of mistakes as much as any other bug**: build the whole
byte string first and only then open the target file. `open(path, 'w')` truncates before a single
byte is written, so any failure between the open and the write destroys the file - and an encoding
error is exactly the kind of failure that happens on the write call. Writing to a temporary file
and renaming it over the original is the version of this that cannot lose data.

---

## Open Bugs

| ID | Severity | Title | Discovered | Notes |
|---|---|---|---|---|
| B-100 | P0 | A live-looking OpenAI API key was committed as a config default | 2026-09-12 | `application.yml` carried `ai.api-key: ${AI_API_KEY:sk-proj-...}` - a real-shaped key as the **default** of the env placeholder. Removed from the working tree (`${AI_API_KEY:}`). **Corrected 2026-12-27:** the key is **not** in this repository's history. Its root commit `e2f4088` is dated 2026-09-14, two days after the fix, and a pickaxe plus a scan of all 2,226 git objects finds no key-shaped string. The key was committed in an earlier repository. `ai.enabled` is false, so no report calls OpenAI today. **Still needs the investor:** (1) revoke the old key at the provider (any key that existed before 2026-09-12; a user-level `AI_API_KEY` variable on this machine holds an `sk-` key that may be the same one); (2) say whether the pre-14-Sep repository was ever pushed anywhere, and delete that copy if so. Confirming the key was already rotated is enough to close it. See the full entry below. |
| B-023 | P1 | Re-weight the scoring engine once clean IC data exists | 2026-08-22 | Per-dimension IC says the three price dimensions (Technical Momentum, Relative Strength, Price Structure) carry **0.42 of the weight** while being mutually collinear (r = 0.72–0.79) and individually near-zero IC (−0.034 / +0.003 / −0.031 at 30d). Financial Quality is the only dimension above the +0.10 useful-signal bar (+0.110) and carries just 0.15. **Deliberately NOT acted on yet**: that IC was measured on scores from the broken engine (constant Valuation dimension, weights summing to 1.15, absolute-only capture gate), so re-weighting on it would be tuning against corrupted measurements — exactly what SPEC §25.5 warns against. Revisit once ~3 months of post-2026-08-22 outcomes exist and IC is stable across two consecutive weekly runs. Same applies to recalibrating the verdict bands (§12.5), which were designed for a mean-50 distribution. **⚠ Superseded by B-028 (2026-08-24)**: the IC quoted here was computed over outcomes whose horizons were mislabelled (20.8% of 30d rows, 29.4% of 90d rows ran longer than their label), so these figures describe a longer holding period than they claim. Re-read after the next outcome run before drawing any conclusion. **Triage 2026-12-27:** the revisit trigger above ("~3 months of outcomes") is superseded by SPEC §38.10, which is the binding gate: at least 12 independent embargoed periods, a paired t-statistic deflated by the number of variants, and two consecutive passing reviews. Weight review #4 (2026-12-18, 30 days) had 4 periods; #5 (2026-12-24, 90 days) had 2. No variant has passed. At the current rate the earliest eligibility is roughly Q2 2028 at 30 days. Do not read the passed calendar date as permission to re-weight, and do not quote the IC figures above (B-028). |
| B-056 | P1 | `BOOK_PROFIT` flags the best compounders while they run — a momentum rule inside a long-term portfolio app | 2026-08-26 | `HoldingsAnalysisService.determineRecommendation()` returns `BOOK_PROFIT` on `pnlPercent > 50 && rsi > 70`, i.e. exactly the holdings that are winning and still strong. The mission pivoted to long-term investing on 2026-04-18 but this rule did not: it tells the investor to trim their strongest positions, and the same method returns `SELL` on `overallScore < 40` or a bearish trend, so a quality compounder in a routine 20% drawdown is marked for exit. Fires into the daily 3:18 PM holdings email today. Found during the review of CORE_HOLDINGS_RECYCLING_PLAN.md (§15, R-12); that plan's §5 is the proposed fix (rank by forward weakness per rupee, tax-gated, paired with destinations) but the defect stands on its own. **Fix, part 1 shipped 2026-08-26** (SPEC §35.5): core holdings are excluded from both the Book Profit and Exit Required tables — a technical SELL on one now appears under *"Core holdings — hold through the noise"* with its durability and reason, so the signal is shown rather than deleted — and the Book Profit header carries the caveat naming the rule as a momentum rule from the intraday era, to be read as a prompt to check valuation rather than a sell instruction. **Still open** for non-core holdings: the rule itself is unchanged, and roughly half the portfolio is UNCLASSIFIED at launch (SPEC §35.4) so the caveat is carrying most of the weight. Part 2 is the plan's §5 replacement (rank by forward weakness per rupee, tax-gated, paired with destinations), which is deferred behind its own evidence gate — next review **2026-11-30**. This entry moves to Resolved when that ships, not before. |
| B-052 | P2 | Docs/config drift after F1-F8: SPEC §15/§16/§17 incomplete, B-032 unverified, dashboard hard-codes thresholds | 2026-08-26 | **Code parts fixed 2026-12-27; only a live check left.** (1) The under-radar composite floor is one named constant, `MultibaggerConfig.UNDER_RADAR_MIN_COMPOSITE = 65` (SPEC §12.10, deliberately not a yml key), used by `MultibaggerController` and served with the under-discovery floor on `/api/multibagger/under-radar` (`minComposite`) and `/api/dashboard/screener` (`underRadarFloors`). `page-discovery.js` holds no numeric floor and selects nothing, saying so, if the floors are missing. (2) Discovery stamps `insiderDisclosures` (`MAX(captured_at)`, judged against 14:45 weekdays) and `dynamicUniverse` (`MAX(updated_at)`, judged weekly through `DataHealth.SATURDAY_ONLY`, with a 7-day amber threshold in `nav.js`, so it never reads stale on a weekday). (3) B-032 verified with `MultibaggerSchedulerTokenGuardTest` (see the B-032 entry). (4) Docs pass done the same day: SPEC §16 and §17 list the missing endpoints and tables, §27.5 no longer claims a `Sec-Fetch-Site` filter and states the loopback bind (B-183), §27.7 lists the two keys, §30.6 says Stage A takes about 22 minutes, and CLAUDE.md counts and the scheduler paragraph are corrected. Tests: `DiscoveryFreshnessKeysTest` (5), `DataHealthTest.everySpecDeclaresWhereItsTimeComesFrom` (now 9 specs), `OverviewSurfaceContractTest.discoveryDeclaresNoNumericFloor` and `discoveryStampsItsTwoOtherSources`; all failed on the old code. B-034's "7 of 7" wording (its list names 8 symbols) now carries a note in that entry. Live check after deploy: the discovery.html strip shows "Insider filings" and "Universe expansion", and health.html lists both checks. |
| B-108 | P3 | The per-stock news search is handed an *industry* where it expects a company name | 2026-09-12 | `MultibaggerScreenerService` calls `analystSignalService.analyze(tradingSymbol, companyName)` with `companyName = valuation.getIndustry()` — the comment at the call site calls it a "best available company hint", so it is knowingly approximate, but `StockNewsService.buildSearchQuery` appends it as an OR alternative to the company name: the query for RELIANCE becomes `RELIANCE+stock+India+OR+Refineries`, which broadens the search to an entire industry rather than narrowing it to the company. Google News RSS returns at most 10 items, so every slot an industry story takes is a company story lost. **Blast radius**: dilutes the §24 brokerage-flow bonus input (±3 of a ±5 post-composite bonus) and, since 2026-09-12, the §49 target ledger's main capture source — a missed headline is a target never recorded, which reads downstream as "no analyst published one". Not a wrong number, a thinner feed. **Found** while measuring §49's capture funnel; `UniverseSectors.entryFor(symbol).name()` already carries the real company name for 755 symbols and is the obvious substitute. Separately `buildSearchQuery` appends `"&when:7d"` with a literal `&`, so the date filter lands as a stray URL parameter instead of inside `q=` — the 7-day window has never been applied. Both are one-line fixes in one method; neither is urgent because the feed still returns relevant items. |
| B-122 | P2 | The landing page quoted 4,979 overlapping rows as if it were a sample size | 2026-09-18 | The Overview's track-record panel rendered `MULTIBAGGER - 90-day results - from **4,979 picks**`, hit rate **55.5%**, excess **+3.21%**, IC **0.114** - just above the conventional 0.10 "useful signal" line - under a heading saying this is "whether the app's own past picks actually beat the index", with no caveat. That count is ~82 screening dates x ~300 stocks whose returns move together, measured over windows that share most of their days: Gotcha 88 puts the effective independent sample near **five periods** at t=1.24, p=0.28, and the app's **own** recorded walk-forward review for this horizon reads `independentPeriods: 1`. The display gate was `MIN_SAMPLE_FOR_DISPLAY = 10` - a row count, which is precisely the quantity Gotcha 92 says never to read as a sample size - so it cannot catch this. The panel's own code comment warns that "a hit rate from 3 picks looks exactly as authoritative as one from 300" and then enforces the row count. Direction: **flatters the engine**, on the screen that decides whether the investor trusts everything else, which is the failure that ended the previous ML chain (SPEC 25.5). **Partly fixed 2026-09-18**: the three figures stay on screen - they are real, they are merely not yet distinguishable from luck, and saying so is the discipline - beneath a caveat naming the overlap and linking to Track Record. **Still open**: `accuracyHeadline()` filters on horizon only and takes `max(sampleSize)` across **every** `RecommendationEntity.Source`, including `MACRO_EVENT`, whose own javadoc says anything presenting "the app's picks" must filter it out, and the deleted `SECTOR_REVERSAL` engine (IC **-0.167** at 90d, 431 rows). Both have too few matured rows to surface today; neither will stay that way. Fix: restrict the headline to pick sources, and print `independentPeriods` from the latest `weight_reviews` row beside (or instead of) the count. **Remainder written 2026-12-18 (branch `fix/quant-discovery-shadow`)**: `AccuracyHeadline` carries `independentPeriods`, `periodsRequired` and `periodsReviewedOn` from the latest recorded `weight_reviews` row at the headline horizon (MULTIBAGGER only, null when none), and `page-index.js` prints them in the caveat. `AccuracyHeadlineTest` (6). To close: the deployed Overview reads the count and date. |
| B-126 | P3 | Every section on every page folds by default, including the landing page's action surface | 2026-09-18 | Headless render of `index.html`: all five sections carry `hidden="until-found"`, so a first-time reader's landing page is five collapsed headings - one of which is *"What needs your attention today (11)"*. `ui.js` `foldSections()` calls `collapse(node, { key, open: false })` unconditionally. SPEC 27.15 specifies the opposite: *"The default is data-driven, not positional... the first section **with a non-zero count** opens and the rest fold. A page whose one open section is the empty one is the opposite of a contents page."* Count pills make this safe rather than dangerous - the reader can see there are 11 items - so it is a specification mismatch and a usability regression, not a correctness bug, which is why it is P3. Affects all eleven folding pages; it costs most on the Overview, whose own javadoc says it "answers two questions and then gets out of the way" and which in this state answers neither without a click. **Fix**: open the first section whose heading carries a non-zero `.count` pill, falling back to all-folded when none does, with a reader's stored choice still winning over the default. **Triage 2026-12-27: proposed won't-fix.** SPEC §27.15.1 (added 2026-09-18 at 09:43, six minutes before this row was filed) makes "everything folded on every page" the spec, so the claimed mismatch never existed; the row quoted the superseded paragraph of §27.15, which now carries a pointer to §27.15.1. Every Overview heading carries a count pill. Opening the attention list by default would be a deliberate exception to §27.15.1 and is the investor's call; otherwise close as won't-fix. |
| B-128 | P3 | Two junk analyst targets survived capture, one of them filed 10x off | 2026-09-18 | Found while measuring B-127: **NSE:LT, Emkay, Rs 330** against a price at call of Rs 4,037.70, and **NSE:SOLARINDS, Prabhudas Lilladher, Rs 2,191** against Rs 13,445.00, both Buy. **Partly fixed.** SOLARINDS half: fixed by B-200 (#1883 moved to SAFARI). L&T half (2026-12-27, with B-109): `FeedSubjectCheck` now refuses an L&T Finance note on L&T's feed id, and `scripts/b109-b207-analyst-fixes.sh` (run once after deploy, app up, loopback) refiles #1494 (Emkay 330), #3001 (Sharekhan 240) and #7902 (ICICI Securities 370) to NSE:LTF. Dedup keys under LTF were verified free by read-only SQL on 2026-12-27. Refiling #3001 and #7902 also reopens L&T calls #4469 and #7340, which they had wrongly marked revised; #1494 was itself SUPERSEDED by L&T call #7331 and is reset to UNPRICED for re-measurement on LTF. Tests: `FeedSubjectCheckTest$GroupCompanies.ltFinanceUnderLt` and `slugContinuesTheHeading`, both failing on the old code. **Still open:** the capture-side magnitude guard. It must wait for B-208 (pre-split and pre-bonus targets are measured against adjusted candles, about 45 false MISSED rows across 18 houses), because a naive 5x / 0.2x guard would throw away genuine pre-split calls. Set the guard against the measured distribution only after B-208 is fixed. |
| B-013 | P2 | Stale-symbol replacements pending verification | 2026-05-10 | **Mostly settled; one decision left (2026-12-27).** The history (B-005 removals, GSPL, `KWIL-BE`, the 2026-09-19 HEG/HFCL/STLTECH/MTARTECH failures) is closed by later fixes: B-169 (Kite names a stock by its current series, so HFCL, STLTECH and MTARTECH resolve under `-BE`), B-197 (ICICIPRULI renamed ICICILIFE) and B-206 (`kite-symbol-changes.csv`: hand-checked renames are priced under the new ticker and retired tickers such as HEG, GUJGASLTD, GSPL and JBCHEPHARM answer "no price" with no Kite call). TATAMOTORS and LTIM need no successor guess any more. **Remaining:** add NSE:LTM (LTIMindtree) and NSE:TMCV (Tata Motors commercial vehicles) to the screening universe. Held for a separate decision because adding symbols moves screening scores and percentiles. Never replace a ticker by guess (Gotcha 14). |
| B-178 | P3 | Stored `net_profit` includes the minority share, so EPS built from it disagrees with reported EPS for groups with large minorities | 2026-10-14 | `NseDataService` (~line 822) stores profit **including** minority interest. §57 divides it by year-end shares and cross-checks the latest year against the four reported quarterly EPS figures: **17 of the stocks that reach that gate fail at +/-5%** (GRASIM 206.7%, TATAPOWER 136.6%, SUDARSCHEM 185.6%, TIINDIA 175.5%, PIDILITIND 79.1% ...). The metric that would remove it - profit attributable to owners - is deferred (decision 4). *Blast radius:* any EPS or P/E derived from stored profit; refused, not corrected, in §57. Earlier years of the readable stocks are **not** cross-checked. |
| B-181 | P2 | 10 screened stocks carry no market cap on their 2026-10-13 row: BHARTIARTL, M&M, ETERNAL, INDIGO, CROMPTON, ARE&M, BORORENEW, OLAELEC, SWSOLAR, TATACHEM | 2026-10-14 | `marketCapCrores` is null on rows whose price is present. `StockValuationService` derives market cap as price x (paid-up capital / face value) from the integrated filing, so the share derivation is failing for these (several are large caps). §57 refuses them `NO_PRICE_ON_FILE`, and deliberately does **not** derive a market cap from the annual share count - that would change the valuation method. *Blast radius:* the Valuation dimension (PE and DCF both need market cap) is absent for these stocks, so their composite is renormalised without it (Gotcha 21), and any size-based tier gate sees null. Not investigated further. |
| B-187 | P0 | The quarterly share count behind the computed market cap is wrong by 30x to 25,000x for four stocks, because four company filings put each field's figure in the other, and one of the four was recorded as a pick 22 times on it | 2026-10-26 | **Updated 2026-10-27, filing evidence.** Ten XBRL filings are preserved byte-for-byte with checksums and provenance in [src/test/resources/evidence/b187/](src/test/resources/evidence/b187/README.md), and `ShareCountEvidenceTest` reads them. **Confirmed:** the app's formula (`NseDataService.java:280-283`, paid-up / face value / 1e7, read at the quarter context) reproduces every stored value exactly, and the defect is in the filings' figures, not their tagging (units `INR` and `INRPerShare`, plain context). **ATGL Jun-26** (published 21 Jul) carries its paid-up capital in crore, 109.98, as the face value. **GMRAIRPORT Jun-26** (12 Aug) does the same with 1,055.9. **GODREJPROP Sep-26** (23 Oct) carries its face value, 5, as Rs 5 crore of paid-up capital, while the same filing's balance sheet says Rs 150.61 crore. **BAJAJFINSV Jun-26** (31 Jul) has the two fields swapped (paid-up Rs 1 crore, face value 159.87), giving 0.006255. So the BAJAJFINSV figure is not a scaling error in the app; the published values are invalid. Each stock's earlier filings are well-formed: GMRAIRPORT Mar-26, Dec-25 and Sep-25 read 1,055.9, and BAJAJFINSV Mar-26, Dec-25 and Sep-25 read 159.87, 159.71 and 159.71, so the errors are confined to one filing each. **The onset was the code, not a filing:** every bad series starts 22-23 Aug, when B-018 started computing market cap from filings; before that the counts came from the NSE quote page. **Inferred, not confirmed:** company data entry rather than NSE's conversion (the PDFs were not fetched). **Not established:** that ATGL Sep-26 and GODREJPROP Jun-26 are well-formed (their stored values say so; not fetched). **Impact, corrected by a read-only shadow recalculation** ([shadow/](src/test/resources/evidence/b187/shadow/shadow_report.txt)):
  - **Inputs.** Rebuilt for each issue date from evidence public by then: 159.87 crore shares from the Mar-26 filing and FY2026 accounts (both public 30 Apr), and Rs 20,636.97 crore trailing profit from the four preserved filings.
  - **Sector P/E.** The applied value back-solves to exactly **15.00** on every issue date for the other "Finance" stocks (BAJFINANCE, IRFC, PAYTM, ABCAPITAL). This is **reverse-inferred from stored rows, not independently verified**: the live peer median in force on each date was never logged. The whole shadow is **provisional**.
  - **QUANT_DISCOVERY, all 14 (high confidence).** P/E 14.4-15.7 against 15 scores Valuation 10, not 20, so the score is 50-52 against the threshold of 60. None would have been recorded; they survive only if the sector P/E had been above about 21-22.
  - **MULTIBAGGER, the 7 picks of 23 Aug - 8 Sep (robust).** The composite reconstructs exactly from the stored dimension scores and weights. At the reverse-inferred sector P/E the corrected composite is 67-73, and the recording gate (score >= 65 and top 20%, live from 23 Aug) fails on every date. It still fails with the reverse-DCF half, the PEG bonus and even the sector P/E set to their most favourable values (best case 72-77, at the 66th-73rd percentile).
  - **MULTIBAGGER, 22 Aug (pick 11606), kept separate from the seven.** Probably still a pick, overstated from 86 to 65-75. That date's gate looks absolute-only (32 of its 41 picks sit below the 80th percentile), and the stored rows were overwritten by a later partial run.
  - **Supersedes** the earlier estimate of "about 15 points". The 17 BAJAJFINSV picks from 2 Jul to 20 Aug had no market cap at all and are not part of this defect.
  - **In the accuracy record,** the 14 are 3.4% of QUANT_DISCOVERY's 30-day outcomes and all hit their stop. Without them, hit rate goes 28.9% -> 30.0% and mean excess +0.72 -> +0.99 points. The 8 are 0.07% of MULTIBAGGER's.
  - **Picks the defect suppressed (found 2026-10-27, provisional).** Re-ranking each stored run from 23 Aug to 26 Oct with the four affected stocks' composites lowered (by 8, and again by 22) moves exactly two groups across the recording gate, the same under both: BAJAJFINSV's seven picks above, and on **30 Aug eight stocks tied at 81** (AFFLE, CENTUM, CLEAN, HEG, KOTAKBANK, MANAPPURAM, SONACOMS, SUMICHEM) that were stored at the 79.9th percentile and not recorded (the lowest recorded score that day was 82). With BAJAJFINSV below them they reach 80.3. No other stock gains or loses the gate on any date. *(2026-10-28: confirmed by the Stage B replay, and shown there to be a one-row ranking effect, not a finding about the eight; see below.)* ATGL, GMRAIRPORT and GODREJPROP have **no** recorded picks inside their contaminated windows, so correcting them removes none.

  **Impact of the proposed rule on the screened universe** (**superseded 2026-10-28** by the Stage A and Stage B updates below, which read the filings themselves; kept for the record) (read-only, the 290-row run of 2026-10-26; filing facts are not stored, so each stock's latest filing is proxied by its stored market cap / price and Mar-26's by its FY2026 annual row; filing-internal checks are simulated only for the four stocks whose filings are preserved):
  - **Current resolution (inferred):** 259 a quarterly filing that agrees with an annual count; 14 a quarterly filing that agrees with neither the annual count nor profit / EPS; 4 profit / EPS (ABCAPITAL, KAYNES, STARHEALTH, STLTECH); 13 no market cap (B-181), 11 of them without one on any run since 1 Jul. Stored data explains most: ETERNAL's P/E at its annual count is about 609, over the 500 bound; CROMPTON, INDIGO, OLAELEC and TATACHEM have a stored trailing profit at or below zero; HDFCLIFE, ICICIGI, LICI and SBILIFE have quarters on file with no profit figure; ARE&M and M&M have no quarter on file at all. **BHARTIARTL and BORORENEW are not explained**: positive trailing profit, a well-formed annual count, and still no market cap. If their filings carry a malformed count that pushes market cap out of bounds, the rule would restore it; that cannot be told without the filings.
  - **Proposed:** 270 in band, unchanged (ATGL among them: its Sep-26 filing is well-formed); 3 an older filing (BAJAJFINSV, GMRAIRPORT, GODREJPROP); 2 profit / EPS against a baseline (ABCAPITAL, STLTECH, both unchanged within the price noise); **2 null: KAYNES and STARHEALTH**, which have no annual baseline and appear to rely on profit / EPS today. If their filings do carry paid-up capital and face value, the rule accepts the filing instead and nothing changes; which is true cannot be told from stored data.
  - **Downstream on that run:** BAJAJFINSV SMALL -> LARGE_CAP (market cap Rs 10 cr -> about Rs 2.6 lakh cr), GMRAIRPORT SMALL -> LARGE (Rs 88 cr -> about Rs 93,000 cr), GODREJPROP SMALL -> MID (Rs 1,513 cr -> about Rs 45,500 cr); cap bonus -8, -8, -5; KAYNES and STARHEALTH MID -> UNKNOWN, losing the Valuation dimension (composite about -1 and -7). No stock crosses the recording gate on that run.
  - **What the rule does not catch:** a count that is wrong by less than 2x. **TRENT** reads 53.3 crore against an annual 35.55 (1.50x) and **IRB** 1,208 against 603.9 (2.00x) on every run since 23 Aug, and neither profit / EPS (39.4, 884) supports the filing's figure. Both pass the 0.5-2.0 band. Whether they are errors or real corporate actions is not established; checking needs their filings, which is a fetch not yet approved.

  **Updated 2026-10-28, Stage A (filing evidence for the open anomalies; [stage_a/](src/test/resources/evidence/b187/stage_a/README.md), `ShareCountStageAEvidenceTest`, 12 tests).** Shareholding-pattern XBRL (SEBI LODR Reg 31, which states total shares outright and which the app does not read) was fetched alongside the integrated filings, so each finding below rests on two independent filings.
  - **TRENT and IRB are real bonus issues, not errors. The 27 Oct "not caught by the validator" line was wrong.**
    - TRENT had 355,487,461 shares at 31 Mar 2026 and 533,232,301 at 30 Jun: 1.5000, a 1:2 bonus. Its Jun-26 filing reads 53.32 crore, and the stored price fell 4,265.6 -> 2,781.0 on 4 Jun (0.652; a pure 1:2 bonus gives 0.667).
    - IRB had 6,039,000,000 shares at 31 Mar and 12,078,000,000 in a pattern dated 2 Apr 2026: a 1:1 bonus. Its Jun-26 filing reads 1,207.8 crore, and its price has been about Rs 21 since the first April row.
    - The stored counts are right. The annual baselines (35.55 and 603.9 for FY2026) simply predate the bonus. Profit / EPS reads 39.4 and 883 because the trailing EPS mixes quarters from before and after the bonus.
  - **BHARTIARTL's and BORORENEW's null market caps are this defect producing a null.**
    - BHARTIARTL Jun-26 (published 4 Aug) files a face value of **1,586,949**.
    - BORORENEW Jun-26 (16 Jul) files paid-up capital of Rs 1 lakh and a face value of **1,402.83**, which is its paid-up capital in lakh.
    - The app's counts are 0.00197 and 0.0000071 crore, giving market caps of Rs 3.7 crore and less. That is below the Rs 10 crore floor in `StockValuationService`, so the valuation is discarded.
    - The validator skips both filings as self-contradictory and walks back to Mar-26: 609.36 and 14.0189 crore. These are **2.4% and 5.0% below** the 30 Sep patterns (624.12 and 14.72), allotments since March that a walk-back cannot see.
  - **KAYNES does not become null, and the 27 Oct report was wrong to say it would.**
    - Its Mar-26 filing files a face value of 0, but its Jun-26 filing is well formed at 6.7035 crore (pattern 6.7222, +0.28%).
    - With no annual baseline (FY2026 count missing, FY2023-24 absolute counts), the validator accepts it as `NO_BASELINE`.
    - The 27 Oct proxy had removed the latest filing for any stock it guessed was on profit / EPS.
  - **STARHEALTH does become null, and its current count is right.**
    - Insurer filings carry no paid-up capital or face value at all.
    - The app's profit / EPS (2,199 / 37.36 = 58.86 crore) is within 0.004% of the 30 Sep pattern (58.86).
    - The validator refuses profit / EPS when there is no baseline, so a correct value is discarded.
    - A pattern total would be a validated independent source; nothing reads it today.
  - **Walk-back targets checked against the 30 Sep patterns.** Each was public long before the screening dates it would serve (30 Apr, 27 May, 4 Aug):
    - BAJAJFINSV Mar-26: 159.87 (pattern +0.21%).
    - GMRAIRPORT Mar-26: 1,055.9 (+0.97%).
    - GODREJPROP Jun-26: 30.122 (+0.002%). The validator skips Sep-26 for Jun-26, not Mar-26.
  - **Two validator weaknesses found on real filings,** pinned as KNOWN LIMIT tests:
    1. **IRB is kept only because exactly 2.0x is inside the band.** 12,078,000,000 / 1e7 is exactly twice the stored 603.9. Rs 1 lakh more paid-up capital turns it into a refusal and a null, because profit / EPS (883) cannot corroborate a bonus whose EPS restatement is only partly in the trailing sum. A 1:1 bonus is the commonest Indian corporate action.
    2. **TRENT's Dec-25 filing files a face value of 10**, against 1 everywhere else. The validator accepts its 3.555 crore as a 1-to-10 consolidation (shares follow the ratio, paid-up unchanged), ten times too few, because the split path never consults profit / EPS (about 35.6). No screening date in the replay window used Dec-25: it was superseded on 22 Apr, before computed market caps began. So this has no historical effect.
  - **Units and contexts are not a defence here.** Every malformed filing found is tagged `INR` / `INRPerShare` in a plain context. The production parser (`NseDataService.fetchAndParseXbrl`) keys facts by local name and context and ignores `unitRef` and `decimals` entirely. The validator's unit and context checks run only when the caller supplies them, which today only these tests do.

  **Updated 2026-10-28, Stage B (replay through the real scoring code; [stage_b/](src/test/resources/evidence/b187/stage_b/README.md), `ShareCountStageBEvidenceTest`).**
  - **Method.** All 56 stored screening dates from 23 Aug to 27 Oct with at least 250 rows were re-scored through the production methods, called by reflection, with the validator choosing each row's share count:
    - `scoreValuation` and `scoreFromDcfVerdict`;
    - the reverse-DCF solver and classifier;
    - the size bands and the tier gate.

    The inputs are 1,180 NSE filings for 351 symbols, each counted only if broadcast before 10:00 on the screening date, plus annual rows already in the database that day.
  - **Reproduction before any change.** The current path reproduces:
    - the stored market cap on 16,437 / 16,449 rows;
    - the Valuation score exactly on 16,445 / 16,449;
    - the reverse-DCF implied growth on 15,162 / 15,176;
    - the recorded picks on every date except 26 Aug and the three dates holding partial duplicate runs.

    HEG, ICICIPRULI and MCX (118 rows) have no filings in NSE's index under those names and are not replayed.
  - **Only seven symbols ever change: 260 rows, 86 VERIFIED and 174 ESTIMATE.** ESTIMATE means the code that day is not in git, the 8-dimension weights were in force, the stored row had no market cap, or B-186 was live.
    - **ATGL:** composite -25..-20.
    - **BAJAJFINSV:** -15..-10.
    - **GMRAIRPORT:** -20..-15.
    - **GODREJPROP:** -15..-14. These four move from SMALL to LARGE or MID cap.
    - **BHARTIARTL:** -2..+4, gaining a market cap.
    - **BORORENEW:** +12..+15, gaining a market cap.
    - **STARHEALTH:** -8..-6, losing its market cap on 21-27 Oct, the only dates it had one.

    No other stock's share count moves on any date.
  - **Recording gate: 16 changes, every one ESTIMATE, none on a VERIFIED date.**
    - BAJAJFINSV loses its 7 picks of 23 Aug - 8 Sep (81-86 -> 67-72, confirming the shadow).
    - BAJAJFINSV also loses **a pick recorded on 27 Oct** (70 -> 59), new since the 27 Oct report.
    - Eight stocks gain on 30 Aug, below.
    - BHARTIARTL keeps all 11 replayed picks (15 Oct - 27 Oct). Its 22 Aug pick, like BAJAJFINSV's, is on a partial date and not replayed.
    - ATGL, GMRAIRPORT, GODREJPROP, BORORENEW and STARHEALTH change no gate on any date.
  - **26 Oct (290 rows):**
    - market cap resolved on 277 -> 278 rows;
    - 6 size-band changes;
    - **no gate change**;
    - BAJAJFINSV 68 -> 57 (VERIFIED; it was already outside at the 78th percentile).
  - **The eight stocks of 30 Aug** (AFFLE, CENTUM, CLEAN, HEG, KOTAKBANK, MANAPPURAM, SONACOMS, SUMICHEM):
    - Their own scores do not change. Six resolve IN_BAND and MANAPPURAM NO_BASELINE to their current count; HEG is not replayable.
    - They move from the 79.93rd to the 80.27th percentile **only** because BAJAJFINSV, the one row crossing 81 that day, drops below them.
    - That is a tie/ranking effect with a margin of one row. It is not evidence about the eight stocks, and they should not be added to the record as missed picks on it.
  - **Census of all 1,180 filings.** 35 fail their own checks:
    - 6 field confusions, all already named here;
    - 4 with face value 0 (HAVELLS twice, KAYNES, OFSS);
    - 6 with balance-sheet equity disagreeing with paid-up capital (ANURAS, IOC, JSWSTEEL twice, MANAPPURAM, NETWEB), none of which changes a count the validator uses;
    - 19 insurer filings with no capital facts.

    All 1,161 non-insurer filings tag both facts correctly in a plain context.
  - **Still uncertain:**
    - the sector P/E is a live median that was never logged (recovered from the stored deviation, estimated for BHARTIARTL and BORORENEW);
    - code before 14 Sep is not in git;
    - the cached price on 27 Oct is unknown;
    - the auditor scan, the tier-gate fundamental checks and QUANT_DISCOVERY are not replayed;
    - the walk-back staleness above;
    - 87 revised filings have no broadcast date and are dated from their file names. A strict run without them changes only BHARTIARTL's walk-back target (580.0, Dec-25), with no score effect.

  **Updated 2026-10-28, Stage C (independent evidence and the rule it supports; [stage_c/](src/test/resources/evidence/b187/stage_c/README.md), [PROPOSAL.md](src/test/resources/evidence/b187/stage_c/PROPOSAL.md), `ShareCountResolverTest` 25 tests, `ShareCountStageCEvidenceTest` 22).** NSE's shareholding patterns and corporate-action feed were read for all 354 symbols screened in the window: 1,804 requests, every one HTTP 200 except the home page's 403 and two index rows with no XBRL link. Production integration is **not approved**; nothing under `src/main` changed.
  - **IRB is accepted on dated evidence, not its ratio.** The 1:1 bonus is dated by board approval (13 Feb), record-date announcement (23 Mar) and allotment (2 Apr), and a 2 Apr pattern states 1,207.8 crore. With that evidence the count is accepted at 2.0000x or 2.0002x alike; without it, both are refused. A coincidental 2.0x filing error is rejected by its same-date pattern.
  - **TRENT's Dec-25 face value of 10 cannot produce 3.555 crore** in any of 108 evidence combinations. *Correction:* TRENT did split once, Rs 10 to Re 1 in Sep 2016, so the 10 is the pre-2016 value carried into a new filing. Nothing since; its shares in issue are 35.5487 crore on every pattern from Dec-24 to Mar-26.
  - **The pattern is a reliable independent count.** In 1,093 patterns none was wrong where a filing disagreed. 794 of 800 self-consistent filings agree with their same-date pattern within 2%. The six that do not are TRENT Dec-25 and M&M (2) / TECHM (3), whose consolidated paid-up capital nets treasury shares held by group trusts that the pattern lists under "others" without a tag. Across 737 pattern pairs with no announced action, 99.1% move less than 10% (p99 8.6%). The seven larger moves are all restructurings filed on an off-quarter date under Reg 31(1)(c).
  - **Insurers.** All 13 filings that state capital give exactly Rs 10.000 a share against their same-date pattern. STARHEALTH resolves to 58.862 crore, which its own profit / EPS matches within 0.01%. The general-insurance `NumberOfShares` is the public float, not the total.
  - **Proposed rule SC-1** (`ShareCountResolver`, test tree): a count is used only when a second, independent filing confirms it - a same-date pattern within 2%, an older count bridged by announced actions within 10%, or profit / EPS. The value is the number of shares in issue, which is the pattern's total wherever it can supply one. A pattern dated off a quarter end may move the count beyond 10% (a restructuring the company declared). A face value is confirmed by another document or by a pattern that agrees with the count. No ratio band; no threshold relaxed.
  - **Found in the replay, and fixed in the rule:** a first version refused TORNTPHARM's merger allotment. With Valuation null the composite renormalised from 71 to 84, and it would have been recorded as a pick on 41 dates. **A refusal is not neutral**; the proposal asks for a decision (D3) that a refused count never records a new pick.
  - **Found in the evidence:** a "bonus" in the action feed can be preference shares. SIYSIL's "Bonus Ncrps 4:1" would have multiplied its count by 5; the proposed parser reads it as non-equity.
  - **Replay of 56 dates under the rule.** Counts move by more than 2% for 22 symbols (769 rows):
    - four defective filings corrected;
    - four on the shares-in-issue basis;
    - 11 allotments or buybacks since the filing;
    - 3 restructurings.

    Nulls cured: BHARTIARTL and BORORENEW. New nulls: none. 48 recording-gate changes, all ESTIMATE: BAJAJFINSV 8, TECHM 7, SUDARSCHEM 4, the rest single dates. On 13 Oct a nine-way tie at 72 flips on two other stocks' 0.3% count moves. On 26 Oct: none.
  - **Harness corrections, which apply to Stage B too.** Stage B's replay set PEG to null where its growth figure was not stored, so BAJAJFINSV's ESTIMATE composites read 2 points low; its 16 gate changes are unchanged. Stored DCF verdicts the replay does not reproduce are now marked ESTIMATE (334 rows).
  - **The 27 Oct BAJAJFINSV pick** is BOUNDED, at most 62 against 65 at any cached price: 23 picks in all, 8 BOUNDED, 14 ESTIMATE, 1 AMBIGUOUS. No record was changed.

  **Updated 2026-10-28 (late), pre-integration verification ([PROPOSAL.md](src/test/resources/evidence/b187/stage_c/PROPOSAL.md) sections 8, 13 and 14).**
  - **Decisions recorded:**
    - D1 (shares in issue, with share-basis consistency checks) and D2 (event-dated patterns, when the event, count, effective date and publication date are independently supported) approved.
    - D3 (no new pick on a refused count) approved for shadow evaluation only.
    - Production implementation not approved.
  - **The open query ran read-only** (`stage_c/open_query_result.txt`). There is no QUANT_DISCOVERY pick after 23 Sep, so the count stays at 23; the 22 earlier ids match `recommendations`.
  - **The defect is still live.** BAJAJFINSV's stored market cap on 28 Oct was about Rs 10 crore, at percentile 75.7-80.1 over the last four runs. Any run where it reaches 80 records another pick, as on 27 Oct.
  - **Found in review:**
    - The prototype accepts an event-dated pattern that supports only itself: 60 of 82 `PATTERN_EVENT` replay rows. That fails the approved D2.
    - D3's first draft omitted `REFUSED_NO_COUNT`.
    - On 6 patterns, `DateOfReport` and the index date disagree (by up to 28 days).
    - QUANT_DISCOVERY scores a missing P/E as 0, so D3's inflation case cannot arise there (decision D3a open).
  - **Checks re-run:** all 495 manifest hashes recomputed independently; the census recomputed from `patterns.csv`; 144 tests green.

  **Proposed rule, Stage B candidate** (superseded by SC-1 above, which keeps its self-checks and drops its 0.5-2.0 band; pure, not wired in, kept under `src/test/java` until review so the daily build cannot ship it): `ShareCountValidator`.
  - Each filing is checked against itself: units, plain context, face value at most 100, balance-sheet equity capital within 2%, and a face value reachable from the baseline's by a split. All four malformed filings fail here.
  - The annual baseline is checked independently, so a stable but malformed series is not trusted (B-189).
  - q/a must lie within 0.5-2.0. A face-value change is accepted only when shares follow the split ratio and paid-up capital is unchanged.
  - Profit / EPS is accepted within 0.8-1.25.
  - Otherwise null; never the annual count.
  - **Stale-fallback risk after corporate actions** (found testing the first proposal): "try the next older filing" is safe only when the newer filing contradicts itself. A filing that is self-consistent but disagrees with the annual count may be reporting a real bonus, merger or rights issue. Every older filing then describes the company before it, so falling back would accept a correct-but-stale count and misstate market cap by the action's ratio (a 1:1 bonus halves it). The rule therefore stops at such a filing: it accepts the filing's count only if profit / EPS corroborates it, and otherwise returns null.
  - The first proposal's face-value exception was circular. A wrong face value moves the count and the face-value ratio together, so it would have **accepted** ATGL and GMRAIRPORT.
  - 53 tests (`ShareCountValidatorTest`, `ShareCountEvidenceTest`); 8 deliberate mutations each caught. Eight pin edge cases as current behaviour, five of them **known limits**: profit / EPS carries no period, so profit over four quarters and EPS over three is accepted 25% high (integration must sum both over the same quarters); a merger issue late in a quarter is refused (null) because EPS uses weighted-average shares; a genuine bonus just past 2x at a minority-heavy group cannot be corroborated and gives null; a steady run of plausible-but-wrong annual years is trusted; GODREJPROP's error in a filing with no balance sheet gives null rather than the older filing.

  *Blast radius:* market cap, category, P/E, P/E deviation, PEG, the Valuation dimension and the composite of each affected stock; for BAJAJFINSV also 22 recorded picks and every accuracy and IC figure that includes them. The §57 share-basis gate refuses all four, correctly. **Not fixed by B-186** (price x a wrong count is still wrong), and separate from B-188 (stale prices). **Closure criteria:**
  1. ~~The producing filing and fact identified for each of the four~~ **(met 2026-10-27).**
  2. The rule (SC-1, `ShareCountResolver`) wired into the valuation path after review, and enforced only after the shadow period's acceptance thresholds ([PROPOSAL.md](src/test/resources/evidence/b187/stage_c/PROPOSAL.md) section 8), with these tests.
  3. A read-only scan of the latest complete screening run finds no stock whose implied share count disagrees with its newest public shareholding pattern by more than the rule's tolerances (2% at the same date, 10% across dates once announced actions apply), other than refused (null) ones. *(Reworded 2026-10-28: the Stage B wording tested against an annual count and the 0.5-2.0 band, which SC-1 drops.)*
  4. A written decision on the 22 BAJAJFINSV picks (exclude, flag or keep), since a guard alone leaves the contamination measuring for a year (Gotcha 50).

  **Original entry (2026-10-26), kept for the record.** **Confirmed in the database** (read-only, 26-27 Oct). Stored `market_cap_crores / current_price` against the latest annual `share_count`: **GMRAIRPORT** 1.000 crore against **1,055.9**, on all 55 screening dates from 23 Aug to 26 Oct; **ATGL** 1.000 against **109.98**, on all 52 dates from 23 Aug to 22 Oct, correct (109.98) from **23 Oct**; **GODREJPROP** 1.000 against **30.12** from **24 Oct** (correct, about 30.12, before; on 26 Oct Rs 1,513 cr sat beside a Rs 1,512.30 row price, so it was priced at another moment, but **not** at a morning scan: none ran that day, the app booted about 13:00, and which job warmed the cache is not established); **BAJAJFINSV** **0.0063** against **159.87**, on all 56 dates from 22 Aug to 26 Oct (about 160 on every NSE-quote-era row in Apr-May). VOLTAMP also reads about 1.0 but is genuine (filed 1.0117). The universe scan found no other stock with an implied count more than 10x from its annual figure on the market-cap side (KAYNES and CEATLTD are 10x+ off because their **annual** `share_count` is a unit slip, the B-176 class). **Scores built on it:** GODREJPROP 23 -> 24 Oct P/E deviation +16.4% -> -95.5%, Valuation 65 -> 98, MID -> SMALL_CAP, composite 10 -> 26. GMRAIRPORT stored at Rs 88 cr (true about Rs 93,000 cr), SMALL_CAP, Valuation 100, P/E deviation -99.6%. ATGL Valuation 100 until 22 Oct, 23 on 23 Oct. **BAJAJFINSV** stored at Rs 10-13 cr (true about Rs 2.6 lakh cr), Valuation 100, P/E deviation -100%, PEG 0.000, composite **86 on 22 Aug** and **>= 65 on 26 of 56 dates**, and recorded as **8 MULTIBAGGER recommendations (22 Aug - 8 Sep) and 14 QUANT_DISCOVERY picks (24 Aug - 23 Sep)**. It scored 44 at its true size on 22 May; the defect's contribution is estimated (not recomputed) at about 15 points, enough to have created most of those picks. Those picks are now in the §23 accuracy record. **Hypothesis refuted:** EPS equal to crore profit, which would make the profit / EPS back-solve return 1.0. Stored `profit / eps` per quarter is about **110** for ATGL, **30** for GODREJPROP, **1,000-1,600** for GMRAIRPORT and about **320** for BAJAJFINSV (2x the annual count, which is the B-178 minority-interest effect). Only SMARTLINK has EPS about equal to profit among 3,404 quarterly rows, and it is not affected. **Inferred, not confirmed:** the bad counts come from the `PaidUpValueOfEquityShareCapital / FaceValueOfEquityShareCapital / 1e7` branch (`NseDataService.java:280-283`), from specific filings. The back-solve cannot produce them, the NSE quote path is walled (B-018), and the switches line up with filings: ATGL corrected when its Sep-quarter filing was first seen (23 Oct 14:05), GODREJPROP broke when its Sep-quarter filing was first seen (24 Oct 08:06). `factC` reads raw fact values with no scaling, so for 1.000 the filing's own facts would have to give paid-up / face value = 1e7. **Not established:** what in those filings produces that; it needs the XBRL itself, which is a live NSE fetch, not yet approved. *Blast radius:* market cap, category, P/E, P/E deviation, PEG, the Valuation dimension and the composite of each affected stock; for BAJAJFINSV also its published picks and every accuracy and IC figure that includes them. The §57 share-basis gate refuses all four, correctly. **Not fixed by B-186** (price x a wrong count is still wrong). (The closure criteria are in the 2026-10-27 update above.) |
| B-188 | P1 | The screening's `current_price` was a stale price on at least three weekday runs | 2026-10-26 | Found in the B-186 investigation (read-only). **14 Sep (Mon):** all 278 rows carry exactly the previous screening date's price (Sat 12 Sep), though the Nifty 50 moved 23,284.7 -> 23,398.1 (`benchmark_daily_close`). **2 Oct (Fri):** the row price equals the 10:00 discovery-scan price for every stock that has one (3 of 3), while the Nifty moved 22,603.85 -> 22,421.95. **20 Oct (Tue):** the same, 6 of 6, while the Nifty moved 23,088.15 -> 22,888.95; the scan and the screening ran in the same boot (`job_run`). None was a market holiday (the index closes changed). The screening takes its price from the last daily candle (`MultibaggerScreenerService` line 805), so the candle it was handed did not reflect the 14:xx market. **Root cause not established.** Candidates, none checked: a cached candle history, the broker returning a morning snapshot of today's candle, or (14 Sep) no candle for today at all. *Blast radius:* `current_price` feeds the technical and price-structure dimensions, the entry ladder, the price filed with each recommendation (§23 accuracy), the §57 lens price and, since B-186, the market cap. It also masked the B-186 artefact on those dates, which read clean because both prices were equally stale. **Not fixed by B-186.** P1 until its frequency and impact are measured; the three dates found so far are the ones the investigation happened to look at. **How to establish isolated vs systemic (read-only first):** (a) for every weekday screening date since August, the share of rows whose `current_price` equals the previous screening date's price (normal is 0-7 rows, 14 Sep was 278 of 278); (b) for every weekday date, the share of same-day QUANT_DISCOVERY picks whose `issued_price` exactly equals the row price (normal is 0, 2 and 20 Oct were 100%); (c) set both against `job_run` boot and start times to see whether stale dates share a cause (a late boot, a long run, a particular boot). Only if a pattern needs confirming at the source: (d) compare against Kite's daily close for a sample, which is a live call needing approval. **Closure criteria:** root cause named; a test pinning it; and ten consecutive weekday runs with zero rows identical to the morning scan price and no date where more than the normal handful of prices repeat the previous date's. **Triage 2026-12-27:** all three dates are NSE trading holidays (14 Sep Ganesh Chaturthi, 2 Oct Gandhi Jayanti, 20 Oct Dussehra), so "none was a market holiday" above is wrong. On a holiday there is no new candle and the price is the previous session's close; Saturday 3 Oct equals Friday 2 Oct on 305 of 305 rows. The root cause is B-204 and it is tracked there, including the stored rows on these dates. |
| B-190 | P1 | A share count from before a capital change is priced after it, until the next filing arrives: allotments and buybacks have already reached stored rows; a bonus or split, which would be off by its whole ratio, has not yet | 2026-10-28 | Found in B-187 Stage C. The app's count comes from the newest quarterly filing, while the price is today's. After a capital change and before the next filing, the market cap therefore uses the old count.<br><br>- **Bonus or split (latent).** After the ex-date the price is quoted on the new count, so the market cap is off by the whole ratio: half for a 1:1 bonus. IRB (ex 30 Mar) and TRENT (ex 4 Jun) were exposed until their next filings (30 Jul and 6 Aug). Computed market caps begin 22 Aug (B-018), and no exact-ratio equity action among the 354 screened symbols had an ex-date from 22 Aug to 27 Oct. So this form has produced no stored row ([b190_check.txt](src/test/resources/evidence/b187/stage_c/derived/b190_check.txt)).<br>- **Allotments, placements and buybacks (fired).** These carry no ratio in the action feed. They reached stored rows, measured against the company's own shareholding patterns: TORNTPHARM's 20 Jul merger allotment (+12.4% shares) was read as the old 33.85 crore on 53 of 56 runs from 23 Aug; also GRANULES +10.1%, GABRIEL +8.1%, SKIPPER +8.2%, and buybacks at TEAMLEASE (-8.9%) and CYIENT (-5.8%). Seven others moved 2-5% (ADANIENT, APARINDS, BHARATFORG, CPPLUS, NETWEB, PVRINOX, STLTECH), and HEGAM's merger (+71%) reached one run. The size band moved for CPPLUS and STLTECH (MID to LARGE) and CYIENT (MID to SMALL), and composites moved by up to 9 points (B-187 Stage C replay, outcomes `PATTERN_NEWER` and `PATTERN_EVENT`).<br><br>*Blast radius:* market cap, size band and size bonus, P/E, the Valuation dimension, the reverse DCF and the composite of any stock between a capital change and its next filing. For a bonus or split that error is the full ratio.<br><br>**Fix (proposed, not made):** steps 5-7 of SC-1 in the B-187 proposal. A newer public pattern supplies the count; an event-dated pattern (Reg 31(1)(c)) states a restructuring; an announced bonus or split multiplies the count from its ex-date. Pinned by `ShareCountResolverTest.Actions.adjust`, `Patterns.restructuring`, `ShareCountStageCEvidenceTest.Irb.pointInTime`, `Trent.bonusWindow` and `Restructuring.eventDated`. Ships with the B-187 integration, and stays open until that is enforced. |
| B-199 | P3 | Thirteen tickers the broker no longer prices: five trusts under the wrong series, and eight renamed, merged or expired lines | 2026-12-18 | Found on the jobs page (SPEC §56): the 13:20 analyst pass, the 14:00 screening and the 16 Dec IPO capture finished with errors, each `Instrument token resolution failed ... under any series form`. Current names checked on 18 Dec against NSE's `EQUITY_L.csv`, `symbolchange.csv` and `namechange.csv`, and the trust series checked by pricing them through the app (`GET /api/research/levels`).<br><br>- **Five REITs and InvITs: the same ticker, on a series the fallback never tries.** Kite prices `EMBASSY-RR` (Rs 423.89), `MINDSPACE-RR` (504.50), `NXST-RR` (161.59), `KRT-RR` (112.15) and `PGINVIT-IV` (92.69). B-169's fallback in `KiteBrokerClient.seriesCandidates` tries only `-BE/-BZ/-SM/-ST`, so all five fail. This is a code gap, not a rename: adding `-RR` and `-IV` to the candidates would price them with no data change. Source: analyst targets (10 rows).<br>- **Renamed or merged; the old ticker is gone from NSE's share list.** `PEL`: Piramal Finance (`PIRAMALFIN`, listed 7 Nov 2025) now carries the business. `GSPL`: no longer listed; Gujarat Gas became Gujarat Energy (`GUJGASLTD` to `GUJENERGY`, 1 Jul 2026, symbolchange.csv). `JBCHEPHARM`: no longer listed. `DRAGARWQ` (Dr Agarwal's Eye Hospital): no longer listed; the parent is `AGARWALEYE`. The NSE files show each old ticker's absence but **not** which company absorbed it, except PEL and GUJGASLTD, so the successors for GSPL, JBCHEPHARM and DRAGARWQ are not confirmed here. Sources: analyst targets (PEL 7, GSPL 12, JBCHEPHARM 8) and `dynamic_universe` (DRAGARWQ, `QUEUED` since 14 Nov, retried by every 14:00 screening).<br>- **Temporary lines that have expired.** `AIRTELPP` (Bharti Airtel partly-paid), `ABFRL-RE` and `L&TFH-RE` (rights entitlements; L&T Finance is now `LTF`). Partly-paid and rights lines exist for weeks, then merge into the ordinary share or lapse. Source: analyst targets (1 row each).<br>- **`OLAPP`**: an `ipo_issues` row named Ola Electric Mobility, listing date 6 Nov 2026, issue dates Aug 2024. Ola Electric trades as `OLAELEC` (listed 9 Aug 2024). `OLAPP` is in none of NSE's three files, and the name suggests a partly-paid line rather than an IPO, but that is not confirmed.<br><br>*Blast radius:* no score is wrong. 21 of 120 open analyst targets are 'still unpriced' (17 Dec 13:21), so those houses' records omit them. DRAGARWQ is never scored and costs paced Kite calls every run. Each affected job reads COMPLETED_WITH_ERRORS every day, which trains the eye past the jobs page (Gotcha 132).<br><br>*Fix (proposed, not made):* (1) add `-RR` and `-IV` to the series fallback, as B-169 did for `-BE`; (2) for merged or expired tickers, do **not** re-map old targets onto the successor: a target on Piramal Enterprises is not a target on Piramal Finance (Gotcha 14). Close them as unpriceable instead; (3) retire `DRAGARWQ` from `dynamic_universe`; (4) find out why the IPO capture filed `OLAPP` as a listing. Items 2-4 are the investor's decision.<br><br>**Progress 2026-12-18 (post-close).** Built and tested on branch `fix/b-199-trust-series` (1,455 tests, 0 failures), **not yet deployed**. (1) `KiteBrokerClient.seriesCandidates` now also tries the REIT `-RR` and InvIT `-IV` series (`KiteSeriesFallbackTest.findsTrustSeries`, `trustSuffixStrips`). (2) new final status `UNPRICEABLE` in `AnalystTargetStatus`, counted apart from `UNPRICED` and never in a hit rate (`AnalystTrackRecord`, `AnalystTargetViewService`, `analyst-cells.js`), set only by `POST /api/analyst/unpriceable?symbol=`: loopback only, refused during the afternoon crunch, and refused when the broker still prices the ticker (`AnalystTargetRetirementService`, `AnalystTargetRetirementTest`). (3) done: `dynamic_universe` row `NSE:DRAGARWQ` set `RETIRED`, `active=false`, with a note. **Deployed 2026-12-18 17:05** (merge `249d390`, clean boot, 0 ERROR lines). `POST /api/analyst/unpriceable` closed all 10 open rows on PEL (1), GSPL (4), JBCHEPHARM (2), AIRTELPP (1), ABFRL-RE (1) and L&TFH-RE (1); the broker priced none of them, and `/api/analyst/track-record` reports `tickerNoLongerTrades: 10`. **Remaining:** confirm the next 13:20 pass (Mon 21 Dec) prices the trust targets (BIRET, EMBASSY, KRT, MINDSPACE, NXST, PGINVIT) and the trust holdings; then resolve. |
| B-203 | P2 | On battery, the laptop's standby freezes the app mid-day and the 09:00 start never wakes it: B-173's keep-awake does not stop Modern Standby | 2026-12-23 | Found investigating the 21 Dec stop (log ends 11:15:02 mid news scan, no error, no shutdown line). Windows System log: Modern Standby entered at 10:41 (`Idle Timeout`) while keep-awake held its request, and the app kept working on mains power (11:00 watchlist, 11:15 news). At **11:19 the laptop was unplugged** (`Kernel-Power 105, AcOnline=false`) while in standby; the app logged nothing more, standby lasted until a touchpad wake at **18:32**, and the process was gone by then (keep-awake released 18:53, 20 min after port 8080 went quiet). `stop-app.bat` logs nothing and Task Scheduler history is disabled, so whether the late 15:45 stop (WakeToRun + StartWhenAvailable) or the start task's 8 h limit ended it is not established. **Wider measurement:** since the B-173 fix (14 Oct) there were **106 standby spells of 5+ min starting 09:00-15:30 on weekdays**, nearly all `Idle Timeout`, so `ES_SYSTEM_REQUIRED` does not stop Modern Standby on this machine. On mains power that is mostly harmless (1 Dec: 8.5 h of standby from 09:12, still 60 of 60 scheduled runs, none late). The days that lost work all had the laptop on battery in standby or with the lid shut: mid-day stops on 13 Nov (13:00), 2 Dec (11:45), 4 Dec (14:12) and 21 Dec (11:15), late or missing runs on 3, 16 and 24 Nov. **Late starts, second cause:** the power plan has **Allow wake timers = Disable on battery** (Enable on AC), so the 09:00 task cannot wake a laptop on battery; on 13 Nov, 4, 7 and 14 Dec `start-app.bat` first ran at 10:32, 11:33, 10:31 and 11:19, on 7 and 14 Dec six minutes after the charger went in. Display off and battery sleep are both 15 min. *Blast radius:* everything scheduled between the freeze and the stop is lost silently - on 21 Dec the 11:30 backfill, 12:15 IPO capture, 12:30 AMFI pull, 12:35 valuation snapshot, 12:40 macro read, 13:20 analyst pass, 14:00 screening, 14:45 insider capture and every 15:xx job (holdings analysis and emails, outcome measurement, tax-lot capture); on a late start, the 09:30 briefing, FII/DII, 10:00 discovery and 10:30 holdings analysis. B-173's 'Limits' line understates this: it says only the lid and power button still sleep the machine. **Fix options (machine settings, the investor's decision):** (a) keep the laptop on mains power 09:00-15:45 - no change needed, the measurement says that alone works; (b) set Allow wake timers to Enable on battery, so the 09:00 and 15:45 tasks fire unplugged; (c) have keep-awake also request `ES_DISPLAY_REQUIRED`, which keeps the screen on and so stops idle standby on battery too, at a real battery cost; (d) make `stop-app.bat` log, so the next one can be attributed. Not fixed. |
| B-208 | P2 | Analyst targets published before a split or bonus are measured against split-adjusted prices, so they resolve as false MISSED | 2026-12-27 | Found in the B-128 work. `AnalystTargetOutcomeService` compares the stored `target_price` (and `price_at_call`) with Kite daily candles, which Kite adjusts back in time for every later split and bonus, while the target stays in pre-action rupees. The price can then never reach a Buy target (false MISSED), and a Sell can read as falsely REACHED. It also hits calls captured correctly when the split comes after capture. Measured read-only: 47 rows sit beyond 5x or 0.2x of their price at call, and about 45 MISSED rows sit above 3x across 18 houses (for example BAJFINANCE target 8,861 against 683 after its 1:2 split and 4:1 bonus; ANGELONE 3,469 against 268.8; FCL 366 against 26.11). *Blast radius:* the published hit rates in `AnalystTrackRecord` for 18 houses, several of them in the 15+ resolved set, and the "price past its target" logic (B-127). *Proposed fix:* adjust at measurement, not at capture: divide the target and the price at call by the cumulative split/bonus factor between `called_on` and the measurement date, from a real corporate-action source (NSE's corporate-actions feed through `NseHosts`, or B-187's SC-1 once wired in). Do not derive the factor from Kite's adjusted close against `broker_stated_price` (both are adjusted, so the ratio is about 1). Until a source exists, give affected rows a distinct terminal status (not UNPRICED, which means no close on the issue date; not DUPLICATE), kept out of `AnalystTrackRecord` and the coverage medians. Re-measuring flips about 45 rows and moves 18 houses' published hit rates, so it needs a dry run listing every flipped row first. Only then can B-128's capture-side magnitude guard be set. |
| B-209 | P2 | A single-stock screen persists a score row with no percentile and can record it as a MULTIBAGGER pick | 2026-12-27 | Found in the B-180 work. `GET /api/multibagger/screen/{symbol}` (`screenSingleStock` -> `screenOne(persist=true)` -> `persistScores`) writes a `multibagger_scores` row under today's date with a null `percentileRank`. `isCandidate` / `isRecommendable` treat a null percentile as passing the top-slice test, so the composite floor alone decides and a MULTIBAGGER recommendation is recorded for any composite of 65 or more (3 such picks on 2026-09-08). Those picks enter the SPEC §23 accuracy record without ever being ranked against a run: the relative-gate bypass B-019 describes, in the B-035 family (Gotcha 50). It is also the only remaining way to create a permanent partial screening date on a weekend or holiday. Related: `screenUnscored` ranks against the latest complete run but persists under `LocalDate.now()`, so a pass run on a day with no (or before the) 14:00 run creates a new partial date instead of joining the run it was ranked against; a full run later that day upserts over it. Since B-180 every reader skips partial dates, but the rows and the picks stay in the tables. *Blast radius:* MULTIBAGGER hit rate, excess return and IC (picks never ranked), and the score history. *Proposed fix:* make the single-stock path compute-to-decide like `evaluateSingleStock` (no row, no pick), or rank it against `ScreeningRuns.latestCompleteDate` and file it under that date, as `screenUnscored` should too. Deciding what to do with the picks already recorded needs the investor. |
| B-210 | P1 | Thesis drift reads a missing 30-day comparison as "no change" and returns INTACT | 2026-12-27 | Found in the B-123 work. `HoldingsDecayService.classify` treats a null 30-day delta as zero, so a holding with no screening score near 30 days ago reads INTACT although the 30-day comparison never ran. Today that applies to essentially every scored holding until about 4 Jan 2027 (the screening gap of Nov-Dec 2026). *Blast radius:* the thesis-drift verdict, which feeds core-holding gate G5, watchlist rule 5 and both holdings emails; an unmeasured holding reads as a healthy one (Gotcha 21). Since B-123 and B-125 the Overview and My Portfolio name these rows as "partly checked" rather than calling them intact. *Proposed fix:* return a distinct verdict (or NO_DATA with a reason) when the 30-day anchor is missing, with a failing `HoldingsDecayRelativeTest` case first. It moves thesis-drift verdicts, so it needs SPEC §6.2 change control. |
| B-211 | P3 | The rebalance proposal's bucket hints ignore the "targets not set" state | 2026-12-27 | Found in the B-125 work. The rebalancing proposal's per-bucket hints (`bucketHints`) are built from the allocation drift without checking `targetsStated`, and do not use the `alertLevel` vocabulary the drift heading now reads. So a proposal can suggest moving money toward targets the investor never chose (the B-121 seeded "Default Portfolio"). *Blast radius:* the rebalance suggestions on My Portfolio (SPEC §10), which are non-executing but are advice-shaped text. *Proposed fix:* triage first; then gate the hints on `targetsStated == true` the same way the drift heading and the attention list are gated (SPEC §27.2a). |
| B-212 | P2 | Core-holding durability and gates test a lender marker no stored row carries | 2026-12-27 | Found in the B-179 work. `DurabilityScorer` (around line 353) and `CoreHoldingService` (around line 109) key their lender branch on `capitalEfficiencyVerdict = NA_FINANCIAL`, which no stored row carries (0 of 305; Gotcha 88: the bank marker is `capexVerdict = NA_FINANCIAL`). Those branches are dead, so banks and NBFCs are judged as non-lenders in core-tier durability and in the core gates. *Blast radius:* `holding_classification` tiers and durability scores for held lenders (HDFCBANK, ABCAPITAL, STARHEALTH today). *Proposed fix:* route both through `NseDataService.isLenderRow(row)` (B-179). Left alone in the B-179 change because it rewrites stored core-tier rows, so it needs its own decision and a before/after list of affected holdings. |
| B-213 | P3 | Lenders that left the universe are judged on a stale newest row | 2026-12-27 | Found in the B-179 work. The lender rule is now the marker on the newest row within 400 days. (a) NSE:IFCI and NSE:JMFINANCIL (newest row 2026-05-08) and NSE:HDBFS and NSE:BAJAJHLDNG (2026-04-18) predate the `capexVerdict` column, so the verdict is null and they now read as non-lenders on the forensics endpoint, in core classification and in the macro reading; `GET /api/fundamentals/forensics` for IFCI, JMFINANCIL and BAJAJHLDNG now runs the cash-conversion check on a lender (B-144's false flag, on-demand only). A null verdict means "not measured", not "not a lender" (Gotcha 21). (b) UTIAMC's newest row (2026-10-10) still carries NA_FINANCIAL with fee-like returns (ROA 9.4, ROE 10.5); it is no longer screened, so it reads as a lender until about Nov 2027. None of these stocks is held or screened. *Proposed fix:* a three-valued answer (lender / not / not measured), or apply the industry test only when the newest row has no verdict at all (which leaves MCX, verdict NO_DATA, untouched). Needs a decision, because B-179 deliberately dropped the industry clause. |
| B-214 | P3 | Companies that switched to consolidated reporting will read as gaps for ever; five series already mix two bases | 2026-12-27 | Found in the B-177 work. (a) GABRIEL, IRCTC, JWL, MGL, PATANJALI, TCIEXP and TIMKEN have one consolidated year (FY2026) against a standalone majority, which looks like a genuine switch. Under the majority-basis rule (the backfill since SPEC §32.6, the live write since B-177) every future consolidated year is skipped and reads as a gap; since B-177 each skip is recorded as a `SKIPPED_FILING_BASIS` revision, so it is visible but not adopted. (b) CERA, GREENPANEL, JYOTHYLAB, RAILTEL and SBFC have a standalone FY2026 against a consolidated majority, so their stored series mixes two bases today. *Blast radius:* CAGRs, margin trends, the §42/§43 lenses and forensic checks for these 12 symbols (Gotcha 73). *Proposed fix:* a decision rule for re-basing a series after a sustained switch (for example two consecutive years on the new basis), applied by a reviewed script with a backup. |
| B-215 | P3 | A promoted universe row that fails evaluation every week keeps the universe cap waiting for good | 2026-12-27 | Found in the B-055 work. Since B-055 the 100-symbol cap evicts nothing while any promoted row has a null or stale score, and logs a WARN with the counts. A row whose `evaluateSingleStock` fails every Saturday (for example a ticker that no longer prices) stays stale for ever, so the promoted set stays above 100 with only a weekly WARN. *Blast radius:* universe size in observation mode; no score or pick. *Proposed fix:* name such rows on the data-health screen (for example "promoted, not measured for N weeks"), and decide whether a row unmeasured for several weeks should be retired. Separately, the ~294 rows retired on their promotion day under the old rule keep their six-month cool-off; clearing it is an investor data decision. |
| B-216 | P3 | `MarketDataService.refreshPrice` still caches a failed lookup as 0.0 | 2026-12-27 | Found in the B-095 work. `refreshPrice` writes a 0.0 failure into `priceCache`. `getCurrentPrice` ignores cached values at or below 0, so it is harmless today, but it contradicts the B-022 rule "never cache a failure" and would bite any new reader of the cache. Also cosmetic: a stray Javadoc ("Fetch recent corporate announcements for a stock.") sits above the SEBI PIT section header in `NseDataService`, attached to the wrong member. *Proposed fix:* cache only a price above 0 in `refreshPrice`; move or delete the stray Javadoc. |
| B-217 | P3 | The Overview's day-change total is a primitive, so "no holding has a close" would read Rs 0 | 2026-12-27 | Found in the B-120 triage. `PortfolioKpis.dayChangeValue` is a primitive `double`. If every holding lacked a previous close, the tile would read Rs 0 / +0.00% instead of "not measured", and a holding with an unknown move still counts in the percentage's denominator. 0 rows are affected today. *Proposed fix:* make the total a nullable `Double` (null when no holding has a move) and leave unknown moves out of the denominator. |

## In Progress

### B-218 - A failed Kite login stopped most jobs for three days while the login job recorded success  `[P1]`  `IN_PROGRESS 2026-12-30`

- **Symptom:** from 28 to 30 Dec 2026 Kite answered every login with `Invalid api_key` (the Kite Connect app's subscription had lapsed). The 09:45 "Kite login recovery" job read SUCCEEDED all three days. Every job needing the broker ran anyway and logged one error per stock: 135 per discovery scan, 1,139 and 1,400 in the two outcome runs, 56 error runs in all. The only hint reaching the investor was a morning-briefing list of five stale sources, with no cause.
- **Root cause:** `TokenManagementService.refreshAccessToken` subscribes to the login and returns, so the scheduled job ended before the login did and its failure was logged on a reactor thread the jobs page does not count. No job checked for a session before calling Kite; only the Saturday screening did (B-032). `KiteAuthService` dropped Kite's message from the exception, so even the log's final line read "Retries exhausted: 3/3".
- **Blast radius:** every Kite-fed input for three trading days: prices, holdings, holdings analysis, watchlist, screening scores, quarterly results, pick outcomes (outcomes have a 7-day grace window, B-028, so a longer outage loses measurements), today's tax-lot capture (Kite `/trades` is today-only; a sale on 28/29 Dec was never recorded). The 15:18 report sent stale-price emails and wrote stale history snapshots (B-221).
- **Fix:** (1) `TokenManagementService.sessionProblem()` returns null with a usable token; otherwise it logs in (subject to the 5-minute B-171 cooldown), waits up to 2 minutes and returns a reason carrying Kite's own message. The login flag is now atomic, since jobs on one cron minute can each ask. (2) Seven Kite-only jobs skip through `JobRunContext.skipWhen(tokens.sessionProblem())` after their window and config guards: holdings sync, price refresh, analysis and report; discovery; watchlist; daily screening; target-hit scan; outcome measurement; tax-lot capture (whose skip line names the tradebook import). The Saturday screening uses the same check, so a failed 07:50 login gets one more try. Partly-Kite jobs keep their other work: analyst measurement is skipped with a WARN after the two captures; the IPO capture's price and candle helpers return "not measured" without calling Kite; `RecommendationTracker`'s Nifty fetch returns null without a session (14 errors per macro read). (3) The 09:45 job (`runLoginNow`) waits for the result and logs the failure on its own thread, and it now has a Re-run button (`@JobRerun`; removed from `NOT_RERUNNABLE`; `JobRerunPolicy.isKiteLogin` exempts it from the session and 14:00 refusals). (4) `DataHealth.brokerSession` adds a "Kite login" check (PROBLEM with Kite's reason, WATCH with no session and no failure, OK); `OutageNotice` lists it first in the morning briefing. (5) `KiteAuthService.kiteMessage` carries Kite's message into the exception. Same pass: the weekly accuracy email's label now says it touches Kite (it fetches candles for the dimension IC), and `WatchlistAnalysisService` no longer logs a rethrown failure as a second ERROR.
- **Files:** [TokenManagementService.java](src/main/java/com/example/trading/broker/kite/TokenManagementService.java), [KiteAuthService.java](src/main/java/com/example/trading/broker/kite/KiteAuthService.java), [JobRunContext.java](src/main/java/com/example/trading/jobs/JobRunContext.java), [JobRerunPolicy.java](src/main/java/com/example/trading/jobs/JobRerunPolicy.java), [JobLabels.java](src/main/java/com/example/trading/jobs/JobLabels.java), [DataHealth.java](src/main/java/com/example/trading/integrity/DataHealth.java), [OutageNotice.java](src/main/java/com/example/trading/integrity/OutageNotice.java), [DashboardService.java](src/main/java/com/example/trading/dashboard/DashboardService.java), the seven schedulers, [AnalystTargetScheduler.java](src/main/java/com/example/trading/analyst/AnalystTargetScheduler.java), [IpoTrackingService.java](src/main/java/com/example/trading/universe/ipo/IpoTrackingService.java), [RecommendationTracker.java](src/main/java/com/example/trading/intelligence/recommendation/RecommendationTracker.java), [WatchlistAnalysisService.java](src/main/java/com/example/trading/watchlist/WatchlistAnalysisService.java).
- **Tested:** `KiteSessionGuardTest` (7: a live token needs no login; Kite's refusal reaches the reason; a later job logs in once the cause is fixed; jobs inside five minutes do not each log in; success clears the failure; the login job waits for its answer; Kite's message is parsed), `HoldingsSchedulerSessionGuardTest` (4: the report sends nothing and writes no snapshot without a session; the window guard answers first and attempts no login), `BrokerSessionHealthTest` (4), a `JobRerunPolicyTest` case, and `MultibaggerSchedulerTokenGuardTest` updated. Full suite 1,846 passing, run in a copy of the project during market hours.
- **Left to verify:** the no-session path live. It needs a real login failure; the next one should show one SKIPPED row per Kite job naming Kite's reason, a "Kite login" PROBLEM on the Data health screen, and that line first in the briefing.

### B-219 - A mail send tried once, so a ten-minute network drop lost the morning briefing  `[P2]`  `IN_PROGRESS 2026-12-30`

- **Symptom:** on 22 Dec 2026 the laptop had no network from 09:20 to about 09:31. The 09:30 briefing and the portfolio snapshot email failed with `Couldn't connect to host smtp.gmail.com, 587` and were never sent.
- **Root cause:** all three send paths (`EmailNotificationService`, `HoldingsReportService`, `WatchlistReportService`) call `JavaMailSender.send` once.
- **Blast radius:** any email whose send falls inside a network drop: that day's briefing, holdings report or alert is simply missing.
- **Fix:** [RetryingMailSender.java](src/main/java/com/example/trading/notification/RetryingMailSender.java) wraps the one `JavaMailSender` bean (a `BeanPostProcessor`), so every sender gets it. A failure to connect (`MailConnectException`, unknown host, refused, no route) is retried after 30 s, 90 s and 3 min; anything else, including a timeout mid-send that may already have delivered, is passed back at once. About five minutes in all, to stay clear of the 15:18-15:28 jobs (B-014).
- **Tested:** `RetryingMailSenderTest` (5: the 22 Dec failure is retried and sent; gives up after four attempts; a refused login and a mid-send timeout are not retried).
- **Left to verify:** a real send that succeeds on a retry (logged as "Mail sent on attempt N").

### B-220 - The daily AMFI NAV download had no retry  `[P3]`  `IN_PROGRESS 2026-12-30`

- **Symptom:** on 23 Dec 2026 the 12:30 pull timed out after 90 s and the day's fund NAVs were not updated.
- **Fix:** `AmfiNavClient.fetchNavAll` retries a transport failure once after 60 s; an empty or malformed body still fails at once ([AmfiNavClient.java](src/main/java/com/example/trading/funds/amfi/AmfiNavClient.java)).
- **Left to verify:** a pull that succeeds on its retry.


### B-204 - The app ran every job on an NSE trading holiday  `[P2]`  `IN_PROGRESS 2026-12-25`

- **Symptom:** on 25 December 2026 (Christmas, an NSE holiday) the 09:00 Windows task started the app and every job was set to run as on a trading day. The app was stopped by hand at 09:44; otherwise the 14:00 screening would have written a screening dated the holiday on 24 December's prices, recorded every pick a second time under the holiday's date, and sent the usual emails.
- **Root cause:** `MarketHoursService.isMarketOpen()` knew weekdays and 09:15-15:30, nothing else. The gap was documented (DataHealth, the jobs page, Gotcha 106a) and treated as permanent.
- **Blast radius:** the screening history (an extra date of stale prices, which the walk-forward harness counts as a screening date), the `recommendations` table (duplicate picks; not extra independent periods, so significance figures are unaffected), the emails, and the data-health screen, which called every day after a holiday "one session behind".
- **Fix:** `scheduler/NseHolidayCalendar` reads `nse-trading-holidays.csv`, copied from NSE's holiday-master API (equity segment): 20 holidays in 2026, 18 in 2027. `isMarketOpenAt` returns false all day on a listed holiday, so every job skips without being edited. A year the file does not cover has no holidays (the old behaviour: wrongly calling a trading day closed would skip every job for a day). A malformed line stops the load. The Saturday carve-out is unchanged. Skipped runs name the holiday on the jobs page; DataHealth no longer counts a holiday as an owed session, and a new check warns (never PROBLEM) from 1 November when next year's list is missing. SPEC 3.4.
- **Tested:** `NseHolidayCalendarTest` (6), `DataHealthHolidayTest` (3).
- **Damage already done (counted 2026-12-27, read-only):** before the calendar existed the app ran on 7 weekday NSE holidays. `multibagger_scores` holds 1,255 rows dated on 5 of them: 26 Mar 82, 28 May 288, 14 Sep 278, 2 Oct 305, 20 Oct 302. `recommendations` holds 420 non-MACRO_EVENT picks on 6 of them: 28 May 186 (MULTIBAGGER 162, QUANT_DISCOVERY 1, SECTOR_REVERSAL 23), 26 Jun 17 (QD 1, SR 16), 14 Sep 56 (MB), 2 Oct 70 (MB 64, QD 6), 20 Oct 76 (MB 66, QD 10), 10 Nov 15 (QD); 348 of them are MULTIBAGGER picks on the five screening dates. Each holiday row repeats the previous session's prices (B-188). Nothing was archived or deleted: moving stored evidence needs the investor's approval.
- **Holiday check shipped (2026-12-27):** `DataHealth.holidayDatedRows` ([DataHealth.java:708](src/main/java/com/example/trading/integrity/DataHealth.java#L708)), check "calendar" on the data-health screen, lists every weekday NSE holiday that carries screening rows or non-MACRO_EVENT picks, with the holiday's name and the counts. It is WATCH or OK, never PROBLEM; it ignores Saturday holidays (the Saturday window ignores holidays by design) and reads "Not counted" (WATCH), never clean, when a count fails. It uses `MarketHoursService.isTradingDay`, which had no caller. Counts come from two grouped queries, `MultibaggerScoreRepository.countRowsByScreeningDateIn` ([MultibaggerScoreRepository.java:47](src/main/java/com/example/trading/persistence/MultibaggerScoreRepository.java#L47)) and `RecommendationRepository.countByIssuedDateInExcludingSource` ([RecommendationRepository.java:30](src/main/java/com/example/trading/persistence/RecommendationRepository.java#L30)), run from `DashboardService.dataHealth` ([DashboardService.java:322](src/main/java/com/example/trading/dashboard/DashboardService.java#L322)); `NseHolidayCalendar.holidays()` is a new read-only accessor. Tests: 5 new cases in `DataHealthHolidayTest` (8 in all); the class did not compile on the old code. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27. The two JPQL queries have not been run against the live database (no JPA context test covers them). Live check after deploy: health.html shows "Rows dated on a market holiday" as WATCH with 7 dates, 1,255 screening rows and 420 picks.
- **To verify before closing:** the next listed weekday holiday (26 Jan 2027) shows every job SKIPPED with the holiday named on the jobs page, and no `multibagger_scores` row is dated that day.

### B-205 - Kite HTTP errors were never retried: one 504 failed a stock for the day  `[P2]`  `IN_PROGRESS 2026-12-25`

- **Symptom:** the jobs page showed four jobs ending "completed with errors" for broker timeouts: the 15:00 watchlist run lost STARHEALTH to a Kite 504 at 15:00:03 on 22, 23 and 24 Dec (every other request that day succeeded); the 24 Dec holdings analysis lost TCS, HINDALCO, CPPLUS and MARKSANS to 504s; the 19 Dec weekly screening hit a 503 on a quote.
- **Root cause:** every read in `KiteBrokerClient` turned an HTTP error into a plain `RuntimeException` inside `onStatus`, so the retry filter, written to retry 401 and 429 on `WebClientResponseException`, never matched. Only network/DNS errors were ever retried. That made the 429 branch dead code too, though the pacing gate (B-027) means 429s were not seen.
- **Blast radius:** any stock whose read failed was skipped for that run: holding analysis and exit-alert inputs, the watchlist verdict, a screening row. Each one also logged an ERROR, which made the jobs page read "completed with errors" for a transient fault.
- **Fix:** the nine read handlers raise `KiteHttpException`, which keeps the status. 502/503/504 on a read are retried twice (1-4 s backoff), a separate, shorter budget, so a real Kite outage cannot multiply a 300-stock screening into the afternoon jobs (B-014). 401 and 429 keep the five-attempt budget. Writes (place, exit, cancel, modify an order) are untouched and never retried on a gateway failure, because a timed-out write may already have been carried out. A retried attempt logs WARN, not ERROR; the caller still logs the final failure. When retries run out, the caller gets the original exception instead of "Retries exhausted: 5/5" (the 22 Dec holdings sync logged only that).
- **Tested:** `KiteGatewayRetryTest` (6): a 504 then 200 returns the data in two calls; a persistent 503 gives up after two retries with the original message; a 400 is one call; a 429 is retried; a write is one call.
- **To verify before closing:** a week of jobs with no "completed with errors" caused by a single 5xx, and any `Kite gateway did not answer` WARN followed by the stock's data being received.

### B-206 - Retired and renamed tickers logged an ERROR on every run, for ever  `[P3]`  `IN_PROGRESS 2026-12-25`

- **Symptom:** the 13:20 analyst pass ended "completed with errors" on 13 of 18 runs, mostly for tickers Kite no longer knows. ICICIPRULI did it daily from October (4 open analyst targets), although the company still trades: NSE's equity list shows the same ISIN, INE726G01019, as **ICICILIFE**. The Friday accuracy email logged 10 ERRORs for old picks on HEG, GSPL, GUJGASLTD and JBCHEPHARM.
- **Root cause:** rows keep the ticker they had (rightly). When NSE renames or retires one, every job that still prices an old row asks Kite and logs an ERROR, every run. Gotcha 14 correctly forbids guessing a successor, so nothing ever settled it.
- **Blast radius:** the jobs page, where permanent errors hide new ones; ICICIPRULI's analyst targets were never measured.
- **Fix:** `broker/kite/SymbolChanges` reads `kite-symbol-changes.csv`, hand-checked against NSE's `EQUITY_L.csv` on 2026-12-25. RENAMED rows need the same ISIN and no demerger at the change; the old ticker is then priced under the new one and answered under the old (only ICICIPRULI -> ICICILIFE qualifies; stored prices run on without a step). RETIRED rows return "no price" at once with one INFO line and no Kite call: HEG (its ISIN trades as HEGAM, but HEGRAPHITE was demerged in Nov 2026), GUJGASLTD (now GUJENERGY, with GSPL Transmission demerged in Sep 2026), GSPL and JBCHEPHARM (gone from NSE's list). A ticker changed with a demerger is never a rename, because the new ticker carries only part of the old share. A row without evidence, or a rename without an ISIN, fails the load.
- **Tested:** `KiteSymbolChangesTest` (5). `KiteSeriesFallbackTest.deadSymbolIsNotRetriedOrGuessed` now uses a made-up ticker, since HEG is a checked row.
- **To verify before closing:** the next 13:20 analyst pass prices the ICICIPRULI targets through ICICILIFE and logs no ERROR for it, and the next Friday accuracy email logs none for the four retired tickers.

### B-201 - The 10:00 discovery email kept presenting picks that its own record says lose  `[P1]`  `IN_PROGRESS 2026-12-18`

- **Symptom:** every weekday at 10:00 the investor received a score-ranked list with entry, stop and target levels. Read on 2026-12-18 from `/api/accuracy/summary`, those picks trailed the Nifty by **2.4 pp at 30 days (663 picks) and 6.3 pp at 90 days (373)**, hit their stop-loss 39.8% / 41.8% of the time against their target 15.1% / 25.7%, and the score's IC was 0.007 / 0.023. Only the 180-day row is positive: +1.2 pp, on 57 picks, which is about one independent period.
- **Root cause:** not a code defect. Nothing connected the measured record to the surface that shows the picks. The record was on the Track Record page, while the email went out every day regardless. SECTOR_REVERSAL had the same gap closed by hand in Aug (SPEC 25.6).
- **Blast radius:** the investor's watchlist and buying decisions, via the daily email, the email sent by `GET /api/research/discover/quantitative`, and the 15:05 target-hit alert for these picks. Since 2026-09-05 SPEC 19 has also barred an output whose content is entry, stop and target levels.
- **Fix:** `scanner/DiscoveryConfig` adds `trading.discovery.actionable` (Java default and yml **false**). When false, `QuantitativeDiscoveryReportService.runAndSendReport` still runs the scan, which records every pick with `RecommendationTracker`, and sends no email. The manual endpoint answers `MEASURED_NOT_SHOWN` with counts only, and `TargetHitAlertService` skips QUANT_DISCOVERY. SPEC 12.3, 14, 15, 25.6, 26.2.
- **Tested:** `DiscoveryShadowModeTest` (7): the default and the yml are false; when off the scan still runs and nothing is emailed; when on the email goes as before; the target-hit alert skips these picks only while they are off.
- **Third reader fixed (2026-12-27):** the stock page's pick record (`GET /api/accuracy/by-symbol`) still listed every pick under "Times the app recommended this stock", with targets, including SECTOR_REVERSAL and the suppressed discovery picks. It now returns `PickHistoryRow` ([RecommendationAccuracyController.java:109](src/main/java/com/example/trading/api/RecommendationAccuracyController.java#L109), rule in `pickHistory`, [RecommendationAccuracyController.java:117](src/main/java/com/example/trading/api/RecommendationAccuracyController.java#L117)): the entity fields stay at the top level of the JSON (`@JsonUnwrapped`), plus `shownToInvestor` / `status` / `note`. Rows are marked, never dropped (SPEC 25.1). SECTOR_REVERSAL reads `ENGINE_REMOVED` with `shownToInvestor` **null**: the engine emailed picks until 2026-08-25, so which rows were shown is unknown. QUANT_DISCOVERY while the switch is off: rows issued on or after 2026-12-19 (`DISCOVERY_FIRST_UNSHOWN_DATE`, [RecommendationAccuracyController.java:96](src/main/java/com/example/trading/api/RecommendationAccuracyController.java#L96)) read `MEASURED_NOT_SHOWN` (false); earlier rows read `SWITCHED_OFF_SINCE` (true). The switch went live at 17:05 on 2026-12-18, after that day's 10:00 email, so 681 of the 715 stored discovery rows were emailed and must not be called unshown. MACRO_EVENT appears only with `includeMacro=true`, as `READING`. `page-stock.js` renames the section "This stock in the app's pick record", adds a Status column ([page-stock.js:45](src/main/resources/static/js/page-stock.js#L45): Shown / Measured, not shown / Switched off since / Engine removed, reason as tooltip) and draws no target on a marked row. `QuantitativeDiscoveryScheduler` logs "Daily scan complete" instead of "Daily scan report sent" ([QuantitativeDiscoveryScheduler.java:42](src/main/java/com/example/trading/scanner/QuantitativeDiscoveryScheduler.java#L42)). Tests: `DiscoveryShadowModeTest` (13; new cases include `aDiscoveryPickMadeWhileItWasStillEmailedIsNeverCalledUnshown` and `schedulerLogDoesNotClaimAReportWasSent`) and `OverviewSurfaceContractTest.stockPageMarksSuppressedPicks`; they failed or did not compile on the old code. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27. **Known limit:** the switch carries no history, so if it is ever turned back on, rows recorded while it was off read as Shown.
- **To verify before closing:** the first 10:00 run after deploy logs `recorded for measurement, not emailed`, sends no discovery email, and new QUANT_DISCOVERY rows still appear in `recommendations` for that date; and stock.html for a stock with QUANT_DISCOVERY and SECTOR_REVERSAL rows shows the Status column.

### B-202 - A deleted engine could still email "recommended picks" through the target-hit alert  `[P2]`  `IN_PROGRESS 2026-12-18`

- **Symptom:** `TargetHitAlertService.scanAndAlert` scanned `SECTOR_REVERSAL` recommendations as well as QUANT_DISCOVERY. The engine was deleted on 2026-09-03 (SPEC 39.2) after an IC of -0.163 / -0.195, but its rows are kept and the alert looks back 365 days. **It fired (corrected 2026-12-27; this line first called it latent).** `target_hit_events` holds 53 SECTOR_REVERSAL rows, 43 of them dated after 2026-09-03, over 19 scan days from 15 Sep to 24 Dec; each scan day sends one email. The last was 24 Dec at 15:05, on the old code: NSE:CIPLA, target 1,539.7, the day's only hit.
- **Root cause:** the removal pass deleted the producer and kept the record, as SPEC 25.1 requires, but did not remove the record's one remaining reader that shows picks. B-162 fixed the same gap for the Overview headline only.
- **Blast radius:** the 15:05 target-hit email, i.e. "consider booking or reviewing" prompts based on an engine that measured negative.
- **Fix:** the SECTOR_REVERSAL scan is removed from the alert. The rule is now that only an engine whose picks are shown may announce that one reached its target. The rows stay for SPEC 23. SPEC 26.2.
- **Tested:** `DiscoveryShadowModeTest.aDeletedEngineIsNeverAlertedWhateverTheSwitchSays`.
- **Deployed:** merged in PR #23 (commit 856499f), live since the 24 Dec 18:45 boot. No 15:05 run has used it yet (25 Dec the app was stopped at 09:44; 26 Dec was a Saturday).
- **To verify before closing:** the 15:05 run on Mon 28 Dec logs no SECTOR_REVERSAL lookup and completes without errors (jobs page), and `target_hit_events` gains no SECTOR_REVERSAL row.

### B-189 - Annual `share_count` rows carry the B-187 filing error (paid-up capital entered as the face value), and steady runs of it look trustworthy  `[P2]`  `IN_PROGRESS 2026-12-27`

- **Symptom:** thirteen `annual_fundamentals` rows hold a face value above 100 or a count at or below 0.01 crore: MTNL FY2020-FY2025 (1.000 crore at face value 630, its paid-up capital in crore), HINDUNILVR FY2018, CEATLTD FY2026, SUNPHARMA FY2025, INTELLECT FY2025, FILATEX FY2026, CSBBANK FY2021, CANFINHOME FY2025. KAYNES FY2023-FY2024 store an absolute count (6,391,807.3 crore). Found extending B-187 to the annual side, 2026-10-27.
- **Root cause:** the annual writer stored whatever the filing said. Nothing checked the face value or the count, and the >100,000-crore rule (Gotcha 65) divided a value that the filing path had already converted.
- **Blast radius:** DILUTION and capital-allocation readings (§32.4, §42) and the §57 share basis for the affected stocks.
- **Write-time guard shipped (2026-12-27):** new pure `AnnualShareCountCheck` ([AnnualShareCountCheck.java:35](src/main/java/com/example/trading/fundamentals/AnnualShareCountCheck.java#L35)), called from `FundamentalsHistoryService.recordYear` ([FundamentalsHistoryService.java:306](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java#L306)) on every XBRL write (screening `recordFromXbrl`, archive backfill, `fillIntegratedYears`) and from the import's share-count setter. A face value of 0 or above Rs 100 is refused, with the count derived from it. A count at or below 0.01 crore is refused. A count above 100,000 crore is refused on the filing path (it is a malformed filing there, not a unit: dividing again would store KAYNES at 0.639 crore against a true ~6.4) and divided by 1e7 on the import path only (`normaliseImported`, [AnnualShareCountCheck.java:83](src/main/java/com/example/trading/fundamentals/AnnualShareCountCheck.java#L83); the one threshold is `ABSOLUTE_SHARE_COUNT_THRESHOLD`, [AnnualShareCountCheck.java:45](src/main/java/com/example/trading/fundamentals/AnnualShareCountCheck.java#L45)). A refused figure is stored as null and logged at WARN with the filed figures; through the B-046 non-null merge it never erases a stored figure.
- **Tested:** `AnnualWriteGuardTest$SelfChecks` (7 cases on the stored MTNL / CEATLTD / SUNPHARMA / CANFINHOME / KAYNES / PERSISTENT figures) and `AnnualShareCountCheckTest` (8). Six of the seven self-check cases failed on the old code (for example `mtnlPaidUpAsFaceValue`: the old code stored 1.0 at 630, and `refusalDoesNotEraseStoredFigure`: it overwrote 63 with 1.0). Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27.
- **Still open:** the 15 bad rows already stored stay as they are (the same merge that protects good figures leaves them). Removing them needs an approved, backed-up, scripted cleanup; it can move DILUTION / capital-allocation readings for about 9 stocks, so SPEC §20 applies. Corroboration against the 31 March shareholding pattern waits for B-187 stage 2. Known limit: PERSISTENT FY2019 (face value 20 against 10 elsewhere) is plausible and passes.

### B-176 - `annual_fundamentals.share_count` carries unit slips and face-value mis-tags that nothing refuses at write time  `[P2]`  `IN_PROGRESS 2026-12-27`

- **Symptom:** found by the §57 lens refusing real stocks on the 2026-10-13 run: a one-year spike that reverses the next year (SRF FY2023, GRAPHITE FY2022, JUBLFOOD FY2024, MARKSANS FY2025), a face value that goes back to an earlier value (APOLLOHOSP FY2025, SUPREMEIND FY2022), and a unit slip (SUNPHARMA FY2025, now covered by B-189).
- **Root cause:** no check compared a year's share count or face value with the years around it.
- **Blast radius:** DILUTION / CORPORATE_ACTION flags, capital-allocation readings and the §57 lens for those stocks.
- **Write-time neighbour check shipped (2026-12-27):** in `AnnualShareCountCheck.check` ([AnnualShareCountCheck.java:98](src/main/java/com/example/trading/fundamentals/AnnualShareCountCheck.java#L98)), applied by `recordYear` against the nearest stored year on each side within 3 years that itself passes the B-189 self-checks (`neighbour`, [AnnualShareCountCheck.java:166](src/main/java/com/example/trading/fundamentals/AnnualShareCountCheck.java#L166)), so MTNL's malformed run is never evidence. A count 5x or more away from two neighbours that agree within 10% is refused, **whether or not the face value moved**: a real split or bonus persists into the next year, so a "face changed by the matching ratio" exception would have accepted SUPREMEIND FY2022. A face value out of line with two agreeing neighbours is refused, with its count unless that count still matches both neighbours. That is APOLLOHOSP FY2025: the bad year is the middle one, and refusing the year in which the face value returns would refuse the correct FY2026. A genuine split is accepted (JUBLFOOD FY2023, 13.1969 at 10 -> 65.9845 at 2), and so is a sustained bonus. Refusals are null plus a WARN, never a guessed value (Gotcha 65), and never erase a stored figure.
- **Tested:** `AnnualWriteGuardTest$Neighbours` (8 cases on stored figures) and `AnnualShareCountCheckTest` (boundaries: 4.99x accepted and 5x refused, neighbours disagreeing by more than 10%, a face blip with a matching count kept, neighbour selection skipping malformed and out-of-reach years). Four spike cases failed on the old code. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27.
- **Still open:** the stored spikes remain (SRF FY2023, GRAPHITE FY2022, JUBLFOOD FY2024, MARKSANS FY2025, APOLLOHOSP FY2025, SUPREMEIND FY2022, SUNPHARMA FY2025). The guard refuses them only if a later filing re-writes those years, and the merge then keeps the stored value. Cleaning them is a separate approved step, under §20 if a DILUTION / CORPORATE_ACTION flag changes. Known limit: the newest year has no following neighbour, so a spike there is accepted until the next year arrives (the §57 lens refuses it meanwhile).

### B-177 - Reporting basis: the live annual write had no basis guard, kept no revision history, and 96 rows had no `available_from`  `[P3]`  `IN_PROGRESS 2026-12-27`

- **Symptom:** measured in the §57 design: 9 live-row basis switches, 17 rows with `consolidated = NULL`, and FY2026 rows with a null `available_from`. The backfill settles on the majority basis (Gotcha 73), but the screening-time write (`recordFromXbrl`) overwrote a year with whichever basis the latest filing carried and kept no record of what it replaced.
- **Blast radius:** CAGRs, §42/§43 and turnaround verdicts for a symbol whose series mixes bases; and the §58 back-test, which treated a year with no `available_from` as never public.
- **Fix (2026-12-27):** (1) `recordYear` applies the majority-basis rule itself, one copy (`majorityBasis`, [FundamentalsHistoryService.java:293](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java#L293)): the screening write and `fillIntegratedYears` keep the symbol's stored majority (`storedBasis`, [FundamentalsHistoryService.java:256](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java#L256); consolidated wins a tie, unknown-basis rows do not vote) and skip a filing on the other basis, never converting it. The archive backfill decides over all the evidence (`combinedBasis`, [FundamentalsHistoryService.java:271](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java#L271)): the archive's years on its own basis plus the stored years the archive does not cover, so one or two screening-written years on the other basis cannot out-vote a whole archive and mark the symbol COMPLETE with none of its history written. A year skipped for basis counts as seen (`mixedBasisSkipped`), so `complete()` still holds (Gotcha 102). (2) New append-only table `annual_fundamentals_revision` ([AnnualFundamentalsRevisionEntity](src/main/java/com/example/trading/fundamentals/AnnualFundamentalsRevisionEntity.java), [AnnualFundamentalsRevisionRepository.java:19](src/main/java/com/example/trading/fundamentals/AnnualFundamentalsRevisionRepository.java#L19): no delete, no bulk save, no update). It records one row per changed stored figure (16 fields, old and new value), per changed stored basis, and once per (symbol, FY, basis) per skipped filing (`SKIPPED_FILING_BASIS`), so a genuine switch stays visible. Rows are saved one at a time; `save` and `exists` run in REQUIRES_NEW, so a failed revision insert cannot roll back the annual write (Gotcha 129). A fill (null to value) is not a revision. (3) `SchemaMigrationRunner.fillEstimatedAnnualAvailability` ([SchemaMigrationRunner.java:456](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java#L456)) gives every `source = 'XBRL'` row with a null `available_from` the writer's own estimate (31 March + 5 months, `available_from_estimated = true`), only where the date is null, once, at boot. Read-only preview: **96 rows** across 73 symbols (69 FY2026 -> 2026-08-31, 27 FY2017-FY2024 -> 31 Aug of their year). It changes no score: its readers are `LensBacktest` (writes nothing) and the §57 inputs hash, and none of the 73 symbols has a `valuation_gap_snapshot` row.
- **Tested:** `AnnualWriteGuardTest$Basis` (skip, tie to consolidated, no stored basis writes, backfill skip still completes, `archiveOutweighsOneStoredYear`; the last failed on the first version of this fix), `AnnualFundamentalsRevisionTest` (8), `AnnualAvailabilityFillTest` (3, including XBRL rows only). Two basis cases failed on the old code; the others use new API. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27.
- **Live check after deploy:** the boot log reads `estimated available_from on 96 of 96 annual_fundamentals row(s)`, then `SELECT count(*) FROM annual_fundamentals WHERE available_from IS NULL AND source = 'XBRL'` returns 0. After the next 14:00 screening, `annual_fundamentals_revision` holds SKIPPED_FILING_BASIS rows only for the 13 symbols below.
- **Still open:** the 13 rows stored off their symbol's majority (CERA, GABRIEL, GREENPANEL, IRCTC, JWL, JYOTHYLAB, MGL, PATANJALI, RAILTEL, SBFC, TCIEXP, TIMKEN FY2026; NESTLEIND FY2024) are not rewritten (B-214). The 17 null-basis rows are left alone by design.

### B-050 - Retro-backtest fixture is 9 winners / 10 controls and the 200-candle gate drops recently listed winners only  `[P2]`  `IN_PROGRESS 2026-12-27`

- **Symptom:** KPITTECH, POLYCAB and SONACOMS (listed 2019-2021) failed the 200-candle gate; no control did. Only 6 winners were scored, the output did not say which group a skip came from, and it showed no spread, so one outlier could move the winner mean by ~10 points unseen.
- **Root cause:** the output reported means only, and the listing-age requirement was implicit in a candle count.
- **Blast radius:** the SPEC §33 retro-backtest, the only historical check on the four price dimensions.
- **Output fixed (2026-12-27):** `RetroBacktestService` returns structured skips (`RetroSkip`, [RetroBacktestService.java:305](src/main/java/com/example/trading/intelligence/recommendation/RetroBacktestService.java#L305): symbol, base year, group WINNER / CONTROL, reason LISTED_TOO_RECENTLY / INSUFFICIENT_HISTORY / NO_AS_OF_PRICE / ERROR, candles, detail) in `skipDetails`; requested and scored counts per group; per dimension, winner and control sample sd (null below two values, never 0), median and `leaveOneOutMaxShift` ([RetroBacktestService.java:353](src/main/java/com/example/trading/intelligence/recommendation/RetroBacktestService.java#L353)); `minHistoryCandles` (200, kept, [RetroBacktestService.java:67](src/main/java/com/example/trading/intelligence/recommendation/RetroBacktestService.java#L67)) and a `listingRule` string. The listing rule is derived: the longest scorer lookback is 252 bars (`LONGEST_SCORER_LOOKBACK_BARS`, [RetroBacktestService.java:75](src/main/java/com/example/trading/intelligence/recommendation/RetroBacktestService.java#L75)), which at ~248 NSE trading days a year is 13 months before 31 Dec of the year before the base year. A case with a recorded listing month that fails it is skipped with no broker call. The 200-candle gate stays below 252 bars, so a case with 200-251 candles is scored on a truncated 52-week window, and `listingRule` says so. `validateFixture` ([RetroBacktestService.java:208](src/main/java/com/example/trading/intelligence/recommendation/RetroBacktestService.java#L208)) reports every case that can never be scored. Fixture membership is unchanged.
- **Tested:** `RetroBacktestServiceTest` (7): a 170-candle case is skipped as INSUFFICIENT_HISTORY and attributed to CONTROL; a too-recent listing is skipped with no candle call; winners {10,20,90} against controls {20,20,30,30} give sd 43.589 / 5.774, medians 20 / 25 and a leave-one-out shift of 25; one value gives null sd and null shift; `validateFixture(DEFAULT_CASES)` names exactly KPITTECH, POLYCAB and SONACOMS. The class did not compile on the old code. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27. No live check: it is a manual tool that writes nothing.
- **Needs the investor:** KPITTECH (listed 2019-04, base year 2020), POLYCAB (2019-04, base 2020) and SONACOMS (2021-06, base 2021) can never be scored. Record in SPEC §33, before anyone sees results, whether to rebase KPITTECH and POLYCAB to 2021 (only if they still multiplied from there) and re-match their controls, and what genuine 2018-2023 multibagger listed by Nov 2017 replaces SONACOMS. Never guess a successor ticker (Gotcha 14).

---

## Resolved Bugs

### B-221 - The 28 and 29 Dec 2026 holdings-history snapshots were written from 24/25 Dec prices  `[P3]`  `RESOLVED 2026-12-30`

- **Symptom:** `holdings_history` held 25 rows for each of 28 and 29 Dec with identical prices and the same total (Rs 2,28,072), so the equity curve showed two flat days and put three days' move on 30 Dec.
- **Root cause:** with no Kite session (B-218) the 15:18 report's sync failed and the day's snapshot was recorded anyway from the last stored prices.
- **Blast radius:** the portfolio equity curve, per-stock sparklines and the daily chain of the time-weighted return (SPEC §46). No total or tax figure.
- **Fix:** recurrence is stopped by the B-218 session guard on the 15:18 report. The 50 rows were removed on the investor's instruction (2026-12-30, 16:00, after the close): moved in one transaction into `archive_b221_holdings_history` with a row-count check, the same pattern as B-193/B-198. Undo: `INSERT INTO holdings_history SELECT * FROM archive_b221_holdings_history ON CONFLICT DO NOTHING;`
- **Verified:** after the move `holdings_history` holds 25 rows on 24 Dec and 24 on 30 Dec and none between; the archive holds 50. The dashboard could not be checked the same evening (the app had stopped at 15:45); check the Overview equity curve on the next run.

### B-109 - A company name that contains another company's name resolved to the wrong ticker  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** *"Buy Larsen and Toubro Finance; target of Rs 260: Motilal Oswal"* resolved to NSE:LT (~Rs 3,380) instead of NSE:LTF (~Rs 260). On the feed path, three L&T Finance notes (#1494, #3001, #7902) sat under NSE:LT and two ICICI Prudential AMC notes (#106, #1630) under the Bharat 22 ETF (NSE:ICICIB22).
- **Root cause:** an alias gap: the universe holds LTF as "L&T Finance Ltd.", so the long form never matched it and the parent did. `FeedSubjectCheck` accepted a feed id that agreed with the note on one word without asking whether another listing named the note more completely.
- **Blast radius:** analyst targets filed and measured on the wrong company: house hit rates (§49.9), coverage counts and medians on the stock page and portfolio.
- **Fix:** (1) `FeedSubjectCheck`: after a candidate id agrees with the note, `preferSpecific` ([FeedSubjectCheck.java:204](src/main/java/com/example/trading/analyst/FeedSubjectCheck.java#L204)) checks whether another label names it more completely. The subject is first rewritten through a multi-word long-form step (`LONG_FORMS`, [FeedSubjectCheck.java:178](src/main/java/com/example/trading/analyst/FeedSubjectCheck.java#L178): Larsen and Toubro -> L and T -> LT), because the fold works one word at a time, and a PDF file name that continues the heading word for word is used as the subject (`moreSpecificSubject`, [FeedSubjectCheck.java:187](src/main/java/com/example/trading/analyst/FeedSubjectCheck.java#L187); #3001). If the note carries a group-separating word (`GROUP_SEPARATORS`, [FeedSubjectCheck.java:168](src/main/java/com/example/trading/analyst/FeedSubjectCheck.java#L168): Finance, AMC, Life, Holdings, ...) that the chosen label lacks and another label carries, the row uses that id when it is one of its own, otherwise the note is refused. It still never re-files. (2) `HeadlineSubjectResolver` indexes long forms of abbreviated names (`LONG_FORMS`, [HeadlineSubjectResolver.java:68](src/main/java/com/example/trading/analyst/HeadlineSubjectResolver.java#L68): L&T Finance is also LARSEN AND TOUBRO FINANCE) and refuses a match followed by a group word the index cannot place (`tokenAfter`, [HeadlineSubjectResolver.java:184](src/main/java/com/example/trading/analyst/HeadlineSubjectResolver.java#L184)), so "Mahindra and Mahindra Financial" no longer resolves to M&M.
- **Tested:** `FeedSubjectCheckTest$GroupCompanies` (10 cases on verbatim ids from `broker_symbol_map`: #1494 and #3001 refused naming LTF, #598 genuine L&T kept, #106 refused, a both-ids row uses ICICIAMC, #829 ICICI Pru Life kept, #574 Bajaj Housing Finance kept, an unrelated slug ignored) and `HeadlineSubjectResolverTest.longFormGroupCompany` / `parentStillResolves` / `groupCompanyTheIndexCannotPlaceIsRefused`. On the old code five GroupCompanies cases and two resolver cases failed (for example `expected: "NSE:LTF" but was: "NSE:LT"`).
- **Verified:** before the Java (Gotcha 164), a whole-ledger dry run over all 7,898 feed rows changed exactly 6 decisions, all USE -> REFUSE_OTHER_COMPANY and all genuine misfiles (#106, #1630, #1494, #3001, #7902, #7072). The resolver dry run over 7,926 headlines changed 43, all L&T Technology Services / Finance moving off NSE:LT or "Mahindra and Mahindra Financial" moving off M&M to AMBIGUOUS; none moved a correct answer to a wrong one. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: run [b109-b207-analyst-fixes.sh](scripts/b109-b207-analyst-fixes.sh) once with the app up (loopback). It refiles #1494, #3001 and #7902 to NSE:LTF and #106 and #1630 to NSE:ICICIAMC; re-running answers 409.
- **Known limit:** `LONG_FORMS` holds only Larsen and Toubro; other long-form group names rely on the separator-word refusal.

### B-110 - A commodity contract wearing an exchange's name resolved to that exchange's own ticker  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** *"Motilal Oswal recommends 'buy' on MCX Copper, set target at Rs 915"* was read as a target on NSE:MCX (the listed exchange, ~Rs 10,000). Rs 915 is a copper futures price.
- **Root cause:** the all-caps ticker fallback in `HeadlineSubjectResolver` matched `MCX` and could not see that the next word made it a contract.
- **Blast radius:** a nonsense target on MCX in the ledger and in MCX's coverage median. Latent: no stored row was affected.
- **Fix:** `resolveByTicker` ([HeadlineSubjectResolver.java:166](src/main/java/com/example/trading/analyst/HeadlineSubjectResolver.java#L166)) skips a ticker followed by a commodity or contract word (`CONTRACT_WORDS`, [HeadlineSubjectResolver.java:85](src/main/java/com/example/trading/analyst/HeadlineSubjectResolver.java#L85): COPPER, GOLD, SILVER, ZINC, CRUDE, NATURALGAS, COTTON, FUTURES, OPTIONS, CONTRACT, ...). Name matches such as Hindustan Copper are unaffected.
- **Tested:** `HeadlineSubjectResolverTest.commodityContractIsNotTheExchange` (the verbatim headline resolves to nothing; failed on the old code, which resolved NSE:MCX) and `exchangeAndCopperCompanyStillResolve` ("Neutral MCX; target of Rs 2790" -> NSE:MCX, "Buy Hindustan Copper" -> NSE:HINDCOPPER).
- **Verified:** the resolver dry run over all 7,926 stored headlines changed no MCX row. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed (no stored row changes).
- **Known limit:** "HAL contract ..." no longer resolves HAL by ticker. That fails safe (a target lost, never misfiled), and the dry run changed no ticker resolution.

### B-111 - A corrupted thousands separator truncated a target by 1000x  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** *"Buy UltraTech Cement; target of Rs 13\800: Motilal Oswal"* (a literal backslash where the comma belongs) was recorded as a Rs 13 target on a ~Rs 12,450 stock.
- **Root cause:** `AnalystTargetParser.AMOUNT` matched `13` and stopped. On the feed path, nothing compared the note's heading with the feed's own target field.
- **Blast radius:** one of 611 headline rows, but it inverts the call (a target below the price sets direction BELOW) and counts in the house's record.
- **Fix:** (1) `AnalystTargetParser.AMOUNT` ([AnalystTargetParser.java:125](src/main/java/com/example/trading/analyst/AnalystTargetParser.java#L125)) rejects an amount immediately followed by `\` or `/` and a digit: refuse, never repair ("Rs 2550/share" still reads 2550). (2) The feed path checks each note's heading against the feed's `target_price`: `BrokerResearchParser.headingContradiction` ([BrokerResearchParser.java:164](src/main/java/com/example/trading/analyst/BrokerResearchParser.java#L164)) returns a reason when they differ by more than 1% (`HEADING_TOLERANCE`, [BrokerResearchParser.java:177](src/main/java/com/example/trading/analyst/BrokerResearchParser.java#L177)) or when the heading's amount is itself broken (`BROKEN_AMOUNT`, [BrokerResearchParser.java:180](src/main/java/com/example/trading/analyst/BrokerResearchParser.java#L180)), and `BrokerResearchCaptureService.store` ([BrokerResearchCaptureService.java:174](src/main/java/com/example/trading/analyst/BrokerResearchCaptureService.java#L174)) then stores nothing and logs a WARN naming the note, the house and the reason. A heading with no readable target does not refuse the row.
- **Tested:** `AnalystTargetParserTest.backslashBrokenAmountIsRefused` (verbatim #1420; failed on the old code: `expected: null but was: 13.0`), `wellFormedAmountsStillRead`; `BrokerResearchParserTest.headingDisagreesWithFeed` (#6300, Rs 17,000 vs 17), `brokenHeadingCannotVouch` (#1420), `agreeingOrSilentHeadingPasses` (did not compile on the old code).
- **Verified:** run over all 7,898 stored feed rows, the check would have refused 16 at capture, including #1420, #6300 PGHH 17 vs 17,000, #3463 UTIAMC 120 vs 1,250 and #6511 DALBHARAT 22,500 vs 2,500. One of the 16 is resolved: #582 VBL, REACHED (heading Rs 400, feed 450); the rest are SUPERSEDED. Rows already on file are not touched; only new captures are refused. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed.
- **Not done:** a general magnitude guard (target against price at call). It cannot be set until B-208 is fixed, because pre-split targets would trip it.

### B-207 - An Emkay note on ICICI Pru AMC was filed under ICICI Prudential Life  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** `analyst_targets` #7072, *"Buy ICICI Pru AMC; target of Rs 3800: Emkay Global Financial"* (13 Oct 2026), sat under NSE:ICICIPRULI, a ~730% "upside" on a Rs 460 stock. B-206 makes ICICIPRULI priceable, so it would have resolved against the wrong company.
- **Root cause:** the row carried both feed ids (IPL01, IPA02) and `FeedSubjectCheck` took the first. It could not be re-filed: #7143 already holds the same note under NSE:ICICIAMC (same headline_id 14050738, same PDF, house, target and date), so a move collides with #7143's dedup key and `/refile` answered 409.
- **Blast radius:** Emkay's hit rate and ICICIPRULI's coverage once it was priced.
- **Fix:** new final status `DUPLICATE` ([AnalystTargetStatus.java:74](src/main/java/com/example/trading/analyst/AnalystTargetStatus.java#L74); `counts()`, [AnalystTargetStatus.java:77](src/main/java/com/example/trading/analyst/AnalystTargetStatus.java#L77), is the one test). `POST /api/analyst/refile` (loopback-only) sets it only when the call already on the target ticker is the same note: same brokerage, target within 0.005, `issued_on`, and same `headline_id` or `source_url` (`sameNote`, [AnalystTargetRefileService.java:120](src/main/java/com/example/trading/analyst/AnalystTargetRefileService.java#L120); `closeAsDuplicate`, [AnalystTargetRefileService.java:138](src/main/java/com/example/trading/analyst/AnalystTargetRefileService.java#L138)), and then answers 200 `CLOSED_AS_DUPLICATE` ([AnalystTargetController.java:237](src/main/java/com/example/trading/analyst/AnalystTargetController.java#L237)). A different note is still refused with 409. The row stays under its filed symbol with its measurement cleared and keeps its dedup key, which stops the feed writing it again (SPEC §25.1); rows it had superseded are reopened. It is excluded from `AnalystTrackRecord` (every count, [AnalystTrackRecord.java:89](src/main/java/com/example/trading/analyst/AnalystTrackRecord.java#L89)), the view service's per-symbol, bulk, Coverage and coverage-block paths and `recent()` ([AnalystTargetViewService.java:64](src/main/java/com/example/trading/analyst/AnalystTargetViewService.java#L64)), `reconcileSupersessions` ([AnalystTargetCaptureService.java:349](src/main/java/com/example/trading/analyst/AnalystTargetCaptureService.java#L349)) and `findSymbolsWithRecentTarget` ([AnalystTargetRepository.java:60](src/main/java/com/example/trading/analyst/AnalystTargetRepository.java#L60)). UI label "Filed under the wrong company" ([analyst-cells.js:27](src/main/resources/static/js/analyst-cells.js#L27)). `analyst_targets.status` is listed in `SchemaMigrationRunner.ENUM_CHECK_COLUMNS` as a guard for a fresh database (it is a plain String today, with no constraint; Gotcha 148). The B-109 change makes `FeedSubjectCheck` prefer ICICIAMC on a both-ids row, so the shape does not recur.
- **Tested:** `AnalystTargetRefileTest.sameNoteIsClosedAsDuplicate` / `differentNoteIsStillRefused` / `sameNoteNeedsEveryField` (did not compile on the old code); `AnalystTrackRecordTest.duplicateIsInNoCount` / `duplicateIsInNoCoverage` (failed: `expected: 6 but was: 7`); `AnalystCoverageSurfaceTest.duplicateIsNoCoverage` (a duplicate adds no house and moves no median, range or ever-count; failed on the old view service); `FeedSubjectCheckTest$GroupCompanies.amcAmongOwnIds` / `amcUnderPrudentialLife`.
- **Verified:** read-only SQL on 2026-12-27: #7072 and #7143 share headline_id 14050738, brokerage, target and date, and #7072's key under ICICIAMC is taken, so the closure applies. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: run [b109-b207-analyst-fixes.sh](scripts/b109-b207-analyst-fixes.sh) once (loopback, app up). Expected: #7072 status DUPLICATE, `matched_on` 'scid:IPL01 duplicate of #7143 on NSE:ICICIAMC (B-207)'.

### B-045 - The dimension-variance tripwire raised a false ERROR on zero-weight signals and did not check Capex  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** the screening's collapse check logged ERROR "its weight is contributing no information to the composite" for signals that carry no weight (Insider Pulse at a constant 50, Earnings Consistency), while Capex, which is in the IC dataset, was not checked at all. A standing false ERROR teaches the reader to ignore the alarm, and it made the jobs page read "completed with errors".
- **Root cause:** two hand-kept signal lists, the tripwire's and the coverage vector's; the tripwire's copy had lost Capex and did not know which signals are weighted.
- **Blast radius:** the jobs page and the trust in the one alarm that catches a dimension stuck at a constant (Gotcha 78, 88).
- **Fix:** one list. `ScreeningCoverage.Spec` gains a `weighted` flag (the seven composite dimensions only), with `isWeighted` ([ScreeningCoverage.java:185](src/main/java/com/example/trading/learning/ScreeningCoverage.java#L185)), `isScoreScaled`, `weightedSignals`, an `AlarmLevel` {ERROR, WARN} ([ScreeningCoverage.java:177](src/main/java/com/example/trading/learning/ScreeningCoverage.java#L177)) and `collapseAlarms` ([ScreeningCoverage.java:204](src/main/java/com/example/trading/learning/ScreeningCoverage.java#L204)). A collapsed 0-100 signal raises ERROR if it is a weighted dimension and WARN otherwise; the WARN says the signal is not separating stocks this run, any IC or shadow reading on it is uninformative, and today's ranking is unaffected. `MultibaggerScreenerService.logDimensionVariance` ([MultibaggerScreenerService.java:2661](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java#L2661)) is rebuilt on it, still runs on the in-memory scores before the vector is persisted, and now also covers CapexScore, EarningsConsistency, WeeklyRsi and MonthlyRsi. If the vector cannot be computed it logs a WARN saying the run was not checked and never aborts the screening. `ScreeningCoverageService.logSummary` ([ScreeningCoverageService.java:93](src/main/java/com/example/trading/learning/ScreeningCoverageService.java#L93)) no longer raises its own ERROR; its INFO line tags each collapsed signal weighted or zero-weight. No score changes.
- **Tested:** `DimensionCollapseAlarmTest` (6). On the old code 3 failed: `zeroWeightCollapseIsWarn` (an ERROR for InsiderPulse), `capexIsChecked` (no alarm), `coverageSummaryDoesNotErrorOnShadowSignal`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: the next 14:00 screening logs no ERROR for a zero-weight signal, and any collapsed shadow signal appears as a WARN.

### B-170 - `POST /api/multibagger/screen` reported a candidate count that was not the candidate rule  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** the response said `candidates: 132` while the screener's own log said 65 (top 20% and score >= 60). The Saturday email's subject and "Top Multibagger Candidates" table had the same fault.
- **Root cause:** `runScreening` and the report counted `composite >= min-score-for-candidate`, half of `isCandidate()` (the Gotcha 126(m) mistake).
- **Blast radius:** the manual screening response, the weekly email's subject, its candidate table, and the AI section and Deep Research top-3 that the table feeds.
- **Fix:** `isCandidate` is public ([MultibaggerScreenerService.java:577](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java#L577)) and `countCandidates` ([MultibaggerScreenerService.java:585](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java#L585)) counts by it. `MultibaggerController.runScreening` reports it ([MultibaggerController.java:187](src/main/java/com/example/trading/api/MultibaggerController.java#L187)). `MultibaggerReportService` uses it for the subject ([MultibaggerReportService.java:61](src/main/java/com/example/trading/multibagger/MultibaggerReportService.java#L61)), builds the candidate table from `topCandidates` ([MultibaggerReportService.java:151](src/main/java/com/example/trading/multibagger/MultibaggerReportService.java#L151)), adds a "Candidates (top 20%, score 60+)" card and relabels the old "Strong / Potential Candidates" cards "Scored 80+" / "Scored 65-79" ([MultibaggerReportService.java:167](src/main/java/com/example/trading/multibagger/MultibaggerReportService.java#L167)). The preview's database fallback reads the latest complete run (B-180). No stored score changes.
- **Tested:** `CandidateCountTest` (4). On the old code 2 failed: `controllerCountsTheRule` (`expected: 4L but was: 12L`) and `weeklyReportCountsTheRule`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: the next Saturday email's subject count equals the screening log's "N (top 20% and score >= 60)" line.

### B-180 - A "latest screening date" was not a screening run: dates with 86, 2 and 1 rows were read as the latest run  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** `multibagger_scores` holds dates with 86, 2 and 1 rows, because a single-stock screen writes under today's date. Readers that took `MAX(screening_date)` could read a handful of rows as "the latest run".
- **Root cause:** each reader picked its own date; only §57 used a "latest complete date".
- **Blast radius:** any reader of "the latest run": the screener walk-back and its freshness stamp, the analyst overlap screen, the under-radar list, the insider capture's symbol list, the §58 lender set, the weekly report preview, `screen-unscored`'s ranking, sector standing and the theme screen.
- **Fix:** new `multibagger/ScreeningRuns` ([ScreeningRuns.java:57](src/main/java/com/example/trading/multibagger/ScreeningRuns.java#L57)): the latest complete date is the latest date carrying at least 90% (`COMPLETE_SHARE`, [ScreeningRuns.java:44](src/main/java/com/example/trading/multibagger/ScreeningRuns.java#L44)) of the rows of the largest run in a window that covers the 14 days ending at the newest screening date (`WINDOW_DAYS`, [ScreeningRuns.java:47](src/main/java/com/example/trading/multibagger/ScreeningRuns.java#L47)) **and always includes the date before the newest one**, so a single-stock screen landing first after a gap longer than a fortnight (the 33-day gap of Nov-Dec 2026) is still measured against the run before it. The window is anchored on the newest date, not today, and a universe that genuinely shrank (the 82-row runs of Mar-Apr) is not hidden. `latestCompleteDate` / `datesFromLatestComplete` ([ScreeningRuns.java:108](src/main/java/com/example/trading/multibagger/ScreeningRuns.java#L108)) are fed by one grouped query, `findScreeningDateRowCounts` ([MultibaggerScoreRepository.java:58](src/main/java/com/example/trading/persistence/MultibaggerScoreRepository.java#L58)); a failed query degrades to empty with a WARN. Routed through it: AnalystTargetViewService.overlap, MultibaggerController under-radar ([MultibaggerController.java:316](src/main/java/com/example/trading/api/MultibaggerController.java#L316)), DashboardService (freshness stamp and `screener()`), InsiderCaptureScheduler, LensBacktestService.lenders, the weekly report preview, `screenUnscored`, SectorStandingService and ThemeService. `ValuationGapService` keeps its own copy (Gotcha 163). No score is written or moved.
- **Tested:** `ScreeningRunsTest` (8, including 305 rows then 1 returning the 305-row date, and `lonePartialDateAfterLongGapIsNotTheRun`, which failed on the first version of this fix) and `ScreeningRunReadersTest` (a source scan; on the old code it named AnalystTargetViewService, DashboardService, InsiderCaptureScheduler, LensBacktestService and others as reading `findScreeningDates()` directly).
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: after a single-stock screen on a day with no 14:00 run, `GET /api/dashboard/screener` still returns the previous full run and its date.
- **Not fixed here:** the writer side. A single-stock screen still writes a row with no percentile and can record a pick (B-209).

### B-179 - Two more copies of "who is a lender" survived B-144  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** the §43 panel judged seven fee financials (CAMS, CDSL, KFINTECH, NAM-INDIA, ANANDRATHI, JIOFIN, PAYTM) as lenders for ever, while the §58 back-test, reading the newest run, judged them non-lenders.
- **Root cause:** five readers re-derived "is this stock a lender?" from a screening row in three ways. `LongHorizonRecordService.isLender` returned true if **any** historical row carried `capexVerdict = NA_FINANCIAL`, and those seven last carried it between 2026-09-19 and 2026-10-10. `FundamentalsController`, `CoreClassificationService` and `MacroExposureService` used the lender industry minus the fee test; `SectorStandingService` used the marker minus the fee test.
- **Blast radius:** the §43 track record's leverage gate, the forensics endpoint's cash-conversion check, the core-holding forensic exemption, the macro leverage adjustment and sector standing, for fee financials and a few others.
- **Fix:** one row-level test beside `NseDataService.isLender`: `isLenderRow(capexVerdict)` / `isLenderRow(row)` ([NseDataService.java:2557](src/main/java/com/example/trading/ai/NseDataService.java#L2557)) and `isLenderNewest(rows)` ([NseDataService.java:2573](src/main/java/com/example/trading/ai/NseDataService.java#L2573)), the marker on the **newest** row across spellings (`findLatestForSymbolsSince` over `SymbolVariants`, 400-day window `LongHorizonRecordService.LENDER_LOOKBACK_DAYS`). Since B-144 the screening writes that marker from `NseDataService.isLender`, which already applies the industry test and the fee exception (B-136), so no reader re-applies them; an industry clause would make MCX (industry "Finance", no figures) a lender. Routed through it: LongHorizonRecordService, FundamentalsController, CoreClassificationService, MacroExposureService (a BANKING sector stays a lender; FINANCIALS sector and industry name no longer count), SectorStandingService, LensBacktestService and CompoundingQuality. Left alone on purpose: `ValuationGapService` (changing its read would write new §57 snapshot rows) and `FinancialSectorGate` (§57 asks the wider question "financial-sector business").
- **Tested:** `LenderRowTest` (6: CAMS's live rows read not a lender; a bank with the marker is one; MCX by industry alone is not; no row is not; an old BSE marker loses to a newer NSE row; an undated row never wins), `LongHorizonLenderTest` (3; failed on the old code: `expected false but was true`), `MacroLenderTest` (3), `LenderRuleSingleCopyTest` (2, a source scan; failed on the old code naming FundamentalsController, MacroExposureService and CoreClassificationService).
- **Effect, by SQL on 2026-12-27:** (a) the seven fee financials are no longer lenders, so their §43 verdicts (computed on read) change. (b) MCX was a lender in FundamentalsController, CoreClassificationService and MacroExposureService and is not now. (c) UTIAMC (newest row 2026-10-10, marker present) is now a lender on every surface. (d) Four lenders outside the universe whose newest row predates the capex column (NSE:IFCI, NSE:JMFINANCIL 2026-05-08; NSE:HDBFS, NSE:BAJAJHLDNG 2026-04-18) are no longer lenders, so the forensics endpoint now runs the cash-conversion check on IFCI, JMFINANCIL and BAJAJHLDNG (follow-up: B-213). No held stock is affected: every held financial (BSE:ABCAPITAL, BSE:HDFCBANK, BSE:STARHEALTH) is judged on its newest row across spellings, the 2026-12-26 NSE row, which carries the marker. No composite changes; `scoring_version` is untouched.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: `GET /api/fundamentals/long-horizon?symbol=NSE:CAMS` reads `lender:false` and `NSE:HDFCBANK` reads `lender:true`.

### B-055 - Universe cap eviction ranked on composites frozen at promotion time  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** `UniverseExpansionService.enforceCap()` evicted the weakest promoted rows by `lastCompositeScore`, written once at promotion. In observation mode promoted symbols are not screened, so the score never moved: a symbol promoted at 98 outranked one promoted at 70 whatever either had done since. About 294 rows were evicted on their promotion day. The eight-weak-runs retirement rule (SPEC §30.3) could not work either, because promoted rows got no weekly score.
- **Root cause:** nothing re-scored promoted rows, and `enforceCap` read a null score as 0.
- **Blast radius:** which symbols the expansion funnel keeps (§30), and so what the investor sees on the discovery page's universe table.
- **Fix:** `weeklyFullScreening` (no new scheduler, Gotcha 28/35) re-scores, after the full run, every PROMOTED row the run did not score (`rescorePromotedMissingFrom`, [UniverseExpansionService.java:395](src/main/java/com/example/trading/universe/UniverseExpansionService.java#L395); called from [MultibaggerScheduler.java:90](src/main/java/com/example/trading/multibagger/MultibaggerScheduler.java#L90)). It uses `evaluateSingleStock`, never `screenSingleStock` (Gotcha 50), and writes only `dynamic_universe.last_composite_score` and `last_screened_date`, never a score row or a pick; the evaluations make the same non-score side writes as a deep-score (fundamentals and quarterly capture). Oldest score first; no evaluation starts after `rescore-deadline-minutes` (default 60, from the start of the run, [application.yml:439](src/main/resources/application.yml#L439)). A failed or <=0 evaluation keeps the old score. The returned scores join the map passed to `retireWeakSymbols`, so §30.3's rule now works in observation mode. `enforceCap` ([UniverseExpansionService.java:437](src/main/java/com/example/trading/universe/UniverseExpansionService.java#L437)) ranks only rows scored within `cap-rank-max-age-days` (default 8, [application.yml:438](src/main/resources/application.yml#L438)); if any promoted row is unranked it evicts nothing and logs a WARN with the counts. While a promoted row is unranked, weekday promotions from the queue also wait, so the promoted set can sit above 100 between Saturdays. That applies from deploy until the first Saturday re-score reaches every row: today all 100 promoted rows are stale (`last_screened_date = promoted_date`). The null-to-0 mapping is gone.
- **Tested:** `UniverseCapEvictionTest` (3; `staleScoreNeverDecidesAnEviction` and `nullScoreIsNotZero` failed on the old code with the fresh row RETIRED; `recentScoresAreRanked` passes on both by design, as the control), `UniversePromotedRescoreTest` (4), `MultibaggerSchedulerTokenGuardTest.validTokenRunsScreeningAndRetirement`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: the first Saturday log shows "re-scored N of M promoted symbol(s)" and, until every row is fresh, the cap's WARN instead of evictions.
- **Left for the investor:** the ~294 rows retired on their promotion day keep their six-month cool-off (a data decision). A row that fails evaluation every week blocks the cap indefinitely (B-215).

### B-121 - Attention list: severities ranked as notes, and copy that promised a control and an order that do not exist  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** the remaining half of the 2026-09-18 finding. The targets-unset rule (SPEC §27.2a) had stopped the ten permanent drift warnings, but CONCENTRATION_RISK items carried their risk-module severities RED / YELLOW, which the attention sort ranked like INFO. The targets-unset row told the investor to "Set them on My Portfolio", a control that does not exist, and the intro promised "most urgent first" and "drift from the allocation you set".
- **Root cause:** two severity vocabularies met on one list without a translation, and the copy described a design that was never built.
- **Blast radius:** the order and wording of the landing page's action list, and the risk card on My Portfolio.
- **Fix:** `DashboardService.attentionSeverity` ([DashboardService.java:747](src/main/java/com/example/trading/dashboard/DashboardService.java#L747)) maps RED to URGENT and YELLOW to WARNING, so a RED stock, sector or HHI breach sorts first and a YELLOW one with the warnings, ahead of the INFO targets-unset row. `ui.js alert()` maps the same two ([ui.js:360](src/main/resources/static/js/ui.js#L360)), so My Portfolio's risk card colours them. The targets-unset row now ends "Until you set your own targets, this comparison says nothing about your portfolio." The Overview intro says "urgent items first, then warnings, then notes", and mentions allocation targets only with "once you have set them" while targets are not stated. There is no order within a severity, and the copy no longer promises one.
- **Tested:** `OverviewTruthTest.redConcentrationIsUrgent` / `yellowConcentrationIsAWarning` / `unsetTargetsRowNamesNoControl`, `OverviewSurfaceContractTest.alertMapsRiskSeverities` / `overviewMakesNoUnconditionalClaimAboutTargets`; all failed on the old code.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy (outside market hours, B-174): on index.html a RED concentration item sorts first and is coloured as urgent (`getComputedStyle`), and the holdings.html risk card colours RED / YELLOW.

### B-123 - The attention list printed no denominator, and its all-clear covered holdings nobody checked  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** thesis drift was computed on 21 of 30 holdings; 9 read NO_DATA (outside the universe or too new for a 30-day delta). The list correctly left them out, but nothing said so, so an empty list read as "all 30 are fine".
- **Root cause:** the attention list reported findings and never what it had looked at.
- **Blast radius:** the landing page's all-clear.
- **Fix:** `SummaryResponse` gains `attentionCoverage` (`DashboardDto.AttentionCoverage`, `SourceCoverage`, `UncheckedHolding`; [DashboardDto.java:59](src/main/java/com/example/trading/dashboard/DashboardDto.java#L59)), computed by `DashboardService.attentionCoverage` ([DashboardService.java:767](src/main/java/com/example/trading/dashboard/DashboardService.java#L767)) from the same inputs `attention()` reads. The screening rows are read once (`latestScreeningRows`, [DashboardService.java:444](src/main/java/com/example/trading/dashboard/DashboardService.java#L444)) with one window constant (`BUSINESS_WINDOW_DAYS = 120`), so the list and its denominator cannot disagree. Per source (price trend, thesis drift, business checks), checked + partly checked + not checked = active holdings. A holding with no decay row, or reading NO_DATA / STALE, is not checked and is named; INTACT with a null 30-day delta is "partly checked" and named (the classification itself is B-210); a BSE-only holding is named with the B-195 reason. A WATCH / DECAYING / BROKEN verdict counts as checked before the BSE-only rule, so the line never names as unchecked a holding the list above it flags. `targetsStated` and whether concentration was checked are carried too. `page-index.js` renders the line under the list and in the empty state ([page-index.js:294](src/main/resources/static/js/page-index.js#L294)).
- **Tested:** `OverviewTruthTest.coverageAddsUpAndNamesTheGaps` / `missingDecayRowIsNotChecked` / `aDriftFindingIsCheckedWhateverTheListing` (did not compile on the old code; the last was added in review), `OverviewSurfaceContractTest.overviewMakesNoUnconditionalClaimAboutTargets`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: index.html shows the coverage line, and the empty state names the unchecked holdings.

### B-125 - My Portfolio's drift headings disagreed with the tables under them  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** the allocation heading's filter was fixed by B-133 (it read a field that does not exist); what remained: the "Is your reason for buying still true?" heading counted NO_DATA / STALE rows its table hides, the empty state claimed "Every holding the app can score still scores about as well as it did a month ago" while some holdings were never compared, and the allocation heading showed "N off target" / "On target" against targets nobody set.
- **Root cause:** the heading and the table each filtered the rows their own way, and neither read `targetsStated`.
- **Blast radius:** the folded headings on My Portfolio, which since §27.15 are all the reader sees.
- **Fix:** one helper, `driftedRows` ([page-holdings.js:370](src/main/resources/static/js/page-holdings.js#L370); WATCH / DECAYING / BROKEN), feeds both the decay table and its heading count. `uncheckedDriftNote` ([page-holdings.js:375](src/main/resources/static/js/page-holdings.js#L375)) names holdings that could not be checked (NO_DATA / STALE) or only partly (INTACT with no 30-day delta), under the table and the empty state. The empty state is now an info box, not green: "No thesis drift found. No holding the app could compare has lost meaningful ground on its score. Holdings it could not compare are named below, if any." While targets are not stated, the allocation heading reads "Targets not set" with a neutral badge.
- **Tested:** `OverviewSurfaceContractTest.decayHeadingAndTableShareOneHelper` / `driftHeadingConsultsTargetsStated`; both failed on the old code. `check_js_syntax.py` OK.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: render holdings.html and check the folded headings (Gotcha 41/89).
- **Follow-up:** the rebalance proposal's bucket hints still ignore the targets-unset state (B-211).

### B-095 - Watchlist add blamed the symbol for a network failure  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** adding KPRMILL answered "check the symbol (renamed or delisted tickers return nothing)" while the log showed DNS failures and `Retries exhausted: 5/5` (B-094). KPRMILL had scored 91 that afternoon.
- **Root cause:** `getCurrentPrice` returns 0.0 on every failure (Gotcha 22), so the caller could not tell "Kite said nothing" from "Kite could not be reached".
- **Blast radius:** the watchlist add refusal; the investor is sent to fix a symbol that is fine.
- **Fix:** `MarketDataService.priceLookup(symbol)` ([MarketDataService.java:70](src/main/java/com/example/trading/marketdata/MarketDataService.java#L70)) returns `PriceLookup` (price or null, `PriceFailure`, detail; [MarketDataService.java:47](src/main/java/com/example/trading/marketdata/MarketDataService.java#L47)): EMPTY_ANSWER (Kite answered `{status=success, data={}}`), UNREACHABLE (any exception: network, DNS, 5xx, retries exhausted, dead session, with the message in `detail`) or MALFORMED (wrong key, missing, zero, negative or non-numeric `last_price`, or a non-object entry). `getCurrentPrice`, `fetchLatestPrice` and `refreshPrice` delegate, so the 0.0 contract and the cache rules are unchanged. `WatchlistTrackingService.add` maps the result through `priceRefusal` ([WatchlistTrackingService.java:74](src/main/java/com/example/trading/watchlist/WatchlistTrackingService.java#L74)): EMPTY_ANSWER keeps the 422 "check the symbol" text, UNREACHABLE gives 503 "Could not reach the broker (<cause>); the symbol was not checked", MALFORMED gives 502 naming what was missing. `WatchlistController` labels a 5xx refusal "Broker problem" ([WatchlistController.java:174](src/main/java/com/example/trading/watchlist/WatchlistController.java#L174)). No score moves (neither new MALFORMED case can be a real quote).
- **Tested:** `WatchlistAddRefusalTest` (4; on the old code 3 failed: `malformedIs502`, `unreachableIs503`, `deadSessionIs503NamingTheSession`), `MarketDataPriceLookupTest` (4).
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed.
- **Not done:** a retired ticker (B-206) still gets the generic 422 text. Follow-up B-216: `refreshPrice` still caches a 0.0.

### B-061 - Watchlist `riskRewardRatio` carried no information  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** the column read a constant (stop and target were both 2 x ATR from entry), and rows that were not buys or had short history kept a stale value from an earlier run.
- **Root cause:** `generateEntrySignal` divided two equal distances; nothing cleared the field.
- **Blast radius:** cosmetic on screen (the new watchlist page does not show it), but the watchlist email had an R:R column and Deep Research quoted it in its prompt.
- **Fix:** `WatchlistAnalysisService.analyzeSymbol` sets `riskRewardRatio` to null on every run before any step ([WatchlistAnalysisService.java:103](src/main/java/com/example/trading/watchlist/WatchlistAnalysisService.java#L103)); `generateEntrySignal` no longer computes it. The watchlist email drops the R:R column and `StockResearchService` drops the "Risk:Reward" prompt line. The column and field stay so old rows read back; stored values clear the next time each row is analysed. (Not to be confused with the 2026-08-27 B-061 entry below, on duplicate classification rows.)
- **Tested:** `WatchlistRiskRewardTest` (2; both failed on the old code: the stale value survived a short-history run, and the email still had the column).
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: after the next watchlist run (11:00 / 13:00 / 15:00), `SELECT count(*) FROM watchlist WHERE risk_reward_ratio IS NOT NULL` returns 0 for analysed rows.

### B-062 - Watchlist `vwap` field declared but never written  `[P3]`  `RESOLVED 2026-12-27`

- **Symptom:** `WatchlistEntity.vwap` was null on every row; nothing computed or read it.
- **Blast radius:** none.
- **Fix:** the field is deleted from `WatchlistEntity`, with a comment. The `watchlist.vwap` column stays in the table, orphaned like the retired ML columns (`ddl-auto` never drops it, nothing writes it). No DROP COLUMN at boot. (Not to be confused with the 2026-08-28 B-062 entry below, on the screener's pullback rule.)
- **Tested:** no failing-first test is possible for deleting a field nothing references; compilation and the watchlist tests pass.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed.

### B-069 - The morning briefing and Deep Research still printed the raw momentum signal  `[P1]`  `RESOLVED 2026-12-27`

- **Symptom:** the reconciled signal (SPEC §6.6, Gotcha 85) reached the dashboard and, since B-151, the holdings emails. Two readers still printed the raw `holdings.recommendation`: the 09:30 briefing's "Holdings Near Key Levels" table and Deep Research's holding block ("Recommendation:"), so BEL could read STRONG_BUY there while every screen said HOLD.
- **Root cause:** each surface was patched one at a time, and these two were missed.
- **Blast radius:** the morning email and the Deep Research prompt.
- **Fix:** both read `displaySignal` from `HoldingsBuyTimingService.buildAll()`, the same source as `HoldingsReportService.withReconciledSignals`. The briefing uses `displayedSignal(h, timing)` ([MorningBriefingService.java:315](src/main/java/com/example/trading/notification/MorningBriefingService.java#L315)): the reconciled signal, else the stored one, else HOLD. Deep Research adds the `signalNote` when the signal was adjusted ([StockResearchService.java:207](src/main/java/com/example/trading/ai/StockResearchService.java#L207)). `holdings.recommendation` is never written (Gotcha 69). If reconciliation fails, the raw signal is shown and a WARN says it may disagree with the dashboard. Dependency-cycle check: `HoldingsBuyTimingService`'s dependencies reach neither service.
- **Tested:** `MorningBriefingSignalTest` (2): the near-levels row shows the reconciled HOLD (failed on the old code, which showed STRONG_BUY), and with no reconciled timing the stored signal is shown and a missing one reads HOLD. The Deep Research change shares the code path and has no test of its own.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: the next 09:30 briefing's near-levels badges match the portfolio's Signal column.

### B-042 - Dead per-symbol PIT path cached failures as "no rows"; trades dated after their filing were kept silently  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** `NseDataService.fetchPitDisclosures` cached a failed fetch as an empty answer for 6 hours, and B-031's guard rejected only trade dates after today, so a trade dated after its own filing was kept.
- **Root cause:** after B-089/B-090 the per-symbol path (`fetchPitDisclosures`, `InsiderDisclosureService.capturePitForSymbol`) had no caller left, but it stayed in the code with its failure-caching.
- **Blast radius:** none live (dead code); the date anomaly could put a trade in the 90-day pulse window.
- **Fix:** the dead path is deleted (`fetchPitDisclosures`, `capturePitForSymbol`, and a Javadoc link to it). The helpers the live XBRL path uses are kept, and so is `toEntity`, which `InsiderPulseServiceTest` pins. `resolveTransactionDate` still keeps the trade date when it is after the filing date and both are on or before today, but now counts such rows ([InsiderDisclosureService.java:57](src/main/java/com/example/trading/insider/InsiderDisclosureService.java#L57)), and the run logs one WARN with the count ([InsiderDisclosureService.java:215](src/main/java/com/example/trading/insider/InsiderDisclosureService.java#L215)). The future-date guard (B-031) is unchanged.
- **Tested:** `InsiderDateAnomalyTest.tradeAfterFilingIsKeptAndCounted` (failed on the old code: no WARN); `InsiderPitFilingTest` and `InsiderPulseServiceTest` still pass.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: the 14:45 capture logs the anomaly count only when there is one.

### B-051 - Concall: presentations read as transcripts, a connection held through the AI call, and an unjoinable guidance ledger  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** "Investor presentation for Q1 earnings conference call" counted as a transcript, so slide bullets became guidance. `analyzeAndRecord` held a database connection through the PDF download and AI retries. Guidance was de-duplicated on the AI's free-text metric, so a re-run double-counted. `quarter` came only from the caller, and `record=true` without it silently skipped the ledger.
- **Blast radius:** the guidance ledger and the credibility ratio (§34.3), and the connection pool during an analysis.
- **Fix:** (1) `NseDataService.isTranscript` ([NseDataService.java:2169](src/main/java/com/example/trading/ai/NseDataService.java#L2169)) requires a `.pdf`, still rejects any "intimation" first (Gotcha 46), accepts on "transcript", then rejects presentation, schedule, audio, recording and notice before the call-phrase test. "Transcript of the earnings call presentation" still counts. (2) `analyzeAndRecord` is no longer `@Transactional`; the save runs in the new `GuidanceLedgerWriter.recordNew` ([GuidanceLedgerWriter.java:32](src/main/java/com/example/trading/concall/GuidanceLedgerWriter.java#L32)), a separate bean so the proxy applies. (3) The metric is normalised before dedup and save (`normaliseMetric`, [ConcallAnalysisService.java:266](src/main/java/com/example/trading/concall/ConcallAnalysisService.java#L266): lower case, punctuation to spaces, FY / quarter tags dropped), and the writer checks the existing (symbol, quarter, metric) row. (4) The source date is the filing's own (`parseFilingDate`, [ConcallAnalysisService.java:233](src/main/java/com/example/trading/concall/ConcallAnalysisService.java#L233); never today), the due date one year later, and without a caller quarter the label is the last quarter ended before the filing month. If the date is unreadable and no quarter was passed, the result is `NOT_RECORDED` and nothing is written. `ConcallController` accepts `record=true` without a quarter ([ConcallController.java:41](src/main/java/com/example/trading/api/ConcallController.java#L41)).
- **Tested:** `ConcallTranscriptDetectionTest` (4; `presentationIsNotATranscript` and `scheduleAudioRecordingNotice` failed on the old code), `ConcallLedgerRulesTest` (5; new helpers), `ConcallAnalysisTest`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed (the endpoint is click-only).

### B-114 - The app failed to start on two mornings and left no diagnostic trace  `[P2]`  `RESOLVED 2026-12-27`

- **Summary:** the 2026-09-16 change made `start-app.bat` log to `logs/start-app.log`; the entry stayed open for a cause and a fix. The fix below (see the full 2026-09-16 entry further down) removes the most likely cause and makes any failure visible.
- **Fix:** [start-app.bat](start-app.bat) stops the old app **before** the build (`call :freeport` now runs before `call :build`, lines 30-31), so `mvn clean` no longer deletes `target\classes` under a live app. The build is retried: up to 3 attempts (`:build_try`, line 68), 15 s apart (`ping`, never `timeout`), each logged; after the third failure it logs an ERROR saying no app is running. `:freeport` keeps the 8080 `taskkill` and then calls the new shared helper [app-process.ps1](scripts/app-process.ps1) `-Action Stop`, which stops every `java.exe` whose command line contains `com.example.trading.IntradayApplication` (listening or not) and any leftover `spring-boot:run` launcher, logging each PID and start time. After the launch, `-Action WaitListen -WaitSeconds 300` logs "App is up: listening on 127.0.0.1:8080 as PID X", or one of three ERRORs (port held by a non-app PID, app JVM gone, nothing listening within 300 s) and exits 1. Every phase keeps its own redirect (the B-114 handle-inheritance rule). `stop-app.bat` now logs to `logs\stop-app.log` and calls the same helper. Run by hand from bash, the script now blocks until the app listens (about 1-2 minutes).
- **Tested:** `StartScriptContractTest` (6; 5 failed on the old scripts: stop before build, retry, launch verified, one matcher for both scripts, stop logged). PowerShell's parser finds 0 errors in `app-process.ps1`.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy (outside market hours, it restarts the app): run `TradingApp-Start` once and check `logs\start-app.log` for the Step 2 stop lines, "attempt 1 of 3" and "App is up: listening on 127.0.0.1:8080 as PID"; run `stop-app.bat` once and check `logs\stop-app.log`. The failure paths (a locked file forcing a retry, a stray JVM) were not run.

### B-008 - Log retention kept only a few days, so audit windows were tiny  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** a multi-day log audit could see only about two days.
- **Fix:** `logging.logback.rollingpolicy.max-history` goes from 5 to 30 in [application.yml:742](src/main/resources/application.yml#L742), with a comment. `max-file-size` (10 MB) and `total-size-cap` (100 MB) are unchanged, so on busy days the cap, not the day count, is what limits history. `.claude/skills/log-health-review/SKILL.md` states the new retention and the cap.
- **Tested:** `LoggingRetentionConfigTest` (2; `keepsThirtyDays` failed on the old yml).
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: takes effect at the next restart; after 7 days `logs/` holds more than 6 archives.

### B-183 - The server listened on every network interface although SPEC §27.5 says it is localhost-bound  `[P2]`  `RESOLVED 2026-12-27`

- **Symptom:** on 2026-10-14 `netstat` showed the app on `0.0.0.0:8080` and `[::]:8080`. The app has no authentication, so every endpoint, including `DELETE /api/portfolio/tax-lots/all`, was reachable from any device on the network.
- **Root cause:** there was no `server:` block in `application.yml` at all.
- **Fix:** [application.yml:6](src/main/resources/application.yml#L6) gains `server: address: 127.0.0.1, port: 8080`, with a comment (the port was already the default). Read-only checks: the repository tracks no `application-*.yml` or `.intraday` override, and the user-level `%USERPROFILE%\.intraday\application.yml` has no `server:` key, so nothing overrides the bind. Access from other devices stops, by design.
- **Tested:** `ServerBindAddressTest` (3: the address is loopback, the port is 8080 or unset, no override directory in the repository; `serverBindsToLoopback` failed on the old yml).
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: `netstat -aon | findstr :8080` shows `127.0.0.1:8080` only, and the dashboard loads at http://localhost:8080.

### B-182 - `DataCleanupScheduler` pruned the sector-reversal record SPEC said is kept  `[P4]`  `RESOLVED 2026-12-27`

- **Symptom:** SPEC §39.3 and §17 say the `sector_reversal_signals` rows are kept deliberately, because their negative IC is the evidence for removing the engine. The cleanup job deleted them at 60 days.
- **Effect, counted 2026-12-27:** the table has **0 rows**; the 60-day prune had emptied it by 4 Nov 2026. 645 rows survive in the 13 Oct database dump. The 1,371 SECTOR_REVERSAL picks in `recommendations` (and their outcomes) were never pruned, so §23's measurement of the engine is intact.
- **Fix:** the sector-reversal arm is removed from `DataCleanupScheduler` (method, call, stat line and repository dependency; the class Javadoc says why this record is never pruned, [DataCleanupScheduler.java:28](src/main/java/com/example/trading/scheduler/DataCleanupScheduler.java#L28)), together with `DataCleanupConfig.sectorReversalRetentionDays`, the yml key `trading.cleanup.sector-reversal-retention-days` (now a comment) and `SectorReversalRepository.deleteByCreatedAtBefore`, which had no other caller or test.
- **Tested:** `SectorReversalRecordGuardTest` (4: no cleanup class names the table, no config field, no bulk delete on the repository, no yml key); all 4 failed on the old code.
- **Verified:** Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27; live verification after deploy: none needed. **Optional, needs the investor's approval:** restore the 645 rows from the 13 Oct dump.

### B-094 - Every outbound HTTP call used Netty's own DNS resolver  `[P1]`  `RESOLVED 2026-12-27` (fixed 2026-10-13 by B-175)

- **Closed on triage, 2026-12-27.** Same root cause as B-175 (commit 362e81a, 2026-10-13), which fixed it; this row was never closed. `JvmDns` sets the JVM (OS) resolver, `JvmDns.webClientBuilder()` replaces bare builders, and a `ReactorNettyHttpClientMapper` bean covers Spring's shared builder (Gotcha 157). `JvmDnsTest` fails on any bare `WebClient.builder()`, `WebClient.create()` or `HttpClient.create()`; the only bare builder left, `AmfiNavClient`, wraps its connector in `JvmDns.apply`. B-094's own proposal (a `WebClientCustomizer`) would have missed the 12 bare builders B-175 found.
- **Verified:** the logs for 21-26 Dec contain 0 "Failed to resolve" and 0 `[A(1)]` lines. The only lookup failures (22 Dec 09:20-09:30, "No such host is known", with smtp.gmail.com failing at the same moment) were the machine's network, through the JVM resolver.

### B-185 - A BSE-only holding was screened under an NSE spelling every run  `[P3]`  `RESOLVED 2026-12-27` (fixed 2026-12-15 by B-195)

- **Closed on triage, 2026-12-27.** Fixed by B-195 (commit 7cdf5b2, 2026-12-15). `MultibaggerScreenerService.heldNseSymbols()` skips a holding with `nseListed == FALSE`, set from NSE's share list by ISIN and logged once at INFO, which is exactly the fix this row proposed.
- **Verified:** `holdings` has BSE:NSE / INE721I01024 with `nse_listed = f`. "NSE:NSE" appears 0 times in the logs for 21-26 Dec (the .gz archives were read with zcat), and the INFO line "listed on BSE only" appears on 22, 23 and 24 Dec. The 26 Dec Saturday screening SUCCEEDED.

### B-200 - The research feed filed 27 analyst notes under the wrong company or instrument  `[P2]`  `RESOLVED 2026-12-27` (shipped 2026-12-23)

- **Closed on triage, 2026-12-27.** The guard and repair shipped in commit f476155 and were deployed on 23 Dec at 17:09 (`FeedSubjectCheck` refusing at WARN as WRONG_SUBJECT, `AnalystTargetRefileService`, 27 hand-checked rows re-filed). The open item was to confirm the next measurement pass priced the nine reopened rows.
- **Verified:** the 13:20 pass ran on 24 Dec (its one error was the ICICIPRULI quote, B-206's subject). Rows 5025, 5470, 6474, 6845, 7548, 7666, 7667, 2034 and 404 all have `last_measured_at` 2026-12-24 13:21 and a price on the right stock. 27 rows carry "refiled from ... (B-200)" in `matched_on`, and every sampled one is on the right company. Residual misfiles of the same family were never in the 27: #1494, #3001, #7902 (B-109 / B-128), #7072 (B-207), #106 and #1630 (B-109); `scripts/b109-b207-analyst-fixes.sh` handles them after deploy.

### B-010 - Depreciation no longer in NSE quarterly JSON  `[P2]`  `RESOLVED 2026-12-27` (fixed by B-017 and B-143)

- **Closed on triage, 2026-12-27.** The B-017 migration to integrated-filing XBRL reads depreciation again: `NseDataService` sets it from `DepreciationDepletionAndAmortisationExpense` / `DepreciationAndAmortisationExpense` for quarters (lines 298-300, with a comment naming B-010) and years (828-830). `IntrinsicValuationService` (lines 79-95) uses profit plus depreciation and falls back to profit only when depreciation is null. The cash-flow ratio was rebuilt by B-143 (2026-10-11) on real operating cash flow, and an unmeasured input is rescaled rather than scored a neutral 50.
- **Verified:** `annual_fundamentals` FY2025 onward has depreciation on 1,084 of 1,136 rows; quarterly depreciation since Jun 2026 is on 1,109 of 1,170. The 2026-12-26 run has `ocf_to_profit_ratio` on 245 of 305 rows, `cash_conversion_ratio` on 266 of 305 and a measured DCF verdict on 241 of 305.

### B-120 - The landing page's "Today's Change" summed a per-share delta and drew it as rupees  `[P1]`  `RESOLVED 2026-12-27` (fixed 2026-09-18)

- **Closed on triage, 2026-12-27.** Fixed in commit 6e6a365 (PR #7, 2026-09-18), in every build since. `HoldingsEntity.getDayChangeValue()` (lines 422-426) returns (current - previous close) x quantity, and null when either price is missing; `DashboardService.portfolioKpis` sums it and skips nulls; the tile and the "Biggest moves" note both read it. No Java or JS code still treats the per-share `dayChange` as money. `OverviewTruthTest` has 4 B-120 cases.
- **Verified:** on 25 active holdings (synced 2026-12-25), the old per-share sum is -342.79 against a rupee sum of -2,390.58, and no row lacks a close: the fix has its inputs and the old formula would still be wrong. Follow-up: B-217 (the total is a primitive).

### B-070 - CSP blocked every inline style in the dashboard  `[P1]`  `RESOLVED 2026-12-27` (fixed 2026-09-03)

- **Closed on triage, 2026-12-27.** Fixed on 2026-09-03, before the repository's first commit; the row was never moved (Gotcha 90 records the fix). All 17 pages in `static/*.html` carry one CSP: `default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; script-src 'self'; connect-src 'self'; frame-src 'self'`. No server-side header re-imposes a stricter `style-src` (no match in `src/main/java`, no Spring Security). `script-src` and `connect-src` stay `'self'`, and `el()` still refuses raw HTML.
- **Note:** nothing pins the CSP; a page copied without `'unsafe-inline'` would regress silently. A source-scan test is optional hardening.

### B-068 - "Wait for a dip" quoted a dip 0.0% below today's price  `[P2]`  `RESOLVED 2026-12-27` (fixed 2026-09-01)

- **Closed on triage, 2026-12-27.** Both halves were fixed on 2026-09-01, before the repository's first commit; the row was never moved. `SuggestedEntry.compute` builds a 3-rung ladder (the second Gotcha numbered 83): a waiting verdict starts one step below market, the step is ATR-14 (3% when ATR is missing), levels round down, a rung at or above the price is dropped, and AVOID / NOT_MEASURED get no plan. The deepest rung snaps to the 50-day average when that is nearer, and all three callers pass it. Every screen renders the shared entry cell. `SuggestedEntryTest` has 16 cases, including `krblRegression`, `waitingStartsBelowMarket` and `neverAboveTodaysPrice`.
- **Verified:** the 2026-12-26 screening has ATR on 305 of 305 rows, minimum 1.35% of price (median 2.79%), so no waiting ladder can start within 1.35% of the price. Watchlist: ATR on 21 of 24 rows (3 use the 3% step). Holdings: 25 of 25 (minimum 1.89%).

### B-198 - The NSE outage was filed as a finding about 227 companies, and the recovery was never recorded  `[P2]`  `RESOLVED 2026-12-17`

- **Symptom:** after B-191 the newest `valuation_gap_snapshot` row said UNAVAILABLE for 330 of 349 stocks. Only 19 read MEASURED or PARTIAL, against 76 without the outage rows.
- **Root cause:** with NSE unreachable every stock lost its market cap, so `captureNow` filed them as `NO_PRICE_ON_FILE`. It skips a stock when its `inputs_hash` was **ever** stored, not when it matches the newest row, and the unique key enforces the same. So when the data came back the inputs matched the pre-outage row and nothing was written.
- **Blast radius:** the FY2027 validation and anything reading "newest row per stock". The stock page is unaffected (computed on read).
- **Data repaired 16 Dec, approved by the investor:** 227 rows moved to `archive_b198_valuation_gap_snapshot`. Script with undo: `C:\pgdb\backups\archive-b198-outage-snapshots.ps1`.
- **Fix:** `ValuationGapSnapshotService.outageReason` skips the whole capture when fewer than half of the run's stocks carry a market cap, and the jobs page shows the counts. Measured on every screening from 23 Aug to 17 Dec: 94-96% on healthy runs, 0% on all outage runs. The constant is **not** in `ValuationGapRules`, because it would change the fingerprint and the next capture would write a new row for every stock.
- **Verified 17 Dec:** the real app against a throwaway copy of the database. With the archived 15 Dec outage run as the newest screening: refused (409, "Only 0 of 274 stocks"), 387 rows before and after. With the real 17 Dec run: 305 evaluated, 305 unchanged, 0 failed. Four new cases in `ValuationGapSnapshotServiceTest`; 1,448 tests pass.
- **Known limit:** the ever-stored rule is unchanged, so one stock that loses its market cap for a few days in a healthy run keeps its refusal as the newest row. On 17 Dec that was one stock, FORTIS.

### B-194 - The app found the NSE outage on its first day and told nobody for a month  `[P2]`  `RESOLVED 2026-12-17`

- **Symptom:** `/api/dashboard/data-health` showed 25 PROBLEM rows and the screening logged ERROR on every run from 14 Nov ("FinancialQuality has collapsed: sd=0.00"), while the daily emails went out looking normal.
- **Root cause:** both places are screens someone has to open. The screening job was already PROBLEM on the jobs page for unrelated unpriceable tickers (B-185 and others), so the new ERROR changed nothing visible there.
- **Blast radius:** time to detection for every silent data failure.
- **Fix (SPEC §44.6):** the 09:30 briefing opens with a red box and a "[Data problem]" subject when a part of the stock score or a scheduled source has stopped, and with an amber box when the checks could not run. `integrity/OutageNotice`, `integrity/DataHealthChecks`, `MorningBriefingService`.
- **Verified:** replayed on stored runs, 17 of 17 outage runs warned and 0 of 62 healthy ones. The first scheduled briefing with it went out on 2026-12-17 at 09:30 with no errors or warnings logged; data-health at 10:14 read 59 checks, 0 problems, so no warning was due.
- **Not yet seen:** the red box in a real email. It has been checked by tests only, because no outage has happened since it shipped.

### B-186 - A screening row's market cap was priced at a cached morning price while its own price was the 14:xx close, so the valuation-gap share-basis gate measured the intraday move  `[P1]`  `RESOLVED 2026-12-16`

- **Found:** investigating why `SHARE_BASIS_MISMATCH` refusals rose from 4 (13 Oct) to 25 (21 Oct). All read-only, against `tradingdb`, 26 Oct.
- **Root cause:** `StockValuationService` caches `ValuationData` for 24 hours, and its market cap is `price x sharesCr` at the moment it was computed - on a weekday usually the 10:00 discovery scan, which warms the cache in the same process. `MultibaggerScreenerService.screenStock` stored that market cap beside its own `currentPrice`, the 14:xx candle close (lines 805 and 920). Market cap / price was therefore `sharesCr x (10:00 price / 14:xx price)`.
- **Evidence:**
  - Every Saturday, Sunday and evening run reads a median `|ratio - 1|` of 0.00% (p90 about 0.2%). Weekday 14:xx runs read p90 1.1-3.6%, with one-sided days of 79 / 51 / 38 stocks above +2% (1, 8 and 21 Oct).
  - From 31 Aug to 23 Oct the stored market cap matches the **10:00 scan price** within 0.1% (21 Oct: 7 of 8 pairs; 22 Oct: 6 of 6), and the row's own price on none.
  - From 12 Oct, `job_run` shows the scan and the screening in the same boot every weekday. The 13 Oct rows came from a new boot started at 18:26, after the close.
  - Of the 37 refused snapshot rows, the 33 written after 13 Oct were timing refusals: each reads about 1.000 on clean runs. One of them, GODREJPROP (refused for timing on 15 Oct), later began failing for an unrelated reason, a 1.000-crore share count from 24 Oct (B-187). Of the four refused on 13 Oct, WIPRO, COFORGE and JSWENERGY still persist, and ATGL's 1.000-crore count corrected itself on 23 Oct (B-187).
- **Blast radius:**
  - **The §57 share-basis gate** refused 33 stocks for an intraday move. That is fail-safe: coverage was lost, nothing was distorted.
  - **The stored market cap and its category**, which drive the composite's small-cap +5 / large-cap -3 and the Valuation score's size band. Estimated over 4,203 weekday rows (5-23 Oct): median change 0.07%, p99 3.4%, **5 category flips** (WELENT three times, SONACOMS, CPPLUS), each about 4-6 composite points.
  - **Eligibility, rarely:** that composite shift is what `passesTierGate` compares with the small-cap and micro-cap minimums, and what the candidate and recommendation thresholds read, so a flip can decide whether a row is written or a pick recorded.
  - **Not changed by the fix:** P/E and the reverse DCF, which still carry the same timing offset (see Residue).
- **Fix:**
  - `ValuationData.sharesOutstandingCr` carries the share count behind the market cap. It is set on the fundamentals path only, so it stays null on the NSE quote path and the fallback.
  - `MultibaggerScreenerService.rowMarketCap(valuation, currentPrice)` returns `currentPrice x sharesOutstandingCr` (₹ crore; the share count is already in crore). It falls back to the valuation's own market cap when no share count stands behind it, and leaves null as null.
  - The category (line ~920) and `scoreValuation`'s size band both read it. The cached object is never mutated.
  - `SHARE_BASIS_TOLERANCE` is unchanged.
- **Tests:**
  - `ScreeningRowMarketCapTest` (13 cases, helper level, from database figures):
    - INFY 22 Oct and BBOX 19 Oct now pass the gate.
    - ATGL, WIPRO, COFORGE, JSWENERGY and GODREJPROP are still refused, and their reading no longer moves with the row price.
    - A valuation cached at 100 meeting a close of 103 is priced at 103.
    - The null paths, and the size band agreeing with the category.
    - Against the old behaviour 9 failed; with the fix all pass.
    - The INFY / BBOX share counts are reconstructed from stored figures, approximate, and not checked against filings; the test header says so.
  - `ScreenStockMarketCapWiringTest` (5 cases): through the real `screenStock` via `evaluateSingleStock`, which never persists. It covers the stored market cap, its category, the small-cap bonus and the Valuation size band reading one value; the cached `ValuationData` untouched after two full calls; and the no-share-count and no-valuation fallbacks.
  - `StockValuationServiceTest` (+3): the computed valuation carries `sharesOutstandingCr` from the paid-up branch and the back-solve, and none without a market cap.
  - **Mutation check:** four deliberate reverts were each caught by two tests and the files restored byte-identically (SHA-256 checked): removing the share-count setter, storing the cached market cap at line ~920, reading it in the size band, and writing back into the cached object.
  - Full suite: **1,414 tests, 0 failures**.
- **Verification plan (written before the fix went live):**
  1. **The run must be able to show the bug:** the app boots before 10:00; `job_run` shows the 10:00 discovery scan and the 14:00 screening in the same boot; and for the scan's picks the median row-vs-scan price gap is above 0.3% (otherwise B-188 makes the day useless as a test). Check at least two such weekdays, one with a material intraday move.
  2. **Universe:** over stocks with a snapshot share count, the p90 of `|market_cap_crores / current_price / share_count_base_cr - 1|` is **<= 0.5%** (weekends read 0.19-0.38%), with the count beyond +/-2% at the weekend floor (about 15 stocks).
  3. **Direct:** for stocks whose share count is unchanged since the previous Saturday, `market_cap_crores / current_price` matches that Saturday's value within 0.1% for >= 95% of them, and the 10:00 scan price no longer fits the market cap better than the row price.
  4. **Gate:** at the next 12:35 snapshot, every new `SHARE_BASIS_MISMATCH` also fails on the preceding Saturday (WIPRO, COFORGE, JSWENERGY, the B-187 stocks, stocks with a real small offset).
  5. **No regression:** row count, job outcome and composite distribution are in line with recent weekdays, and any category flip is a stock near a boundary.
  - Move to Resolved only when all five hold.
- **Verification result, 16 Dec (read-only, `tradingdb`), over the 9 weekday screenings from 27 Oct to 12 Nov plus 16 Dec. 13 Nov to 14 Dec is excluded: B-191 left those rows with no share count.**
  1. **Met.** Boots at about 09:02. The median scan-to-row price gap was above 0.3% on every one of those days (0.44-1.03%).
  2. **Not met as written; met in substance.** The p90 was 0.42% and 0.49% on 27 and 28 Oct, then rose to 1.53% by 16 Dec. It rose the same way on clean Saturdays (0.38% on 24 Oct, 0.81% on 31 Oct, 1.60% on 7 Nov), because new quarterly filings moved real share counts away from the FY2026 base. The median is 0.000% on every weekday since 27 Oct, against 0.11-0.31% on most weekdays before.
  3. **Met.** 96.0-100% of stocks match the nearest clean run within 0.1% (100% on 16 Dec). The row price fits the market cap for 91 of 91 scan picks; the 10:00 price fits 6. Before the fix, 19 to 23 Oct, it was 7 and 29 of 33.
  4. **Not met as written; met in substance.** Five new refusals: SKIPPER, GRANULES, HEGAM, BHARATFORG, SUDARSCHEM. Each is one step in the share count that has held on every run since, so none is a price move. GRANULES, HEGAM and SUDARSCHEM changed between two Saturdays, which the criterion did not allow for. SUDARSCHEM's is a 1.000 crore count (B-187).
  5. **Met.** 293-314 rows a run, 305 on 16 Dec with 0 failed; median composite 53-58.
- **Residue (known price-basis inconsistencies this fix does not touch):**
  - `stockPe`, hence `peDeviation`, PEG and the Valuation score's P/E bands, is still priced at the cached valuation's price.
  - **The reverse DCF**: `IntrinsicValuationService.java:68` takes the cached `val.getMarketCap()`, so `dcf_*` on the row, half the Valuation dimension and §57's card F are at the cached price, beside a market cap now at the row price.
  - **Analyst-target plausibility**: `AnalystTargetPlausibility` solves `F(g1) = F(g0) x target/price` with the stored DCF implied growth (cached price) and the row price (`AnalystTargetViewService.java:155`). That derivation needs both at the same price, so the required growth is off by the intraday move. This predates B-186.
  - Each offset is the same intraday move, at most a few percent. A separate change, measured first.
  - A stale row price (B-188) now yields a consistently stale market cap rather than an inconsistent one.

### B-191 - NSE moved to a new domain, the old one answered with empty redirects, and the app read them as "no data" for 17 screenings  `[P0]`  `RESOLVED 2026-12-15`

- **Found:** 2026-12-15, asked for a general health check. Last good screening 12 Nov 2026; first bad one 14 Nov. IPO rows stop at 5 Nov, the newest insider filing is 9 Nov, quarterly results stop at 12 Nov.
- **Root cause:** `www.nseindia.com/api/...` now answers **301 to `www.nseindia.in`** with an empty body, and the old home page answers 403. WebClient neither follows a redirect nor treats a 3xx as an error, so every call returned an empty body, which each reader took for "this company has nothing filed". Most of those paths log at DEBUG. On 10 Dec the log holds about 7,100 redirected API calls, each with a failed home-page visit in front of it because no session cookie was ever obtained.
- **Not a bot wall (B-018).** The new host answers the same client with 200 on `fiidiiTradeReact`, `corporate-share-holdings-master`, `integrated-filing-results`, `snapshot-capital-market-largedeal`, `corporates-pit-gg` and `ipo-current-issue`. Its certificate is issued to *National Stock Exchange of India Ltd.* `nsearchives.nseindia.in` serves the equity list, deal CSVs and delivery file; the old archive host still works too.
- **Blast radius:** every NSE-fed input: valuation, market cap, financial quality, institutional interest, growth, capital efficiency, capex, pledge, quarterly results, insider filings, IPOs, FII/DII (B-192). The rows already written are B-193.
- **Fix:** [NseHosts.java](src/main/java/com/example/trading/config/NseHosts.java) holds both addresses, once. Its `redirectGuard()` turns a redirect to a *different host* into an exception plus one ERROR an hour naming the new address; it is on every client `JvmDns.webClientBuilder()` makes and on `StockValuationService`'s. It does not follow the redirect: a new address should be checked by a person. The `nse-base-url` copy in `application.yml` is gone, because it overrode the Java value. The "feed returned nothing" lines in the IPO and insider captures are ERROR, not WARN, so the jobs page stops calling those runs a success.
- **Tests:** `NseHostsTest` (6), including the live redirect and a source scan that fails on a second copy of the address.
- **Verified so far, 15 Dec 15:50-16:10, after the close:** full suite 1,542 passed. On the new build, six stocks scored without saving (`POST /api/multibagger/evaluate`: INFY, HDFCBANK, RELIANCE, PREMIERENE, KAYNES, BEL) all have Valuation, Institutional Interest and Financial Quality again, with six different Financial Quality scores (32-89) where the outage gave 49 to everyone. ROCE is back on the five non-lenders. PREMIERENE reads 68, against 64 on 12 Nov and 20 on 14 Nov. No ERROR after the restart. The insider and IPO captures were not run live; only their feeds were checked.
- **Verified by a full live screening, 15 Dec 19:01-19:21:** 304 stocks saved, 2 failed (no broker price). Coverage against 12 Nov: Valuation 93% / 96%, Institutional Interest 96% / 97%, ROCE 79% / 81%, 63 distinct Financial Quality scores / 61, median composite 56 / 58, 106 / 113 at 65 or above. Data-health went from 25 PROBLEM rows to none. Insider capture: 217 filings read, newest 15 Dec. The IPO capture exposed B-196.

### B-193 - Eighteen screening runs scored stocks on price alone, and their scores, picks and thesis alerts stayed on record as ordinary ones  `[P0]`  `RESOLVED 2026-12-15`

- **Found:** Consequence of B-191. From 14 Nov to 15 Dec 2026 (Nov 14, 16, 17, 18, 19, 21, 23, 26, 27, 30; Dec 1, 5, 7, 8, 9, 10, 14, 15) the coverage vector reads 0% for Valuation, Institutional Interest, ROCE, ROE, market cap, P/E and DCF, and Financial Quality is 49 on every stock (sd 0). The composite renormalised over what was left, so it was almost wholly price behaviour. Median composite fell 58 -> 40 between 12 and 16 Nov, STRONG + POTENTIAL 113 -> 33, and HIGH_RISK verdicts 9 -> **0**, so the balance-sheet cap protected nothing. Counted 15 Dec: **4,913 rows**, 606 of them at 65 or above. *Blast radius:* (1) `multibagger_scores` for those dates; (2) MULTIBAGGER picks recorded from them, which will be measured for a year as if the engine had chosen them (Gotcha 50); (3) thesis drift, whose 60-day window straddles the break: PREMIERENE read 64 on 12 Nov and 20 on 14 Nov, and is shown as BROKEN; (4) shadow composites and walk-forward blocks over those dates. **Decided 2026-12-15 by the investor: move them to archive tables (reversible, nothing deleted), once the 16 Dec 14:00 screening reads complete.** Not done yet. After B-191 is live, the next screening restores current scores, but a 30-day comparison will then run from a price-only score to a full one and can read as a false *improvement* until mid-January.
- **Done, 15 Dec 19:27, approved by the investor:** 15 Dec was screened again first, then the bad rows were moved out of the live tables by id: 4,647 `multibagger_scores`, 27,834 `shadow_composites`, 585 MULTIBAGGER picks and 41 outcomes. 21 picks of 15 Dec were kept because the new scores support them. Copies are in the `archive_b193_*` tables; the undo is at the top of `C:\pgdb\backups\archive-b193-bad-screenings.ps1`, with full dumps from before each step beside it.
- **Not touched:** `screening_coverage` for those dates, which records that nothing was measured.
- **Verified:** holdings reading BROKEN fell from 8 to 1 (GALAXYSURF, score 63, down 31 against its peers over 60 days). 7 read DECAYING and 3 WATCH, now from complete scores.

### B-195 - A holding listed only on BSE was asked for on NSE, so it was never scored and nothing said why  `[P2]`  `RESOLVED 2026-12-15`

- **Found:** Pointed out by the investor. `MultibaggerScreenerService.heldNseSymbols()` writes every holding as `NSE:` + ticker, on the assumption that every company has an NSE listing. National Stock Exchange of India Ltd is listed on BSE only, so `BSE:NSE` was requested as `NSE:NSE`; Kite returned an empty quote under all five NSE forms and the run logged an ERROR and counted it as failed. It is the only one of 25 holdings without a row in the 15 Dec evening run. *Blast radius:* no composite, compounding, sector standing or fundamentals for that holding (11.7% of the book by value), in any run. Price, P&L and technical readings are correct, because they use the broker's own `BSE:` symbol. *Suggested:* use the held symbol when NSE has no such listing. That alone will not give a full score: the stock's price history began in October 2026 and the screen needs 50 daily candles, and NSE's filing feeds, the app's only source of accounts, are not expected to carry a BSE-only company (not checked). Until then its screens should say why it is not scored.
- **Why the suggested fix was not used:** NSE returns no filings and no shareholding for the company (checked live; INFY returns both on the same request). Under its BSE symbol it would have passed the 50-candle minimum within weeks and been scored on share price alone, which is B-193 again.
- **Fix:** `NseListing` (pure) checks a BSE-held stock against NSE's own share list, by ISIN and then ticker. The screening passes store the answer on `holdings.nse_listed`; false leaves the stock out of the universe. A missing or short list is unknown, never "not listed". The stock page, the portfolio's "Compounds?" cell and the thesis alert give the reason.
- **Tests:** `NseListingTest` (5).
- **Verified live, 15 Dec 19:37:** 24 of 25 holdings read listed and `BSE:NSE` reads not listed; `stock.html?symbol=BSE:NSE` shows the reason.

### B-196 - NSE relabelled ordinary shares in its past-IPO list, and the capture dropped all of them while reporting success  `[P1]`  `RESOLVED 2026-12-15`

- **Found:** 2026-12-15, on the first IPO capture after B-191: HTTP 200, `pastSeen: 0`.
- **Root cause:** `public-past-issues` now says `securityType: "Equity"` where it said `"EQ"`. `PastRow.isMainboard()` accepted only `EQ`, so all 594 equity rows were skipped.
- **Blast radius:** the IPO page's recent listings: no new listings, no refreshed prices, no final subscription, so the cycle stage was read on old prices.
- **Fix:** both labels are accepted, and a non-empty list with no recognised row now logs an ERROR, which the jobs page counts.
- **Tests:** `IpoFeedParserTest`, on NSE's real row.
- **Verified live, 15 Dec 19:37:** 328 past issues seen, 313 prices refreshed, newest listing 2026-12-15.

### B-197 - ICICIPRULI was renamed ICICILIFE and the universe kept asking for the old name  `[P3]`  `RESOLVED 2026-12-15`

- **Found:** 2026-12-15, the one stock the evening screening could not price apart from B-195.
- **Root cause:** a rename, not a series change (Gotcha 14). NSE's `symbolchange.csv` records ICICI Life Insurance Limited, ICICIPRULI to ICICILIFE, on 23 Oct 2026, and Kite lists only `ICICILIFE`.
- **Blast radius:** no score for that stock since the change, and one ERROR per run. Not held.
- **Fix, approved by the investor:** the ticker in `Nifty200WatchlistService`, `KNOWN_INSURERS`, the FII/DII sector map and `universe-sectors.csv`. Rows stored under the old name stay there, so its score trend starts again, as with HEG to HEGAM.
- **Verified live, 16 Dec 14:02:** scored as `NSE:ICICILIFE`, composite 26 (AVOID). It has no market cap: NSE publishes no equity figure for insurers.
- **Residue:** nine `MACRO_EVENT` readings (12 Sep to 19 Nov) are filed under the old name, so the 15:22 outcome job asks for `ICICIPRULI` and logs "No price" each day one is due. They will stay unmeasured.

### B-192 - When NSE did not answer, the app made up FII/DII figures and emailed them as NSE's  `[P0]`  `RESOLVED`

- **Found:** 2026-12-15, with B-191. Today's 10:00 email gave FII +494 and DII +1,725 crore for 14 Dec. NSE's own figures are **+1,741.99 and +812.33**.
- **Root cause, three faults in `FiiDiiDataService`:**
  1. `createRealisticFallbackData` drew the four figures from `Random(date)` inside January 2026 ranges. The only trace was an INFO line and "using fallback" at WARN. The email footer still said "Data Source: NSE India".
  2. NSE's feed carries only its **latest** day, but the parsed answer was returned for *whatever date was asked*. With NSE working, the "5-day trend" was therefore one day counted five times. This predates the outage.
  3. Five January 2026 days were built in as "known real data". One is commented "estimated based on recent trends" and another, 24 Jan 2026, was a Saturday.
- **Blast radius:** the FII/DII email (subject line, mood, alerts such as "Heavy FII selling", and lines like "consider increasing equity exposure"), the morning briefing, the holdings email's market section, the Market page, and the text given to the AI summaries. No stock score reads these figures. Confirmed in the logs for 10, 14 and 15 Dec; logs do not reach back further, but the fallback ran whenever NSE failed, so it very likely covers the whole outage and any earlier failure.
- **Fix:** the generator and the built-in days are deleted. `fetchDailyActivity` returns a figure only when NSE's answer is dated the day asked for and has both FII and DII; otherwise null. Every reader now says "not available": email subject and body, briefing, holdings email, `/api/fiidii/daily` (404 with a reason), `/summary`, and the Market page. No figures means no alerts, no insights and no AI text. A trend needs every day of its window.
- **Tests:** `FiiDiiAvailabilityTest` (8), using NSE's real 14 Dec response.
- **Residue:** the 5-day trend will read "not available: 1 of 5 days on record". NSE publishes one day at a time and the app stores none of them across its daily restart. Storing each day (one small table) would make the trend real after five sessions; not built, since it is a new table rather than part of this fix. The emails already sent cannot be corrected.
- **Verified 2026-12-15, after the close:** full suite 1,542 passed. `/api/fiidii/daily?date=2026-12-14` returns FII +1,741.99 and DII +812.33, matching NSE's own response fetched separately at the same time. 15 Dec (not yet published) and 9 Dec (no longer served) return 404 with the reason. The trend reads UNKNOWN with null totals. The morning-briefing preview shows the right figures. The 10:00 email itself was not sent as a test; its first real send is 16 Dec.

### B-184 - A job added to the codebase was judged against cron fires from before it existed, so it read PROBLEM on the jobs page for two weeks  `[P3]`  `RESOLVED 2026-10-22`

- **Found:** adding the §57 12:35 snapshot job on 14 Oct. Within seconds of its first boot the jobs page showed it as `PROBLEM` with `firesExpected: 2, ran: 0, missed: 2` ("did not run although the app was up") - the 12:35 fires on 12 and 13 Oct, when the job did not yet exist. It stayed PROBLEM through six successful runs, because the two fires only leave the 14-day window on 26 and 27 Oct.
- **Root cause:** `JobStatusService` judged every job from the first boot of the *app* (`historyStart`). Nothing recorded when a given job was added, so any new scheduled method started life as a PROBLEM.
- **Blast radius:** the jobs page cried wolf for every new job (Gotcha 125's argument: a channel that cries wolf trains the eye past the colour on the days it means something).
- **Fix:** `JobExpectation.judgedFrom` (pure) judges a job from its first recorded run (a manual first run counts), or from the boot now serving it if it has never run, never earlier than the first boot on record. `JobRunRepository.firstRunPerJob()` supplies the dates; `JobStatusService.overview` applies it per job. An established job that stops running is still MISSED (pinned by test).
- **Tests:** four new cases in `JobExpectationTest`, the first using the live 12/13/14 Oct fires and asserting the old rule's answer on the same input, so reverting the fix fails it. Jobs package: 70 tests, 0 failures.
- **Verification (live, 2026-10-22 08:46):** after restart (process start time checked, Gotcha 128) the job reads `OK`, 6 expected / 6 ran / 0 missed. The only PROBLEM rows left are the four Kite-lookup rows (B-185 and the MTARTECH / JBCHEPHARM / HEG tickers), which are unrelated.
- **Residue:** a retained-rows limit applies: if a job's earliest run is pruned by the `job_run` cleanup, it is judged from the earliest retained run, which can only make the judgement start later, never earlier.

### B-175 - Netty's own DNS client stopped resolving NSE and Kite for minutes at a time, and each failure became "not measured" data  `[P1]`  `RESOLVED 2026-10-13`

- **Found:** re-running the interrupted 13 Oct screening from the new jobs-page button (SPEC §56.9). Twice the re-run began logging `Failed to resolve 'www.nseindia.com' [A(1)]` on every NSE call (from 17:17, and again from 18:07), while `nslookup` on the same machine resolved the host at once. It stayed broken until the process was restarted, and progress fell to about one stock every two minutes. Both runs were stopped before they saved anything (scores are written only at the end of a screening).
- **Root cause:** Reactor Netty resolves host names with its **own** asynchronous DNS client by default, not the operating system's. On this Windows laptop that client loses the ability to resolve for minutes at a time and does not recover within the process. The format `[A(1)]` is Netty's DNS client.
- **Blast radius - larger than the re-runs.** Lookup failures appear in the logs **every day from 8 Oct** (12, 114, 4, 8, 36, 68 per day), on `www.nseindia.com`, `nsearchives.nseindia.com`, `api.kite.trade` and `news.google.com`, including **26 during the 12 Oct 14:00 screening** (14:27-14:43). NSE fetches catch the failure at DEBUG and carry on, so each one turned a stock's fundamentals, shareholding or filings into "not measured" for that run: composites renormalised over fewer dimensions, the forensic and capital-efficiency checks silently skipped, and the coverage vector lower than the data warrants. Kite failures cost prices. Nothing raised an ERROR, so the jobs page read those runs as clean.
- **Fix:** [JvmDns.java](src/main/java/com/example/trading/config/JvmDns.java) makes every client resolve through the JVM, and so through Windows' DNS client. `JvmDns.webClientBuilder()` replaces the 12 bare `WebClient.builder()` calls (`NseDataService` ×7, `NseDeliveryDataService`, `FiiDiiDataService`, `StockNewsService`, `OpenAiService`, `ClaudeAiService`). A `ReactorNettyHttpClientMapper` bean covers Spring's shared builder (Kite, valuation, multi-source news, broker research). The AMFI client wraps its own trust-store `HttpClient` in `JvmDns.apply`. Gotcha 157.
- **Tests:** `JvmDnsTest` (2): the helper and the mapper both install the JVM resolver, and a source scan fails on any bare `WebClient.builder()` / `HttpClient.create()` outside `JvmDns`. Full suite 1,209, 0 failures.
- **Verification (live, 2026-10-13 18:26-18:51):** the same screening re-run (run 101, from the jobs page endpoint) **completed in 23 minutes with 0 lookup failures and 0 ERRORs**: 310 stocks screened and persisted for 13 Oct, 101 quality-rejected, **0 failed** (12 Oct: 1), 71 candidates (23%). It also ran about twice as fast as the two broken attempts. The job's verdict moved from PROBLEM to WATCH. Whether intermittent failures are gone for good is confirmed by the next few days' logs: `grep -c "Failed to resolve"` should read 0.
- **Residue:** screenings and captures from 8-12 Oct ran with some lookups failed. Those rows are not flagged and are not rewritten; each day's next screening replaces that day's scores only if re-run, so the history keeps them.

### B-171 - A broker token from yesterday was treated as valid, and a rejected token triggered nothing  `[P2]`  `RESOLVED 2026-10-13`

- **Found:** by the jobs page (SPEC §56). The 09:20 holdings sync read *Finished with errors*: `Incorrect api_key or access_token (TokenException)`. The process (PID 46184) had been started at 22:53 the night before by an evening deploy, after the 15:45 stop task, so it ran overnight on a token Kite had expired at about 06:00.
- **Root cause:** `hasValidToken()` checked only that a token *existed*, never when it was issued. Kite answers a dead token with **403** carrying `TokenException`, while `executeWithRetry` reacted only to 401, and its `refreshAccessToken()` was a placeholder logging `Simulating access token refresh...`. Nothing logged in again until the 09:45 recovery job.
- **Blast radius:** every Kite call between 06:00 and 09:45 on a process that crosses midnight failed, and every guard on `hasValidToken()` (weekly screening, evaluate) let a run go ahead on a dead session. On 13 Oct only the 09:20 sync was hit, because it is the only Kite call before 09:45.
- **Fix:** [KiteAuthService.java:79](src/main/java/com/example/trading/broker/kite/KiteAuthService.java#L79) stamps the token's issue time. [KiteSessionClock.java:31](src/main/java/com/example/trading/broker/kite/KiteSessionClock.java#L31) computes the last 06:00 IST, and [TokenManagementService.java:126](src/main/java/com/example/trading/broker/kite/TokenManagementService.java#L126) refuses a token issued before it. [KiteBrokerClient.java:555](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java#L555) reports a stale session *before* sending, and [line 572](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java#L572) detects `TokenException` anywhere in the error's cause chain (Kite's body is folded into every exception message). Both publish `KiteTokenRejectedEvent`, and [TokenManagementService.java:69](src/main/java/com/example/trading/broker/kite/TokenManagementService.java#L69) logs in again, at most once per 5 minutes so bad credentials cannot turn every paced request into a login. The placeholder is gone. An unknown issue time (a token from config) is trusted, not expired. Gotcha 154.
- **Tests:** `KiteSessionExpiryTest` (10): the 22:53 token is expired at 09:20; a morning token lives until 06:00 next day; a small-hours token dies at that morning's 06:00; null is trusted; a 403 `TokenException` is reported, an ordinary 400 is not; a stale token is reported before Kite answers; a wrapped rejection is found; three rejections inside the cooldown start two logins, not three.
- **Verification (live, 2026-10-13 15:33):** the new build (PID 26976) started at 15:33:19, logged in at 15:33:27 (`Token refresh successful`), and logged 0 ERRORs since boot. The expiry rule itself is pinned by the tests. It cannot be watched live until a process crosses 06:00, which the operational rule below now prevents.
- **Operational rule:** after an out-of-hours deploy, run `stop-app.bat` once verification is done, so the app never runs past 06:00 on a dead token. That evening deploy was the trigger here.

### B-172 - The news scan died on the first headline containing the rupee sign: the database is WIN1252  `[P2]`  `RESOLVED 2026-10-13`

- **Found:** reading the logs for B-171. `22P05 ... has no equivalent in encoding "WIN1252"` on 8, 9 and 13 Oct (logs before 7 Oct have rotated), only in `MarketImpactNewsService`.
- **Root cause:** `tradingdb` was created with Windows' default **WIN1252** encoding, which has no **₹** (U+20B9). `scanOnce` saved each headline with no per-item guard, so the first ₹ headline aborted the rest of the scan. That headline was never stored, so it was never "already seen", and it blocked later scans until it left the feed.
- **Blast radius:** `market_impact_news` is what the macro-event reader (SPEC §48) reads, so its input had gaps on the days a rupee-denominated story ran. Every other writer of third-party text (analyst notes, macro events, IPO and fund names) could fail the same way.
- **Fix:** [StorableText.java](src/main/java/com/example/trading/persistence/StorableText.java) rewrites what the database cannot hold: ₹ becomes `Rs`, a few dashes and spaces map to plain ones, anything else unholdable becomes `?`. [StorableTextConverter.java](src/main/java/com/example/trading/persistence/StorableTextConverter.java) applies it to **every** string column automatically (`autoApply`), so no writer has to remember. It is active only because [SchemaMigrationRunner.java:56](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java#L56) reads `SHOW server_encoding` at boot and finds WIN1252. On UTF8 nothing is rewritten, so converting the database switches it off with no code change. [MarketImpactNewsService.java:130](src/main/java/com/example/trading/intelligence/MarketImpactNewsService.java#L130) calls it before truncating (₹ becoming `Rs` can lengthen a value) and now guards each save, counting failures. Gotcha 155.
- **Tests:** `StorableTextTest` (6): ₹ becomes `Rs`; smart quotes, euro, en dash and accents are kept untouched; Devanagari and emoji become one `?` per character; UTF8 and unknown encodings pass through; null and ASCII come back as the same object.
- **Verification (live, 2026-10-13 15:33-15:36):** boot logged `Database encoding is WIN1252 ... rewritten on write`. A watchlist note on NSE:KRBL was set to `B-172 test: target ₹1,926 – बाजार`. The write returned 200 (before the fix it would have failed with 22P05), and the read-back was `B-172 test: target Rs1,926 – ?????`: the en dash, which WIN1252 holds, was kept. The original note (`From screener: score 100, grade A+`) was then restored exactly. `POST /api/macro/news/scan`: 76 fetched, **0 failed** (none was market news, so no ₹ headline was exercised there).
- **Database converted to UTF8 (2026-10-13 15:56, the investor's decision, run by the investor):** `C:\pgdb\backups\convert-tradingdb-to-utf8.ps1` took a fresh backup (`tradingdb-win1252-2026-10-13-1556.dump`) and restored it into a UTF8 database with the same `English_India.1252` collation. It reported **58 tables, every row count identical**, then renamed the old database `tradingdb_win1252_backup` (kept, not dropped) and the new one `tradingdb`. Verified at 16:15: boot logged `Database encoding is UTF8: text is stored as given` with 0 ERRORs, the Kite login succeeded, and the same KRBL note now reads back **`target ₹1,926 – बाजार` exactly as written**. The original note was restored again. The converter now does nothing, but it stays for a fresh machine, where Postgres on Windows still defaults to WIN1252.

### B-173 - The 09:00 start could fall asleep mid-build: Modern Standby wakes the laptop for the task, then lets it sleep again  `[P3]`  `RESOLVED 2026-10-13`

- **Found:** reconstructing the B-171 timeline. `TradingApp-Start` has `WakeToRun=True`, but this laptop uses S0 Modern Standby. On 13 Oct the script logged its first line at 09:02:50, the build finished at **10:45** (Maven: 23 min of awake time), and the app reported started at 11:43, with standby entries and exits logged throughout.
- **Blast radius:** on a normal day every morning job from 09:15 until the app is up is missed: FII/DII fetch and report, morning briefing, the 10:00 discovery scan, exit alerts and the 10:30 holdings analysis.
- **Fix:** [start-app.bat:24](start-app.bat#L24) launches [scripts/keep-awake.ps1](scripts/keep-awake.ps1) before the build, with its own redirect to `nul` so it never inherits the log handle (the B-114 rule). The helper calls `SetThreadExecutionState(ES_CONTINUOUS | ES_SYSTEM_REQUIRED)`, which blocks **idle** sleep only. It holds that while port 8080 is listening, and exits 20 minutes after the port goes quiet (after the 15:45 stop, or a failed start). A named mutex keeps one copy at a time. It logs to `logs/keep-awake.log`, including when Windows refuses the request.
- **Limits:** closing the lid or pressing the power button still sleeps the machine, and the screen may still turn off.
- **Verification (live, 2026-10-13 15:31):** `start-app.log` shows `[Step 0] Keep-awake helper launched at 15:31:49`, and `keep-awake.log` shows `Holding the machine awake (idle sleep blocked)`, meaning Windows accepted the request. An earlier manual run confirmed that a second copy exits at once. Whether it holds through a real 09:00 Modern Standby start is confirmed only by the next morning's start-to-`Started` gap in the logs.

### B-174 - A test run during market hours broke the 15:15 and 15:18 holdings jobs  `[P2]`  `RESOLVED 2026-10-13`

- **Found:** the jobs timeline, checked before the B-171/B-172 restart. *Holdings analysis + core-holding classification* (15:15) and *Holdings report emails* (15:18) both read **FAILED**: `NoClassDefFoundError: com/example/trading/fundamentals/ForensicScreenService$ForensicResult$ForensicResultBuilder`.
- **Root cause (operator, not code):** the full test suite for B-171/B-172 was run at 15:14-15:17 while the live app was running from `target/classes`. Maven recompiled that directory underneath it. The class file was being rewritten at 15:15:33, and the 15:15 job, loading that class for the first time, failed at that moment. The JVM remembers a failed class load, so the 15:18 job failed the same way.
- **Blast radius:** on 13 Oct the afternoon holdings analysis did not run (holdings scores, core-holding classification) and the two 15:18 holdings emails were not sent. Every other afternoon job succeeded.
- **Fix:** a process rule. **Never run `mvn test`, `mvn compile` or any `clean` during 09:15-15:30 while the app is running from `target/`.** Run tests outside market hours, or immediately before `start-app.bat` replaces the process. The 15:31 restart cleared the failed class.

### B-168 - Institutional Interest collapsed to a constant 50 on the first screening after the B-012 fix  `[P1]`  `RESOLVED 2026-10-12`

- **Found:** by the new jobs page (SPEC §56). The 14:00 screening read *Finished with errors*, and two of its 16 ERROR lines were the screener's own collapse check: `InstitutionalInterest sd=4.11 across 306 stocks (mean 49.7)`. **302 of 306 stocks scored exactly 50**, against sd 18.6 on 2026-10-09 and 18.5 on 2026-10-10.
- **Root cause, two halves.** (1) *Scoring:* `scoreInstitutionalInterest` started at 50 and returned it when neither the FII nor the DII change was known, so an unmeasured dimension was stored as a measured neutral 50. That breaks B-019 / Gotcha 21. The old fake 50/50 split always produced a change, which hid it until B-012 removed that split. (2) *Data:* the change is the newest quarter against the oldest of eight, about two years apart, and NSE's shareholding XBRL comes in **two generations**. `parseShareholdingFacts` read only the new one (`InstitutionsForeign_ContextI`, fractions, total `ShareholdingPattern_ContextI` = 1). The 2024-era files use `InstitutionsForeignI` / `InstitutionsDomesticI` in percent, with total `ShareholdingPatternI` = 100. So the oldest quarter read null for every stock, and so did the change. Confirmed on TCS's Sep-2024 filing, downloaded from nsearchives. Old-format files had produced null rather than a wrong figure, so no `shareholding_split` row was contaminated.
- **Blast radius:** an 11%-weighted dimension carried no information on 2026-10-12, so every composite, percentile and candidate verdict that day moved, and that day's MULTIBAGGER recommendations were picked on it. The coverage vector counted it as 100% measured.
- **Fix:** (1) [MultibaggerScreenerService.java:2000](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java#L2000) returns **null** when neither change is measured; the sector-flow tilt alone is not a measurement. The composite now drops the dimension and renormalises, as it does for the other nullable ones. (2) [NseDataService.java:439](src/main/java/com/example/trading/ai/NseDataService.java#L439) reads both generations and scales each by its own per-filing total ([line 479](src/main/java/com/example/trading/ai/NseDataService.java#L479)). With no total, it falls back on the generation's known scale. (3) `MULTIBAGGER_CODE_REVISION` → 4 ([ScoringVersion.java:43](src/main/java/com/example/trading/learning/ScoringVersion.java#L43)), because an unmeasured row now scores differently (Gotcha 88).
- **Tests:** `ShareholdingFactsTest` +3: the verbatim TCS Sep-2024 old-format facts read FII 12.66 / DII 10.91; both generations land on one scale (TCS change −3.60); a file without a total falls back on its generation. `MultibaggerDimensionScoringTest.InstitutionalInterest` +4: empty history → null, sector flow alone → null, TCS (−3.60, +2.56) → 35, one leg measured → 60.
- **Verification (live, 2026-10-12 20:25):** `POST /api/multibagger/evaluate` (computes without writing) gave TCS **35**, exactly the test's figure, and BEL **80**. Before the fix both read 50. Today's rows were then recomputed with `POST /api/multibagger/screen` (20:25-20:46, version `mb4`): 309 screened, 1 failed (was 4), 65 candidates (21%). Institutional Interest is now **measured on 307 of 313 rows, null on 6, sd 20.7, range 10-90, and only 4 at exactly 50** (was 302 of 306), and the collapse check no longer fires. **Residue:** four 14:00 rows (TEXRAIL, POLYMED, RAINBOW, PARADEEP) passed the size gate under the distorted scores and fall below it under the corrected ones, so the re-screen correctly did not write them and the stale rows remain. They are tagged `mb3`, so they can be identified, and they exist only on 2026-10-12. All four composites are below 65, so none became a recommendation. MULTIBAGGER recommendations recorded at 14:00 for stocks that dropped under 65 in the re-screen are not retracted (the tracker upserts and never deletes), so a few 2026-10-12 picks rest on the distorted run.

### B-169 - Kite DOES carry the NSE series suffix, so stocks moved to trade-to-trade could not be priced  `[P2]`  `RESOLVED 2026-10-12`

- **Found:** by the new jobs page. The 13:20 analyst pass and the 14:00 screening logged `Token resolution failed. Available keys in response: []` for NSE:MONOLITH, HEG, HFCL, STLTECH, MTARTECH, RBZJEWEL, ARIES and UGARSUGAR. The line named no symbol, so the jobs page could only quote a message with no ticker in it.
- **Root cause:** B-013 and Gotcha 14 said "Kite tradingsymbols never carry the series suffix", and `normalizeKiteSymbol` stripped `-BE/-BZ/-BL/-IL` before every call. Kite's own NSE instrument list (`api.kite.trade/instruments/NSE`, 2026-10-12) carries **230 `-BE` and 39 `-BZ`** equity symbols. HFCL, STLTECH, MTARTECH, RBZJEWEL, ARIES and UGARSUGAR are listed as `-BE` (trade-to-trade surveillance) and MONOLITH as `-SM` (SME), so the plain name returns `{status=success, data={}}`. HEG alone is a real rename, to **HEGAM**. SPEC §12.13 / Gotcha 138 had misdiagnosed three of the four failures there as probable renames, without checking the instrument list.
- **Blast radius:** any stock NSE moved into trade-to-trade silently stopped being priced, screened and measured. Those are the stocks the exchange has put under surveillance, which an investor most needs to hear about. A held `-BE` stock would likewise have lost its price.
- **Fix:** [KiteBrokerClient.java:106](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java#L106) asks for the symbol as given. Only when Kite says nothing for an NSE equity does it try the plain ticker and each board (`-BE/-BZ/-SM/-ST`, [seriesCandidates, line 186](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java#L186)). It then aliases the answer back to the requested key, so no caller changes, and remembers the form for the session. A symbol no form answers is also remembered, so a dead ticker costs the extra calls once per day. It is the same company on a different board. A different ticker is never tried, so HEG is **not** swapped to HEGAM (Gotcha 14's rule stands). Token resolution now logs one ERROR naming the symbol and the forms tried ([line 287](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java#L287)) instead of two, the first of which had no ticker. Gotcha 14, Gotcha 138 and SPEC §12.13 corrected.
- **Tests:** `KiteSeriesFallbackTest` (6) against a stub answering as Kite did that day: HFCL resolves via HFCL-BE under the requested key, a remembered form costs one call, a plain listing costs exactly one call, HEG is never asked for as HEGAM and is remembered as unresolvable, B-013's stored `KWIL-BE` still strips, and an index or BSE symbol gets no NSE series forms.
- **Verification (live, 2026-10-12 20:25):** `GET /api/research/levels/NSE:HFCL` returned price ₹265.9 and full levels, and the log shows `Kite quotes NSE:HFCL as NSE:HFCL-BE ... B-169`.
- **HEG → HEGAM (investor-approved 2026-10-12):** a rename, not a series change, so it was a decision rather than code. The universe entry in [Nifty200WatchlistService.java:122](src/main/java/com/example/trading/scanner/Nifty200WatchlistService.java#L122) and the `universe-sectors.csv` row now read `HEGAM`, which Kite prices (₹230.01, 2026-10-12). Holdings are not edited: they come from the broker sync, which already uses the broker's current name.

### B-167 - Data Health's "Need attention" card never turned red  `RESOLVED 2026-10-12`

- **Severity:** P3. **Found:** building the jobs page (SPEC §56), which copied the Data Health page's KPI code and with it the defect.
- **Root cause:** `page-health.js` passed `tone: 'bad' | 'good'` to `kpi()`, which uses the tone as a CSS class. `app.css` defines only `.summary-card.positive`, `.negative` and `.warning`, so the card took no colour at all. It was the same neutral grey with five problems as with none. This is Gotcha 104 and 126(n) again: a class name that does not exist fails silently, with the attribute present.
- **Blast radius:** the headline card of the screen built to say "something is broken" looked the same either way. The folded-heading summary chip was unaffected (it goes through `badge()`), so the verdict was still readable, just not at a glance on the card itself.
- **Fix:** `tone: 'negative' | 'positive'` in [page-health.js:58](src/main/resources/static/js/page-health.js#L58). The new jobs page uses the defined tones from the start. A grep confirmed no other page passes `bad`/`good`.
- **Verification:** grep for `tone: ... 'bad'|'good'` across `static/js` returns nothing; card colour checked on the rendered page.

### B-136 / B-137 / B-142 - fee financials, missing colour classes, watchlist sector  `RESOLVED 2026-10-12`

- **B-136 (P1) asset managers, registrars and wealth managers were judged as lenders.** The discriminator the entry asked for is the balance sheet, not the name: a financial is a lender only when equity is **under half of total assets** (or it files the banking taxonomy). Measured gap on 2026-10-10: fee/investment businesses 0.67-0.90 (NAM-INDIA, UTIAMC, JIOFIN, ANANDRATHI, CAMS, PAYTM), lenders 0.06-0.34. `NseDataService.isLender` / `isFeeFinancial` / `isFeeFinancialByReturns` (ROA Ã· ROE = equity Ã· assets, for callers holding only a screening row) are now the single test - three more copies of the industry regex (capex cycle, macro exposure, and the forensic callers) were replaced. The sector lens's FINANCIALS refusal is lifted (`MIXED_BUCKETS` now empty), because lenders and non-lenders in one bucket never share a denominator. **Verified live:** CAMS evaluates with ROCE 48.2%, capex STEADY (was NA_FINANCIAL); `/api/dashboard/sector-standing?symbol=NSE:CAMS` is a non-lender with six fee peers (too few, said so) instead of a lender ranked on ROA; BAJFINANCE is ranked among 19 financials lenders. Pinned in `SectorStandingTest`.
- **B-137 (P3) `.positive` / `.negative` were undefined outside `.summary-card`.** `span.positive` / `span.negative` defined in `app.css`, scoped to inline elements so the summary-card rules are untouched; the compounding, long-horizon, earnings and analyst ticks now carry colour.
- **B-142 (P3) the watchlist's Sector column printed the raw industry**, including GENERAL and Other. It now resolves through `SectorMapping.resolve` like every other screen, renders through `humanLabel`, and a placeholder reads "not classified" (10 of 24 rows today) rather than a fake bucket.

### B-166 / B-124 / B-012 - history depth, business warnings and the FII/DII split  `RESOLVED 2026-10-12`

- **B-166 (P2) no FY2025 accounts, and the capital-allocation record read the oldest year.** The legacy archive stops at FY2024 and the screening maintains only the newest year, so the March-2025 integrated filing sat in neither. New `NseDataService.fetchIntegratedAnnualYears` + `FundamentalsHistoryService.fillIntegratedYears` (skips years already holding a balance sheet, and skips - never converts - a year on the other reporting basis, Gotcha 73) + `FundamentalsBackfillService.fillIntegratedGaps`, run by the 11:30 job after its batch and manually via `POST /api/fundamentals/backfill-gaps`; `fundamentals_backfill_status.integrated_gap_checked_on` stops a tried symbol being re-queued. `CapitalAllocationRecord` now opens on the earliest year that HAS a balance sheet, and sums depreciation over the years after it (the old sum included the opening year's own charge). **Verified live:** one pass wrote **346 FY2025 years across 399 symbols** (16 skipped for basis); RELIANCE, TCS, KAJARIACER now hold balance sheets for 2023-2026; TCS's reinvestment and incremental-return components, "not measured" for every company before, now read ADEQUATE and STRONG, and its return-persistence gate passes on four years. `CapitalAllocationRecordTest` pins the oldest-year case.
- **B-124 (P2) the armed risk control never reached the attention list.** `DashboardService.businessAttention` adds FORENSIC_FLAG (HIGH only; MEDIUM and INFO never) and QUALITY_RISK (HIGH_RISK) items from each holding's newest screening row in one bulk query, worded as reasons to look, never to sell. The momentum item is renamed "Price-trend rule reads SELL - check the business before acting" (B-153's class). **Verified live** - and note what it shows today: ABCAPITAL's two items come from the 2026-10-10 row, i.e. the lender false positives B-144 removed; they clear at the next 14:00 screening.
- **B-012 (P2, open since 2026-05-10) FII and DII were a 50/50 split of public holding** - identical on 297 of 297 stocks, so Institutional Interest scored the change in public holding. `NseDataService.parseShareholdingFacts` reads the filing's own `InstitutionsForeign_ContextI` / `InstitutionsDomestic_ContextI` subtotals from the shareholding XBRL the app already downloads for pledge (TCS June-2026: 9.06% / 13.47%); each filed quarter is stored once in the new `shareholding_split` table, the comparison quarter is fetched once if never seen, and a quarter with no filed figure is null rather than a guess. `ShareholdingFactsTest` uses facts verbatim from that filing. The XBRL client buffer is 16 MB (B-054). **Verified:** parser on the live TCS file; the universe-wide effect lands with the next screening (it moves Institutional Interest for every stock - see the scoring-revision note under B-143).

### B-160 / B-161 / B-162 / B-164 / B-165 - the trust instruments  `RESOLVED 2026-10-12`

All found by the 2026-10-11 whole-app review (Tier 3).

- **B-160 (P2) Track Record headlined the best of six cells** (+11.51%, QUANT_DISCOVERY 90d - 65 picks, one window) and coloured "2 of 6 beating noise" green. **Fix:** no cell is singled out; the first tile is **Independent Test Periods** (from the latest recorded walk-forward review at 30 and 90 days, against the 12 the gate needs), "Scored Picks" is relabelled **Scored Rows** with why it is not a sample size, the IC tile is neutral and says it cannot yet be told from luck, and the folded heading carries the period count instead of a green return. `page-accuracy.js` reads `/api/learning/reviews` (DB-only). **Verified:** rendered headless - "3 Â· 1 independent periods", no "Best Excess Return".
- **B-161 (P2) the Friday email advised re-weighting on the IC panel** and ran IC for every source. **Fix:** the copy now says not to change any weight on that table, quotes the recorded independent-period counts (`WeightReviewService.latestIndependentPeriods`) and points to the Â§38.10 gate; the row-count guidance ("fewer than ~20 picks") is replaced; per-dimension IC runs for MULTIBAGGER and QUANT_DISCOVERY only (the deleted SECTOR_REVERSAL and the sub-score-less MACRO_EVENT were 4 of the 8 Kite-backed passes). **Not verified by sending** - the endpoint emails.
- **B-162 (P2) macro readings would join the picks table unsigned from 2026-10-12.** `summarize()` now excludes MACRO_EVENT (picks only); `computeFor` signs mean return and excess by verdict for directional readings and drops their IC; `GET /api/accuracy/macro` serves them as readings. The Overview headline also excludes the deleted SECTOR_REVERSAL (the still-open half of B-122). **Verified:** `/api/accuracy/summary` lists MULTIBAGGER, QUANT_DISCOVERY, SECTOR_REVERSAL only; `/api/accuracy/macro` is empty until Monday's 15:22 pass.
- **B-164 (P3) the TWR caveat asserted "reads slightly low".** `PerformanceMath.TwrResult` carries the cost sold on uncorrected days and the average value; the caveat now states the size and says the direction is unknown. **Verified live:** "About Rs 134,063 of cost was sold on those days; if those sales were 10% above or below cost, the return would be off by about 5.2 percentage points in either direction."
- **B-165 (P3) two reviews minutes apart satisfied "two consecutive reviews".** `WeightReviewService.loadPriors` counts a prior only if at least one horizon (in days) separates it from the next; a closer one is a re-run of the same evidence and is skipped. Adoption stays permanently off.

### B-143 / B-145 / B-146 - scoring inputs and the forensic cap  `RESOLVED 2026-10-11`

All found by the 2026-10-11 whole-app review (Tier 1). One scoring revision (`MULTIBAGGER_CODE_REVISION` 2 -> 3) covers these and B-144, so the stored `scoring_version` splits cleanly at the 14:00 run of the next trading day - merging two different engines is not recoverable, splitting two identical ones is (Gotcha 88).

- **B-143 (P1) Financial Quality's "cash conversion" could not fail.** It was (profit + depreciation) / profit, which is >= 1 whenever profit is positive (min 1.0006 over 263 rows), so the accounting-quality trigger was unreachable and 112 stocks printed "Strong cash conversion", 14 with a real CFO/PAT below 0.5. **Fix:** `analyzeFinancialQuality` reads the real operating cash flow from the latest annual filing; an unmeasured input now leaves the score and the other 80 points are rescaled (the old fill-in scored a neutral 10, which ranked "no data" below every measured row). The single-year weak-cash flag is reworded so it is NOT one of `classifyQuality`'s critical triggers: one year of CFO is noisy and arming it would cap 18 more non-lenders, 8 of them candidates, on an unvalidated measure - the armed version stays the three-year forensic check. **Live (computed, not saved):** GRASIM real CFO/PAT -1.73 (was "strong"), FQ 87 -> 70, composite 33 -> 28; APARINDS 0.99, FQ 82 -> 77, 89 -> 83; TCS 1.05.
- **B-145 (P1) the DCF compared ten-year implied growth with one quarter's YoY change** (272 of 272 rows). Now the profit CAGR over >= 4 years of annual accounts (`AnalystTargetPlausibility.growthRecord`, B-113's benchmark); thinner history is INSUFFICIENT_DATA, so the valuation dimension falls back to its P/E half. PEG uses the same growth. **Live:** CENTUM (benchmark was +2,257%) UNDERVALUED -> INSUFFICIENT_DATA, 91 -> 86; GLENMARK (+928%) UNDERVALUED -> EXPENSIVE, 74 -> 64; TCS UNDERVALUED -> FAIRLY_VALUED. The universe-wide verdict mix is not reported: it needs a screening run, which is a write.
- **B-146 (P3) documents said a HIGH forensic flag caps at 54; the code deducts 5.** **Decision:** the code is right and the documents were wrong. SPEC Â§32.4's table and `ForensicScreenService` agree (HIGH = -5; only an auditor problem forces the cap), and turning a deduction into a cap would move 16 more stocks (3 of them candidates) on thin evidence in one step (Gotcha 27). Corrected SPEC Â§32.6, CLAUDE.md Gotcha 86 and 102. The 16 HIGH-flag rows above 54 stay: each already shows AVOID on every timing surface. If a hard cap is wanted it is a deliberate, separate decision with its own SPEC change.

### B-151 / B-152 / B-153 / B-154 / B-155 - holdings emails and macro cells  `RESOLVED 2026-10-11`

All found by the 2026-10-11 whole-app review (Tier 2 and 3). B-154 was reported twice (also as B-163).

- **B-151 (P2) both 15:18 emails printed the raw momentum signal.** `HoldingsReportService` read `recommendation` in 35 places and never went through `SignalReconciliation`, so PETRONET and LGEINDIA read "BUY MORE" in the email beside HOLD on the dashboard. **Fix:** `withReconciledSignals` attaches `displaySignal` (transient fields only - not the full view decorator, which also rewrites sector) on the send paths and the preview path, and every read goes through `signalOf(h)`. `holdings.recommendation` is untouched (Gotcha 69). **Verified:** the live preview now carries the reconciled list ("ACCUMULATE 14", was 15). **Not changed, on purpose:** the reviewer also suggested HOLD_OFF + BUY -> HOLD; `SignalReconciliationTest` pins the opposite ("a caution is not a disqualification"), a deliberate earlier decision, and that was a suggestion rather than a defect. NITINSPIN-type rows therefore still print BUY beside "Hold off" in the table.
- **B-152 (P3) tax summary counted an unknown horizon as long-term.** A third bucket: "CHECK THE HOLDING PERIOD on N winner(s) - no purchase lots on record, so the tax rate cannot be stated". **Verified live:** VMM left the "12.5%" line and appears alone in the new step.
- **B-153 (P2) DEEP_LOSS / broke-support alerts told the investor to exit from a price rule.** Wording now a review prompt: "Deep loss with a falling trend - re-read your thesis ... sees only the price and its trend, not the business, so a fall on its own is a reason to look, never a reason to sell"; "Broke below support - Review the Position". SPEC Â§19's bar on instructions to transact; the core retitle was already right and is now the default for everyone.
- **B-154 (P2) macro NOT_EXPOSED on an empty window.** `MacroExposureRead.Input` gains `newsReadOn`; an empty window with the news last read before the window opened (or never) is `NOT_MEASURED` ("the news was last read on ..., so an empty window says nothing"), never the all-clear (Gotcha 121). The portfolio note and window note say the feed is unread. `MacroExposureReadTest` pins stale, never-read, fresh and fresh-with-untouched-events. **Verified live:** `/api/macro/exposure/portfolio` no longer reports NOT_EXPOSED for any of 27 holdings and says the feed is unread. It will read NOT_EXPOSED again after the next "Read the news now" - nothing schedules that, so see the daily-news improvement.
- **B-155 (P3) holdings-actions preview.** CLAUDE.md corrected (it is not DB-only: ~74 live NSE calls, ~160 s). A per-report lock makes a concurrent request wait and share the result. **Verified:** two overlapping requests produced one build; the first version stored the result outside the lock, so the waiter rebuilt once - the cache write is now inside it.

### B-150 - Holdings buy-timing and core tiering read a six-month-old one-off BSE row ahead of today's NSE row  `[P1]`  `RESOLVED 2026-10-11`

**Found by** the whole-app review (Tier 2). Both resolvers took the first exchange spelling with *any* screening history. Seven BSE holdings had a single 2026-04-18 row under the BSE prefix, so it beat the daily NSE rows: ABCAPITAL read ACCUMULATE from a 53, WAAREEENER HOLD_OFF from 56, PETRONET AVOID from 35, LGEINDIA AVOID from 41. Gotcha 107's class: "first hit wins" is right for finding a row and wrong for picking one when spellings hold rows of different ages. Nothing showed the row's age.

**Blast radius:** "Good time to buy more?", the reconciled Signal and the core tier on 8 holdings. Flattered 2, discarded 2.

**Fix:** `SymbolVariants.newestAcrossSpellings` - the newest row across every spelling, an exact spelling winning only a tie (never a blend); used by `HoldingsBuyTimingService` and `CoreClassificationService`. `HoldingBuyTiming` gains `qualityDate`, and the portfolio cell prints "Scored from NSE:X, screened <date>" or "Quality scored <date>" when the reading is over a week old. `SymbolVariantsNewestTest` pins stale-beats-nothing, tie order and no-history.

**Verification (live `/api/trading/holdings/buy-timing`):** PETRONET AVOID -> **BUY_NOW** (75, NSE 2026-10-10), LGEINDIA AVOID -> **BUY_NOW** (66), WAAREEENER HOLD_OFF -> **AVOID** (42), ABCAPITAL ACCUMULATE -> AVOID (54, the pre-B-144 stored row; it will move with the next screening), HDFCBANK/TMPV now quote 37/26. All carry `qualityDate`. **Not verified live:** core tiering - the snapshot is only written by the 10:30 job and a manual classify writes a Sunday-dated row, so the 11 UNCLASSIFIED still show until Monday's run. Two oldest-row cases remain by design: VMM's only row is 2026-04-18 (it is not in the screening universe) and GULPOLY's newest is 2026-09-08; both now say so.

### B-144 - Lenders were scored on cash conversion and interest coverage, which measure lending, not distress  `[P1]`  `RESOLVED 2026-10-11`  (also closes B-140)

**Found by** the 2026-10-11 whole-app review. B-092 gave the compounding lens a lender exemption; four places never got it: the forensic three-year `CASH_CONVERSION` check (fired on all 17 NBFCs with the history), the capital-efficiency cash term (-2), the capital-efficiency red flag text ("accounting-quality watch" beside a lender's growing loan book) and `scoreLeverage` (interest coverage <= 1.5 = "danger zone" = forced HIGH_RISK, though interest is a lender's cost of goods).

**Blast radius:** about -7 points and AVOID on every buy-timing surface for ~18 lenders, and a 54 cap on ABCAPITAL, LICHSGFIN and IRFC. Discards.

**Fix:** one lender test, `NseDataService.isLenderIndustry`, shared by capital efficiency, the capex cycle, financial quality and the forensic screen. For a lender, `analyzeFinancialQuality(symbol, industry)` drops the interest and cash sub-scores (45 of 100 points) and rescales the other three, the not-applicable rule (Gotcha 68) rather than a neutral fill-in; `ForensicScreenService.screen(..., lender)` skips the cash check and reports it under a new `notApplicable` list, not `notMeasured`; capital efficiency marks cash conversion `NA_FINANCIAL`, keeps the figure and adds no strength or red flag. The five callers pass the industry. B-140: IRFC was filed `Infrastructure` in the hand sector map while NSE files it under Financial Services - now `Finance`, so it reaches every exemption. New `POST /api/multibagger/evaluate?symbol=` computes a full score without writing a row (Gotcha 50), which is how this was verified.

**Verification (live, computed without persisting):** ABCAPITAL 54 -> **69** (HIGH_RISK -> DECENT), LICHSGFIN 54 -> **72** (-> HIGH_QUALITY), IRFC 38 -> **49** (-> HIGH_QUALITY, no flags, capex NA_FINANCIAL), non-lender control PETRONET 75 -> 76. `GET /api/fundamentals/forensics/NSE:ABCAPITAL` returns no flags and lists the check under `notApplicable`. Tests: `ForensicScreenTest` (a lender's negative CFO is not flagged, other checks still run, one lender test). The 22 non-lenders that still carry the flag (APARINDS, KRBL, BHEL, ...) are genuine reads of this check, whose input is B-143's concern. **Not yet visible on screens**: stored rows update at the next 14:00 screening.

### B-138 - The sector lens put tied stocks at the bottom of their tie, the opposite of what SPEC §54.4 said  `[P2]`  `RESOLVED 2026-10-11`

**Found by** the independent SME review of SPEC §54, the same day it shipped. `SectorStanding.quartile` counted only peers
*strictly worse*, so a tied group landed at the bottom of its tie, while the Javadoc and SPEC §54.4 said ties share the better
quartile - and `SectorStandingTest.tiesShareTheBetterQuartile` used a case (`{1..7,9,9,9}`, v=9) that returns TOP under either
rule, so it could not tell them apart. Live: TCS and six other debt-free IT companies read "upper middle" on debt; HDFCBANK read
"Earnings steadiness 60 against a median of 60 - lower middle".

**Blast radius:** the sector-standing verdict on every surface; it understated. Zero points to any score.

**Fix:** mid-rank position - peers strictly worse plus half the *other* tied peers, over n-1 ([SectorStanding.java](src/main/java/com/example/trading/multibagger/SectorStanding.java) `quartile`).
The literal "better quartile" rule was rejected as well: 12 of 40 capital-goods companies tie at the steadiness floor of 0 and it
would lift them out of the bottom quarter. SPEC §54.4 rewritten to the rule actually used. The test was replaced by two that
disagree under the two rules: the live IT debt distribution (debt-free reads TOP) and a 12-way tie at a floor (stays BOTTOM).

**Verification:** `/api/dashboard/sector-standing?symbol=NSE:TCS` now reads debt TOP_QUARTILE; HDFCBANK and ICICIBANK read
ABOVE_PEERS 3/3. An independent Python recomputation of all 300 rows under the new rule: 0 mismatches.

### B-139 - ENERGY ranked power utilities against oil and gas, so the verdict mostly reflected sub-industry  `[P2]`  `RESOLVED 2026-10-11`

**Found by** the same review. `SectorMapping` folds Power, Oil & Gas and Utilities into ENERGY (24). Power read 1 ABOVE / 5 BELOW,
oil and gas 5 ABOVE / 1 BELOW: median debt-to-equity 1.47 against 0.45, so a regulated utility's normal leverage read as "weaker
than most of its sector", while the same capital intensity gave 5 of 12 power names the top quarter on cash conversion.

**Fix:** `SectorStanding.peerGroup` splits ENERGY into POWER and OIL_GAS by the screening row's industry, inside the lens only -
`SectorMapping` is untouched because allocation drift reads it. Pinned by `SectorStandingTest.energyIsSplit`.

**Verification:** live, NTPC reads 3/5 and POWERGRID 4/5 "among its power peers"; RELIANCE and PETRONET read 3/5 among
"oil and gas peers". 0 mismatches in the independent recomputation.

### B-141 - The sector-standing cache could miss a same-day re-screen  `[P3]`  `RESOLVED 2026-10-11`

**Found by** the same review, from the code. The cache keyed on (screening date, row count), but `persistScores` upserts by
delete-then-save, which keeps the count; and `fromRun` returned the cached snapshot even when handed fresher rows, so the screener
could show a new ROCE beside a standing computed from the old one.

**Fix:** `latest()` keys on date + count + `MAX(id)` (`MultibaggerScoreRepository.findMaxIdByScreeningDate`), which a
delete-then-save moves; `fromRun` always rebuilds from the rows it is given (milliseconds for ~300).

**Verification:** reasoned, not triggered - reproducing it needs a re-screen, a write. Covered by the rebuild-always path.

### B-128 - An AMC name containing brackets was read as a category, silently mis-filing 18% of the AMFI feed  `[P2]`  `RESOLVED 2026-09-20`

**Symptom.** On the first run of the new AMFI parser (SPEC §52) over the live 1.5 MB file, 13
category headers came back `UNCLASSIFIED` — and the largest of them, accounting for **2,535 scheme
rows (18% of the file)**, was `IL&FS Mutual Fund (IDF)`. Nothing threw, no line failed to parse, and
the total row count was exactly right at 14,375.

**Root cause.** `AmfiNavParser.looksLikeCategoryHeader()` identified a category block by testing for
a parenthesis on any semicolon-free line. AMFI's category headers do carry one
(`Open Ended Schemes(Equity Scheme - Mid Cap Fund)`), but so does that AMC's *name*. The line was
therefore taken as a new category, resolved to `UNCLASSIFIED`, and **every scheme printed beneath it
inherited a category that does not exist** until the next real header reset it.

**Blast radius.** Category is the peer group. A mis-filed scheme leaves its true category's
cross-section and lands in a bucket with no benchmark and no peers, so its percentile, its category
standing and its category's own median are all computed over the wrong population — while every
screen renders normally. It would also have understated the screenable universe and inflated the
"unclassified headers" figure that the coverage endpoint publishes as a measure of the app's own
gaps.

**Fix.** [AmfiNavParser.java](src/main/java/com/example/trading/funds/amfi/AmfiNavParser.java) — a
category header must now *begin* with a known structure word (`Open Ended`, `Close Ended`,
`Interval`). A semicolon-free line that carries a category separator but no structure word is still
treated as an AMC name **and reported** in `ambiguousHeadings`, so that if AMFI ever introduces a
fourth structure the mis-read is visible rather than silently re-categorising the rows beneath it.

**Verification.** Re-run over the same live file: unclassified headers **13 → 1** (a genuinely new
`Silver ETF` category, since given a rule), ambiguous headings 0, category headers 105 → 104 (the
AMC no longer counted as one), screenable universe unchanged at 571. Pinned by
`AmfiNavParserTest.amcNameContainingBracketsIsNotACategory`.

**Lesson.** B-113's rule, applied to its own author: **run a new rule over real rows and look at the
distribution before shipping it.** An invented test case would have used a tidy AMC name, and every
one of them passed. What exposed this was counting rows per category on the real file — the same
instrument that found Institutional Interest constant at 40 and monthly RSI constant at 50.

---

### B-129 - A fresh install reported the investor's own mutual funds as unmatched, for a full day  `[P2]`  `RESOLVED 2026-09-20`

**Symptom.** First live run of the two fund syncs in their natural order: the AMFI pull wrote 571
schemes, then the broker sync fetched **6 real holdings and resolved none of them** —
`"6 holding(s) could not be matched to an AMFI scheme by ISIN"`. Running the AMFI pull a second time
wrote 577 schemes and the next broker sync resolved all 6.

**Root cause.** An ordering flaw in the new code, not in the data. `MutualFundNavSyncService`
deliberately persists only the screenable universe **plus every scheme the investor owns** — the
second clause exists so the module is not blind to a Regular plan or a debt fund it would otherwise
never store. But that clause reads `mf_holding`, which on a fresh install is empty, so the schemes
behind the investor's own funds were never written; the broker sync then resolved against a table
that could not contain them.

**Blast radius.** Six holdings rendering as unresolved reads on screen as *"AMFI has no record of the
funds you hold"* — a false statement about the data, caused entirely by which pass ran first, and
self-correcting only after the next day's 12:30 job. Worse than a visible error because it is a
plausible-looking finding: AMFI genuinely does omit some schemes, so nobody would question it.

**Fix.** `MutualFundHoldingsService.resolveUnmatched()` retries resolution for active holdings with
no scheme code, and `MutualFundNavSyncService.persist()` calls it immediately after saving schemes.
A scheme persisted in this pass now rescues its holding in the same pass. Idempotent, and it never
un-resolves anything.

**Verification.** Live: 6 of 6 unresolved after the first pair of runs, **0 of 6** after the loop was
closed; scheme count 571 → 577. Re-running the pull is a no-op.

**Lesson.** When a feature has two writers that read each other's output, check the **first** run and
not the steady state. Both passes were individually correct and their combination was not, which no
unit test of either would have caught.

---

### B-135 - Postgres was still enforcing an older version of a Java enum, so the whole NAV pull failed and rolled back 1,509 scheme writes  `[P1]`  `RESOLVED 2026-09-20`

**Symptom.** The first `POST /api/mf/nav/refresh` after the universe was widened to debt and hybrid
(SPEC §52.15) returned a bare **500**. The log carried
`ERROR: new row for relation "mf_scheme" violates check constraint "mf_scheme_category_check"`,
followed by `current transaction is aborted, commands ignored until end of transaction block` - so
the `mf_sync_run` row that records the failure could not be written either. Nothing was persisted:
not the 624 new schemes, not the NAV points, not the record of the attempt.

**Root cause.** When Hibernate creates a table for an `@Enumerated(STRING)` column it also writes a
`CHECK` constraint enumerating the enum members **that existed on the day the table was created**.
`ddl-auto=update` adds columns, and that is all it reliably does: it never alters an existing
column's type (B-116), never relaxes a NOT NULL (B-026), never reliably adds a declared column
(Gotcha 74) - and it never rewrites one of these. `SebiCategory` gained eighteen debt and seven
hybrid members; the database was still refusing anything outside the equity-only list it had
memorised months earlier.

Nothing in the application was wrong. The parser resolved every header, the predicate kept the right
rows, the entity carried the right values. The table simply remembered an older version of the enum.

**Blast radius.** Total for the feature and silent for the rest of the app. The 12:30 scheduled pull
catches its exception and carries on, so this would have presented exactly as B-116 did: a freshness
stamp that stops moving while every job reports success and no alert fires. Worse than B-116 in one
respect - that failure was a single third-party string outgrowing a column, so it began on the day a
particular row appeared; this one begins the moment an enum gains a member, which is a routine code
change nobody would connect to a database error days later.

**Why a `saveAll` made it total.** `MutualFundNavSyncService.persist` ends with one
`schemeRepository.saveAll(...)`, so a single rejected row discards the whole batch - B-128's lesson,
which had been learned on the IPO capture and not carried here. The constraint fix removes the
trigger; the batch-save shape remains and is worth revisiting if a second row-level rejection ever
appears on this path.

**Fix.** `SchemaMigrationRunner.dropStaleEnumCheckConstraints()` drops the check constraint on each
enum column of `mf_scheme` and `mf_holding` at boot. Three details carry weight:

1. **Dropped, not rewritten.** Rewriting means regenerating the value list on every enum change and
   getting it right each time, and a stale hand-written constraint fails in exactly the same silent
   way. The enum is already enforced in Java on the way in, so the database copy adds nothing but a
   second thing to keep in step (Gotcha 85).
2. **The constraint name is read from `pg_constraint`, never guessed.** Hibernate's naming has
   changed across versions, and a guessed name that does not match fails *silently* - leaving the
   real constraint in place and the symptom unchanged, which is the worst outcome a fix can have.
3. **Idempotent and non-fatal.** The table may not exist on a first boot. Logged at WARN rather than
   DEBUG, because the downstream symptom is a whole feature writing nothing (B-054's rule).

**Verification.** Restarted and confirmed six constraints dropped by name in the boot log
(`mf_scheme_category_check`, `_asset_class_check`, `_structure_check`, `_plan_check`,
`_nav_option_check`, `mf_holding_scheme_resolved_from_check`). The next pull returned
`succeeded: true`, 14,375 rows parsed, **1,509 schemes written, zero unclassified headers**, and
`schemesPersisted` moved 1,031 → 1,616 while **`screenableSchemes` stayed at 637** - the safety
property §52.15 rests on.

**The general rule, now Gotcha 74's fourth face:** *adding a value to a persisted enum is a schema
change.* Any `@Enumerated(STRING)` column whose enum can grow needs its check constraint dropped
once, or the first write carrying the new value fails at the database and takes its whole batch
with it.

### B-134 - A two-fund gap from chance was published as a verdict on whether fund managers have skill  `[P2]`  `RESOLVED 2026-09-20`

**Symptom.** The first live run of the new fund-persistence measurement (SPEC §52.13) reported
`REVERSAL` - *"past winners did worse than chance"* - across the whole equity universe. The figure
behind it: **8 of 40** top-quartile funds held their place, 20% against a 25% null.

**Root cause.** The verdict bands were fixed percentage-point margins (15 for a clear result, 5 for a
weak one) chosen before any data existed. With 40 funds in the top quarter **one fund is worth 2.5
percentage points**, so the 5-point band is two funds wide, and 20% vs 25% - a difference of two
funds - landed exactly on the REVERSAL boundary. The arithmetic was correct throughout and no
mechanism reported anything wrong.

**Blast radius.** This is the one screen built to tell the investor that ranking funds on past
return does not work. Publishing a *directional* claim - that past winners systematically become
losers - off two funds would have been the same over-claiming, pointed the other way, on the page
whose entire purpose is restraint. Fourth instance in this module of a figure that is structurally
wrong while every status code says success (B-130, B-131, B-113's family).

**Fix.** The band floor is now `max(fixed threshold, 3 × one fund's worth)`, and both the resolution
(2.5 points) and the effective floor (7.5) are published beside the verdict rather than buried. The
live reading became `NO_BETTER_THAN_CHANCE`, which is the honest answer. Gotcha 88's fourth rule -
*a collapse threshold belongs to a scale* - applied to a percentage whose scale is set by the size of
the top quarter.

**Two more of the same shape, found in the same pass and fixed with it.**

1. **Per-category percentages over 3-7 funds.** Every category's top quarter holds three to seven
   funds, so one fund moving swings its share by 14 to 33 points - and the table read *"Large & Mid
   Cap 50%, Large Cap 0%"* as though that were a finding about managers rather than four coin flips.
   `MIN_TOP_QUARTILE_FOR_SHARE = 8`; counts are kept ("1 of 7"), the percentage is withheld. **No
   category on this archive clears the floor**, which is itself the finding.
2. **A tracker comparison over eight funds.** Multi Cap read *8 of 8 = 100% beat the index* - one
   fund per 12.5 points, with five more funds in the category having wound up. `MIN_ACTIVE_FOR_SHARE
   = 10` withholds it.

**And a caveat that described rules that were not in force.** The prose naming the bands quoted the
fixed constants (40% and 30%) while the resolution guard had widened the weak band to 32.5%. It is
now derived from the floor actually applied - B-117's shape in prose, and Gotcha 126(l) exactly: a
caveat describing a different system from the one running is worse than no caveat.

**Verification.** Live re-run against the real archive: verdict `NO_BETTER_THAN_CHANCE`,
`onePerFundPp` 2.5, `bandFloorPp` 7.5, per-category shares null with counts intact, Multi Cap
percentage withheld with its reason. Pinned by `FundPersistenceTest.theBandIsCoarserThanTheData`,
built verbatim from the live figures.

**Lesson.** B-113 said to run a new verdict over real rows and look at the spread before shipping.
This is the second time that rule has caught its own author, and the spread is what exposed it: the
per-category column read 0%, 14%, 20%, 25%, 25%, 50% over top quarters of three to seven funds. **A
threshold chosen before the data exists must be re-checked against the data's resolution once it
does.**

---

### B-133 - The drift heading read a field that does not exist, so it printed "On target" on a portfolio where every bucket was breaching  `[P1]`  `RESOLVED 2026-09-20`

**Symptom.** *"Are you still following your plan?"* on My Portfolio carried a green **On target**
summary while all nine allocation buckets underneath it read `OVER_TOLERANCE`.

**Root cause.** The heading filtered on `b.status === 'OVER_TOLERANCE'`. A drift bucket has no
`status` field - it is `alertLevel` - so the filter matched nothing on every portfolio that has ever
existed, and the ternary fell through to "On target" with `type: 'success'`. There is no build step
for `static/js/**`, so an undefined property is not an error; it is simply `undefined !== '...'`.

**Blast radius.** Every section on every screen folds by default since SPEC §27.15, which makes the
heading **the only thing the reader sees** until they open it. A summary that cannot disagree with
itself is worse there than no summary at all: it does not merely fail to warn, it actively reassures.
Same family as B-117 (a summary distinguishing fewer states than the rows beneath it) and B-098 (a
count rendered beside a list must be derived from that list).

**Fix.** [page-holdings.js](src/main/resources/static/js/page-holdings.js) computes `offTarget` once
from `alertLevel` and both the text and the tone read that one value, so they cannot disagree. The
section text also now says in words when the targets were **seeded rather than chosen**, so a breach
against weights nobody set reads as "this comparison has not been set up" rather than as a fault in
the portfolio (B-121's rule, on the screen rather than on the attention list).

**Verification.** Live render of `holdings.html#analysis` against the real book: the heading reads
**"9 off target"** in amber where it read "On target" in green before.

---

### B-132 - The combined asset-class weights were computed, put on the wire and never drawn  `[P1]`  `RESOLVED 2026-09-20`

**Symptom.** `GET /api/portfolio/drift` returned four `ASSET_CLASS` buckets - EQUITY_FUND 61.9%,
EQUITY_DIRECT 25.6%, HYBRID_FUND 10.7%, CASH 1.8% - and no screen in the app drew any of them. The
investor's portfolio page continued to present **₹2.60 L of directly-held shares as "your
portfolio"** when total wealth was ₹10.16 L.

**Root cause.** `AllocationService.computeDrift()` appends `BUCKET_ASSET_CLASS` alongside the sector,
size and stock buckets, and `page-holdings.js` ended its drift renderer with
`return el('div', {}, coverage, group('SECTOR'), group('MARKET_CAP'));`. A third bucket type was
added to the payload and the renderer was never told. **Second instance of B-099** - a shared payload
needs a renderer that draws all of it - and this time the un-drawn half was the headline finding of
the whole mutual-fund module.

Two smaller faults sat underneath it. `group()` chose its heading with a two-way ternary
(`type === 'SECTOR' ? 'By sector' : 'By company size'`), so a third type would have been labelled
"By company size" (B-098's shape). And `DriftResponse` carried the asset-class *percentages* without
`combinedTotalValue`, `fundValue`, `cashMeasured` or `unclassifiedFundWeightPercent`, so a fund whose
asset class could not be resolved would have **vanished from the buckets with nothing to explain the
shortfall** - the percentages silently failing to sum to 100 and reading as a smaller portfolio
(B-054, B-096).

**Blast radius.** Not a cosmetic gap. Every other percentage on that screen - the sector mix, HHI,
the single-stock limits, the drift rows - is denominated in the **equity book**, deliberately and
permanently (§52.5: a 16% position is a 16% bet on one business whatever share of combined wealth it
is, and rescaling it would delete a working risk control by arithmetic). Without the asset-class
block on screen, the reader has no way to know that, and every one of those figures reads as a share
of everything they own. That is a figure quoted on a scale it was not measured on - B-047's family -
across a whole screen rather than in one cell.

**Fix.** `DriftResponse` gained the five combined-wealth fields.
[page-holdings.js](src/main/resources/static/js/page-holdings.js) gained `assetClassPanel()` and a
new **"What your money is actually in"** section, placed *above* the sector mix and the concentration
score: a reader who meets those first has already been told a number is "your portfolio". The panel
names **both totals in rupees** in a box beneath it, because two denominators on one screen are safe
only when each one is named; it says in words that a fund's weight is never squared into the
concentration score and that look-through overlap is **not measured** rather than zero; and it draws
an unresolved fund as a named warning rather than letting it leave the total quietly. The sector and
concentration headings were reworded from *money* to *shares* for the same reason.

**Verification.** Live render of `holdings.html#analysis`: the section draws ₹10.16 L across four
rows, and the box beneath names ₹10.16 L and ₹2.60 L as the two denominators. `funds.html` renders
the per-fund record from the same data (§52.12).

**Lesson, and it is not "remember the other screen".** The endpoint work and the rendering work were
two commits, and between them the app *held* the finding and could not *show* it. When a payload
grows a new kind of row, the renderer that consumes it needs a case for it in the same change -
otherwise the feature is complete by every test and invisible to the only person it was built for.

---

### B-131 - An income-distribution series was measured against Growth peers, understating a fund the investor owns  `[P2]`  `RESOLVED 2026-09-20`

**Symptom.** The first live run of the fund lens over the investor's real book produced a full
rolling record and a category percentile for **Motilal Oswal ELSS Tax Saver Fund Direct - IDCW
Payout**: behind its category in 47 of 66 rolling 36-month windows, median excess **-2.34
percentage points**, `BEHIND_BENCHMARK`. Every peer in that comparison was a Direct-**Growth**
series. Nothing threw, no figure was out of range, and the verdict was confidently wrong.

**Root cause.** Under the Income Distribution cum Capital Withdrawal option the fund pays money out
and **its net asset value drops by the amount paid**. An IDCW series therefore records the
investor's return *after* every distribution ever made, while a Growth series records it before.
The two compound rates are different quantities that look identical on screen. SPEC §52.4 and
Gotcha 139(b) both state the rule - *measure Growth only; IDCW is NOT_MEASURED, never a low
reading* - and the Stage 2 measurement simply never enforced it, because the screenable universe is
Direct-Growth by construction and it did not occur to me that an **owned** scheme need not be.

**Blast radius.** The bias has a direction: an IDCW series always reads **worse**. So the failure
mode is a fund the investor holds being reported as a laggard when it is not - and the reader has no
way to see that the comparison was invalid, because the arithmetic is flawless and the peer count,
the window count and the median are all real. Same family as B-047 (a quarter filed as a year),
B-060 (an RSI whose window could not reach its period), B-113 (two years against ten) and B-120 (a
per-share delta summed as money).

**Fix.** New [SeriesComparability](src/main/java/com/example/trading/funds/SeriesComparability.java),
checked **before** anything is measured rather than corrected afterwards. A non-Growth series yields
`NOT_COMPARABLE` with a reason that names the units problem and points at the Growth series of the
same scheme as the thing that would be measurable. An **unresolved** option is refused on the same
grounds: "probably Growth" is the assumption that produces a confident wrong number (Gotcha 68).

**Verification.** Live re-run: the ELSS holding reads `NOT_COMPARABLE` / `NOT_MEASURED` carrying its
reason, and the five Growth holdings are unaffected. Pinned by `SeriesComparabilityTest`, including
a case asserting the refusal text never itself reads as a judgement on the fund.

**Two more defects found in the same run, both fixed with it.**

1. **A blank plan in the scheme master made a Direct-Growth fund unmeasurable.** The daily file
   leaves Plan and Option **empty** for *Motilal Oswal Midcap Fund* and its scheme name carries no
   plan words either, so the master stored `UNSPECIFIED` - and after the guard above, that reads as
   "cannot confirm this is comparable". The historical feed names it in full:
   `Motilal Oswal Midcap Fund-Direct Plan-Growth Option`. The backfill now **fills a blank plan or
   option and may never overwrite a resolved one** - a share class is an immutable property of the
   scheme, so filling a blank is safe in a way that overwriting a category would not be. After one
   forced month the fund reads `GROWTH` / `DIRECT_PLAN` / `AHEAD_OF_BENCHMARK` / `UPPER_HALF`.

2. **The coverage line counted four states as two.** `holdingsMeasured` tested only for
   `NOT_MEASURED`, so it reported **3 of 6 holdings measured** when exactly **one** carried a
   verdict - the two `NOT_COMPARABLE` rows were swept in with the real one. That is B-117's shape
   exactly: *a summary over the same rows must distinguish the same number of states the renderer
   does.* The line now reports measured / not comparable / not measured / unresolved separately and
   says which of them are gaps in this app.

**Lesson.** The screenable universe is Direct-Growth **by construction**, so every invented test
case was a Growth series and every one of them passed. What the investor actually owns is not
constrained that way. **When a rule holds by construction over the set you built, check whether it
holds over the set you were given** - this is the third time in one session that running the thing
over the real book found what reading it could not (B-128, B-130, this).

---

### B-130 - AMFI serves the same eight fields in two different column orders, and the month-end backfill read one as the other  `[P2]`  `RESOLVED 2026-09-20`

**Symptom.** The first run of the new month-end backfill (SPEC §52.7) over six months of the live
archive reported **6 months fetched, 0 failed, 0 not published**, and ~1,900 equity schemes counted
per month. It wrote **four NAV points per month**, where ~275 were due. Nothing threw, no line failed
to parse, no status code was wrong, and `schemesDiscovered` read 0.

**Root cause.** AMFI publishes the daily file and the historical report in **different column
orders**, with the same field count:

```
daily NAVAll.txt   Scheme Code;ISIN Growth;ISIN Reinvest;Scheme Name;Plan;Option;NAV;Date
history endpoint   Scheme Code;NAV Name;Plan;Option;ISIN Growth;ISIN Reinvest;NAV;Date
```

`AmfiNavParser` read fixed positions, written against the daily file. Applied to a historical row it
takes the scheme code, the NAV and the date from the right places — the first and last two fields
agree — and the scheme name, both ISINs, the plan and the option **all from the wrong ones**. So
every row still parsed, and `isScreenable()` (which requires Direct plan and Growth option) returned
false for essentially the entire file, because it was reading ISINs as plan names.

**Blast radius.** Everything §52.8 measures rests on this series. A rolling record, a category
median, a percentile and a Direct-versus-Regular commission would all have been computed over a
series containing four arbitrary schemes per month — or, worse, the module would have reported
`NOT_MEASURED` for every fund indefinitely while the backfill kept announcing success, which is the
shape that let Institutional Interest sit constant at 40 for three months (bug #9) and Insider Pulse
run on no stock at all (B-074). The one thing that could not happen is a visibly wrong number.

**Fix.** New [AmfiColumnLayout](src/main/java/com/example/trading/funds/amfi/AmfiColumnLayout.java)
reads field positions from the file's own `Scheme Code;...` header line, by column **name** rather
than by position — which also survives AMFI reordering again or inserting a column. A file with no
header falls back to the daily order and **reports its layout as assumed**, and the backfill logs a
WARN and marks the month, so an assumption can never be mistaken for a fact (Gotcha 100's rule).
`ParseResult` now carries the layout it used. The two ISIN columns are told apart by testing
`REINVEST` before `GROWTH`, because `"ISIN Div Payout/ISIN Growth"` contains both words.

**Verification.** Same three months re-run with `force=true`: **4 NAV points per month → 275, 277,
278**, and `schemesDiscovered` 0 → **51** (funds present in the April-2018 archive and absent from
today's file — the survivorship evidence §52.9 is made of). 275 matches an independent count of
Direct-Growth equity schemes in that month, taken with `awk` straight off the raw file. Pinned by
four cases in `AmfiNavParserTest`, including one row verbatim from the 31-Aug-2026 historical file.

**Lesson.** Two lessons, and the second is the transferable one. **A field count is not a format** —
eight fields matched, so nothing validated as wrong. And **the tell was a number being too small,
not an error**: this is B-113's rule (run a new verdict over real rows and look at the figure before
believing it) catching a defect that every status code, every exception handler and every invented
test case had passed. Had the wrong number happened to be plausible — 200 instead of 4 — it would
have shipped. Sibling of B-047 (a quarter filed as a year), B-060 (an RSI whose window could not
reach its period) and B-120 (a per-share delta summed as money): a figure that is structurally wrong
while every mechanism reports success.

---

### B-127 - A target the share price had already passed kept dragging the median down  `[P2]`  `RESOLVED 2026-09-18`

**Symptom.** The Analysts column reported CPPLUS at **minus 4.6%** "upside" to a median target of
Rs 3,650 while the ledger's own stored price was Rs 3,825 - a median sitting *below* the price it
is measured against, which is not an upside at all. Found by the investor reading the column.

**Root cause.** `AnalystTargetOutcomeService` sets a target's `direction` from
`targetPrice >= priceAtCall` and retires it as REACHED only when the price moves **that** way. A
target published at or just below the price of the day is therefore filed as a DOWNWARD call, and
if the price then runs UP past it the call can never resolve: not reached (the price went the
other way), not missed until its horizon expires up to a year later. It stays in the live set the
whole time, and `AnalystTargetViewService.coverage()` averaged it into the median.

CPPLUS is the clean case - ICICI Securities published Rs 3,100 when the stock was Rs 3,126, the
stock is now Rs 3,825, and that stale level pulled the median from Rs 4,200 down to Rs 3,650.

**Measured across the live book before the fix: 43 of 459 running targets, every one overtaken.**
By rating: 18 SELL, 21 HOLD, 4 BUY. Two of the four BUYs are the junk rows in B-128.

**Blast radius.** The median target and the implied-upside figure everywhere the ledger is read -
the portfolio and the stock page, and from SPEC 49.15 the same day, the screener, the watchlist,
discovery and the Overview. Never a score: SPEC 49 contributes zero points to anything.

**Fix.** `coverage()` establishes the stored price first, then partitions the live set: a target
at or below that price leaves the median, the range and the upside, and is counted in a new
`overtakenTargets`. Two things it deliberately does **not** do. It does not drop the **firm** - a
house whose target the price has overtaken is still covering the stock, and reporting it as
uncovered would be a worse error than the one being fixed (SPEC 49.7). And it does not hide the
absence: the cell reads *"price past its target"* or appends *"N passed"*, and the panel carries a
Passed column, because a median that quietly stops appearing is the shape of the bug rather than
the fix (Gotcha 44, B-117).

A genuine Sell call sitting below the price is the same shape and is handled the same way. It
keeps its firm - it is a real live claim and the track record still scores it - but averaging it
into an "upside to the median target" states a level nobody published.

**Verification.** Live, after the fix: CPPLUS **-4.6% -> +9.8%**, median Rs 3,650 -> Rs 4,200, one
target flagged passed. Across the screened universe the three coverage states are **unchanged**
(213 live / 40 quiet / 21 nothing on file - nothing lost its classification), 34 stocks carry at
least one passed target, 13 have had every running target passed, and **no stock reports a
negative upside any more**. Rendering confirmed on the screener with the column on: 21 cells
carrying a `N passed` suffix, 13 reading `price past its target`, the firm count still drawn
beside each, and the faint line's styling confirmed via `getComputedStyle` rather than by reading
the attribute back (Gotcha 90). Pinned by three cases in `AnalystCoverageSurfaceTest`, including
that an **absent** stored price drops nothing - treating an unknown price as zero would call every
target passed, which is the null-is-not-zero error this feature exists to avoid.

---

### B-119 - The freshness strip aged five tables by up to 15 hours, on every page  `[P2]`  `RESOLVED 2026-09-17`

Found by investigating "I see stale data in my entire app" when every table was in fact current.
`/api/dashboard/data-health` reported **0 problems across 55 checks**, prices were live, and the
14:00 screening had written 274 rows that afternoon - yet the strip at the top of every screen
read **"Scores: 9 hours ago"**.

**Root cause**: `relative()` in `format.js` parsed both freshness shapes with a bare `new Date()`.
The two shapes are parsed by *different rules* in JavaScript. A date-time with no zone
(`2026-09-17T15:15:00`) is read as **local** time, which is correct here. A bare date
(`2026-09-17`) is read as **UTC midnight** by specification - 05:30 IST. Five of the twelve
freshness keys are dates, because the tables behind them are keyed by date and no run time was
ever recorded: `multibaggerScores`, `holdingsHistory`, `recommendationOutcomes`,
`holdingClassification`, `watchlistSnapshot`.

So a screening that finished at 14:00 reported itself as "9 hours ago", and yesterday's rows
aged into "1 day ago" five and a half hours early. `daysAgo()` - which drives the amber `.stale`
class - had the same skew in the forgiving direction, so it flagged a genuinely late table up to
5.5 hours after it was due.

**Blast radius**: the freshness strip is the app's answer to "is what I am looking at current?",
and it renders on all eleven screens (SPEC 27.12, Gotcha 116). Understating freshness there
understates it everywhere at once, which is precisely the "entire app" shape of the complaint. The
cost is the investor's trust in the screen - the same thing Gotcha 116 protects when it insists a
refresh control must never claim an update it cannot demonstrate, and Gotcha 125 protects when it
refuses to mark an on-demand key stale. A strip that cries stale on fresh data trains the eye past
the colour on the keys where it means something.

**Fix**: one `parseStamp()` helper now reports whether a stamp carried a time of day, and the
date-only branch is built at **local** midnight. `relative()` answers a date in whole days -
"today" / "yesterday" / "N days ago" - and never in hours, because **an hours-ago phrasing for a
value with no recorded time is inventing precision nobody has** (SPEC 21 rule 7). `daysAgo()`
counts whole calendar days for the same values. `dateTimeIst()` needed no change: its regex
already declines to match a date-only value and falls back to `shortDate`, which is the same
refusal one function earlier.

**Verification**: headless render of all five affected pages before and after, reading the strip
out of the DOM. Before - `Scores: 9 hours ago`, `History: 9 hours ago`, `Outcomes: 1 day ago`.
After - `Scores: today`, `History: today`, `Outcomes: today`, with `Prices: 7 min ago` unchanged
(it carries a real timestamp) and `Analyst targets: 1 day ago` correctly left alone, because that
one genuinely had not advanced.

**Prevention**: `relative()` had exactly one caller and no test, which is how a pure display
function that every screen depends on went unexamined. The general rule, and the reason this is
filed rather than quietly patched: **a value stored as a date must be reported as a date.** The
moment it is rendered in hours, something has assumed a time of day - and here the assumption was
not even midnight local, it was another timezone's midnight. Sibling of B-047 (a quarter filed as
a year) and B-060 (an RSI whose window could not reach its period): all three are a figure quoted
on a scale it was never measured on.


### B-118 - A ternary unboxed a null and took down the long-horizon panel  `[P2]`  `RESOLVED 2026-09-17`

Found in `logs/trading-app.log` during the same review - a 500 out of
`GET /api/fundamentals/long-horizon`, which is the SPEC 42 capital-allocation record and the
SPEC 43 compounding track record on the stock page.

**Root cause**: `CompoundingPersistence.roce()` chose its EBIT figure like this -

```java
Double ebit = r.getProfitBeforeTax() != null && r.getInterestCost() != null
        ? r.getProfitBeforeTax() + r.getInterestCost()
        : r.getOperatingProfit();
if (ebit == null) return null;
```

The true branch is `Double + Double`, which is a **primitive** `double`. Java's conditional
operator applies binary numeric promotion when one branch is primitive and the other boxed, so the
whole expression is typed `double` and `getOperatingProfit()` is **unboxed before it can be
tested**. The `if (ebit == null)` on the very next line - written precisely to handle this case -
is unreachable on that path. Any year carrying neither pair threw
`NullPointerException: Cannot invoke "java.lang.Double.doubleValue()"`.

**Blast radius**: a 500, not a degraded reading - so both long-horizon panels vanished for the
affected stocks rather than saying "not enough years". That inverts the discipline these panels
exist to uphold: SPEC 32.5 records that NSE's older archive filings often carry the profit and
loss account but not the balance sheet, and `returnPersistence` already has an unmeasured branch
with wording for exactly that gap. The code was written to report the absence and crashed on it
instead.

**Fix**: an explicit `if`/`else` assigning to `Double`, so both branches stay boxed and the
existing null check does the job it was written for. A comment records why it must not be folded
back into a ternary.

**Verification**: `CompoundingPersistenceTest.missingEbitFiguresAreUnmeasuredRatherThanAnException`
builds ten years with `profitBeforeTax` and `operatingProfit` both null, asserts `roce()` returns
null and that `analyse()` returns a verdict. Confirmed to pin the defect rather than merely pass -
reverted to the ternary and the test failed with the identical production stack trace
(`NullPointerException ... getOperatingProfit() is null`), then passed again on restore. Suite:
10/10 green.

**Prevention**: grepped the `fundamentals` package for the same shape - this was the only
instance; the neighbouring `borrowings` line uses `== null ? 0 :` on a primitive target, which is
safe and intentional. The rule worth carrying: **a ternary whose branches mix a primitive
arithmetic result with a boxed fallback silently unboxes the fallback**, so a null guard placed
after it never runs. Where a null is a meaningful outcome rather than an error - which is most of
this codebase (Gotcha 21, 44, 68) - assign it with an `if`/`else` and keep the declared type
boxed.


### B-117 - The analyst coverage panel called three covered holdings "no target on file"  `[P3]`  `RESOLVED 2026-09-17`

Found by rendering the new SPEC §49.14 panel against the live book before shipping it, not in
review and not by any check.

**Root cause**: the panel split holdings into `covered` (`analystHouses > 0`) and `uncovered`
(everything else), collapsing the two zero states that the whole feature exists to keep apart. A
summary tile then read **"Nothing on file — 9"** with the sub-line *"no target reached our feeds"*,
and the sentence beneath the table named all nine by ticker under **"No target on file:"**.

Three of those nine — NITINSPIN, MARKSANS and NATIONALUM — have targets on file. NATIONALUM
carries **ten**, from Emkay, ICICI Securities and Motilal Oswal. What is true of them is that
nothing is *running*: every call has resolved or been revised away. The panel stated the opposite,
in plain English, about a third of the group it named.

**Blast radius**: the screen built to answer *"who is watching the stocks I own"* would have told
the investor that three holdings are uncovered when the desks had covered them and gone quiet —
which is a signal in itself, and the more interesting of the two states. It would also have
silently deflated the ledger's apparent reach on exactly the screen used to judge it.

**Why it happened**: the cell and the column got this right — `analystCoverageCell` branches on
`analystHousesEver` and draws "None running" with the firms named. The *panel* was written after
and re-derived its own grouping from `analystHouses` alone. Two pieces of arithmetic over one
question, in one file, written twenty minutes apart: Gotcha 85's failure at the smallest possible
scale, and proof it does not need two teams or two screens to happen.

**Fix**: `quiet` (`houses == 0 && housesEver > 0`) and `never` (`houses == 0 && !housesEver`) are
separate groups. The tile is now *"No live target — 9"* with the sub-line *"6 never quoted, 3
covered before"*, and the two groups get their own sentences, the first saying what a desk going
quiet on a holding means.

**Verification**: headless render of `holdings.html#analysis` against the live book — the tile
reads `9 / 6 never quoted, 3 covered before`; *"Covered before, nothing running now: NITINSPIN,
MARKSANS, NATIONALUM"*; *"No target on file: LCCPROJECT, SKYGOLD, GNFC, SCI, RATHIST, GULPOLY"*.
0 skeleton elements, no console error.

**Prevention**: this is the same family as B-098 (a count rendered beside a list must be derived
from that list) and Gotcha 121 (not-measured and nothing-applies must never render alike). The
rule that would have caught it earlier: **when a renderer already distinguishes N states, a
summary over the same rows must distinguish the same N states** — deriving the summary from a
narrower predicate is how a carefully-kept distinction gets thrown away in the one place the
reader actually looks. Neither the syntax checker nor any test can see this; it took reading the
rendered sentence against the data.


### B-116 - One free-text field from NSE froze the whole IPO table for two days  `[P2]`  `RESOLVED 2026-09-16`

**Re-checked 2026-12-27 (triage):** the Open-table row is removed. `ipo_issues.issue_type` is `varchar(160)` in the live database, saves are per row with truncation, and the longest stored value is 42 characters (NSE:IDEAFPO). The 12:15 capture SUCCEEDED on 13 of 14 runs from 1-24 Dec; the one with errors (16 Dec) was Kite failing to resolve NSE:OLAPP, unrelated.

Found while checking why the dashboard looked stale. Almost everything was simply not due yet - the
screening runs at 14:00, holdings analysis at 15:15 - but `/api/dashboard/data-health` flagged the IPO
pipeline as one session behind, and a manual `POST /api/ipo/capture` returned **500**.

**Root cause**: `ipo_issues.issue_type` carries NSE's own description of the offer structure and was
declared `@Column(length = 32)`. Every value seen when the feature shipped fitted ("100% Book Building"
is 18, "Book Building" is 13). Then a **further public offer** entered the pipeline reading
*"100% Book Building ( Further Public Offer)"* - **42 characters** - and every capture from 2026-09-14
died on `value too long for type character varying(32)`.

**The second half is the one that matters.** `IpoTrackingService.capture` ends with a single
`repository.saveAll(touched.values())`, which is one transaction, so that one row rolled back **all
255** - together with ~4 minutes of paced NSE and Kite calls already spent on prices and listing
candles. A field nothing scores on, describing an issue the investor had not asked about, silently
discarded the entire day's IPO data. B-049 is the same shape (`queue()` outside the per-symbol `try`,
one unique-constraint collision discarding twenty minutes of completed scan), and it was not applied
here.

**Fix**: three parts, because the defect has three independent halves.
1. `issue_type` widened to 160, with an explicit `ALTER TABLE ... ALTER COLUMN ... TYPE` in a new
   `WIDEN_COLUMNS` block in `SchemaMigrationRunner` - `ddl-auto=update` adds columns but never alters
   an existing one's type (Gotcha 74), so changing the annotation alone would have done nothing.
2. The value is **truncated on write** (`fit(...)`). Widening alone just moves the cliff; a length
   chosen from today's feed is the assumption that failed in the first place.
3. `saveEachSeparately` replaces both `saveAll` calls and **returns the failure count**, which the
   capture note reports. One unstorable row now keeps its previously stored values and says so at
   WARN, naming what the reader will see; every other row in the run is kept.

**Verification**: `POST /api/ipo/capture` -> 200 in 240 s, "255 mainboard issues touched, 33 detail
pages read, 232 prices refreshed, 4 listing-day candles fetched", no failure clause. The stored
`issue_type` is now the full 42-character string. `/api/dashboard/data-health` moved the IPO pipeline
from WATCH to **OK (up to date 2026-09-16)** and reports 0 problems across 55 checks.

**Worth noting about the detection.** Nothing alerted. The scheduler caught the exception and carried
on, so the app looked healthy for two days; what surfaced it was the freshness strip showing a date
that had stopped moving, and the data-health screen saying which job owned that date (SPEC 44). That is
exactly what that screen was built for, and this is the first time it has paid.

### B-115 - The screener page timed out on every load  `[P2]`  `RESOLVED 2026-09-16`

**Re-checked 2026-12-27 (triage):** the Open-table row (which said P1) is removed; this entry's P2 stands. Every page-load caller uses `findLatestForSymbolsSince`; only `MacroMeasurementService` keeps `findRecentForSymbols`, on purpose (Gotcha 127). On today's larger table (43,831 rows / 446 symbols / 165 dates) with a 1,277-spelling IN list over 400 days, `EXPLAIN ANALYZE` gives 160-234 ms for the new query against 1,009 ms in the database alone for the old one, before ~44k rows go to Java. The live endpoint was not timed.

The investor reported the dashboard showing *"The app is running but did not answer in time, so this
page is showing your last saved view. That usually means it is still warming up."* It was not warming
up. `GET /api/dashboard/screener` measured **31.7 s on a fresh JVM** and 19-27 s after, against the 8 s
`TIMEOUT_MS` in `static/js/api.js`, so `paintOffline(false, 'timeout')` fired on every load and the
page rendered stale content. `/api/dashboard/summary` sat at 5.4-8.9 s, straddling the same limit.

**Root cause**: `MultibaggerScoreRepository.findRecentForSymbols` selects every row for a symbol list
inside a date window, and all four of its callers used it to build a "newest row per symbol" map by
writing each row into a `Map` and letting the last write win. Correct, and enormously wasteful: the
macro reading on the screener asks for 276 symbols, `SymbolVariants.candidates` expands each to up to
four spellings (Gotcha 84), and `SCORE_LOOKBACK_DAYS` is **400**. Measured against the live table -
**27,845 rows, 408 symbols, 112 screening dates** - that is essentially the entire table hydrated into
103-column entities, to keep 408 of them. Stack sampling during a request put **11 of 12** in-request
samples inside `MacroExposureService.latestScores`.

**Fix**: `findLatestForSymbolsSince` asks the database the question the Java code was asking:

    WHERE (m.symbol, m.screeningDate) IN (
        SELECT m2.symbol, MAX(m2.screeningDate) FROM ... WHERE m2.symbol IN :symbols
        AND m2.screeningDate >= :fromDate GROUP BY m2.symbol)

The `(symbol, screeningDate)` unique constraint already on the table guarantees one row per symbol and
supplies the index; `EXPLAIN ANALYZE` reports **44 ms** with a 1,173-element IN list. Three callers with
identical semantics moved onto it: `MacroExposureService.latestScores`, `CompoundingLensService
.latestBySymbol`, `PortfolioPerformanceService`. **`MacroMeasurementService` deliberately did not**: it
keeps the newest row *with a positive price*, so an older row can legitimately answer where the newest
cannot, and narrowing it to one row per symbol would silently drop prices.

**Measured, fresh JVM, same data:**

| Endpoint | Before | After |
|---|---|---|
| `/api/dashboard/screener` (first call) | 31.7 s | 3.2 s |
| `/api/dashboard/screener` (warm) | 19-27 s | 0.83-1.0 s |
| `/api/dashboard/summary` | 5.4-8.9 s | 1.5-2.2 s |
| `/api/watchlist/items` | 3.0 s | 0.67 s |
| `/api/trading/holdings/buy-timing` | 3.0 s | 0.78 s |
| `/api/portfolio/performance` | 0.95 s | 0.23 s |

**Verification**: the full screener payload was captured before and after and compared field by field -
276 rows, 103 fields, **zero differences**, macro readings and compounding verdicts present on the same
rows as before. 805 tests pass.

**A process note worth keeping.** The first "after" numbers I took were wrong, and they were wrong in
the flattering direction. Two `./start-app.bat` runs appeared to succeed while the app on port 8080 was
still PID 30612 from 09:14 - the restarts never happened, the health check answered from the old
process, and 23 s -> 6.5 s -> 4.9 s was the *old* code warming up under JIT, which reads exactly like a
fix working. It was caught by checking the process start time against the edit time. **Before believing
a performance measurement, prove the process you measured contains the change** - a responding health
endpoint proves only that something is listening.

### B-114 - The app failed to start on two mornings and left no diagnostic trace (2026-09-16 logging change)  `[P2]`  `RESOLVED 2026-12-27`

The investor reported the app was not starting. `TradingApp-Start` (09:00 MON-FRI) had
`LastTaskResult = 1` for 2026-09-16, and the 2026-09-15 session only begins at **10:14** - a manual
start hours after its scheduled one. `logs/trading-app.log` contains nothing at all for either
09:00: the script aborted before the JVM launched.

**Root cause of the blindness** (which is the part that is certain): `start-app.bat` threw away
every byte it produced. Steps 1 and 2 printed to a console that Task Scheduler discards, and Step 3
ran `start /B mvn spring-boot:run > nul 2>&1`. So a build failure, a port collision and a Spring
boot failure were all indistinguishable from each other and from a healthy run - exactly the silent
degradation this codebase documents repeatedly (B-054, Gotcha 94). Two consecutive failed mornings
produced zero evidence.

**Root cause of the failure itself**: not yet named. `exit /b 1` is reachable only from Step 1, so
`mvn clean compile` failed. The same command succeeded at 09:03 (BUILD SUCCESS, 58 s) and the task
itself succeeded on a manual trigger at 09:12 (`LastTaskResult = 0`, app up, 0 errors), so it is
intermittent rather than a broken environment - `mvn`, `JAVA_HOME` and disk are all fine, and the
task action, working directory and triggers are correct. Leading hypothesis, unproven: the VSCode
Java language server starts ~08:22 on both failing mornings and holds file handles on
`target\classes` while it indexes, so `mvn clean` cannot delete the directory; by 09:03 it has let
go. Sep-14, when the 09:00 task did work, would then be a morning the editor was not yet open.

**Blast radius**: a missed trading day of every scheduled job - the 14:00 screening, 15:18 holdings
analysis, 15:22 outcome measurement, 15:28 tax-lot capture, and all four report emails. The
freshness strip and `/api/dashboard/data-health` would show the gap the next day, but nothing
alerts at 09:00, so the app being down is only noticed by a human opening the dashboard.

**Fix shipped 2026-09-16** (partial - observability only): [start-app.bat](start-app.bat) logs its
build and port-kill phases to `logs/start-app.log` (appended, with a timestamp and `JAVA_HOME` per
run). **Corrected the same day**: the first cut wrapped the *whole* script in one redirect, and
`start` then handed that inherited handle down the chain cmd -> mvn -> the app JVM, which holds
`logs/start-app.log` open for as long as the app runs. The next run then died at the redirect with
"the process cannot access the file", printing nothing - the identical silent failure this logging
exists to prevent, now triggered on every restart. Proven directly: with the app up, `echo >> logs
\start-app.log` from a fresh shell fails, and it succeeds the moment the app is stopped. Each phase
now closes its own redirect, the launch runs outside all of them, a locked log falls back to
`start-app-alt-<n>.log` rather than aborting the start, and Step 2 clears the leftover Maven
launcher and cmd wrapper that outlive the app and hold `target\` (that filter is restricted to
`cmd.exe`/`java.exe`: a broader `CommandLine -like '*spring-boot:run*'` match also kills the shell
that typed the command, which it did to mine). The JVM console goes back to nul - capturing it needs
a second lockable file for little gain, since logback initialises early enough that boot failures
reach `trading-app.log`. The
`exit /b 1` on a failed `taskkill` inside the Step-2 `for` loop was also removed: `%ERRORLEVEL%`
there expands at parse time, before the loop body ever runs, so the check never tested what it
claimed to - and `netstat` legitimately lists one PID on several sockets, so the second `taskkill`
reports "process not found" on a perfectly healthy run (observed at 09:12).

**Verification**: triggered `TradingApp-Start` by hand at 09:12 - result 0, `logs/start-app.log`
captured the full Maven run and both `taskkill` lines, app reached `Started IntradayApplication`
with Tomcat on 8080 and 0 ERROR lines, `/api/dashboard/health` answered.

**Stayed open** until a captured 09:00 failure named the cause. **Closed 2026-12-27** without one: the
script now stops the old app before `mvn clean`, retries the build three times and checks that the
app is listening afterwards. See the 2026-12-27 B-114 entry at the top of Resolved Bugs.

### B-113 - The plausibility panel returned one verdict for every stock  `[P2]`  `RESOLVED 2026-09-14`

Found by running the new SPEC §49.13 panel over six live stocks before shipping it. Every one read
`BELOW_ITS_RECORD`.

**Root cause**: the ten-year growth requirement was compared against
`multibagger_scores.dcf_historical_growth_percent`, which is a **two-year** profit CAGR. Live
values: BRIGADE 37%, TECHM 32%, SONACOMS 47%, TITAN 63%, DIVISLAB 66%, GALAXYSURF **109%**. Those
are base effects off a depressed year, not records of compounding, and against them a requirement of
10-26% a year is always below the record. The inversion arithmetic was correct throughout — the
round-trip test passed — so nothing looked broken; the **benchmark** was the wrong measurement.

**Blast radius**: had it shipped, the one screen built to let the investor question an analyst's
target would have endorsed every target on the board, in confident plain English, while appearing to
have checked something. That is worse than not building it at all.

**Why it was caught**: zero variance across a handful of stocks is a known signature here —
Institutional Interest sat constant at 40 for three months, monthly RSI constant at 50 across the
whole universe (B-060), Insider Pulse produced a verdict for no stock at all (B-074). The rule from
Gotcha 106 is two questions asked mechanically: *measured on how many*, and *did it vary*.

**Fix**: the record now comes from `annual_fundamentals` — profit CAGR over the longest run of
annual accounts, minimum 4 years, with `yearsOfRecord` carried beside it. Fewer than 4 years is
`NO_RECORD_TO_COMPARE`, not a short record used anyway; a loss-making first or last year yields no
CAGR at all rather than a negative or absurd one.

**Verification**: over 45 good quoted stocks the verdict now distributes 16 / 11 / 11 / 5 / 2 across
the five values. GALAXYSURF reads 6.8% over 8 years where the two-year figure said 109%, and TITAN
(1 year on file) reports that it cannot compare rather than inventing one.
`AnalystTargetPlausibilityTest` pins the 4-year floor, the loss-base refusal, and that a bad year in
the middle is not smoothed away.

**Prevention**: a horizon mismatch (ten-year requirement, two-year benchmark) is the same family as
B-047 filing a quarter as a year and B-060's RSI window that could not reach its period. **Before
comparing two rates, check they are measured over comparable spans** — and run any new verdict over
a handful of real rows and look at the distribution before shipping it.

### B-112 - The overlap screen's explanation rendered unstyled, because both its CSS classes are undefined  `[P3]`  `RESOLVED 2026-09-14`

Found while adding the action block asked for in SPEC §49.12. `overlapNotes()` in
`page-accuracy.js` built its block as `div.callout` containing `ul.plain`. **Neither class exists
in `app.css`** — there is no `.callout` and no `.plain` anywhere in the one stylesheet this
dashboard has. The five paragraphs that exist to stop a reader concluding that a -0.32 correlation
means one of the two systems is broken therefore rendered as plain body text with default bullets,
visually indistinguishable from filler, directly under a KPI showing that -0.32.

**Blast radius**: no wrong number, and nothing missing from the DOM — which is exactly why it
survived a render check. The content was present and correct; only its visual weight was absent, on
the one block whose whole job is to be read *before* the number above it. This is Gotcha 104 (a CSS
*variable* that does not exist fails silently with the attribute present) one level up: a class name
has the same failure mode, and neither `check_js_syntax.py` nor a DOM dump can see it.

**Fix**: `div.info-box` — the SPEC §21 "what this means" box, and the class that actually
exists — with a plain `ul`. Verified with `getComputedStyle` on the rendered page rather than by
reading the class attribute back (the B-070 rule).

**Prevention**: grep `app.css` for a class name before using it, the same way Gotcha 104 requires
for a variable. The palette of prose containers is small: `.info-box`, `.card`, `.alert`,
`.cost-note`, `.empty`.

### B-100 - A live-looking OpenAI API key was committed as a config default  `[P0]`  `OPEN - NEEDS THE INVESTOR 2026-09-12`

Found while wiring Spring AI for SPEC §48. `application.yml` carried
`ai.api-key: ${AI_API_KEY:sk-proj-...}` — a real-shaped key as the **default** of the environment
placeholder, present since the baseline commit. Anyone with read access to the repository, at any
point in its history, has the key.

**Blast radius**: not an analysis defect. It is a credential leak, and the exposure is billing and
quota on the investor's own provider account.

**Fix (partial).** The default is now empty (`${AI_API_KEY:}`), so the working tree is clean and a
fresh clone leaks nothing. ~~The key remains in git history~~ **Corrected 2026-12-27:** it does
not remain in this repository's history. The root commit `e2f4088` is dated 14 Sep 2026, two days
after the fix; `git log --all -G 'sk-[A-Za-z0-9_-]{20,}'` finds nothing, and none of the 2,226 git
objects, reachable or not, holds a key-shaped string. The key was committed in the repository used
before 14 Sep. `ai.enabled` is false, so nothing calls OpenAI today. **Still needs the investor:**
revoke any OpenAI key that existed before 2026-09-12 (the app does not need it), and say whether the
pre-14-Sep repository was ever pushed anywhere; if it was, delete that copy. Confirming the key was
already rotated is enough to close this entry.

---

### B-101 - The app emailed intraday trading instructions to a long-term investor every 15 minutes  `[P1]`  `RESOLVED 2026-09-12`

`MarketImpactNewsService.buildAlertContent` sent, on every 15-minute scan that matched a keyword:
*"Consider hedging positions… Adjust stop-losses… Check option chain for hedging opportunities."*
There was also a 15:20 daily summary of the same material.

This is a direct SPEC §19 violation — a feature whose output is an instruction to transact now, on
a platform whose stated mission is 5–10 year compounding — and it survived the 2026-09-03 removal
pass that deleted two neighbouring features for less. It kept running because nothing read its
output: the classifier's stock matching used a hard-coded 46-name regex never joined to `holdings`,
so the alerts named stocks the investor did not own.

**Blast radius**: the investor's inbox and, worse, their behaviour — the one thing this app exists
to prevent. No score was affected.

**Fix.** Both emails and their HTML builders deleted, along with `extractSymbols`, the stock regex
and `analyzeSentiment`. What survives is headline **capture only**: `scanOnce()` stores what
`MacroKeywordExtractor.touchesAnyFactor` recognises, and the digests in the 09:30 and 15:18 emails
(SPEC §48.10) are the only place events now reach the reader.

---

### B-102 - The market-impact news config block was read by nothing  `[P2]`  `RESOLVED 2026-09-12`

`trading.market-impact-news.*` sat in `application.yml` with no `@ConfigurationProperties` class
behind it. Every value in it — including a declared retention — was decoration: editing the yml
changed nothing, which is the most misleading state a config key can be in.

**Fix.** `MarketImpactNewsConfig` binds `enabled` and `max-lookback-hours`, and both are read.

---

### B-103 - Two tables declared a retention and had no cleanup arm  `[P2]`  `RESOLVED 2026-09-12`

`market_impact_news` declared 30 days in the yml and was never pruned; `macro_events` was about to
ship in the same state.

**Fix.** `DataCleanupConfig` gains `marketImpactNewsRetentionDays` (30) and
`macroEventsRetentionDays` (730), and `DataCleanupScheduler` gains an arm for each with its own
stats entry. The macro retention is deliberately long — an event's whole purpose is to be checked
against a 365-day outcome, so pruning at a year would delete the evidence the day before it
matured.

---

### B-104 - SPEC and CLAUDE.md both said the news scanner used Zerodha Pulse. It never did.  `[P2]`  `RESOLVED 2026-09-12`

§39.4/§39.5 and CLAUDE.md recorded Zerodha Pulse as the news source kept alive through the removal
pass. `MarketImpactNewsService` injects `MultiSourceNewsFetcher` (four RSS feeds);
`ZerodhaPulseNewsService` had exactly one caller, a diagnostic endpoint on `TradingController`.

The documentation was load-bearing in the wrong direction: it justified keeping an orphan.

**Fix.** `ZerodhaPulseNewsService`, `PulseNewsDTO` and the diagnostic block deleted; the SPEC and
CLAUDE.md claims corrected to name the real fetcher.

---

### B-105 - Overnight news was invisible, and one story from four feeds counted as four  `[P2]`  `RESOLVED 2026-09-12`

Two defects in one method. The scan window was a hard-coded **two hours**, so at the 09:15 fire
nothing published overnight — which is when policy decisions, US data and most geopolitical news
land for an Indian reader — was ever stored. And dedup hashed the title verbatim, while the four
feeds render the same story as `"RBI hikes repo rate"`, `"RBI hikes repo rate - Economic Times"`
and so on, so one event arrived as several rows.

**Blast radius**: with §48 on top, both would reach the investor — the first as a permanently quiet
macro ledger, the second as an event whose apparent corroboration was four renderings of one wire
story.

**Fix.** The window runs from the newest stored headline, capped at `max-lookback-hours` (36), so a
restart or a quiet weekend cannot open a gap. `hashTitle` strips a trailing `" - Publisher"`,
lower-cases and drops punctuation before hashing. Pinned by `MarketImpactNewsDedupTest`.

---

### B-106 - `truncate()` stripped every non-ASCII character from stored headlines  `[P3]`  `RESOLVED 2026-09-12`

The same class of defect as B-085: a headline containing `₹` or a typographic quote lost those
characters on the way into the database, so `"₹2,000 crore"` stored as `"2,000 crore"`.

**Fix.** `truncate` is now code-point aware and only shortens.

---

### B-107 - The keyword reader filed an opinion column as a rate rise that had not happened  `[P2]`  `RESOLVED 2026-09-12`

Found on the **first live ingest**, not in review. Of six events extracted on 2026-09-12, one came
from *"Why a rate hike could actually be bullish"* — a columnist's argument — and was recorded as
`INTEREST_RATES UP MODERATE`. Five holdings read a headwind off it (ABCAPITAL, STARHEALTH, TMPV,
SKYGOLD) and one a tailwind (HDFCBANK), and **136 readings were filed for measurement** on a ledger
containing it.

`HYPOTHETICAL` already rejected *"may hike"*, *"could cut"* and *"expected to"* — the **verb**
forms. It had no reach into the **noun** form, where the hedge word follows the event: *"a rate
hike could…"*.

**Blast radius**: the macro reading on every stock exposed to the factor, and — more seriously —
the accuracy record, because a filed reading is never retracted (SPEC §48.7). Caught on day one,
before any outcome matured.

**Fix.** Two narrow guards. `HYPOTHETICAL` gains `(hike|cut|rise|fall)s? (would|could|might|may)`.
`OPINION_LEDE` rejects a headline that **opens** by asking a question (`why `, `should `,
`what if`, `is it time`, `how to`, `explained:`, `opinion:`, `analysis:`, `view:`) — anchored at the
start deliberately, so an ordinary report containing "why" further along is untouched.

The asymmetry is the justification and is written into the code comment: being wrong this way costs
**one missed event**, which the next ingest picks up from a straight report of it; being wrong the
other way files a reading against hundreds of stocks on something that never happened. Pinned by
two cases in `MacroKeywordExtractorTest` — the real headline, and a report that must still be read.

**Not yet done**: the 136 contaminated readings from that first ingest are still in
`recommendations`. Nothing has matured (0 outcome rows), so deleting them costs no history, but the
purge was blocked by a safety classifier and needs the investor's go-ahead.

---

### B-099 - The discovery page told the reader that institutional block deals were "gifts and pledges", and B-098's two fixes stopped at the screener  `[P2]`  `RESOLVED 2026-09-09`

Found during the 2026-09-09 expert review of `discovery.html`. Three defects, one page, all of
them a fix that had been applied one screen over and not here.

**(1) A false statement about the most-followed feed in the market.**
`InsiderDisclosureService.recordBulkBlock` stores exchange bulk and block deals with
`personCategory = "INSTITUTION"`, `mode = "BULK_DEAL"` and `personName` set to the actual buyer.
`isSignalRow` in `page-discovery.js` rejects both fields — correctly, they are not insider trades
— but they then fell into the `noise` count, and the footer stated that those filings "were share
grants, pledges, gifts or promoter-to-promoter transfers". A named fund taking a 1–2% block of a
small cap is close to the opposite of a pledge. The empty-state message carried the same claim
about *all* captured filings. **Blast radius**: no score, and no email — the discovery page only.
But it is a factual misstatement to the reader about the one feed here that has never gone quiet
(the PIT feed died for four months undetected, B-089), and it made the noise count wrong.
**Measured after the fix, on a 45-day window: 2,202 of 2,618 captured filings are bulk or block
deals** — 84% of the feed, against 63 genuine open-market insider trades. The sentence was wrong
about the overwhelming majority of what it described, not about an edge case.

**(2) B-098's placeholder-as-classification defect, still live.** The page rendered `r.industry`
verbatim, which is the 89-entry hand map that defaults to the literal `"Other"` — measured **189
of 284 rows** on the 2026-09-09 run, while the shared `sector` key classified **284 of 284**.
B-098 fixed exactly this on the screener the same day and the discovery page was not touched, so
the Gotcha 110 rule (a placeholder is unclassified, never a bucket) was being broken on a live
screen.

**(3) B-098's undrawn-business-numbers defect, still live.** `DashboardService.withBuyTiming`
builds an ~85-field map per stock and its javadoc says it is shaped that way "for the screener
**and discovery**". Discovery rendered **ten** of those fields. ROCE, debt-to-equity, cash
conversion, the five-gate compounding verdict, forensic flags, promoter holding, FII/DII holding,
`turnaroundVerdict`, `capexVerdict`, the DCF verdict and the 30-day move relative to the universe
were all in the browser and undrawn, while the table's only business fact was a composite that is
59% price behaviour by weight.

**Also fixed here (not a defect, a duplicate engine).** The Recent Listings section ran
`/api/universe/ipo-watch` — Kite-heavy, measured at 6 minutes, behind a button, answering with a
boolean `setupPresent` — while SPEC §45 had shipped `/api/ipo/recent` the same day: DB-only, and
answering the same question in a four-value cycle-stage vocabulary with the lock-in calendar
behind it. Two rule tables for one question in one vocabulary is Gotcha 85's failure, so the
newer surface wins.

**Fix.** (1) Bulk/block deals are counted and described separately from true noise in both the
footer and the empty state; the lane itself was deliberately not built, so the wording says they
are captured and kept but not shown here rather than claiming otherwise. (2) `sectorCell`
replaces the raw `industry` render. (3) The screener's own renderers are reused verbatim —
`roceCell`, `leverageCell`, `growthCell`, `redFlagsCell`, `finQualityCell`, `valuationCell`,
`marketCapCell`, `sectorCell`, `ownedLine` from `fundamentals-cells.js` and `compoundingCell` from
`compounding.js` — with **the screener's column labels character for character**, because a column
reading "ROCE" on one screen and "Return on capital" on the next invites the reader to ask whether
they are the same measurement. A divergence callout names the rows where the composite and the
compounding gate disagree, in both directions (Gotcha 105's pattern — the vocabularies stay
distinct and the gap is explained, not reconciled). `ipoSection` reads `/api/ipo/recent` on page
load, and the now-uncalled `/api/universe/ipo-watch` entry was removed from `SLOW_BUT_SAFE` in
`api.js`; `IpoWatchService` is a removal candidate, left in place.

**Files**: [page-discovery.js](src/main/resources/static/js/page-discovery.js),
[api.js](src/main/resources/static/js/api.js#L255).

**Verification.** `python scripts/check_js_syntax.py` clean (24 modules). Rendered
`discovery.html` in headless Chrome against the live app: all six sections present, no console
errors, `industry`-sourced "Other" gone. Measured with `getComputedStyle` in a same-origin iframe
— the divergence callout resolves to `borderLeft 3px rgb(25,118,210)`, `background
rgb(227,242,253)` (Gotcha 90/104: a `style` attribute present in the DOM is not a style that
applied, and there is no `--accent`). Table overflow measured at 1440px: the 16-column table
reports `scrollWidth 1329` against `clientWidth 1329`, no horizontal scroll on any of the six
tables. Screenshot inspected as well as measured (Gotcha 89) — which is what caught the
`RETURN ON CAPITAL` header wrapping to three lines and setting that column's shape, fixed by
adopting the screener's shorter labels.

**Not a defect, checked and cleared.** `yoyProfitGrowth`, `yoyRevenueGrowth`,
`earningsGrowthVerdict`, `promoterHoldingPct` and the FII/DII holding levels read null on all 284
rows of the 2026-09-09 run, which has the exact signature of Gotcha 74 (a declared column Hibernate
never added). It is not that: those columns are B-098's, added the same day, and the app restarted
at 20:30 — after the 14:00 screening. `SchemaMigrationRunner.ENSURE_COLUMNS` already carries all
seven with an idempotent `ADD COLUMN IF NOT EXISTS`, and the 22:25 boot logged no error, so they
populate on the next run. The Growth column will read "not measured" on every row until then, and
the lane's coverage line states that figure rather than letting it look broken.

### B-098 - The screener's Industry column read "Other" for ~two-thirds of the universe, and the business numbers it received were never drawn  `[P2]`  `RESOLVED 2026-09-09`

Found during the 2026-09-09 review of `screener.html` against SPEC §1. Two defects, one page.

**(1) A placeholder presented as a classification.** `screenStock()` set
`sector = STOCK_SECTOR_MAP.getOrDefault(symbol, "Other")` from an 89-entry hand-kept map against a
~370-stock universe, and the page rendered `industry` verbatim — so "Other" appeared as the
sector of most rows, there was no sector filter, and sector diversification (the primary
portfolio-construction lens) could not be applied on the one screen that lists the universe. The
row never passed through `SectorMapping.resolve`, so a stock could be grouped one way on the
screener and another on the portfolio (the B-096 rule, un-applied). A second, divergent copy of
the map in `MultibaggerReportService` grouped the weekly email by yet another table.

**(2) Forty-eight fields sent and never drawn.** Each screener row is the whole
`MultibaggerScoreEntity`; ROCE, ROE, debt-to-equity, cash conversion, the DCF verdict and
expectation gap, P/E deviation, forensic flags, promoter pledge, market cap in crore and the
financial-quality verdict all arrived on every row and the table showed seven score bars instead —
four of them the price dimensions B-023 records as collinear (r 0.72–0.79) with near-zero IC.
Growth (`yoyRevenueGrowth`, `yoyProfitGrowth`, `earningsGrowthVerdict`) and the promoter/FII/DII
holding levels were computed on every run, consumed by the bonuses and **discarded** — the Growth
pillar and promoter skin-in-the-game had no column at all. **Blast radius**: the screener page
only; no score, weight or email changed. But it is the page the investor picks businesses from,
and it was a momentum screener wearing a compounder's badge.

**Fix.** (1) `universe-sectors.csv` on the classpath, seeded offline from NSE's index constituent
lists (Nifty Total Market + Microcap 250, 755 symbols with an `Industry` column) — no runtime
download, no scheduler; `UniverseSectors` reads it once and refines banks out of "Financial
Services" by name; `sectorFor()` keeps the hand map as override and falls back to the file; unknown
is **null**, never "Other". `DashboardService.screener()` attaches `sector` via
`SectorMapping.resolve`, the second map is deleted, and the page gains sector chips + search.
(2) Seven nullable columns persisted from values the run already holds (zero extra NSE calls):
`earnings_growth_verdict`, `yoy_revenue_growth`, `yoy_profit_growth`, `promoter_holding_pct`,
`promoter_holding_change_pct`, `fii_holding_pct`, `dii_holding_pct`, with `ENSURE_COLUMNS` entries
(Gotcha 74) and coverage rows (§38.2). The default table now shows Fin. quality, ROCE (ROA for a
lender), Debt/equity, Profit growth, Promoter holding, Valuation, Red flags, Market cap and Sector;
the seven dimension bars sit behind a "Show the seven scores" chip; Rank, Grade and Size fold into
the Score and Market-cap cells; the Score cell carries the 30-day change **relative to the
universe shift** (B-064, via the shared `HoldingsDecayService.medianShift`). The headline panel is
"Compounders at a fair price" with its funnel counts, and `ScreenerTimingVerdict.Result` now
carries the 52-week range position it used to compute and discard.
Files: [UniverseSectors.java](src/main/java/com/example/trading/multibagger/UniverseSectors.java),
[universe-sectors.csv](src/main/resources/universe-sectors.csv),
[MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java),
[MultibaggerScoreEntity.java](src/main/java/com/example/trading/persistence/MultibaggerScoreEntity.java),
[SchemaMigrationRunner.java](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java),
[DashboardService.java](src/main/java/com/example/trading/dashboard/DashboardService.java),
[SectorMapping.java](src/main/java/com/example/trading/portfolio/SectorMapping.java),
[ScreenerTimingVerdict.java](src/main/java/com/example/trading/multibagger/ScreenerTimingVerdict.java),
[fundamentals-cells.js](src/main/resources/static/js/fundamentals-cells.js),
[page-screener.js](src/main/resources/static/js/page-screener.js). Pinned by
`UniverseSectorsTest`, `ScreenerSurfaceContractTest`, `ScreenerScoreChangeTest`.

**Verification.** After restart: `GET /api/dashboard/screener` rows carry `sector` (no "Other"
anywhere), `scoreDelta30dRelative`, `rangePosition52w`; the seven new columns exist in
`information_schema.columns` and fill on the next 14:00 run; `screener.html` measured headless at
1366 / 1600 / 1920 px (see SPEC §27.10 for the re-measured floor).

### B-096 - Three sector vocabularies matched case-sensitively, so every allocation target read 0% and 42% of the book was "Other"  `[P1]`  `RESOLVED 2026-09-09`

Found by reading the live drift table during the 2026-09-09 portfolio-page review. **Every**
sector target read *actual 0%, Over Tolerance* and **every** real sector read *No Target*; the
metals overweight the table exists to flag (HINDALCO, NATIONALUM, NMDC: 16.7% against a 10% target)
was invisible, and `GENERAL` + `Other` held 42% of the money.

**Cause.** Three vocabularies for one thing, matched exactly and case-sensitively in
`SectorMapping.normalize`: the profile seed writes `IT / BANKING / METALS`; `holdings.industry` is
written from `StockValuationService.getIndustryForSymbol`, a ~20-name table emitting `BANKS`,
`REFINERIES` and, for everything else, `"GENERAL"`; and the screener's `STOCK_SECTOR_MAP` spells the
same sectors `Metals / Banking / Energy / Power`. The normaliser's table only knew NSE's long names
(`"Private Sector Bank"`), which no holding actually carried. `computeActualWeights()` also read
`findAll()` rather than `findActive()` (Gotcha 16). **Blast radius**: the drift table, the sector
donut, the sector-returns chart, the rebalance proposal and the dividend reinvestment suggestions
all inherited it; the market-cap buckets — the only ones that worked — were filtered out of the
panel behind the broken sector rows.

**Fix.** `SectorMapping` now matches case-insensitively over an alias table covering every spelling
the codebase emits, treats `GENERAL / Other / blank` as **unclassified** (reported by weight and
names in `DriftResponse.unclassifiedWeightPercent/unclassifiedSymbols`, never bucketed), and
`resolve(symbol, industry)` falls back to `MultibaggerScreenerService.sectorFor(symbol)` when the
industry is a placeholder. Target keys are normalised through the same table. The valuation fallback
consults the screener's table before defaulting to `GENERAL`. The decorator attaches the resolved
`sector` to every holdings row so every screen groups the same way. Drift panel shows sector *and*
market-cap groups with a coverage warning.
Files: [SectorMapping.java](src/main/java/com/example/trading/portfolio/SectorMapping.java),
[AllocationService.java](src/main/java/com/example/trading/portfolio/AllocationService.java),
[AllocationDto.java](src/main/java/com/example/trading/portfolio/AllocationDto.java),
[MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java) (`sectorFor`),
[StockValuationService.java](src/main/java/com/example/trading/holdings/StockValuationService.java),
[page-holdings.js](src/main/resources/static/js/page-holdings.js). Pinned by `SectorMappingTest`.

**Verification.** After restart, `GET /api/portfolio/drift` on the live book: see the session recap
(metals target row carries its real actual; unclassified weight named).

### B-097 - 45 of 46 theses were written by the app and counted as "thesis intact"  `[P2]`  `RESOLVED 2026-09-09`

Found in the same review. The conviction panel read *42 intact, 2 under review, 0 broken* over
46 rows — for 29 holdings. 45 of the 46 theses began "Selected via app's …", every horizon was the
24-month seed, 17 rows were for stocks already sold, and the one real thesis (HINDALCO) was filed
under `NSE:` while the holding is `BSE:`, so the panel also listed HINDALCO as "missing a thesis".

**Cause.** `ConvictionService.getReport()` reported every row in the table, counted a generated
thesis as a thesis, and matched holdings to records by exact symbol. A default is not a statement
(Gotcha 68, B-057) — the same fault B-057 fixed for the horizon, on the text beside it.
**Blast radius**: the "why you own what you own" panel and the portfolio snapshot email both
presented the app agreeing with itself as the investor's conviction record; the core-holding gate
G7 reads the same table.

**Fix.** `holding_conviction.thesis_stated` (ENSURE_COLUMNS, Gotcha 74): the investor path sets
true, the seeder sets false and never downgrades a stated one; a legacy null is derived from the
seeder's text prefix and the seeded-horizon marker (`ConvictionService.isStated`). The report is
over **active** holdings joined across exchange prefixes; intact/review/broken count **stated**
theses only; generated ones are reported as `seededCount` / "waiting for your reason". The page
gained a thesis editor (`PUT /api/portfolio/conviction`, SPEC §46.7).
Files: [ConvictionService.java](src/main/java/com/example/trading/portfolio/conviction/ConvictionService.java),
[ConvictionDto.java](src/main/java/com/example/trading/portfolio/conviction/ConvictionDto.java),
[HoldingConvictionEntity.java](src/main/java/com/example/trading/portfolio/conviction/HoldingConvictionEntity.java),
[SchemaMigrationRunner.java](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java).
Pinned by `ConvictionStatedTest`.

**Verification.** `GET /api/portfolio/conviction` after restart: `totalHoldings` equals the active
count, `statedCount` 1, `seededCount` + `holdingsMissingThesis` cover the rest, HINDALCO resolved.

### B-093 - A boot-time DNS outage cost the whole trading day, and six auth paths turned a failed login into a silent success  `[P2]`  `RESOLVED 2026-09-09`

Found by reading the startup errors from the 09:02 launch on 2026-09-09. The **trigger** was
environmental and not a defect: the Windows scheduled task starts the app at 09:00, before the
machine's network was up, so `kite.zerodha.com` did not resolve (`Failed to resolve 'kite.zerodha.com'
[A(1), AAAA(28)]`) and `smtp.gmail.com:587` refused connection. DNS resolves normally now, and the
restart at 10:41 logged in cleanly on the first attempt. What the outage **exposed** is three real
defects in the auth path.

**Cause 1 - the failure was reported twice, the second time as a raw stack trace.**
`TokenManagementService.refreshAccessToken` logged a readable message in `doOnError` and then called
`.subscribe()` with **no error consumer**, so the same error reached Reactor's default handler and
dumped `Operator called default onErrorDropped` plus a 40-frame stack trace at ERROR immediately
after. Any log review reads that as a second, unexplained failure.

**Cause 2 - six auth paths complete *empty* instead of erroring, which reads as a successful login
holding a null token.** `response.bodyToMono(...)` completes empty when the body is empty, so the
`flatMap`/`map` that was supposed to raise the error never runs and **nothing at all is signalled**.
Affected: login step 1's error branch and its success branch, the TOTP step-2 error branch,
`followRedirects`' 2xx branch and its fall-through (which also catches a 3xx carrying no `Location`
header - and a redirect body is normally empty, so this one never fired), and
`exchangeRequestToken`. Consequences: `retryWhen` sits upstream of nothing it can see, so **no retry
fires**; and `doOnSuccess(token -> token.substring(...))` is then invoked with `token == null`,
turning a clean auth failure into an NPE reported under the wrong cause. This is Gotcha 15/52's rule
- a failure path must never degrade silently into a null a caller scores as normal - in the one
place a null costs the whole day's broker access.

**Cause 3 - `loginInProgress` could latch true for the life of the JVM.** It was reset inside
`doOnSuccess` and `doOnError` only. On the empty-completion path neither necessarily completes
normally, and a cancelled subscription resets nothing; the flag then rejects every later refresh
with *"Login already in progress"* and the app never re-authenticates.

**Fix** ([TokenManagementService.java](src/main/java/com/example/trading/broker/kite/TokenManagementService.java),
[KiteAuthService.java](src/main/java/com/example/trading/broker/kite/KiteAuthService.java)):
`switchIfEmpty` upstream of `retryWhen` turns an empty completion into a retried error;
`defaultIfEmpty` on each error-body read guarantees the intended exception is actually raised;
`doFinally` replaces the two flag resets; and `subscribe` now takes both consumers so the readable
message is the only thing logged. No behaviour changes on the success path.

**Blast radius**: broker authentication. With no token, `syncHoldingsFromBroker` fails
(`Retries exhausted: 5/5`, observed 09:21 and 10:01), every Kite-backed price lookup returns `0.0`
(Gotcha 22) and the holdings, exit-timing and target-hit outputs run on stale data - silently,
because the token failure and the downstream damage are logged in unrelated places.

**Verification** (2026-09-09): `mvn compile` clean; `mvn test` 556/556 pass; the running instance
(PID 30292) completed the full login flow with zero ERROR or WARN lines from the auth path.

**Still open - not a code defect, needs a decision.** After the startup login fails, the only other
attempt is the 09:45 `dailyTokenRefresh` cron. On 2026-09-09 DNS was still down at 09:46, so that
failed too and **there was no further recovery** - the app held an invalid token until the investor
restarted it manually at 10:41. Closing that gap means either a bounded retry scheduler or a lazy
re-login on first use, both of which are SPEC §3.4 / §20 changes. Recorded here rather than fixed
unilaterally.

### B-092 - Every lender read "not measured", and a bonus, split and merger read as dilution  `[P2]`  `RESOLVED 2026-09-08`

Found by the investor asking why the portfolio's **Compounds?** column said *not measured* on 11 of
31 holdings. Three unrelated causes sat behind one word, which is itself the finding - the column
could not distinguish them.

**Cause 1 - a whole business class was unjudgeable.** The compounding lens (SPEC §41) needs 3
applicable gates. Three of the five never apply to a lender: leverage and gross margin by design,
and cash conversion because a bank's operating cash flow tracks deposits and lending rather than
earnings quality - it is published for only **4 of 24 financials** anyway. So every financial in the
universe sat at 2 applicable against a floor of 3 and read NOT_MEASURED **permanently**. HDFCBANK
passed both checks it had (ROA 1.5%, consistency 60) and was still reported as unmeasurable. Fixed
with the investor's decision: cash conversion is now `NOT_APPLICABLE` for lenders rather than
missing, the floor for a financial is 2, and the verdict text says the reading rests on two checks
rather than four - the thinner basis is stated, not hidden behind an identical badge.

**Cause 2 - the lens could not see accounts it already had.** The gates read the screening row,
whose balance-sheet fields come from the annual XBRL fetched live during screening. That fetch
returns nothing for a sizeable minority of stocks while the same figures sit in
`annual_fundamentals`, written from NSE's filing archive by the §32.6 backfill - a different
endpoint that succeeds where the other does not. `CompoundingLensService` now fills gaps from the
latest stored year using §12.8's formulas unchanged. It fills only gaps: a screening-row figure
always wins, so this can turn NOT_MEASURED into a verdict and can never change one that existed.

> **Regression caught during verification, and worth recording.** The first cut selected the
> symbol spelling by the post-fallback result, which let an empty BSE row acquire figures and
> out-rank the full NSE one - **re-creating B-088 exactly**. Measured: NTPC fell PARTIAL to
> NOT_MEASURED, NATIONALUM COMPOUNDER to PARTIAL, ABCAPITAL NO to NOT_MEASURED. The rule is now
> explicit: the fallback fills gaps in the row we chose, it never chooses the row.

**Cause 3 - `DILUTION:HIGH` on three real corporate actions.** Surfacing cause 1 revealed it: with
the floor fixed, HDFCBANK reached the disqualifier check and read **NO** - "a serious question about
the accounts". Its share count went 272 to 548 crore (2019 1:2 split), 558 to 760 (the HDFC Ltd
merger) and 760 to 1539 (the 2025 1:1 bonus). Three shareholder-neutral events, each landing just
off an exact ratio because ESOPs were issued in the same year, so the deliberately tight 0.05%
tolerance (Gotcha 86) could not divide them out - and equity is null for 2019-2023, so the
bonus-vs-raise discriminator could not check. B-066 applied the "cannot tell is not the same as not
a bonus" rule to the branch where the adjustment brings growth under the bar, and **not** to the
branch where growth survives, which fell straight through to the flag.

**Fix**: severity now follows the strength of the evidence, not the size of the number. `HIGH` says
*new money was raised and your stake was watered down* and is only sayable when equity vouches for
it - HIGH disqualifies a stock outright (Gotcha 77) and caps the composite at 54, so it must not
rest on an absence. Where net worth is not on file for enough years the finding is still reported,
as `MEDIUM` with the caveat in its own message. Suppressing the flag entirely was tried and
rejected: it would have silenced genuine serial dilution for every stock without equity data.

**Verification** (2026-09-08): re-screened, HDFCBANK and BANKINDIA now carry `DILUTION:MEDIUM`.
Across the portfolio the column went from **11 of 31 not measured to 6** - HDFCBANK and GULPOLY to
COMPOUNDER, SKYGOLD and NITINSPIN from no reading at all to PARTIAL, BANKINDIA to a real NO. The
remaining 6 (EMCURE, STARHEALTH, RATHIST, PREMIERENE, WAAREEENER, VMM) are recent listings for which
NSE's archive returns `NO_DATA`; "not measured" is the correct answer there and no code change can
alter it. Pinned by 5 new `CompoundingQualityTest` cases and 2 in `ForensicScreenTest`; 556 tests
pass.

**Also fixed alongside**: `FundamentalsBackfillService.nextSymbols` ordered by depth then
alphabetically, so the queue was walked essentially A-to-Z and a holding could wait a fortnight
behind the universe while the portfolio page - the one screen opened daily - read "not measured".
Holdings now lead the queue.

---

### B-089 - NSE's insider feed moved to a new endpoint and the old one kept answering, so Insider Pulse was unmeasurable for four months  `[P1]`  `RESOLVED 2026-09-08`

**Symptom**: `/api/dashboard/data-health` reported `InsiderPulseScore` and `InsiderPulseVerdict` at
**0 of 290 stocks** and, per its `KNOWN_ZERO` expiry rule, escalated it to a PROBLEM saying the
B-074 fix "did not take". The B-074 fix had taken. The cause was upstream and four months old.

**Root cause**: NSE circular `NSE/CML/2026/11` (04 May 2026) moved SEBI PIT Reg 7(2)/7(3) onto the
single filing system through API-based integration between exchanges, **effective 05 May 2026**.
Filings have been published as XBRL under `corporates-pit-gg` ever since - the instance documents
are stamped `PIT V2.0 (30-04-2026)`. The old `corporates-pit` endpoint kept returning HTTP 200 with
its correct pre-May **archive**, so every component reported success while the newest filing in the
database aged past the 90-day pulse window. Same shape as B-017 / Gotcha 72: what died was the
*feed*, not the *history*.

**Measured before the fix**: across all 290 screened stocks, **zero** PIT rows fell inside the
90-day window, though 84 symbols held PIT rows and 887 of those were open-market trades - all older
than the window. Newest insider filing anywhere: `LALPATHLAB 2026-04-30`. Confirmed independently of
the app on a fresh NSE cookie jar: `corporates-pit?symbol=RELIANCE` with `from_date=01-01-2026&
to_date=28-02-2026` returned 4 rows, the identical query for `01-05-2026..08-09-2026` returned 0,
and the newest `intimDt` across 8 probed symbols was `01-May-2026`.

**Blast radius**: the Insider Pulse verdict and score (SPEC §28) were null for every stock from
~2026-06-01. Insider Pulse is shadow-mode (`insider-pulse-actionable: false`), so **no composite was
distorted** - the cost was a dead signal presented as a live one, an IC that would have read "no
signal" indefinitely, and 80 wasted NSE calls a day re-fetching a frozen archive.

**Fix**: ingestion repointed at the PIT V2.0 all-market filing index.
`NseDataService.fetchPitFilingIndex()` reads `corporates-pit-gg?index=equities` (one call, the whole
market) and `fetchPitFilingDisclosures(xmlUrl)` parses each filing's XBRL namespace-unaware,
grouping facts by `contextRef` and treating a context as a transaction when it carries a fact only a
transaction has - rather than hard-coding the `MainI` / `Disclosure1` ids, which are a convention and
not a schema guarantee. The existing `normaliseMode` / `normaliseCategory` / `normaliseType` are
reused because the XBRL spells the same concepts the same way, so one vocabulary covers both eras
and a mode filter fixed once stays fixed in both. The row hash is unchanged, which lets the pre-May
archive and post-May feed share a table without double-counting. Filings are keyed on `appId`
(unique across 2,381 rows), stored on `insider_disclosures.filing_app_id` with a
`SchemaMigrationRunner` entry per Gotcha 74, so each XBRL is downloaded once ever.

**Bonus recovered**: the XBRL states `SecuritiesAcquiredOrDisposedValueOfSecurity` in rupees, which
the old JSON usually omitted - so the size-based half of the verdict runs instead of falling back to
event counts. The two windows also abut exactly (archive ends 2026-05-01, feed begins 2026-05-03),
so the combined record has no gap.

**The check that was missing, now added**: `/api/dashboard/data-health` gained an insider-feed
staleness check keyed on the newest **PIT-sourced** row. It must be PIT-specific: bulk and block
deals arrived every trading day throughout the outage, so a table-level freshness check would have
read "up to date" on every single day of it - **a tripwire watching an aggregate cannot see one
contributing feed die**. WATCH at 7 days of silence, PROBLEM at 21, both well past any holiday
cluster; on the real outage it would have escalated in the last week of May. The capture also now
logs the newest filing date across the **whole market**, so a dead feed is visible even in a week
when none of our own stocks filed.

**Verification** (2026-09-08, after deploy): capture reported `feed has 2383 filings, 456 for our
299 tracked symbols, 1090 new PIT rows, newest filing on the market 2026-09-08`; a second pass took
the remaining 95 filings with `truncated: false` and 285 more rows. **1,375 PIT rows ingested, zero
XBRL parse failures.** Pulse verdicts went from **0 of 290** stocks to **23** - 4
`STRONG_ACCUMULATION` (IRB 0.37% of market cap on 4 buyers, NCC 0.26% on 6, BERGEPAINT 5 promoters,
THANGAMAYL 6), 2 `ACCUMULATION`, 11 `NEUTRAL`, 6 distribution. Data-health went from **2 problems to
0**, with the new feed row reading `Filings still arriving - newest filing 2026-09-07 (1 days ago)`.
Pinned by `InsiderPitFilingTest` (7 cases on real BERGEPAINT facts) and 4 new `DataHealthTest` cases.

**Note on coverage**: the signal will read roughly **7% coverage**, not ~100%, and that is the
honest answer rather than a residual bug - only 54 of 290 tracked stocks had *any* insider filing in
the trailing 90 days, and `null` correctly means "nobody filed", never `NEUTRAL`. Whether a stock
with no filings should leave the coverage *denominator* as not-applicable (Gotcha 88's rule) is a
real question and is deliberately **not** changed here.

---

### B-090 - The B-074 rotation was handed zero slots whenever holdings and candidates filled the budget  `[P2]`  `RESOLVED 2026-09-08`

**Root cause**: `InsiderCaptureScheduler.resolveTargets()` filled the 80-symbol PIT budget in three
stages, and stage 2 (`findTopCandidates`) was allowed to run right up to the cap. Stage 3 - the
rotating universe slice added *for B-074* - was then invoked with `PIT_SYMBOL_BUDGET -
targets.size()`, which is **0**, and `rotatingSlice` returns empty for a non-positive capacity.

**Observed** on the only run since the fix shipped with its new logging (2026-09-08 14:45): *"80
targets (80 from holdings and candidates, **0 from the rotating universe slice**; universe 290
symbols, full cycle ~1 runs)"* - 31 active holdings plus 49 candidates exhausted the budget. The
~286 never-probed stocks B-074 was written to reach were still not reached, on exactly the input
shape that produced B-074. The trailing claim was wrong too: `rotationGroups(290, 0)` hits its
`capacity <= 0` guard and returns 1, so the log asserted a full universe cycle every run while
nothing rotated - **a coverage bug reporting full coverage**.

**Fix**: not a bigger budget or a fairer rotation - both deleted. B-089's all-market filing index
means one call covers every symbol, so there is no budget to ration and no ordering to be fair
about; `PIT_SYMBOL_BUDGET`, `resolveTargets`, `rotatingSlice` and `rotationGroups` are gone.
`MAX_FILINGS_PER_RUN` and a wall-clock deadline remain, but they are **cost ceilings, not sampling**:
anything not reached is picked up by the next run because ingestion is keyed on `appId`. That is the
difference between a cap and a keyhole, and it is why this class of bug cannot recur here.

**Verification**: the first live run hit the cap (400 of 456 filings) and the second took the
remaining 95 with `truncated: false` - work deferred and then completed, not skipped.
`InsiderCaptureRotationTest` was deleted with its subject and replaced by `InsiderPitFilingTest`.

---

### B-091 - The fundamentals backfill's deadline was bounded at one end, so every out-of-hours catch-up silently did nothing  `[P2]`  `RESOLVED 2026-09-08`

**Root cause**: `FundamentalsBackfillService.pastDeadline()` read `now.isAfter(stop)` against
`stop-after: "13:30"`, which is true for the entire rest of the day. `POST
/api/fundamentals/backfill-universe` at 17:00 therefore returned a **successful batch of zero
symbols**, and a missed 11:30 fire could not be made up at all. Found while acting on the missed run
of 2026-09-08, when the app started at 12:42.

The guard's own comment states its purpose: the 14:00 screening and 14:45 insider capture share the
single NSE session. That is a **window**, and after it closes there is nothing to yield to. **This is
B-082 in mirror image** - there the NSE-crunch guard checked only the *start* time and let a run sail
into the window it protected; here it checked only that the window had opened and never that it had
closed. Both come from writing a guard for an app that only ran during market hours.

**Blast radius**: history depth, which gates the turnaround detector, the receivables and
cash-conversion forensic flags, and the B-066 bonus-vs-dilution discriminator. Measured at the time:
44 of 366 stocks at 4+ years, median 1 year, with the batch having run exactly once ever
(2026-09-07). Every missed 11:30 fire was unrecoverable.

**Fix**: the blocked period is now `[stop-after, 15:45)`, 15:45 being the app's scheduled shutdown
and therefore the last moment an NSE-heavy job can fire. The 11:30 batch still stops on reaching
13:30, so the original intent is intact. The rule is extracted as the pure
`inContentionWindow(now, stop)` so it can be tested without the wall clock.

**Verification**: a batch triggered at 17:20 - which previously did nothing - wrote **182 years
across 30 symbols**, `stoppedOnDeadline: false`, pending 336 → 306. Universe depth at 4+ years moved
from 44 of 366 (12%) to **160 of 366 (43.7%)** over four batches run that evening, and the pending
queue from 336 to 216 - the daily 11:30 job converges the rest. Pinned by
`FundamentalsBackfillTest.deadlineBlocksOnlyTheContentionWindow`.

---

### B-088 - An empty BSE screening row shadowed the full NSE one, so five holdings read "not measured" while the screener showed real verdicts  `[P2]`  `RESOLVED 2026-09-07`

**Symptom**: the compounding column added to the portfolio (SPEC 41) read NOT_MEASURED for 16 of
32 holdings, including RELIANCE, NTPC, HDFCBANK and NATIONALUM. The screener, on the same day's
screening run, showed `PARTIAL` for RELIANCE and NTPC and `COMPOUNDER` for NATIONALUM. Two screens,
one lens, opposite answers.

**Root cause**: symbol resolution followed Gotcha 84 - exact, then NSE, then BSE, then bare, first
hit wins - and stopped at the first spelling that had a row at all. Some BSE-keyed rows exist
(written by paths that screen a holding rather than the universe) carrying no balance-sheet figures
whatsoever: no ROCE, no cash conversion, no debt-to-equity. Those rows won the race against the
full NSE row and the lens dutifully reported that nothing could be judged.

A second instance of the same shape: history depth was looked up under the *screening row's* symbol
rather than across spellings, so KAJARIACER claimed one year of accounts when `annual_fundamentals`
holds seven under its NSE symbol.

**Blast radius**: half the portfolio's quality column blank, on the screen the investor was about
to start making decisions from. Worse than merely unhelpful - it was actively misleading in the
direction this codebase cares most about, because "not measured" is the app's way of saying *we
could not look*, and here it was said about businesses that had been looked at that morning.

**Fix**: the first spelling with *figures to judge* wins, in
[CompoundingLensService](src/main/java/com/example/trading/multibagger/CompoundingLensService.java).
Exact-first still decides between two rows that can both answer, so the Gotcha 84 order is intact;
only rows that cannot answer are skipped. If no spelling can answer, the honest NOT_MEASURED is
still reported with a traceable symbol - "screened but unjudgeable" and "never screened" stay
distinct. `depthFor` resolves history depth across the same spellings.

This is not cherry-picking a flattering verdict, and the distinction matters: NOT_MEASURED is the
absence of a verdict, not a bad one, so there is no better answer being selected for. A test pins
that a BSE row which *can* answer is still preferred over the NSE one.

**Verification**: on the live portfolio the counts moved from
`{COMPOUNDER 2, PARTIAL 10, NO 4, NOT_MEASURED 16}` to
`{COMPOUNDER 3, PARTIAL 13, NO 5, NOT_MEASURED 11}` - five holdings recovered a real verdict, and
RELIANCE/NTPC/NATIONALUM now match the screener exactly. KAJARIACER's depth went 1 -> 7 years.
`CompoundingLensResolutionTest` (7 cases) pins all of it.

**Lesson**: "first hit wins" needs to be "first hit that answers the question wins" whenever the
hit can be empty. The same trap is latent anywhere else `SymbolVariants.candidates()` is used to
pick a row rather than merely to find one - worth checking before the next surface reuses it.

---


### B-087 - The data-health screen read each job's schedule from the annotation literal, which for half of them is only a fallback  `[P2]`  `RESOLVED 2026-09-07`

**Symptom**: on its first weekday the new data-health screen (SPEC 44) reported *"Holdings
analysis - one session behind"*, and the same for *Core tiers* and *Holdings history*, at noon on
a Monday. All three were perfectly current. The freshness strip agreed with the screen, showing
*"History: 3 days ago"* in amber.

**Root cause**: `DataHealth.SCHEDULE` carried the times copied out of the `@Scheduled`
annotations. Several of those annotations are property placeholders with an inline default:

```java
@Scheduled(cron = "${holdings.scheduler.analysis-cron:0 30 10 * * MON-FRI}")
public void analyzeHoldings() { ... }
```

The literal in the source is the **fallback**, not the schedule. `application.yml` sets
`analysis-cron: "0 15 15 * * MON-FRI"` - the job runs at **15:15**, not 10:30. The screen
therefore believed a run was due by noon, found the newest row was Friday's, and called three
healthy tables late. Same class of error for the watchlist, which fires at 11:00, 13:00 and 15:00
and is only final after the last of them.

The irony is on the record: the method that built the table carried the comment *"Times are the
cron, taken from the `@Scheduled` methods themselves rather than from the summary in CLAUDE.md -
the summary has drifted before."* Avoiding one stale source by reading a different one that is
also not authoritative.

**Blast radius**: three false alarms every weekday morning, on the one screen whose entire value
is that its alarms are worth believing. Exactly the failure the holiday rule and the grace period
were written to avoid, arriving through a door neither of them watches. No stored data affected -
this was a reporting defect only.

**Fix**: the schedule is now read from the configuration that decides it.

- `ScheduleSpec` gains `cronProperty`; `ScheduleSpec.fixed(...)` marks the two jobs whose crons
  genuinely are literals (`MultibaggerScheduler`, `RecommendationOutcomeScheduler`).
- `DataHealth.resolve(spec, cron)` parses a Spring 6-field cron and returns the spec with the real
  time. A multi-hour field resolves to its **last** fire, because that is when the table is final.
  An absent, blank or unparseable cron leaves the spec untouched - guessing would produce
  confident wrong alarms, which is worse than the bug being fixed.
- `DashboardService.resolveCron` looks the property up in Spring's `Environment`, so the screen
  and the scheduler can no longer disagree.

**Verification**: `DataHealthTest` grew six cases, including `theActualRegression` - holdings
analysis due at 15:15, newest row Friday, asked at noon on Monday, must read OK, and must read
WATCH by Tuesday noon. Also pinned: exactly two specs may be hard-coded, so a third one copied out
of a source file fails the build.

**Lesson**: when a value can be configured, read it from the configuration - not from the default
beside it. A default is not a statement of what is true, in the same way a null is not a zero
(Gotcha 68) and a `style` attribute is not a style that applied (B-070). Worth noting too that
three existing tests broke on this fix because they used a real job's spec as a convenient
fixture for a rule test; they now pin an explicit cron, so correcting a schedule can never again
look like a rule regression.

---

### B-086 - The first dashboard load of every day told the investor the app was not running, while it was running  `[P1]`  `RESOLVED 2026-09-07`

**Symptom**: opening the dashboard showed the offline banner - *"The app is not running right now,
so this page is showing your last saved view... run start-app.bat"* - even though the app was up,
serving, and had been running its schedulers for hours. Reloading a minute later worked fine.

**Root cause**: two independent defects, one on each side, and it took both to produce the message.

1. **Server.** Spring registers the `DispatcherServlet` lazily by default, so the entire MVC stack
   is built on the *first* HTTP request instead of at startup. Measured from
   `logs/trading-app.log` on 2026-09-07:

   ```
   09:03:34  Started IntradayApplication in 37.493 seconds
   11:44:11  Initializing Spring DispatcherServlet 'dispatcherServlet'   <- first request of the day
   11:44:26  Completed initialization in 12396 ms
   ```

   The app had been up for two and a half hours; nothing had made an HTTP request, because the
   schedulers run on `sched-` threads and never touch the servlet. The investor's first page load
   paid the whole 12.4 s, and every parallel fetch on that page queued behind it.

2. **Client.** `api.js` timed out at 8 s and then treated the abort exactly like an unreachable
   server: `const unreachable = err.name === 'AbortError' || err instanceof TypeError`. Both
   produced "the app is not running". The file's own comment two lines above already articulates
   why that is wrong - *"conflating 'endpoint is broken' with 'app is down' sends the user to
   start-app.bat for a problem that restarting will not fix"* - but it was written for the 4xx/5xx
   branch only, and the timeout path never got the same care.

**Blast radius**: every weekday. A Windows scheduled task restarts the app at 09:00, so the first
person to open the dashboard each day got the banner, saw stale cached numbers behind it, and was
told to run a script that would have made things worse (a restart re-arms the same cold start).
Worse than a plain outage: the app looked broken while working, which is exactly the kind of thing
that trains someone to stop trusting the freshness strip they are supposed to read first.

**Fix**:

- `spring.mvc.servlet.load-on-startup: 1` in [application.yml](src/main/resources/application.yml).
  The initialisation cost moves into startup, which happens unattended at 09:00 with nobody
  waiting on it. Startup goes from ~37 s to ~50 s; no user ever sees that.
- `setOnline(next, reason)` in [api.js](src/main/resources/static/js/api.js) now carries
  `'timeout'` or `'unreachable'`, and every call site is labelled - including the POST path, which
  had the same conflation.
- [nav.js](src/main/resources/static/js/nav.js) renders the two cases differently. A timeout now
  reads *"The app is running but did not answer in time... it is still warming up"* and does not
  mention start-app.bat.

**Verification**: after the fix, `Completed initialization` appears in the startup sequence rather
than against an `http-nio-8080-exec` thread, and the first HTTP request made after boot returns in
well under the 8 s client timeout.

**Why it went unnoticed**: it needed the app to sit idle after starting, which only happens on a
real morning - during development something always hits the server within seconds of boot, warming
the servlet before anyone notices. It is also self-concealing: by the time you retry, it is fixed,
so the natural reading is "it was starting up" rather than "there is a defect here". Same family as
B-085 and B-070 - a fault that presents as *plausible-looking output* rather than an exception, and
survives because every layer reports success.

---

### B-085 - The build set no source encoding, so every non-ASCII character in a Java string literal compiled to a replacement character  `[P2]`  `RESOLVED 2026-09-06`

**Symptom**: a new endpoint returned `Measured on no stock <U+FFFD> cause known (B-060)` over HTTP.
The em dash had become a replacement character. Reading the response bytes as UTF-8 yielded U+FFFD
directly, so the corruption was in the class file, not in the transport or the terminal.

**Root cause**: [pom.xml](pom.xml) had no `project.build.sourceEncoding`, so javac read sources in
the platform default - windows-1252 on this machine - while all 304 source files are UTF-8 on disk.
Maven prints a warning about exactly this, and it had been scrolling past in every build.

**Blast radius**: 89 string literals across `src/main/java`, and they are not decoration. They
include email **subject lines** (`TargetHitAlertService`'s target-hit subject leads with an emoji
and carries an em dash), the arrows and bullets in `StockResearchService`'s report bodies, and
`StockResearchController`'s research-email subject. Every one has been reaching the investor's
inbox with replacement characters in it. No number is affected - nothing the app *decides* changes
- but every report has been quietly disfigured for months.

**Fix**: set `project.build.sourceEncoding` and `project.reporting.outputEncoding` to UTF-8 in
[pom.xml](pom.xml). Verified first that all 304 `.java` files decode as valid UTF-8, so turning the
setting on cannot re-interpret an existing file - had any file genuinely been saved as cp1252, this
change would have corrupted it in the other direction.

**Verification**: after a clean rebuild, `GET /api/dashboard/data-health` returns a real em dash and
a UTF-8 decode of the response round-trips with no replacement characters.

**Why it went unnoticed**: nobody reads their own email subject line character by character, and a
lone box-shaped glyph in an HTML report looks like a font problem rather than a build problem. Same
family as B-070: a defect that renders as *slightly wrong output* rather than an exception survives
indefinitely, because every layer reports success. New code in `com.example.trading.integrity` is
deliberately pure ASCII anyway - a build setting is the right fix, but not worth depending on twice.

---

### B-084 - Re-importing a narrower CSV blanked every figure the second sheet omitted  `[P1]`  `RESOLVED 2026-09-06`  `RECONSTRUCTED`

> Reconstructed after the 2026-09-06 truncation. The fix is in the code; the original entry's
> verification output and line links are lost.

**Root cause**: the CSV history import copied figures with unconditional setters, so a column absent
from the second file arrived as `null` and erased a real figure already stored.

**Fix**: `FundamentalsHistoryService.copyFigures` uses `setIfPresent` throughout - the B-046 fix
applied to the import path as well as the XBRL path. The import can therefore add but never
overwrite, which is why `DELETE /api/fundamentals/history` is now the only way to correct a wrong
imported figure.

---

### B-083 - A `@Column` annotation sat above the wrong field, so Hibernate applied `source`'s constraints to a `Boolean`  `[P3]`  `RESOLVED 2026-09-06`  `RECONSTRUCTED`

> Reconstructed after the 2026-09-06 truncation.

**Root cause**: in `AnnualFundamentalsEntity` a `@Column(nullable = false, length = 16)` intended for
`source` was placed above `consolidated`, binding a string's constraints to a boolean.

**Fix**: the annotation moved to `source` and deliberately *without* `nullable = false` - B-026's
lesson in reverse, since `ddl-auto=update` never relaxes a constraint it once created.

---

### B-082 - The NSE-crunch guard checked only the start time, so a run begun at 09:35 sailed through the window it was written to protect  `[P2]`  `RESOLVED 2026-09-06`  `RECONSTRUCTED`

> Reconstructed after the 2026-09-06 truncation.

**Root cause**: `requireOutsideNseCrunch` tested only the moment the caller asked. A backfill started
at 09:35 therefore ran straight through the 09:45 FII/DII fetch and the 10:00 report - the exact
interference the guard existed to prevent.

**Fix**: bulk loops check the deadline **between symbols** and return what they have. The general
rule is Gotcha 101's: the reason for a guard is contention, so the guard must cover the contention,
not the moment of asking.

---

### B-081 - The annual-archive backfill said "it is paced" and there was no pacing anywhere in the path  `[P1]`  `RESOLVED 2026-09-06`  `RECONSTRUCTED`

> Reconstructed after the 2026-09-06 truncation.

**Root cause**: `/backfill-holdings` documented itself as paced while both the per-year archive loop
and the per-symbol holdings loop were tight - roughly 360 unthrottled requests per run against the
host that has already permanently walled `/api/quote-equity` (B-018). The only `Thread.sleep` in
`src/main/java` was in `DailyCandleCache`, and that is for Kite.

**Fix**: `NseDataService.pace()`, a **static** process-wide gate, for the same reason the Kite gate
is static (Gotcha 23): two independently-paced loops on two scheduler threads each respect their own
budget and together break the real one. A cached filing skips the delay; single interactive calls
are not gated.

---

### B-079 - A removed scoring dimension stayed on the dashboard, so every radar drew an empty axis and claimed the analysis was incomplete  `[P2]`  `RESOLVED 2026-09-05`  `RECONSTRUCTED`

> Reconstructed from CLAUDE.md Gotcha 98 after the 2026-09-06 truncation.

**Root cause**: Sector Tailwind left the composite on 2026-09-03; the weights, entity and docs
followed, the front end did not. `DIMENSIONS` in `page-screener.js` and `page-stock.js` still listed
`sectorTailwindScore`.

**Blast radius**: for three days every stock drew an eight-spoke radar with one permanently empty
axis, captioned "7 of 8 dimensions measured" - including stocks where all seven *were* measured,
because the caption's `8` was a literal so `measured < 8` was always true. This **inverts** the rule
the UI exists to enforce (SPEC 21 rule 7): a null must read as *could not measure*, and here a
*deleted* dimension was shown as an unmeasured one, telling the investor the analysis was incomplete
when it was complete.

**Fix**: dimension removed from both front-end lists; the count derives from `DIMENSIONS.length`
rather than a literal.

---

### B-077 - A signal-gated accumulation plan was accepted and could never fire  `[P2]`  `RESOLVED 2026-09-05`  `RECONSTRUCTED`

> Reconstructed from CLAUDE.md Gotcha 96 and SPEC 8.2 after the 2026-09-06 truncation.

**Root cause**: `SIGNAL_GATED` was accepted and persisted while `AccumulationReminderService`
evaluated only SIP dates and price-ladder rungs, so the plan never reminded and nothing said so.

**Fix**: **refuse the mode, not wire it a trigger** - a tranche fired by a signal is a buy signal
wearing a plan's clothes, which SPEC 19 and SPEC 20 rule 10 bar. The refusal returns **422 with the
reason in the body** (a thrown status alone arrives bare - the B-049 lesson); the reminder service
**WARNs** on a signal-gated row rather than skipping it; and `MODE_SIGNAL_GATED` is kept so a plan
written before the guard still reads back. Pinned by `AccumulationModeTest`.

---

### B-076 - SPEC sections cited across the repo were missing from SPEC.md, and a scheduler was documented with the wrong cron  `[P2]`  `RESOLVED 2026-09-05`  `RECONSTRUCTED`

> Reconstructed from CLAUDE.md after the 2026-09-06 truncation.

**Root cause**: SPEC 13 (universe), 14 (reports), 15 (the schedule) and 16's heading were cited by
SPEC 3.4, 20, 21 and CLAUDE.md while absent from SPEC.md, so a reader had to re-derive the schedule
from the code. Separately, CLAUDE.md claimed `TokenManagementService` ran at 08:35 as a pre-market
scheduler; its cron is `0 45 9 * * MON-FRI`, an in-window recovery for the startup login.

**Fix**: sections restored; the cron claim corrected. The 08:35 error mattered because it made
CLAUDE.md say a pre-market scheduler still existed after the last one was deleted.

---

### B-074 - Insider Pulse produced a verdict for no stock at all  `[P1]`  `RESOLVED 2026-09-05`  `RECONSTRUCTED`

> Reconstructed from CLAUDE.md Gotcha 94 after the 2026-09-06 truncation.

**Root cause**: the daily capture filled its 80-symbol budget from holdings plus `findTopCandidates`
- a **verdict-filtered** query - leaving ~286 of 295 screened stocks never probed.

**Blast radius**: 0% coverage, so the signal's Information Coefficient would have read "no signal"
indefinitely. Nothing threw, nothing logged an error, and every component behaved exactly as
specified: the per-stock failure sat at `log.debug` and `InsiderPulse.toScore()` correctly mapped
null to null. Third instance of one bug - Institutional Interest (constant 40, three months) and
monthly RSI (constant 50.0, whole universe) were the first two.

**Fix**: rotate a slice of the **whole** universe daily, derived from the day of the year rather
than a stored cursor, and **stride** through the score-ordered list rather than taking a contiguous
run - a contiguous slice would probe strong stocks one day and weak ones the next, making a
verdict's coverage correlate with the day it was taken. Pinned by `InsiderCaptureRotationTest`.

**Follow-up**: this is the bug that motivated the data-health screen (SPEC 44) - the coverage check
now reports a zero-coverage signal on sight, and `KNOWN_ZERO` escalates it back to a PROBLEM if a
screening run later than this fix still reads zero.

---

### B-073 — Removing an endpoint under `/api/research` did not 404 — it silently ran the expensive one  `[P2]`  `RESOLVED 2026-09-03`

**Symptom**: right after `GET /api/research/market-direction` was deleted (B-072), calling it
returned **200**, not 404. The live log showed why:

```
API: Deep stock research requested for market-direction
Stock Research: AI service ... unavailable
```

`GET /api/research/{symbol}` is a **catch-all** over the most expensive operation in the API — a
15-dimension research pass plus an AI call plus an **email** (CLAUDE.md gotcha 17). Spring routed
the retired path straight into it, so a stale link or a typo ran a full research pass on a "stock"
named `market-direction`. It degraded quietly here only because `AI_API_KEY` was unset; with AI
configured it would have spent an AI call and emailed a research note about a company that does
not exist.

**Why this class matters**: the failure is *invisible on the way in*. Nothing errors, the caller
gets 200, and the cost is paid in an outbound email and an API bill. Every removal under a path
that has a `{pathVariable}` sibling has this shape — it is not specific to market-direction.

**Fix**: `StockResearchController.looksLikeSymbol()` runs **before any work**, and a non-symbol
path gets a 404 whose body says what was expected. Lower-case is the discriminator: every real
tradingsymbol is upper-case (`NSE:RELIANCE`, `BAJAJ-AUTO`, `M&M`, `NSE:NIFTY 50`), while every
sibling path under `/api/research` is lower-case kebab (`market-direction`, `capital-efficiency`,
`shareholding`). Explicit mappings still win over the catch-all, so `/discover` and
`/levels/{symbol}` are unaffected — verified live, both still 200.

**Pinned by** `ResearchSymbolGuardTest` (3 cases): every symbol shape the app uses is accepted;
the actual bug plus all ten current and plausible sibling paths are refused; blank / letterless /
oversized input is refused.

**Verification**: `GET /api/research/market-direction` → **404** (was 200);
`/api/research/discover` → 200; `/api/research/levels/NSE:RELIANCE` → 200. 406 tests green.

---


### B-072 — Market Direction predicted the day for a decade-horizon portfolio, and was never scored  `[P2]`  `RESOLVED 2026-09-03` (by removal)

**Symptom**: two emails a day (09:30 and 12:30) declaring the market STRONGLY_BULLISH through
STRONGLY_BEARISH with a confidence percentage, in an app whose mandate is 1–3 year holdings. Two
faults:

1. **Never measured.** It was not registered as a `RecommendationTracker` source, so SPEC §23 had
   no hit rate, no excess return and no Information Coefficient for it after months of running.
   Same class as B-071's breakout scanner, minus even the private scoreboard.
2. **Actively counter-productive framing.** Telling a long-term investor the market looks bearish
   invites the one behaviour §35 (core holdings) and B-056 exist to suppress — selling a sound
   business because of near-term weather.

**Found while removing it — the more useful defect**: Market Direction was the last consumer of a
chain that had already been dead in every meaningful sense.

- `GlobalMarketDataService` and `MarketNewsSentimentService`: no other caller.
- The entire `regime/` package: `MarketRegimeDetector`'s only caller was Market Direction. It had
  survived the 2026-05-24 and 2026-08-28 removal passes on an explicit note — *"kept — still used
  by Market Direction"* — which was true, and load-bearing on exactly one edge.
- `KiteInstrumentsService`: its only remaining caller was
  `MarketRegimeDetector.getNearestFuturesSymbol`. It downloaded a **15–40 MB instruments CSV at
  every application start and again at 08:30 every day**, needing a 50 MB WebClient buffer and a
  5-minute 429 back-off, to serve one method that served one service that nobody measured. The
  earlier belief that `NseDataService` also needed it was wrong: that file only *mentions* it in a
  comment.

**Fix**: removal (user decision, 2026-09-03). Deleted `intelligence/MarketDirection{Service,
ReportService,Scheduler}`, `intelligence/GlobalMarketDataService`,
`intelligence/MarketNewsSentimentService`, the whole `regime/` package (4 files),
`broker/kite/KiteInstrumentsService`, `GET /api/research/market-direction`, and the
`trading.regime.*` config block. **10 files, ~1,680 lines, 2 scheduled jobs.**

**Two side benefits worth recording**:
- The monthly `benchmark-symbol` chore is gone. An expired NFO contract used to make ADX read 0 and
  break regime detection silently (legacy gotcha 6) — a standing maintenance trap, now unreachable.
- `KiteInstrumentsService` 08:30 was one of **two** jobs grandfathered out of the SPEC §3.4
  market-hours rule. Only `TokenManagementService` 08:35 remains, so the rule now has a single
  exception instead of a pair.

**Rule added** (SPEC §39.3 rule 5): *when a component is kept alive by a note naming its one
remaining consumer, that note is a removal candidate, not a justification.*

**Verification**: 403 tests green; clean boot, 0 errors; `GET /api/research/market-direction` → 404;
no instruments CSV download in the startup log.

---


### B-024 / B-025 — The sector-reversal engine and the Sector Tailwind dimension it fed  `[P2]`  `RESOLVED 2026-09-03` (by removal)

**Symptom (B-024)**: SECTOR_REVERSAL's Information Coefficient was **negative at every horizon** —
−0.163 @30d, −0.195 @90d on horizon-accurate outcomes (post-B-028). A higher upside score predicted
a *worse* realised return. Suppressed from the alert email on 2026-08-25 (`actionable: false`) while
the scan, DB writes and accuracy capture carried on so the engine kept being scored.

**Symptom (B-025)**: the 8%-weighted Sector Tailwind dimension emitted **two distinct values** over
the 82 stocks its hardcoded sector map covered — 40 (52 stocks) and 50 (30) — sd 4.82, below the
collapse threshold, with panel IC −0.009 and correlation to the composite −0.07. The §38.2 coverage
vector, computed independently, agreed: 30% coverage, sd 4.7, `collapsed = true`.

**Why they close together**: they were one feature. `scoreSectorTailwind` awarded +30 for
"sector is reversing", read straight from `sector_reversal_signals` — the table the negative-IC
engine wrote. The dimension's largest single input was the engine measured to be counter-predictive.

**Fix**: removal rather than repair (user decision, 2026-09-03 — *"remove the feature which is not
giving the desired results"*). Deleted `scanner/sector/` (8 files, 3,582 lines), `SectorScannerController`,
the sector-picks performance report, the Market page panel, Deep Research dimension 7, the sector arm
of `SignalPerformanceTracker`, the `trading.scanner.sector-reversal.*` config block, and the whole
Sector Tailwind dimension (`scoreSectorTailwind`, `fetchSectorReversalStatus`, `mapSectorName`, the
`sectorReversals` parameter, the weight key, its `Dim` entries in the variance tripwire and the
coverage vector). See [SPEC.md §39](SPEC.md).

**The weight**: 0.08 redistributed **in proportion** to what the other seven dimensions already held
(0.18/0.92 → 0.20, 0.12/0.92 → 0.13, 0.13/0.92 → 0.14, 0.10/0.92 → 0.11, 0.15/0.92 → 0.16; sum
exactly 1.00), never reallocated by IC. B-025's own closing line said *"do not reallocate the weight
on this evidence alone (Gotcha 27)"* — removing a dimension that measures nothing is a different
decision from moving weight between dimensions that do, and only the first is supportable on ~5
independent periods. **B-023 stays open and unaffected.**

**Kept deliberately**: `SectorReversalEntity`/`Repository` and every row already written. The negative
IC above is the evidence for this entry; a funnel that deletes its losers cannot be judged (SPEC §25.1).
`multibagger_scores.sector_tailwind_score` is likewise retained and simply stops being written —
historical rows keep their values, new rows are null, which is the honest reading (Gotcha 21).

**Verification**: `MULTIBAGGER_CODE_REVISION` → 2, so pre- and post-removal composites cannot be
compared as one engine (SPEC §38.1). Boot log confirms
`Multibagger scoring weights validated: sum = 1.000 across 7 dimensions`. 403 tests green
(the 3 SectorTailwind characterisation cases went with the dimension; the defect they documented is
quoted in SPEC §39.2 so the evidence outlives the code). `/api/sector-scanner/latest-results` → 404.

---

### B-071 — The breakout scanner graded its own homework, and was a fifth answer to the buy-timing question  `[P1]`  `RESOLVED 2026-09-03` (by removal)

**Symptom**: two distinct defects in one chain, found while auditing what the app measures.

1. **A private scoreboard.** `SignalPerformanceTracker` scored breakout picks on whether they hit a
   target or a stop within days. The breakout scanner was **never registered as a
   `RecommendationTracker` source**, so SPEC §23 — the sanctioned loop, which measures excess return
   over the screening universe at 30/90/180/365 days and reports an IC — had *nothing* on it in four
   months of running. The number the app displayed for it came from a scheme it wrote for itself,
   with a holding period of days inside an app whose mandate is 1–3 years.
2. **A fifth buy-timing surface.** The Market page's breakout panel printed its own entry,
   stop-loss and target beside a screener row that could say AVOID — exactly the shape of B-062,
   B-065 and B-069, on the one surface the 2026-09-02 centralisation (`HoldingsViewDecorator`,
   Gotcha 85) did not cover.

**Related dead code found in the same audit**: `SignalTrackingService` — its two writers
(`recordExecutedSignal`, `recordRejectedSignal`) had had **zero callers since 2026-05-24**, when
`TradingScheduler` and `OrderExecutionService` were deleted. The `signal` table therefore took no
rows for three months while `updateHypotheticalPnL` ran **every 30 seconds** (~720 transactional
queries a trading day against a permanently empty table) and six endpoints served summaries of it.
And `MarketIntelligenceService` keyword-matched Pulse headlines into BUY/EXIT/CAUTION suggestions
4×/day whose **only** consumers were the two emails being deleted.

**Fix**: removal (user decision, 2026-09-03). Deleted `scanner/Breakout{ScannerService,
ScannerScheduler,ReportService}`, `persistence/BreakoutSignal{Entity,Repository}`, the entire
`analytics/` package (`SignalTrackingService`, `SignalPerformanceTracker`, `SignalTrackingIntegrator`,
`PerformanceReportingService`, entity + repository), `intelligence/MarketIntelligenceService` +
`MarketSuggestion{Entity,Repository}`, `persistence/Signal{Entity,Repository}`, 10
`/api/trading/breakout/*` endpoints, 6 `/api/trading/analytics/*` endpoints, 14 of 17
`/api/performance/*` (survivors became `MarketNewsTriggerController`), the morning briefing's
breakout + tracked-signal sections and their AI-context arms, Deep Research dimension 6, the Market
page breakout panel, the Accuracy page "signals being tracked" strip, three `DataCleanupScheduler`
arms with their retention keys, and the breakout / analytics / intelligence config blocks.

**Blast radius before the fix**: the investor could read a breakout entry price that contradicted
the screener's verdict on the same stock, and a "performance" email whose numbers had no relationship
to the accuracy report sent three days later.

**Rule added** (CLAUDE.md gotcha 25, SPEC §39.3): *a feature that scores itself is not measured.* If
a pick is worth showing, register it with `RecommendationTracker`.

**Verification**: 403 tests green; clean boot, 0 errors, startup 26.4 s → 18.6 s; six scheduled jobs
fewer; all 10 dashboard pages render with content (headless DOM check — HTML 200 alone is not
evidence, Gotcha 41); `/api/trading/breakout/summary`, `/api/performance/summary` and
`/api/trading/analytics/summary` all → 404.

---


### B-067 — Holdings ML emitted SELL/STRONG_SELL for every holding it did not discard, and nothing could have caught it  `[P1]`  `RESOLVED 2026-08-28` (by removal)

**Symptom**: On 2026-08-28 the recommendation model produced raw scores 0.029–0.257 across seven holdings. Three fell below the 0.10 "uncalibrated" guard and silently took the rule-based value; the other four passed the guard and hit the fixed cuts in `HoldingsMLService` (≤0.2 → STRONG_SELL, ≤0.4 → SELL): INFY 0.106 and HINDALCO 0.127 → **STRONG_SELL**, GRANULES 0.216 and VMM 0.257 → **SELL**, while the rule engine said BUY/STRONG_BUY for the same stocks. The daily "ML Insights" email then presented these as an "ML/Rule Divergence" table.

**Root cause**: (1) `recommendation.json` was `binary:logistic` ("BUY-or-not") re-expanded into six classes by probability cuts; (2) the fallback path still set `available=true`, so `mlRecommendation` silently equalled the rule-based value; (3) no component measured ML accuracy — `RecommendationTracker` never covered it, and the only validation was the Python script's random `train_test_split` on a 1,694-row CSV with **no symbol/date columns** (daily snapshots of ~33 holdings → adjacent-day leakage), whose printed metrics rolled out of the 1-day log (B-008); (4) rule-engine outputs (`current_overall_score`, `current_recommendation`) were model *inputs*; (5) the 30-day ±4% label is the wrong horizon for a 1–3-year mandate; (6) the retrain counter was in-memory and reset at the daily 09:00 restart, so the models were retrained every day regardless.

**Blast radius**: the "ML Insights" section of the daily Analysis email (every holding shown as high-risk / diverging), the `ML: …` suffix in `holdings.analysis_notes`, `holdings.blended_score` (60% weight to the ML value, fed into the Deep Research prompt as fact). The stored `holdings.recommendation` was never overridden, so exit alerts, core-holdings gates and tax-aware tables were not affected.

**Fix**: removal rather than repair (user decision, 2026-08-28). Deleted `src/main/java/com/example/trading/ml/` (parser, `HoldingsMLService`, feature extractor, anomaly detector, training collector, retrain service, two entities + repositories), `scanner/sector/ml/` (the sector-reversal success model — its label was the suppressed B-024 engine's own target hit), `models/`, `training_data/`, `scripts/train_*.py` + generators, `.claude/skills/ml-retrain-verify`. Stripped callers: [HoldingsAnalysisService.java](src/main/java/com/example/trading/holdings/HoldingsAnalysisService.java) (ML block + `applyMLPredictions`), [HoldingsReportService.java](src/main/java/com/example/trading/holdings/HoldingsReportService.java) (`buildMLInsightsSection` + divergence helpers, both email paths), [StockResearchService.java](src/main/java/com/example/trading/ai/StockResearchService.java) (ML lines in the holdings prompt block), [TradingController.java](src/main/java/com/example/trading/api/TradingController.java) (`/holdings/relabel-training`, `/holdings/train-models`), [HoldingsEntity.java](src/main/java/com/example/trading/persistence/HoldingsEntity.java) (11 `ml*`/anomaly/blended fields — DB columns left orphaned, `ddl-auto=update` never drops), [SectorReversalScheduler.java](src/main/java/com/example/trading/scanner/sector/SectorReversalScheduler.java) + [EarlyUpsideScanner.java](src/main/java/com/example/trading/scanner/sector/EarlyUpsideScanner.java) (prediction fields, ML table variant), [DataCleanupScheduler.java](src/main/java/com/example/trading/scheduler/DataCleanupScheduler.java) / `DataCleanupConfig` (two cleanup arms + three retention keys), `application.yml` (`trading.ml.*` incl. the dead trap block, `trading.scanner.sector-reversal.ml.*`, three cleanup keys).

**Verification**: `mvn compile` clean; `mvn test` green; app boots with no `ml`/`XGBoost` log lines and the 15:18 Analysis email has no "ML Insights" section. Grep `getMl|setMl|trading\.ml|ml\.holdings|sector\.ml` over `src/` returns nothing.

**Supersedes**: B-002, B-007, B-015 remain as history of why the models were never trustworthy. If ML is ever revisited, SPEC §25.5 governs: target = 180/365-day excess return on the screening universe, walk-forward validation, IC-measured in shadow mode.

### B-066 — A bonus issue was reported as serial dilution, forcing AVOID on three holdings  `[P1]`  `RESOLVED 2026-08-28`

**Symptom.** The investor spotted it: the new "Still good to buy?" column said **AVOID** while the
Signal column said **BUY / STRONG_BUY** on the same row. Four holdings carried
`DILUTION:HIGH` — BEL, MAZDOCK, NMDC and BANKINDIA. Three of the four were bonus issues:
BEL 243.66 → 730.98 (**exactly 3.0000x**, a 1:2 bonus), MAZDOCK 20.169 → 40.338 (**exactly
2.0000x**, 1:1), NMDC 293.07 → 879.18 (3x to 0.003%). A bonus dilutes nobody — every holder's
proportion is unchanged and the price adjusts to match.

**Root cause — an inverted default on missing data.** `checkDilution` computed a share-count CAGR
on the raw series and then asked `isBonusOrSplit()` whether a bonus explained it. That test asks
the right question (did new money arrive?) but needs **four years of equity and profit**, and
`series()` returns an empty list when *any* single year is null. BEL's oldest equity year is null,
so the test returned `false` — whose comment read *"cannot tell — let the flag run"*. "Cannot tell"
was thereby converted into "not a bonus", and the screen's most serious flag fired on the strength
of absent evidence. This is the exact inversion Gotcha 44/68 exists to prevent, reaching the
investor as a recommendation rather than as a blank.

**Blast radius.** `DILUTION:HIGH` carries a −5 penalty on the composite, and after B-065 a HIGH
forensic flag forces `AVOID` in the buy-timing column on **every** surface — holdings, watchlist
and screener. Three sound PSU holdings were being told "avoid, the accounts have a red flag" on a
shareholder-friendly corporate action. It also depressed their composite for as long as the flag
has been stored.

**Fix.** Corporate actions are now divided out of the share series *before* any growth rate is
taken (`adjustForCorporateActions`), the same adjustment one makes to a price series. The
discriminator is arithmetic rather than accounting, so it needs no equity data: **a bonus or split
multiplies the count by an exact simple ratio** (2, 3, 3/2, 5/4) because it is defined as a ratio
of shares, whereas money raised by selling stock lands on an arbitrary number. Equity remains
authoritative wherever it can be answered — if net worth grew by more than retained profit, cash
did arrive and the step is not treated as a bonus. When an action is found and the adjusted series
is flat, an **INFO** flag (`CORPORATE_ACTION`, penalty 0, a stop on no screen) records what was
removed, so a reader can distinguish an adjusted series from one that never moved (Gotcha 44).

**The tolerance is the load-bearing parameter, and the first cut got it wrong.** At 0.5% the grid
of simple ratios is dense enough to swallow real capital raises — BANKINDIA's government infusion
and QIP (327.766 → 410.431 → 455.341) sit **0.18% from 5/4 and 0.15% from 10/9** and were cleared
as bonus issues on the first run of the fix, which would have reported a genuinely diluting bank as
clean. A true bonus is exact to the precision stored (NMDC deviates 0.003%), so the tolerance is
**0.05%**: 15x inside for the real actions, 3x outside for those raises. BANKINDIA correctly keeps
its `DILUTION:HIGH` flag — of the four, three were false positives and one was right.

Files: [ForensicScreenService.java](src/main/java/com/example/trading/fundamentals/ForensicScreenService.java).
Pinned by `ForensicScreenTest`: the BEL null-equity case, the near-miss BANKINDIA ratios, NMDC's
rounding, a buyback never being rewritten, and a bonus not laundering dilution alongside it.

**Verification.** `GET /api/fundamentals/forensics/{symbol}` after redeploy: BEL, MAZDOCK and NMDC
report `CORPORATE_ACTION:INFO` naming the multiple and **no** DILUTION flag; BANKINDIA still
reports `DILUTION:HIGH`. The stored `multibagger_scores.forensic_flags` refresh at the next 14:00
screening, at which point the holdings column stops saying AVOID for the three.

**Lesson.** Two of them. A guard that cannot run must not hand its caller a boolean that reads as
"no problem found" — `isBonusOrSplit` returning `false` meant both "I checked, it is not a bonus"
and "I could not check", and only one of those justifies a HIGH flag. And when a heuristic replaces
missing evidence, its tolerance decides what it silently absorbs: the difference between catching
three false positives and manufacturing a fourth was 0.15 of a percent.

### B-065 — The watchlist verdict flattened forensic severity, so a medium note read as "avoid"  `[P2]`  `RESOLVED 2026-08-28`

**Symptom.** Found the moment the same rule table was pointed at the portfolio (SPEC §6.5): **15 of
31 holdings** came back `AVOID`, and three of them — INFY, BHARTIARTL, HINDALCO (composite 71) —
on nothing worse than `receivables:medium`. The screener called those same stocks a caution on the
same flag string, on the same day.

**Root cause.** Gotcha 77 was fixed in `ScreenerTimingVerdict` in August and never applied to
`BuyTimingVerdict`. Its `firstRedFlag()` skipped only `INFO`/`NONE`/`CLEAN` and treated everything
else as disqualifying, so `CODE:MEDIUM` triggered the same `AVOID` as `CODE:HIGH`. Two engines had
their own copy of the severity parser; one got fixed and the other did not — the duplication *was*
the bug, not an aggravating factor.

**Blast radius.** Every watchlist row since SPEC §37 shipped (2026-08-27) and, for one day, every
holding: a stock with a medium-severity note was told "avoid", the strongest word the vocabulary
has, while the screener said "worth a look". The investor sees both screens.

**Fix.** New `fundamentals/ForensicSeverity` is the **single** parser both engines call. HIGH →
`AVOID`; MEDIUM → `HOLD_OFF` naming the flag ("worth checking before you add, though it is not
disqualifying on its own"); INFO → not a stop. `ScreenerTimingVerdict`'s private copies now
delegate to it. One deliberate strengthening: a token with **no parseable severity** grades
`UNKNOWN` and cautions, where the screener's old parser silently downgraded it to INFO —
unknown is not "nothing" (Gotcha 21/44/68).
Files: [ForensicSeverity.java](src/main/java/com/example/trading/fundamentals/ForensicSeverity.java),
[BuyTimingVerdict.java](src/main/java/com/example/trading/watchlist/BuyTimingVerdict.java),
[ScreenerTimingVerdict.java](src/main/java/com/example/trading/multibagger/ScreenerTimingVerdict.java).

**Verification.** After redeploy the same 31 holdings return 9 AVOID (all `:high` flags or a
composite under 50) and the three medium-flag holdings read `HOLD_OFF` naming the flag.
`BuyTimingVerdictTest` gained the MEDIUM, UNKNOWN and worst-wins cases; the pre-existing
"a forensic flag beats a perfect chart" case was **deliberately changed** to use `DILUTION:HIGH` —
the old assertion pinned the defect.

**Lesson.** Two copies of a parsing rule are two places for it to be wrong, and only one of them
gets fixed when someone finds the bug. The tell was available before the symptom: Gotcha 77 ends
with "anything else reading `forensicFlags` should check what it is doing with severity", and
there was exactly one other reader.

### B-064 — Thesis decay read a universe-wide score shift as a per-stock thesis break  `[P2]`  `RESOLVED 2026-08-28`

**Symptom.** The investor found it: ASIANPAINT showed *Good entry* on the screener, and the moment
it was added to the watchlist the verdict was `HOLD_OFF — Thesis is decaying: composite moved -11
in 30 days`. The stock's own history (85 on 20 Aug → 70 on 27 Aug) supported the reading; the
universe did not — RELIANCE 53→22, TCS 63→44, INFY 70→57, TATAPOWER 42→29 over the same dates, and
the **universe median fell 74 → 65.5**. Every stock "decayed" at once because the *scale* moved
(the 22–26 Aug run of scoring changes: B-018/B-019, the shadow signals, the forensic cap), not
because any thesis did.

**Root cause.** `HoldingsDecayService` compared a stock's composite only to its own value 30/60
days earlier. A composite is not a fixed scale — a scoring-engine change or a broad market fall
moves every score on the same day — so an absolute delta cannot tell "this business weakened"
from "the ruler changed". The grade-step rule had the same defect (A+ → B+ counted as two steps
when the whole universe slid one band).

**Blast radius.** Everything that reads the decay verdict: the watchlist buy-timing rule 5
(`HOLD_OFF`), the daily/weekly holdings email "Thesis Drift Alerts" table, the holdings dashboard
table, the `/api/dashboard/summary` decay count, and the **core-holdings G5 gate** (decay must be
`INTACT`/`WATCH`) — so since 23 Aug a compounder could have been soft-demoted from CORE for a
number that described the engine, not the company.

**Fix.** Decay is now classified on the stock's move **minus the paired median move of every
symbol screened on both dates** (`relativeDelta30d/60d`; `universeDelta30d/60d` reported alongside
the raw delta). Grade steps are read on the shift-adjusted 30d-ago score. When fewer than
`MIN_PAIRED_SYMBOLS` (30) symbols pair up the shift is **null — not zero** — and the raw delta is
used with the reason saying "universe shift not measured". Reason lines now quote all three numbers
("Score −3 vs peers over 30d (raw −11, universe −8)"), and an INTACT verdict whose raw delta fell
explains why it is still INTACT. Consumers: the watchlist passes the relative delta into
`BuyTimingVerdict`, the email and `page-holdings.js` gained a "Δ 30d vs peers" column and sort on it.
Files: [HoldingsDecayService.java](src/main/java/com/example/trading/holdings/HoldingsDecayService.java),
[WatchlistTrackingService.java](src/main/java/com/example/trading/watchlist/WatchlistTrackingService.java),
[BuyTimingVerdict.java](src/main/java/com/example/trading/watchlist/BuyTimingVerdict.java),
[HoldingsReportService.java](src/main/java/com/example/trading/holdings/HoldingsReportService.java),
[page-holdings.js](src/main/resources/static/js/page-holdings.js). Pinned by `HoldingsDecayRelativeTest`.

**Verification.** After redeploy `GET /api/watchlist/item?symbol=NSE:ASIANPAINT` reports
`decayVerdict` ≠ `DECAYING` with `universeDelta30d` ≈ −8 and the verdict no longer citing decay;
`GET /api/trading/holdings/decay` shows the `relativeDelta30d` column populated for every holding
in the universe.

**Lesson.** A delta on a score that the engine itself can re-scale is only meaningful against the
same delta for the population. Same family as B-047 (a quarter filed as a year) and Gotcha 78 (a
constant read as a measurement): the number looked exact and described the wrong thing.

### B-062 — The screener called round-trips pullbacks, and disagreed with the watchlist  `[P2]`  `RESOLVED 2026-08-28`

**Symptom.** Reported by the investor: a stock showing **"Good entry"** on the screener said
**"wait for a dip"** the moment it was added to the watchlist. The stock was GALAXYSURF; GNFC
disagreed in the other direction.

**Two defects, one report.**

*(a) The rule was miscalibrated.* The screener's BUY_NOW fired on "quality ≥ 65, more than 10%
below the 12-month high, trend not falling" and never asked **where in its range** the price sat.
GALAXYSURF was 13% below its high *and* 52.6% above its low — 80% of the way up its 52-week range.
It had fallen and already bounced back. On the live 2026-08-27 run **50 of 56 BUY_NOW rows were in
the top half of their range**, so this was the normal case, not an edge. `priceVs52WeekLow` was
already on the Input record and was never read — an unused input that should have been a smell.

*(b) Two engines answered one question in one vocabulary.* The watchlist verdict is computed from
live **daily** RSI-14 and distance from **EMA-50**; the screener from **weekly** RSI and distance
from the 52-week high, as of the last screening. GALAXYSURF was 13% below its 12-month high and 11%
above its 50-day average — both readings correct, describing different timeframes. Correct on both
sides is still a defect when the investor is shown contradictory answers in identical words.

**Blast radius.** The column's whole purpose is entry timing, and it was systematically optimistic:
89% of its strongest verdict went to stocks that had already run. A beginner acting on "Good entry"
would have been buying extensions, which is the precise failure the column was added to prevent —
and the same family as B-056, where a momentum rule flagged compounders while they ran.

**Fix.** (a) `ScreenerTimingVerdict.rangePosition(aboveLow, belowHigh)` gates BUY_NOW at 70, the
measured median of the 294-stock universe rather than an assumed level; above it the verdict is
ACCUMULATE and the reason states the position. BUY_NOW went 56 → 28. (b) `DashboardService`
prefers the watchlist verdict for any tracked symbol, tagged `buyTimingSource=WATCHLIST` and
surfaced in the cell tooltip; the fallback path logs at WARN and names what it will look like.

**Verification.** `ScreenerTimingVerdictTest` grew 4 cases: the GALAXYSURF numbers verbatim, the
same distance-from-high *low* in the range still reading BUY_NOW, the endpoints of the arithmetic,
and that a missing low leg never fires the gate (an unmeasured input must not block a verdict).
329 tests green. Live: GALAXYSURF now reads the same on both screens.

**Process note.** Found by the investor, not by me — after I had checked the distribution of
verdicts but never the distribution of the *inputs behind* the strongest verdict. Reviewing what a
rule fires on is not the same as reviewing what it fires on it for.


### B-061 — Classification rows for re-prefixed symbols showed each holding twice  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** `GET /api/portfolio/core-holdings` returned **49 rows against 33 active holdings**.
The 16 extras were stocks genuinely held — INFY, RELIANCE, BHARTIARTL — listed a second time under
the other exchange prefix.

**Root cause.** `holding_classification` is keyed (symbol, classified_on), and a holding's symbol
is **not stable within a day**. The 15:18 broker sync re-prefixed all 33 holdings as `BSE:`, while
the classification runs earlier that morning had written the then-current `NSE:` symbols. Both sets
satisfy the unique constraint on the same date, so both persisted. The writer was correct
throughout — `classifyAll()` uses `findActive()` and persists `h.getSymbol()`; it was the *read*
that had no filter.

**Blast radius.** The double-count was the visible half. The dangerous half is `effectiveTiers()`,
built from the same list and consulted by `CoreOverlayService` to decide which holdings get core
protection — a stale row could grant protection to a symbol the investor no longer holds under that
prefix, suppressing exit alerts (once §35's flag is on) for a position that is not there. It also
made the dashboard's Tier column unreliable for the 22 BSE-prefixed holdings, which is most of the
portfolio.

**Fix.** `CoreClassificationService.latestClassifications()` now intersects the snapshot rows with
`holdingsRepository.findActive()` via a pure `retainActive(rows, activeSymbols)` helper. This is
Gotcha 16's rule ("reports use `findActive()`, never `findAll()`") applied to the read side.
`effectiveTiers()` is built from the filtered list, so the overlay inherits the fix.

**Cleanup.** Per Gotcha 50 a guard alone leaves the contamination measuring, so the orphan rows were
deleted as well: **32 rows** (16 on 2026-08-27, 16 on 2026-08-26). The 26 Aug rows were not causing
the visible symptom — only the latest date surfaces — but they were duplicates under a stale prefix
and would have distorted `history()`. That deletion is the one judgement call here and is recorded
rather than silent.

**Verification.** `CoreStaleRowTest` (5 cases) pins the re-prefixed-duplicate case, order
preservation, and that an empty active set keeps nothing rather than falling back to everything.
Live: the endpoint now returns 33 rows for 33 holdings.

### B-060 — `monthlyRsi` was a constant 50.0 on every screening row  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** `multibagger_scores.monthly_rsi` read exactly `50.0` for all 294 rows of the
2026-08-27 screening — zero variance — while `weekly_rsi` on the same rows was healthy
(min 25 / median 54 / p90 67 / max 94).

**Root cause — structural, not thin data.** RSI-14 on monthly bars needs 15 bars. `aggregateToMonthly`
buckets 22 daily candles per bar, so 15 bars ≈ 330 trading days. `history-days: 365` is 365
*calendar* days ≈ 276 candles ≈ **12 bars**. The threshold was never reachable for any stock, and
`calculateRSI` returns `50.0` as a "neutral default" when short of data — so every row got the
default. Weekly RSI buckets 5 days per bar (~55 bars) and was never affected.

**Blast radius.** Bounded, because nothing consumed it: the §12.11 buy-timing column deliberately
uses `weeklyRsi` only, and no dimension reads the monthly value. The real exposure was forward —
the next feature reaching for "monthly RSI" would have received a constant with no warning, which
is exactly how the Institutional-Interest dimension scored every stock at 40 for three months.

**Fix.** New `calculateRsiOrNull(data, period)` returns **null** when there are not enough bars;
`monthlyRsi` uses it and is persisted as null. Reporting it unmeasured is correct (Gotcha 21).
Widening the fetch window to make it genuinely computable would change the input window of every
other calculation in the screener and cost ~300 extra paced Kite calls per run — a separate
decision, deliberately not taken here.

**Verification.** `MonthlyRsiNullabilityTest` (5 cases) pins the null return, the period+1
boundary, agreement with the primitive when computable, and the window arithmetic that made it
structural. Found while calibrating §12.11 thresholds against the live distribution.


### B-063 — Every watchlist row carried `currentPrice = null` because the Kite quote wrapper was never unwrapped  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** Found on the first live add under SPEC §37: `NSE:TATAPOWER` was priced at ₹350.05 on
add, yet `returnSinceAddPct` came back null and the `/items` payload showed `currentPrice: null`
for all 14 seeded rows too. The 11/13/15 email had been printing "₹-" in its Price column.

**Root cause.** `WatchlistAnalysisService.fetchCurrentQuote()` called `getDouble(quote, "last_price")`
on the raw `KiteBrokerClient.getQuote()` response, which is `{status, data: {"NSE:X": {last_price…}}}`.
The lookup returned null and the code **assigned it unconditionally**, so a real price written a
moment earlier (by the add path) was overwritten with null on the very next line. `MarketDataService`
had unwrapped `data.<symbol>` correctly since 2026-02 — the lesson was learned on one caller and
not applied to the other (same shape as B-054).

**Blast radius.** Watchlist-only: `dayChangePercent` was null so the momentum score lost its
day-change term, the email price column was blank, and under §37 every return-since-added would
have read "not measured" forever. No holding, screening or recommendation figure was touched.

**Fix.** `unwrapQuote()` resolves `data.<symbol>` (single-entry fallback), and a missing or `≤ 0`
last price now **keeps the previous price and logs at WARN** instead of nulling the row.
[WatchlistAnalysisService.java](src/main/java/com/example/trading/watchlist/WatchlistAnalysisService.java).

**Verification.** After redeploy, `POST /api/watchlist/items/refresh?symbol=NSE:TATAPOWER` returns
`currentPrice` ≈ 350 and a measured `returnSinceAddPct`; the seeded rows show a price after the
next scheduled run.

### B-060 — Watchlist add/remove lived in memory and a dead JPQL delete would have thrown  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** `POST/DELETE /api/watchlist/symbols/{symbol}` mutated `WatchlistConfig.symbols` in
memory only, so every addition vanished at the 09:00 restart (the market page said so out loud).
Nothing ever deleted a watchlist row either: `WatchlistRepository.deleteBySymbolNotIn` was a JPQL
`DELETE` with no `@Modifying`/`@Transactional` — it had zero callers and would have thrown on first
use — so a symbol removed from YAML kept appearing in the 11/13/15 email forever. There was no
"added on" date and no price-at-add, so "how has it done since I noted it" was unanswerable.

**Root cause.** The watchlist was a YAML-driven analysis cache, never a tracked list: the table
row was an analysis snapshot overwritten each run, and membership had no persistence at all.

**Fix (SPEC §37).** The table is now the source of truth with soft-delete (`active`,
`removedOn`, `priceAtRemoval`) and membership columns (`addedOn`, `priceAtAdd`, `niftyAtAdd`,
`addedNote`, `source`); YAML is a one-time seed via `WatchlistSeedRunner` that never resurrects a
removed row; the path-variable endpoints are replaced by `POST /api/watchlist/items` (+ `/remove`,
`/refresh`, `/note`) with `symbol` as a query parameter; the dead delete is removed; the email and
analysis loop read `findActiveOrderBy…` so removed rows never reach them. Files:
[WatchlistEntity.java](src/main/java/com/example/trading/watchlist/WatchlistEntity.java),
[WatchlistRepository.java](src/main/java/com/example/trading/watchlist/WatchlistRepository.java),
[WatchlistTrackingService.java](src/main/java/com/example/trading/watchlist/WatchlistTrackingService.java),
[WatchlistSeedRunner.java](src/main/java/com/example/trading/watchlist/WatchlistSeedRunner.java),
[WatchlistController.java](src/main/java/com/example/trading/watchlist/WatchlistController.java).

**Blast radius.** The watchlist email and market-page panel showed a list the investor could not
edit durably, with no return-since-added; no scoring engine reads the table, so no composite or
recommendation was distorted.

**Verification.** `WatchlistSeedTest` pins INSERT/STAMP/SKIP and the never-resurrect rule;
`mvn test` green (257 → 291 tests). Live: after `start-app.bat` the log prints "Watchlist seed: N
inserted, M stamped, K unchanged" and a second boot prints all-unchanged; `POST /items` followed by
`POST /items/remove` leaves `active=false` with `price_at_removal` set and the row absent from
`GET /items` but present under `?includeRemoved=true`.

### B-059 — The holdings email said no stock cleared the core gates while one had  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** The Core Holdings section of the Action Items email read *"No holding currently clears
every core gate."* At that moment NATIONALUM was passing **all five** evidence-carrying gates —
capital efficiency (ROCE 36.4%), financial quality, earnings consistency 72/100, a clean forensic
screen and an intact thesis — with a durability of 93, the highest in the portfolio.

**Root cause.** The section partitions holdings on `effectiveTier` and the empty-case sentence was
written about *gates*. Those are different things by design: promotion to CORE requires the same
result on two weekly readings (SPEC §35.6) so that one bad XBRL parse cannot change how a holding's
alerts behave. NATIONALUM's provisional `tier` was CORE, its `effectiveTier` was still UNCLASSIFIED,
and the sentence collapsed the distinction. The classifier had already computed the explanation —
`pendingChange: "would become CORE - 0 of 2 weekly confirmations"` — and nothing rendered it.

**Blast radius.** The reader is told their portfolio contains no core-quality business when it
contains one, and is given no signal that a promotion is two weekly runs away. It also hides the
single most reassuring output the feature produces, at the point where the report is otherwise all
negatives — precisely the "which stock should I never sell" question this module exists to answer.
Same family as Gotcha 44 ("no forensic flags" is usually "nothing was checked"): a message must
describe what was actually determined, not a stronger claim that happens to render.

**Fix.** [HoldingsReportService.java](src/main/java/com/example/trading/holdings/HoldingsReportService.java)
now collects a third bucket — holdings whose provisional tier is protected but whose effective tier
is not — and renders a "Passing every gate, awaiting confirmation" callout naming each one and its
confirmation count. The empty-case sentence became *"No holding is a core holding yet"*, which is
true of the effective tier it is actually reporting. The bucket is deliberately separate from
`core`: these holdings are **not** protected and the overlay must keep treating them normally.

A second defect surfaced when the fix was rendered: NATIONALUM appeared in the new callout **and**
in "Not enough data to judge", because the unmeasured bucket keys on `effectiveTier` alone. A stock
that passed every gate is the opposite of one that could not be judged, and the section contradicted
itself. The three buckets are now mutually exclusive.

**Verification.** `CoreHysteresisTest.pendingPromotionIsAnnounced` pins that a first-time CORE
reading yields a non-protected effective tier *and* a non-null `pendingChange` naming CORE — the
channel the email depends on. Rendered live: the callout names NATIONALUM with "0 of 2 weekly
confirmations", and NATIONALUM no longer appears in the unmeasured list. Found by inspection while
testing the classifier end-to-end, not by a user report.


### B-046 — The XBRL writer blanked imported figures, and never wrote the two fields the forensic screen depends on  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** "No forensic flags" on stocks that had a full imported history. The dilution and receivables checks reported *not measured* for every screened stock, so the forensic section was running on the auditor and cash-conversion checks alone — half the screen, presented as the whole of it.

**Root cause — two faults with the same consequence.**

1. **Blanket overwrite.** `recordFromXbrl` used unconditional setters. NSE's tagging coverage varies by company and by taxonomy, so any field the filing does not tag arrived as `null` and erased a real imported figure. The erasure was permanent by construction: the row is stamped `source=XBRL` either way, and the import path deliberately refuses to overwrite an XBRL row (§32.1, Gotcha 49) — so nothing could ever put the value back.
2. **Two fields nobody wrote.** `receivables` and `shareCount` were never read from the annual filing at all. A comment claimed the share count was omitted on purpose because "a guessed share count would corrupt the dilution flag" — but it does not have to be guessed: paid-up capital ÷ face value is exact, present in both the Ind-AS and BANKING taxonomies, and the *quarterly* parser had been computing it that way for months.

**Fix.** A `setIfPresent` merge — the filing outranks the import where it has a figure, and only there. `BalanceSheetData` now carries `tradeReceivables` (current + non-current) and `sharesOutstandingCr`, both parsed from the annual XBRL, and both written through.

**The unit trap this opened.** The import stores whatever unit the user's sheet used; the XBRL path stores crore. A series mixing the two steps by 10 million between adjacent years, which the dilution check would have read as a colossal buyback (and silently *missed* real dilution). Two defences: the import normalises anything above 100,000 to crore — no listed Indian company has 100,000 crore shares, the same auto-detection the FII/DII lakhs-vs-crores conversion uses — and `checkDilution` refuses to measure across a >50× step, reporting "not on a common basis" rather than inventing a corporate event.

**Files.** [FundamentalsHistoryService.java](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java) (`recordFromXbrl`, `setIfPresent`, `shareCountSetter`), [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) (`fetchAnnualFinancials`, `BalanceSheetData`), [ForensicScreenService.java](src/main/java/com/example/trading/fundamentals/ForensicScreenService.java) (`hasImplausibleStep`), [AnnualFundamentalsEntity.java](src/main/java/com/example/trading/fundamentals/AnnualFundamentalsEntity.java).

**Verification.** New `FundamentalsTwoWriterTest` runs the merge both ways with a mocked repository: a filing reporting only revenue and profit updates those two and leaves borrowings, receivables, share count and CFO intact; a filing carrying receivables/shares/net block writes all three. Plus two import tests for unit normalisation and one forensic test for the mixed-basis refusal. 214 tests green.

**Blast radius, measured.** `annual_fundamentals` holds **378 rows, every one `source=XBRL`, with 0 receivables, 0 share counts and 0 net blocks**. Both forensic checks that depend on those fields had nothing to read for any stock in the table — which is why the screen has been reporting itself clean. Live: `GET /api/fundamentals/forensics/NSE:RELIANCE` correctly names all four gaps in `notMeasured` rather than returning an empty flag list as a pass (Gotcha 44).

**No cleanup script needed, unlike B-040.** `recordFromXbrl` updates the existing row for the same financial year, so the next screening run backfills the three fields on all 378 rows. And because there are **zero `IMPORT` rows today**, the overwrite half of this bug never destroyed user-supplied data — it would have, on the first import.

---

### B-047 — A quarterly block was read as annual data, so one quarter could be filed as a year  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** Latent — no live import had used a full screener export yet. The bug would have been almost invisible if it had: the years still parse, the rows still populate, and the figures are simply wrong by roughly 4×.

**Root cause.** A screener.in "Data Sheet" is several stacked sections — annual P&L, a **QUARTERS** block, then Balance Sheet and Cash Flow — each with its own header row. The parser located the *first* header and applied that column→year map to every row below it, so the quarterly block's `Sales` and `Net profit` overwrote the annual figures of whatever years those columns mapped to. Every CAGR, margin, turnaround verdict and forensic ratio downstream would then have run on a single quarter labelled as a year.

**Fix.** Headers are re-detected as the file is walked. A header is *quarterly* if any column names a month other than March, or if a year appears twice — Indian annual reporting ends 31 March, so an annual header is all-March or carries no month at all. The parser deactivates inside a quarterly block and resumes at the next annual header, which is what keeps the Balance Sheet and Cash Flow sections (they sit *after* the quarters) from being lost. Ambiguous headers are treated as annual: skipping an annual block silently loses data the user supplied.

**No silent drop.** The number of quarterly blocks skipped is returned as an import warning. A section dropped without comment reads as "the file did not contain that data" (§21 rule 7).

**Files.** [FundamentalsHistoryService.java](src/main/java/com/example/trading/fundamentals/FundamentalsHistoryService.java) (`parse`, `yearColumns`, `isAnnualHeader`, `monthOf`).

**Verification.** `quarterlyBlockIsNotReadAsAnnual` uses a fixture with the real three-section layout: Mar-2025 sales stay 1,450 (annual) rather than 470 (the quarter), the balance sheet *after* the quarterly block is still read, and the warning names what was skipped. 214 tests green.

---

### B-048 — Capex-to-depreciation was unreachable, and an unknown CWIP change was quietly treated as zero  `[P2]`  `RESOLVED 2026-08-26`

**Symptom.** The capex verdict could only ever speak about CWIP intensity. B-034 unlocked `EXPANSION_UNDERWAY` by supplying the prior year's CWIP from history; the ratio stayed null because nothing supplied the prior year's **net block**.

**Root cause.** `annual_fundamentals` had no column for net block, so `CapexCycleService` passed `priorPpe = null` on every call — with a comment correctly saying the ratio would stay null as a result. Separately, inside `classifyCapexCycle` the CWIP term defaulted to `0.0` whenever the change could not be computed. That is the null-as-zero failure in its most damaging form: it understates capex by exactly the amount under construction — the spending the whole analysis exists to detect — and the ratio still comes out looking measured.

**Fix.** A nullable `netBlock` column, written by the XBRL path and carried by the import, and read back as `priorPpe`. The CWIP term is now measured (both years present) or provably irrelevant (neither year reports any construction) — otherwise the capex proxy is null. An asset-light company with no CWIP in either year still gets a ratio; a company carrying ₹500 cr of construction with an unknown prior year does not.

**Third fault, same entry.** `isBonusOrSplit` ran *before* the growth threshold, so a company whose share count had never moved was told "this looks like a bonus issue or stock split rather than dilution" — an explanation offered for something that did not happen, in the beginner-facing wording the user reads.

**Files.** [AnnualFundamentalsEntity.java](src/main/java/com/example/trading/fundamentals/AnnualFundamentalsEntity.java) (`netBlock`), [CapexCycleService.java](src/main/java/com/example/trading/fundamentals/CapexCycleService.java), [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) (`classifyCapexCycle`), [ForensicScreenService.java](src/main/java/com/example/trading/fundamentals/ForensicScreenService.java) (`checkDilution` ordering).

**Verification.** Three capex tests (unknown CWIP change → null ratio; absent-in-both-years → real ratio; history-supplied prior net block unlocks it) and one forensic test that a flat share count draws no bonus-issue explanation. 214 tests green.

**Note on data.** The ratio becomes computable per stock only once **two** annual filings have been recorded, so it stays null for a stock whose history begins with this fix. That is the same maturation B-034 described, not a defect.

---

### B-049 — Two manual endpoints could monopolise the broker through the afternoon report window, and Stage A leaked every candle series it fetched  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** None observed — a defect found by reading, before it cost anything. `POST /api/universe/scan` and `GET /api/universe/ipo-watch` had no time guard at all.

**Root cause — three independent faults behind one entry.**

1. **No runway check.** Kite calls are paced process-wide at ~2.9 req/s (B-027). The coarse scan is a measured ~20 minutes over ~1,600 symbols, each costing two paced calls. Started at 15:10 it holds that gate straight through the 15:05–15:28 report jobs — target-hit, holdings, recommendation outcomes, accuracy email, tax capture — every one of which aborts *silently* once `isMarketOpen()` goes false at 15:30. That is the B-014 starvation failure, reachable from a button.
2. **A write-only cache.** `MarketDataService.getRecentCandles` stored every fetch in an unbounded map annotated "update cache for reference (not used for real-time data)" — and nothing ever read it. Stage A therefore retained ~1,600 symbols × ~400 daily candles as boxed maps for the life of the JVM.
3. **Relative strength that stopped being relative.** `relativeStrength()` returned the raw stock return when the Nifty series was unavailable. In a rising market that passes nearly everything, so the promotion filter would have silently lost its benchmark at the exact moment the benchmark fetch failed.

Two smaller faults sat alongside: `queue()` ran outside the per-symbol `try`, so one unique-constraint collision from an overlapping manual scan discarded all 20 minutes of completed work; and blacklisted symbols were filtered only downstream at the merge, after a Kite call, a queue row and a Stage B deep score had already been spent on them.

**Fix.** Two guards, sized to what each endpoint actually costs — the long scan needs the Saturday window or a weekday before 13:00; `ipo-watch` and `process-queue` only have to stay out of the 14:55–close crunch. Both refuse with **409 and a readable reason**, not a silent no-op. The dead candle cache is deleted rather than bounded (a cache nothing reads is not a cache). `relativeStrength` returns null without a benchmark, and `runCoarseScan` checks the Nifty series **once, up front**, aborting the run rather than reporting ~1,600 "no data" rows — a total failure that would otherwise look like a scan that found nothing. Queue writes are individually isolated and counted; blacklisted names never enter the target list.

**Deviation from the review.** It proposed 14:00 as the weekday cutoff. The daily multibagger screening fires *at* 14:00 and is itself a long Kite-heavy scan, so a sweep launched at 13:59 would run straight into it behind the same pacing gate. 13:00.

**Files.** [UniverseController.java](src/main/java/com/example/trading/universe/UniverseController.java) (`requireRunwayForLongSweep`, `requireOutsideAfternoonCrunch`), [UniverseExpansionService.java](src/main/java/com/example/trading/universe/UniverseExpansionService.java) (`runCoarseScan`, `relativeStrength`), [MarketDataService.java](src/main/java/com/example/trading/marketdata/MarketDataService.java) (candle cache removed).

**Verification.** `UniverseExpansionTest.relativeStrengthIsNullWithoutTheBenchmark` replaces `relativeStrengthFallsBackToAbsolute`, which had pinned the defect as intended behaviour. Live: `POST /api/universe/scan` at 18:5x IST returns 409 with the reason; `GET /api/universe/dynamic` still 200. 203 tests green.

---

### B-043 — Under-Discovery paid its "institutions are arriving" bonus to stocks institutions had already arrived at  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** A lens built to find stocks nobody follows was scoring well-followed stocks.

**Root cause.** Two null-discipline failures in one block. The +20 "rising from a low base" component checked only that the FII/DII *deltas* were positive — never the *level* — so a 35%-institutionally-owned stock attracting more institutional money collected the full 20 points. That is ordinary flow into a name the market already covers, which is the opposite of the thing being measured. Separately the level itself was `(fii ?: 0) + (dii ?: 0)`, so a stock with 1% DII and an unpublished FII figure read as "barely institutionally owned" — the strongest finding this lens makes — from a number half of which had never been published (Gotcha 21).

**Fix.** The rising component is gated on `inst < 10`; above that it is *measured and scores zero*, which is a finding rather than a gap. The level requires both legs non-null or drops out of `available` entirely and is renormalised away, exactly as the composite treats its nullable dimensions.

**Files.** [UnderDiscoveryService.java](src/main/java/com/example/trading/multibagger/UnderDiscoveryService.java) (`LOW_BASE_CEILING`, `compute`).

**Verification.** Three new tests: rising-from-a-high-base earns nothing and emits no "low base" driver; rising-from-a-low-base still scores 100; a null FII leg yields null rather than a false "barely owned". 203 tests green.

**Historical rows left as they are.** 189 `multibagger_scores` rows carry an `under_discovery_score` computed under the old rule (range 0-61; nothing maxed out). They are per-date snapshots and recomputing them from today's shareholding would be fabricating a past reading, so they stand; each screening run writes a fresh row, so the series self-corrects forward. Nothing downstream is distorted meanwhile — the lens never enters the composite (SPEC §12.10).

---

### B-041 — Rs 3,000 of insider buying returned STRONG_ACCUMULATION, the strongest verdict the system has  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** Three ₹1,000 purchases in a ₹50,000 cr company scored 100. The test `repeatedBuyingIsStrong` asserted this was correct.

**Root cause.** The event-count path exists for filings that cannot be sized — no market cap, or values omitted. But its escape hatch (`buys >= 3 && sells == 0`) was also reachable on the *sized* path, where the value was known and trivially small. It counted **filings**, not people, so one director staggering a purchase across three days produced three "corroborating" events from a single decision. SEBI PIT Reg 7(2) has no de-minimis threshold, so tiny filings are routine.

**Fix.** The cluster test requires three distinct **people** and, whenever any value was disclosed, an aggregate clearing ₹25 lakh. Where nothing was disclosed there is no floor to apply, so a cluster of separate insiders remains the only evidence available and is still allowed to be strong.

**Files.** [InsiderPulseService.java](src/main/java/com/example/trading/insider/InsiderPulseService.java) (`MIN_MATERIAL_VALUE_RUPEES`, `personKey`, `verdictFor`).

**Verification.** `repeatedBuyingIsStrong` is replaced by three tests: the ₹3,000 case is NEUTRAL, three different insiders at ₹30 lakh is STRONG, one person filing three times is NEUTRAL. 203 tests green.

---

### B-040 — NSE's `"-"` placeholder made every blanked disclosure a BUY, including outright sales  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** A `MARKET_SALE` with a blank transaction-type field *added* to net insider buying.

**Root cause.** `normaliseType()` treated any non-blank string as a real value and classified it SELL only if it started with "s". `"-"` is non-blank and does not start with "s", so it became BUY. The same class had already been handled correctly one method away: `num()` has always read `"-"` as null.

**Why it matters more than a parsing slip.** The error ran in exactly the one direction this signal must never fail in — the pulse exists to spot promoters accumulating, and this let promoters *selling* read as promoters buying. Shadow mode meant no composite impact, but the persisted verdict and its IC measurement were wrong, and that IC is what the promotion decision will eventually rest on.

**Fix.** Placeholders (`-`, `--`, `NA`, `N/A`, blank) are absent, and an absent type defers to the acquisition mode, which is the more reliable field.

**Data repair — a guard alone was not enough (B-035 lesson).** Three stored rows carried the impossible combination `mode=MARKET_SALE, transaction_type=BUY`, including a **Rs 58.5 crore KMP sale at COFORGE**. They could not simply be flipped: the disclosure hash includes the type, so an updated row would no longer match what the ingest path computes and the next capture would insert a *second* copy of the same filing — one BUY, one SELL, for one trade. The repair recomputes the hash with the ingest key format, verifies that recomputing the *current* key reproduces the stored hash (all three did) and then, per row, either deletes it as a duplicate of an already-correct twin (MARKSANS 1683 → 1684) or corrects it in place (PREMIERENE, COFORGE). Backed up to `logs/b040-cleanup-backup-2026-08-26.txt` first.

**Files.** [InsiderDisclosureService.java](src/main/java/com/example/trading/insider/InsiderDisclosureService.java) (`normaliseType`, `isMeaningful`).

**Verification.** `placeholderTransactionTypeDefersToMode` covers all four placeholder forms plus both directions of the mode fallback. Post-repair: **0** rows with `MARKET_SALE`+`BUY`; 1,602 rows, 1,602 distinct hashes. `multibagger_scores.insider_pulse_verdict` is null on all 22,677 rows, so no persisted verdict was ever computed from the bad rows — the damage was confined to the ledger and is now out of it. 203 tests green.

---

### B-058 — The observation trail overwrote itself, deleting the morning's evidence  `[P2]`  `RESOLVED 2026-08-27`

**Symptom.** Latent — no core holdings exist yet, so no observation had been recorded to lose. It
would have surfaced as an under-count in the one dataset the suppression decision rests on, with
nothing to indicate anything was missing.

**Root cause.** `recordObservedAlerts` merged the incoming alert types into an in-memory day buffer
and then wrote **that buffer** onto today's `holding_classification` row. The buffer is process
state: it is empty after any restart, and this app restarts every morning and is restarted by hand
whenever code changes. So a 12:00 alert arriving after a restart would write a row containing only
the 12:00 alert, silently deleting the 10:00 one already stored there. `classifyAndPersist` had the
same shape when seeding a row from the buffer.

The trail exists to answer one question at the end of the observation quarter — *what would
suppressing these alerts have saved or cost?* — and an under-count biases that answer toward "not
many alerts fired, so suppression is harmless", which is the direction that argues for switching a
risk control off.

**Fix.** `unionAlerts(existing, incoming)` merges rather than replaces, preserving order and
dropping duplicates, and both write paths go through it. An empty incoming batch can no longer
blank a populated row.

**Blast radius.** The R-1 evidence base for `portfolio.core.suppress-technical-exits` — i.e. whether
exit alerts get switched off for core holdings on 2026-11-30.

**Files.** [CoreClassificationService.java](src/main/java/com/example/trading/portfolio/core/CoreClassificationService.java)
(`unionAlerts`, `recordObservedAlerts`, `classifyAndPersist`).

**Verification.** `CoreHysteresisTest.observedAlertsAreUnioned` — a second alert appends rather than
replaces, a repeat of the same alert stays one observation, a null existing value is handled, and an
empty batch leaves the stored value intact. 259 tests green.

**Found by**: the R-11 review pass on Phase A, the day after it shipped. Two entries from that pass
now (B-057, B-058), which is roughly the rate the plan's §15.2 predicted and the reason the pass was
budgeted rather than assumed.

---

### B-057 — A seeded default was read as the investor's stated intent, and demoted 14 holdings  `[P2]`  `RESOLVED 2026-08-26`

**Symptom.** The first live run of the core-holding classifier (SPEC §35) produced **zero** CORE
holdings and 24 SATELLITE. The gate breakdown showed `G7 FAIL` on 14 of 33 — every holding that had
a conviction record.

**Root cause.** G7 reads `holding_conviction.holding_horizon_months` and requires ≥ 36 months,
described in the design as "the investor's own stated intent". But **all 46 conviction records
carry exactly 24 months**, because `ConvictionService` writes that value as a seed on every
auto-generated record (`24, // default 2-year horizon for multibagger plays`). The investor never
chose it. The gate was failing holdings on a number nobody decided, and doing so in the one
direction that matters — SATELLITE means normal exit behaviour, so a genuine compounder would keep
getting technical SELL signals because of a constructor argument.

Same family as B-019 and Gotcha 21: **a default is not a statement, in the same way that a null is
not a zero.** Both are the absence of information wearing the costume of a measurement.

**Fix.** A nullable `horizon_stated` flag on `holding_conviction`, set true only when the horizon
arrives through `POST /api/portfolio/conviction` and false on the two auto-generation paths (an
existing stated horizon is never downgraded by a later seeding pass). G7 now returns
`PASS_NO_DATA` for a seeded horizon, with the reason telling the reader it is a system default and
how to make the gate count. Because `PASS_NO_DATA` carries no evidence toward the quorum (SPEC
§35.2), the affected holdings become UNCLASSIFIED — "we found nothing wrong but could not check
enough to call this core" — rather than SATELLITE, which is a finding.

**Blast radius.** Which stocks the daily Action Items email holds through a technical sell signal,
and which it lists under "Exit Required". Caught by the review pass on the day the feature shipped,
before any scheduled run, so the only affected rows were the smoke test's — overwritten by the
re-run.

**Files.** [HoldingConvictionEntity.java](src/main/java/com/example/trading/portfolio/conviction/HoldingConvictionEntity.java) (`horizonStated`),
[ConvictionService.java](src/main/java/com/example/trading/portfolio/conviction/ConvictionService.java) (`upsert` overload; both seeding callers),
[CoreHoldingService.java](src/main/java/com/example/trading/portfolio/core/CoreHoldingService.java) (`g7Horizon`),
[CoreClassificationService.java](src/main/java/com/example/trading/portfolio/core/CoreClassificationService.java) (evidence wiring).

**Verification.** `CoreHoldingGatesTest.g7DoesNotFailOnASeededDefault` — a seeded 24-month horizon
is `PASS_NO_DATA`, does not count toward the quorum (4 evidence gates, so UNCLASSIFIED), and the
identical number marked as stated is still a real FAIL. 258 tests green. Re-ran classification
live: the 14 G7 failures became `PASS_NO_DATA`.

---

### B-054 — Every NSE response over 256 KB failed silently and read downstream as "no data"  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** `GET /api/fundamentals/forensics/NSE:RELIANCE?announcements=true` reported *"Auditor check — no corporate announcements available"* for a company that files constantly. The log showed:

```
Announcement records fetch failed for RELIANCE: 200 OK from GET .../api/corporate-announcements,
but response failed with cause: DataBufferLimitException: Exceeded limit on max bytes to buffer : 262144
```

**Root cause.** `NseDataService.getWebClient()` builds a single shared `WebClient` with no codec configuration, so it inherits Spring's **256 KB** default buffer. NSE's corporate-announcements feed for an active large cap exceeds that. The HTTP call succeeded (200); decoding it threw.

**Blast radius — wider than the feature that exposed it.** That one client serves **nine** call sites, including shareholding, integrated filings and FII/DII. Any NSE payload over 256 KB has been failing for the entire life of the service. Confirmed dead paths:

- Deep Research dimension 14 (corporate announcements) — empty for exactly the large caps most likely to be researched.
- The forensic **auditor** and **related-party** scans (SPEC §32.4) — the auditor flag is the one that forces the HIGH_RISK cap, so the system's strongest safety guarantee was unreachable for big companies even after B-038 wired it in.
- F8 transcript discovery (SPEC §34) — a transcript that cannot be listed cannot be downloaded.

**The failure was invisible by construction.** The exception was caught and logged at **DEBUG**, and the method returned an empty list. Downstream, "empty" is indistinguishable from "this company filed nothing" — so every consumer rendered a confident negative. This is the B-027 lesson repeating on a different client: a failure path that degrades to a plausible-looking empty value will not be noticed.

**Fix.** (1) `maxInMemorySize` set to 16 MB on the shared client, so every existing and future call site inherits it — far above any observed NSE JSON while still bounding a runaway response. (2) The announcement-fetch failure now logs at **WARN**, names the cause, and states explicitly that downstream will misread it as "no announcements".

CLAUDE.md already documented this exact failure mode for the Kite instruments CSV (50 MB buffer). The lesson had been learned on one client and not applied to the other.

**Files.** [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) (`getWebClient`, `NSE_MAX_RESPONSE_BYTES`, `fetchAnnouncementRecords`).

**Verification.** Before: forensics on RELIANCE reported "Auditor check — no corporate announcements available". After: the auditor check **runs** (no `notMeasured` entry) and correctly raises no flag — which also exercises B-037's clean-opinion guard against real NSE filing text rather than fixtures. 197 tests green, clean boot, 0 errors.

**Follow-up.** `POST /api/concall/analyze/NSE:RELIANCE` still returns `NO_TRANSCRIPT` with the feed now readable, which points at the transcript-matching regex rather than the fetch — that is B-051, already open.

---

### B-037 — `"unqualified opinion"` contains `"qualified opinion"`, so SEBI's mandatory clean-audit filing fired the auditor red flag  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** The forensic auditor flag — the only flag armed by default, worth −8 and a forced HIGH_RISK composite cap at 54 — matched on announcements that say the audit was *clean*.

**Root cause.** `AUDITOR_KEYWORDS` contained `"qualified opinion"` and matching was a bare `lower.contains(kw)`. SEBI LODR Reg 33(3)(d) **requires** every listed company to file a declaration that its audit report carries an unmodified opinion; that text contains "unqualified opinion", which contains the substring "qualified opinion". Hyphenated forms ("un-qualified", "un-modified") are common in real filings and would have defeated a naive `!contains("unqualified")` guard too.

**Blast radius.** The routine filing that exists to say *nothing is wrong* triggered the most serious flag in the system. Because the flag forces the HIGH_RISK cap, a false positive does not merely deduct points — it makes the stock structurally unrecommendable (capped below the 65 threshold) and prints an alarming "treat all the numbers as unverified" line in the holdings email. At the time of discovery the screener never fetched announcements (B-038), so the damage was confined to the daily holdings email; fixing B-038 first would have spread it across the whole universe.

**Fix.** `CLEAN_OPINION_MARKERS` is checked **before** the problem keywords and skips the announcement entirely. Matching runs on a hyphen-stripped, lower-cased copy so "un-modified" and "unmodified" behave identically. Erring toward a false negative is deliberate and documented: a false positive suppresses a genuine candidate outright, while a missed one leaves the stock where the other measures already put it.

**Files.** [ForensicScreenService.java](src/main/java/com/example/trading/fundamentals/ForensicScreenService.java) (`CLEAN_OPINION_MARKERS`, `normaliseAnnouncement`, `isCleanOpinionDeclaration`, `checkAuditor`).

**Verification.** Three new tests: five real-world clean-declaration phrasings (including both hyphen forms and "without qualification") raise no flag; three genuine problems (qualified / adverse / disclaimer of opinion) still force HIGH_RISK; hyphen normalisation asserted directly. 189 tests green.

---

### B-044 — ADV20 divided by traded days, inflating exactly the illiquid stocks the guard exists to catch  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** `calculateAdv20` returned `sum / counted` where `counted` was the number of candles that actually traded, not the 20-day window.

**Root cause.** Days with no trade were skipped in both numerator and denominator, turning "average daily traded value" into "average value on days it traded".

**Blast radius.** The error scales with illiquidity, so it is largest precisely where the measurement matters. A stock trading 3 days out of 20 read **6.7× too liquid** — enough to lift it from THIN into MODERATE, which (a) removes the "thin liquidity" warning from the report, (b) makes `daysToBuild` understate the accumulation time by the same factor, and (c) clears the THIN exclusion that SPEC §30.2 relies on to keep un-buyable names out of universe promotion. The buyability guard was shipped explicitly as a prerequisite for widening the universe (plan §9, "mandatory before F3"), and this defect disarmed it for the exact population it was built to stop.

**Fix.** Divide by `LIQUIDITY_LOOKBACK_DAYS`. A day the stock did not trade is a day you could not buy, so it belongs in the denominator. Null is still returned when nothing traded at all.

**Files.** [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java) (`calculateAdv20`).

**Verification.** New test: 3 of 20 days at ₹20 lakh each yields ₹3 lakh/day (not ₹20 lakh) and classifies THIN; a fully-traded window is unchanged at ₹10 lakh/day. 189 tests green.

---

### B-035 — Universe expansion persisted scores and recommendations while reporting itself as "observation mode"  `[P0]`  `RESOLVED 2026-08-26`

**Symptom.** With `trading.universe.dynamic-expansion.enabled: false`, Stage B still wrote `multibagger_scores` rows under today's date and recorded MULTIBAGGER recommendations for anything scoring ≥ 65.

**Root cause.** `UniverseExpansionService.processQueue()` called `MultibaggerScreenerService.screenSingleStock()`, which unconditionally calls `persistScores()` — and `persistScores` also records recommendations above the threshold. The `enabled` flag gates only the *merge into the screening universe* (`activeDynamicSymbols()`), which is a much narrower thing than "observation mode" implies.

**Blast radius.** Everything that walks `findScreeningDates()` — the dashboard screener view, the morning briefing, `/api/multibagger/history`, the insider-capture symbol budget — silently absorbed unreviewed names from a funnel documented as inert. Worse, the accuracy tracker did: 17 MULTIBAGGER recommendations were issued for stocks the engine never surfaced through its normal path, most of them 90+ momentum names, which would have been measured at 30/90/180/365 days and folded into the engine's own IC. SPEC §30.7 already warns that the funnel is circular and its promotion rate must not be read as validation; this defect fed that circularity straight into the measurement system meant to judge it.

**Fix.** Split the entry point: `evaluateSingleStock()` scores without persisting, `screenSingleStock()` retains the publishing behaviour, both delegating to `screenOne(symbol, persist)`. Stage B uses the evaluating form; a queued symbol's score lives on `dynamic_universe.lastCompositeScore` until it is promoted *and* the feature is enabled, at which point the normal daily screening picks it up like any other universe member. No separate publish path is needed or wanted.

**Data cleanup.** The rows already written were removed, not just prevented: 19 `multibagger_scores` rows and 17 `recommendations` on 2026-08-26 (0 outcomes had been computed yet). Backed up to `logs/b035-cleanup-backup-2026-08-26.txt` before deletion.

> **NSE:PAYTM was deliberately spared.** It appeared in `dynamic_universe` but had 91 rows of legitimate screening history going back to 2026-03-18 — it was already a screened stock and should never have entered the funnel at all. That is a separate defect (B-053); deleting its rows would have destroyed five months of real history to clean up one day of contamination.

**Files.** [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java) (`evaluateSingleStock`, `screenOne`), [UniverseExpansionService.java](src/main/java/com/example/trading/universe/UniverseExpansionService.java) (`processQueue`).

**Verification.** Post-cleanup counts: 0 `multibagger_scores` and 0 `recommendations` rows for any funnel symbol except PAYTM; PAYTM's 92 rows intact; the day's curated screening still holds 289 rows. Re-running `POST /api/universe/process-queue` leaves the row count unchanged.

---

### B-053 — The funnel re-discovered stocks the screener was already screening daily  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** NSE:PAYTM was coarse-scanned, queued, deep-scored and promoted on 2026-08-26 as a newly discovered stock — while carrying 91 `multibagger_scores` rows dating back to 2026-03-18.

**Root cause.** The screened universe is `Nifty200WatchlistService` tiers **merged with** `MultibaggerScreenerService.SCREENING_UNIVERSE`, a second hardcoded ~90-name list (`resolveUniverse()`, line 342). `UniverseExpansionService.knownSymbols()` read only the first of the two, so every stock present in the legacy list but absent from the tier list looked unseen.

**Blast radius.** Three effects. (1) Deep-scoring budget — capped at 10 symbols/day — was spent re-analysing stocks already analysed that morning. (2) A stock could hold both curated and dynamic membership, with `enforceCap()` able to "retire" something that is not actually in the funnel's gift to remove. (3) It quietly overstates SPEC §30.7's headline: some of the "1,598 symbols the screener had never looked at" were being looked at every day. Discovered while scoping the B-035 cleanup — the pre-existing history is what made PAYTM stand out from the other 19 funnel symbols.

**Fix.** `knownSymbols()` now unions both lists via `screenerService.getScreeningUniverse()`.

**Files.** [UniverseExpansionService.java](src/main/java/com/example/trading/universe/UniverseExpansionService.java) (`knownSymbols`).

**Verification.** `UniverseFunnelStateTest.screeningUniverseIsAlsoKnown` pins that a symbol present only in the screener's own list is treated as known. The stale PAYTM funnel row remains in `dynamic_universe` as a record of what happened (rows are retired, never deleted — SPEC §30.3).

---

### B-036 — The retirement rule had no caller, and the obvious fix would have made it cosmetic  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** `UniverseExpansionService.retireWeakSymbols()` was referenced nowhere in `src/main`. SPEC §30.3's "below 45 for 8 consecutive weekly runs → retire" never executed.

**Root cause.** The method was written and tested against the spec but never wired into the Saturday run. A promoted symbol could therefore only ever leave the universe via `enforceCap()`, which evicts on `lastCompositeScore` — a value frozen at promotion time for anything never re-screened, so the cap was ranking stale numbers.

**Blast radius.** Latent rather than active: with `enabled: false` nothing had reached the screening universe yet. Had the flag been flipped, the dynamic universe would have grown monotonically to its 100-symbol cap and then evicted on stale scores, with no quality-based ageing at all.

**Fix.** Called at the end of `weeklyFullScreening()` with that run's composites. An empty score map (a failed run) **skips** the pass with a WARN rather than counting a weak week against every promoted symbol — eight failed Saturdays would otherwise retire the entire dynamic universe for a reason unrelated to the stocks.

> **The review's proposed fix needed a second half.** It suggested building `knownSymbols` from *active* rows only, which fixes the shrinking-pool problem but makes retirement pointless: `runCoarseScan` skips anything in `known`, so a symbol retired on Saturday is re-discovered by the very next scan on the same price/volume filters that promoted it, and put straight back. Added `retirement-cooloff-months` (default 6): retired rows stay excluded for the cool-off, then become eligible again. Neither permanent exclusion (pool shrinks forever) nor immediate re-entry (retirement is theatre) is correct.

**Files.** [MultibaggerScheduler.java](src/main/java/com/example/trading/multibagger/MultibaggerScheduler.java) (`weeklyFullScreening`), [UniverseExpansionService.java](src/main/java/com/example/trading/universe/UniverseExpansionService.java) (`knownSymbols`), [UniverseConfig.java](src/main/java/com/example/trading/universe/UniverseConfig.java) (`retirementCooloffMonths`).

**Verification.** `UniverseFunnelStateTest` covers the cool-off in both directions (3 days retired → still known; 9 months retired → eligible), promoted-always-known, and the empty-score guard. First live exercise is the Saturday 2026-08-29 run.

---

### B-038 — The auditor → HIGH_RISK cap was unreachable in the screener, and the announcement feed was truncated to 5 items  `[P1]`  `RESOLVED 2026-08-26`

**Symptom.** SPEC §32.4 states that an auditor problem forces the composite cap at 54. In the screening run — the only place that decides what gets recommended — it could not fire: `forensicScreenService.screen(symbol, false)` never fetched announcements.

**Root cause.** Two layers. The screener passed `includeAnnouncements=false` to avoid one live NSE call per stock across ~290 stocks. And `fetchCorporateAnnouncements()` truncates to the **last 5 filings**, which for an active company can be a fortnight — so even where the scan did run (the holdings email), an auditor resignation aged out of view within days of being filed.

**Blast radius.** The system's strongest safety guarantee was documented, tested in isolation, and inert in production. A company whose auditor had resigned could score 90 and be recommended, with the flag never consulted.

**Fix.** Two changes. (1) The screener now scans announcements for stocks whose pre-cap composite is **≥ 55** — the auditor flag's only job is the cap at 54, so below that a network call cannot change an outcome, and above it the guarantee has to hold. This is naturally bounded (~60–100 of ~290 stocks) and adds one NSE call to a per-stock workup that already makes several. (2) The forensic scan reads `fetchAnnouncementRecords(symbol, 40)` instead of the 5-item helper.

**Ordering note.** This fix was applied **after** B-037. Doing it first would have spread the "unqualified opinion" false positive from ~35 holdings to the whole universe, where it forces the cap — suppressing genuine candidates system-wide.

**Files.** [ForensicScreenService.java](src/main/java/com/example/trading/fundamentals/ForensicScreenService.java) (`ANNOUNCEMENT_SCAN_LIMIT`, `AUDITOR_SCAN_MIN_COMPOSITE`, `screen`), [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java).

**Verification.** 189 tests green including the B-037 pair that guard against the false positive this fix would otherwise amplify. Screening wall-clock to be measured on the next full run.

---

### B-039 — `GET /api/insider/{symbol}` was documented DB-only but hit XBRL and Kite on every cold cache  `[P2]`  `RESOLVED 2026-08-26`

**Symptom.** The endpoint's Javadoc, CLAUDE.md and SPEC §28.5 all describe it as DB-only and dashboard-safe. It called `StockValuationService.getValuationData()` to size the insider pulse against market cap — an XBRL fetch plus a Kite quote on a cold cache.

**Root cause.** The valuation cache is 30 minutes and this app restarts daily, so the first call of each day always paid the full cost.

**Blast radius.** No user-visible symptom yet — the endpoint is not wired into any page. The hazard was the documentation: Gotcha 17 exists because in this API a GET can email a report or start a 30-minute scan, and `SLOW_BUT_SAFE` in `api.js` only protects the on-demand path. A "DB-only" label is what the next person adding it to `stock.html` would rely on.

**Fix.** Market cap now comes from the most recent `multibagger_scores` row (same unit — crores). At most a day stale, which is immaterial for a percent-of-market-cap figure, and null for a never-screened stock — in which case the pulse reports event counts without a size verdict rather than inventing one. The `StockValuationService` dependency is gone from the controller.

**Files.** [InsiderController.java](src/main/java/com/example/trading/insider/InsiderController.java).

**Verification.** No `StockValuationService` reference remains in the insider package; 189 tests green.

---

### B-034 — NSE filings carry no comparative balance sheet, so the capex delta was unmeasurable and STEADY asserted a ratio it never computed  `[P2]`  `RESOLVED 2026-08-26`

**Symptom.** On the first live run of the capex-cycle signal (SPEC §31), `cwipPrior` came back null for **7 of 7** non-financial stocks tested (RELIANCE, TATASTEEL, JSWSTEEL, ULTRACEMCO, GRASIM, NTPC, TCS, ADANIPORTS; *note 2026-12-27: the list names 8 symbols against "7 of 7"; which count is right was not recorded and cannot be re-checked now*) while `priorYearAvailable` reported **true**. `capexToDepreciation` was null in every case.

**Root cause.** The implementation plan states that "Ind-AS XBRL filings carry previous-FY comparatives in the same document, so ΔCWIP is computable from a single filing today". Measured against live data, that is **false for NSE's integrated-filing format**. The document declares a prior-year instant context, and `resolvePriorYearInstantContext` correctly resolved it — but a fact count against that context returned **exactly 1**. There is no comparative balance sheet to read.

**Blast radius.** Three layers, worst last.
1. `EXPANSION_UNDERWAY` requires rising CWIP and could therefore **never fire** — the headline verdict of the whole feature was dead code, and the feature degraded to a bare "CWIP intensity > 15%" threshold.
2. `capexToDepreciation` needs ΔPPE, so the INVESTING / HARVESTING bands were also unreachable; every stock resolved through the two fallback branches only.
3. Worst: the `STEADY` reason line read *"Capital spending is roughly in line with depreciation — maintaining capacity, not expanding it"* — a claim about a ratio that was **null**. The feature was printing an unmeasured quantity as a finding, in the beginner-facing wording the report shows the user. Same class as B-019 and Gotcha 21: a missing measurement rendered as a real one.

`priorYearAvailable: true` was itself part of the defect — it reported that a *context id* had resolved, not that any figures were usable, which is what made the gap invisible from the outside.

**Fix.**
1. `classifyCapexCycle` gained an overload accepting prior-year figures from outside the filing, and new `CapexCycleService` (package `fundamentals`) supplies them from **F5's `annual_fundamentals` table** — which records CWIP per financial year from both the XBRL pipeline and the user's history import. F4's data gap is closed by F5's table; the two features turn out to be one feature in two commits. All four call sites (screener, holdings report, Deep Research, endpoint) route through it.
2. The filing's own comparative still wins when present — it is the primary source; history is a reconstruction.
3. `priorYearAvailable` now means *usable figures exist*, not *a context resolved*.
4. `STEADY` states only what was measured: with no prior year it says the build is small and that spend "cannot be measured until a second year of accounts is on file".
5. `priorYearFactCount` is exposed on the capex endpoint permanently, so "comparative declared but empty" stays distinguishable from a parsing bug without another investigation.

**Files.** [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) (`classifyCapexCycle` overload, `priorYearFactCount`, STEADY wording), [CapexCycleService.java](src/main/java/com/example/trading/fundamentals/CapexCycleService.java) (new), [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java), [HoldingsReportService.java](src/main/java/com/example/trading/holdings/HoldingsReportService.java), [StockResearchService.java](src/main/java/com/example/trading/ai/StockResearchService.java), [StockResearchController.java](src/main/java/com/example/trading/api/StockResearchController.java).

**Verification.** `priorYearFactCount` measured as 1 on RELIANCE / TATASTEEL / NTPC, confirming the filing genuinely carries no comparative. Four new tests in `CapexCycleTest` pin the fix: the history fallback unlocking `EXPANSION_UNDERWAY`, the filing's comparative outranking history, `priorYearAvailable` reflecting usable data, and STEADY refusing to quote an unmeasured ratio. **Caveat carried forward**: until a second annual filing lands (or a history import supplies one), most stocks still have no prior year and will read INVESTING or STEADY on intensity alone. That is now stated in the reason line the user sees, rather than hidden.

---

### B-033 — Insider disclosure hash overflowed varchar(128) on long entity names; the fallback path hid the loss  `[P2]`  `RESOLVED 2026-08-25`

**Symptom.** 48 `ERROR: value too long for type character varying(128)` in one capture run, each followed by `Insider capture: batch save failed ... falling back to per-row`.

**Root cause.** `disclosure_hash` was built as the **raw concatenated natural key**, which includes `person_name`. Real NSE filings carry long entity names ("Sohan Devi Nand Lal Nuwal Family Trust ... acting through its trustee ..."), and `person_name` is itself `varchar(256)` — so the key routinely exceeded the 128-char hash column, failing the whole batch insert.

**Blast radius.** Two layers. The overflow dropped rows; the per-row fallback then caught every exception into `catch (Exception ignored)` on the reasoning that a unique-constraint race is harmless — which meant a genuinely failing insert was **indistinguishable from a duplicate** and the capture reported success. The endpoint returned `newPitRows: 1116` while silently losing an unknown number. Same failure shape as B-026: a bare success count cannot reveal a partial failure.

**Fix.** (1) The hash is now a **SHA-256 hex digest** — always 64 characters regardless of input length. (2) The per-row fallback counts failures and logs an ERROR naming the count and first cause, so a partial persist can never again look like a clean run. The table was truncated and re-captured, since the old rows carry the pre-fix hash format and would not dedupe against new ones.

**Files.** [InsiderDisclosureService.java](src/main/java/com/example/trading/insider/InsiderDisclosureService.java) (`hash`, `persistNew`).

**Verification.** Re-capture on a clean table completes with 0 ERRORs since boot; three tests pin the hash contract (fixed 64 chars, long-entity-name safety, distinct filings hash distinctly).

---

### B-030 — New MULTIBAGGER signals were unmeasurable: `computeDimensionIC` never reads the sidecar  `[P1]`  `RESOLVED 2026-08-25`

**Symptom.** The early-discovery plan specified, for four separate features, "record the sub-score into the `recommendation_dimensions` sidecar so `computeDimensionIC` can judge it." That does nothing for MULTIBAGGER picks.

**Root cause.** `RecommendationAccuracyService.multibaggerDataset()` builds its dimension list as a **hardcoded 8-element `List.of(...)`** read off `multibagger_scores` columns. The `recommendation_dimensions` sidecar exists only for QUANT_DISCOVERY, which has no score table of its own. Sidecar rows written against a multibagger recommendation are silently ignored — no error, no warning, no row in the IC output. Compounding it, the dims map is `Map<String,Integer>`, so a `String` verdict column or a `Double` percentage is not usable as a sub-score even if the plumbing had worked.

**Blast radius.** Every new scoring signal would have shipped believing it was being measured, while producing no IC rows at all. The entire safety argument for adding signals — "measure it before you trust it" (SPEC §25.5) — was unenforceable. This is precisely how the Institutional Interest dimension sat at a constant 40 for three months without anyone noticing.

**Fix.** Added `Under-Discovery` and `Insider Pulse` to the dimension list and to the sample map, with a class-level note on `multibaggerDataset` stating the two-step requirement for any future signal: a nullable `Integer` column on `MultibaggerScoreEntity` **and** an entry in the list. New signals are measured from the day they ship even while contributing zero points to the composite — which is the point of shadow mode (SPEC §28.4).

**Files.** [RecommendationAccuracyService.java](src/main/java/com/example/trading/intelligence/recommendation/RecommendationAccuracyService.java) (`multibaggerDataset`), [MultibaggerScoreEntity.java](src/main/java/com/example/trading/persistence/MultibaggerScoreEntity.java) (`insiderPulseScore`, `underDiscoveryScore`).

**Verification.** Both columns exist and are nullable in `information_schema`; `Under-Discovery` and `Insider Pulse` now appear as rows in `GET /api/accuracy/dimension-ic` (with `sampleSize` 0 until the first screening writes them, which is correct — an empty cell is not a fabricated one).

---

### B-031 — NSE publishes insider filings dated in the future; they would never age out of a rolling window  `[P2]`  `RESOLVED 2026-08-25`

**Symptom.** First live insider capture stored three SOLARINDS rows with `transaction_date = 2026-11-09` — after today (2026-08-25) **and after their own `disclosure_date` of 2026-03-11**. A transaction cannot be disclosed eight months before it happens.

**Root cause.** Bad data in NSE's PIT feed (`acqfromDt`), not a parsing error — the surrounding fields parse correctly and the disclosure date is sane. The ingestion accepted whatever date the filing carried.

**Blast radius.** The Insider Pulse verdict is computed over a trailing 90-day window. A future-dated row satisfies `transaction_date >= today - 90` **permanently**, so it would be counted as "recent insider activity" forever, inflating event counts and net value indefinitely. In this instance the three rows were `GIFT` mode and therefore excluded from scoring anyway, so no verdict was distorted — but nothing prevented the next such row from being a `MARKET_PURCHASE`.

**Fix.** `InsiderDisclosureService.toEntity` now rejects future transaction dates: falls back to the disclosure date when that is usable, otherwise drops the row with a WARN naming the symbol and the bad date. The three stored rows were deleted.

**Files.** [InsiderDisclosureService.java](src/main/java/com/example/trading/insider/InsiderDisclosureService.java).

**Verification.** `SELECT count(*) FROM insider_disclosures WHERE transaction_date > CURRENT_DATE` returns 0. Two tests pin the behaviour (`futureTransactionDateFallsBackToDisclosure`, `futureDatedWithNoFallbackIsDropped`).

---

### B-032 — Saturday screening had no broker-token safety net  `[P2]`  `RESOLVED 2026-08-25`

**Symptom.** Latent, found by review rather than failure. The weekly full screening moved to 08:00 SAT (SPEC §3.4 carve-out). `TokenManagementService.dailyTokenRefresh` is `MON-FRI`, so on Saturday the *only* login attempt is the fire-and-forget one at app startup (07:50), with 3 retries.

**Blast radius.** If those retries all failed, the 08:00 screening would run with a placeholder token, every Kite call would return `TokenException`, and a full run of garbage scores would be persisted looking like a completed screening. On weekdays the 09:45 cron would have recovered it; Saturday has no second chance. A fabricated run silently poisons the score history *and* the accuracy tracker — the same failure shape as B-026, where a bare success count concealed a partial failure.

**Fix.** `weeklyFullScreening()` aborts with an ERROR naming the cause if `hasValidToken()` is false. A missing weekly run is recoverable by re-running `POST /api/multibagger/screen`; a fabricated one is not.

**Files.** [MultibaggerScheduler.java](src/main/java/com/example/trading/multibagger/MultibaggerScheduler.java).

**Verified 2026-12-27 (B-052 item 6).** The abort had been in place since 2026-08-25 but was untested, and it returned without a reason, so the jobs page would have read it as a 2 ms success. It now also calls `JobRunContext.skip("No valid broker token: ...")` ([MultibaggerScheduler.java:61](src/main/java/com/example/trading/multibagger/MultibaggerScheduler.java#L61)), so the run is recorded as SKIPPED with its reason (SPEC §56.3). `MultibaggerSchedulerTokenGuardTest` (2): with no token, nothing is screened, retired or scanned and the skip reason is recorded (`noTokenAbortsAndNamesTheReason` failed on the old code: no reason recorded); with a valid token the screening and retirement run. A test helper, `JobRunTestSupport`, opens a recorded run on the test thread. Full suite 1,711 tests green on `fix/open-bugs-sweep`, 2026-12-27.

---

### B-028 — Outcomes measured late were stored as on-time results; 20.8% of 30d and 29.4% of 90d rows carried a wrong horizon  `[P1]`  `RESOLVED 2026-08-24`

**Symptom**: found while auditing B-027's call sites, not by any alert. `recommendation_outcomes` rows labelled `horizon_days = 30` had actually run **30–124 days** (avg 36); `horizon_days = 90` rows ran 90–124.

```
horizon_days | outcomes | min_actual | avg_actual | max_actual
          30 |     9956 |         30 |         36 |        124
          90 |     3249 |         90 |         94 |        124
```

**Root cause**: `findDueForOutcome` selects every pick *older than* the cutoff that has no outcome row — not picks sitting on their anniversary. `RecommendationOutcomeScheduler` then priced them with `LocalDate.now()` and wrote `horizonDays = 30`. A pick issued 200 days ago therefore produced a 200-day return filed as a 30-day one. B-022's backfill amplified it: 1,247 previously-unmeasurable picks all became due at once and were measured on a single day.

**Blast radius**: every SPEC §23 calibration number computed from `findBySourceAndHorizon` — hit rate, mean return, excess vs Nifty, and per-dimension Information Coefficient — silently described a longer holding period than it claimed, for **20.8%** of 30d rows and **29.4%** of 90d rows. This includes the IC figures quoted in B-023 and B-024, so **those two must be re-read after this fix lands**; do not act on the pre-2026-08-24 IC values.

**Fix**:
- New `days_elapsed` column on `RecommendationOutcomeEntity` records how long the return really ran, independent of the label it is filed under. ([RecommendationOutcomeEntity.java](src/main/java/com/example/trading/persistence/RecommendationOutcomeEntity.java))
- `RecommendationOutcomeScheduler` populates it on write and now measures a pick only inside `horizon + MEASUREMENT_GRACE_DAYS` (7 days — enough for weekends, holidays and short downtime). Picks that drift beyond it are left unmeasured and counted in a new log line: an honest gap beats a mislabelled number. ([RecommendationOutcomeScheduler.java](src/main/java/com/example/trading/intelligence/recommendation/RecommendationOutcomeScheduler.java))
- `findBySourceAndHorizon` excludes rows whose `days_elapsed` exceeds `horizon + grace`, and excludes null ones rather than trusting them. ([RecommendationOutcomeRepository.java](src/main/java/com/example/trading/persistence/RecommendationOutcomeRepository.java))
- `SchemaMigrationRunner.backfillOutcomeDaysElapsed()` backfills existing rows from `measured_date - issued_date` and logs how many are drifted. Rows are **preserved, not deleted** — the price and date on them are real, only the label was wrong, so they stay available for a longer-horizon analysis.

**Lesson**: a horizon is a claim about elapsed time, so store the elapsed time rather than inferring it from the label. The same rule as B-026: record what actually happened next to what was intended, and reconcile the two in one place.

---

### B-027 — Price failures were silent, and 6 dead tickers burned 152 lookups per outcome run forever  `[P1]`  `RESOLVED 2026-08-24`

**Symptom**: the per-source tally added for B-022 immediately earned its keep — the 2026-08-24 15:22 run logged `MULTIBAGGER -> persisted=156, skipped=154`, a 50% skip rate the old aggregate-only line would have hidden. The 154 were not 154 broken picks but **6 delisted/renamed tickers repeated across ~25 historical screening dates**: `BLISSGVS` (43), `MTARTECH` (41), `PPAP` (32), `JBCHEPHARM` (18), `ONMOBILE` (16), `GSPL` (2) = 152, plus 2 MTARTECH rate-limit failures.

**Root cause (three separate defects)**:
1. `MarketDataService.fetchLatestPrice` fell through to `return 0.0` in **total silence** when Kite answered `{status=success, data={}}`. Only the `catch` branch logged, so a permanently dead symbol was indistinguishable from a transient blip — a direct violation of CLAUDE.md gotcha #15 sitting in the price path.
2. The six tickers were still in `Nifty200WatchlistService`'s pool, and because no outcome row is ever written for an unpriceable pick, `findDueForOutcome` re-selected them **every single day, forever**.
3. Kite bursts were only handled reactively. `executeWithRetry` already retried 429s (5 attempts, exponential backoff) yet those retries were **exhausted 31 times** on 2026-08-24 — 17 at 09:30, 10 at 15:00, 4 at 15:22 — each costing a real quote. The bursts come from the 4-thread scheduler pool firing several Kite-heavy jobs on the same cron minute, contradicting CLAUDE.md's claim that a pool of 4 is "small enough that several Kite-heavy scans never run in parallel and trip the broker 429 limit".

**Blast radius**: ~152 wasted Kite `/quote` calls per outcome run feeding the 429 pressure that *did* destroy real data elsewhere; a permanently inflated `skipped` count that would have masked the next genuine price-fetch regression; and at 09:30 the losses hit the morning briefing's inputs. MULTIBAGGER's measured outcomes were themselves unaffected — the 156 that persisted are correct.

**Fix**:
- Every failure path in `fetchLatestPrice` now logs at WARN and distinguishes empty payload / wrong key / missing `last_price`. ([MarketDataService.java](src/main/java/com/example/trading/marketdata/MarketDataService.java))
- The six tickers are removed from the pool with a comment naming the reason, per gotcha #14 (never guess a replacement). ([Nifty200WatchlistService.java](src/main/java/com/example/trading/scanner/Nifty200WatchlistService.java))
- A process-wide pacing gate (`reserveSlot`, 350 ms ≈ 2.9 req/s) now spaces every outbound Kite request at the single `executeWithRetry` choke point, so concurrent scheduler threads queue instead of bursting. Non-blocking by design — implemented with `delaySubscription` inside a `Mono.defer` so each retry claims its own slot and no scheduler thread sleeps. Covered by `KiteRequestPacingTest` (4 tests, incl. a 12-thread race asserting no two callers share a slot). ([KiteBrokerClient.java](src/main/java/com/example/trading/broker/kite/KiteBrokerClient.java))
- The B-028 grace window independently stops unpriceable picks being retried forever, so this cannot silently recur with a different symbol.

**Revised from the original write-up**: the first draft of this entry prescribed returning `null` instead of `0.0`. Auditing the call sites showed **113 of 125** `getCurrentPrice` callers dereference the result directly and would NPE, so changing the contract is a separate refactor, not a bug fix. The `0.0` sentinel is kept and now **documented on the method** as a hard contract (`<= 0` means "no price, never a real quote"); the silence, which was the actual defect, is fixed.

**Verification**: `mvn test` → 64 tests pass. Post-restart, watch for `No price for NSE:X: broker returned an empty quote payload` (previously absent entirely) and for the 09:30 / 15:00 429 clusters to disappear from the next trading day's log.

---

### B-026 — Nullable dimensions hit legacy NOT NULL constraints; 210 of 288 scores silently failed to persist  `[P0]`  `RESOLVED 2026-08-23`

**Symptom**: found while verifying the previous day's fixes, not by any alert. The 2026-08-22 17:59 screening logged `Screened: 288` and `Persisted 78 scores to database` — a **210-row shortfall** — with the only other evidence being 47 `SqlExceptionHelper` lines:

```
ERROR: null value in column "sector_tailwind_score" of relation "multibagger_scores" violates not-null constraint
```

`GET /api/multibagger/history?date=2026-08-22` returned 86 rows for a 288-stock run.

**Root cause**: introduced by the same-day change making the four fundamental dimensions nullable (`int` → `Integer`, so an unmeasurable dimension is excluded from the composite rather than scored a fake neutral). Hibernate `ddl-auto=update` **adds** columns but never **relaxes** an existing constraint, so `valuation_score`, `institutional_interest_score` and `sector_tailwind_score` kept the NOT NULL they were created with as primitives. Postgres then rejected every row carrying a null dimension — which, after the Sector Tailwind fix, was 206 of 288 stocks.

This is the exact mirror of the trap already recorded in CLAUDE.md ("Integer-Not-Null Migration Bug"): adding a primitive column to a populated table fails, and so does relaxing one. The existing note covered only the first direction.

**Fix**:
- `SchemaMigrationRunner.dropObsoleteNotNullConstraints()` issues `ALTER COLUMN ... DROP NOT NULL` for the three columns, guarded by an `information_schema` check so it is idempotent. ([SchemaMigrationRunner.java](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java))
- `persistScores` now logs at **ERROR with the shortfall and the first exception message** when any row fails. It previously logged failures at DEBUG and reported only the success count, which is why a 73% data-loss event read as a normal run. ([MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java))

**Verification**: on restart —
```
Schema migration: dropped NOT NULL on multibagger_scores.valuation_score
Schema migration: dropped NOT NULL on multibagger_scores.institutional_interest_score
Schema migration: dropped NOT NULL on multibagger_scores.sector_tailwind_score
```

Then a full re-run of the screening on 2026-08-23 17:25 —
```
Multibagger Screening: Persisted 288 scores to database
Multibagger Screening: Completed. Screened: 288, Quality-rejected: 73, Failed: 6,
                       Candidates (top 20.0% and score>=60): 64 (22% of screened)
```
`Screened == Persisted == 288` (was 288 vs 78), **0** `violates not-null` lines in the whole run (was 47), and `GET /api/multibagger/history?date=2026-08-23` returns **288** rows (was 86 for the same universe). Crucially the rows carry the nulls that used to be rejected — 206 null `sector_tailwind_score`, 13 null `valuation_score` — proving the constraint drop, not merely that fewer nulls occurred.

**Blast radius pre-fix**: one screening run's worth of data (2026-08-22) is 73% incomplete in `multibagger_scores`. That table feeds thesis-drift/score-decay trends, per-dimension IC, and the §23 accuracy loop — so the gap is real but confined to a single run, and the affected day was a Saturday manual run rather than a scheduled screening.

**Lesson**: "screened N" and "persisted N" are different numbers and must be reconciled in the same log line. A success count alone cannot reveal a partial failure.

---

### B-022 — SECTOR_REVERSAL recorded 1,247 picks but produced ZERO measured outcomes for four months  `[P0]`  `RESOLVED 2026-08-22`

**Symptom**: `GET /api/accuracy/by-source/SECTOR_REVERSAL` returned `sampleSize: 0` at every horizon. One of the three recommendation engines was completely unmeasured — no hit rate, no IC, absent from the weekly accuracy email — while MULTIBAGGER had 8,261 outcomes at 30d.

**Root cause**: a **symbol-format mismatch**, not a capture failure. Capture worked fine (1,247 picks recorded since 2026-04-20), but `EarlyUpsideScanner` sets the **bare** symbol on its DTO (`AXISBANK`) while MULTIBAGGER and QUANT_DISCOVERY pass exchange-prefixed symbols (`NSE:AXISBANK`). Kite's `/quote` returns `{status=success, data={}}` for a bare symbol, so `RecommendationOutcomeScheduler` got a null price and hit `skipped++; continue;` for every single pick.

Two things kept it invisible for four months:
1. The scheduler logged only an **aggregate** `persisted=578, skipped=1499` — a plausible-looking ratio that never revealed one source failing 100% of the time.
2. `MarketDataService.getCurrentPrice` used `priceCache.computeIfAbsent`, and `fetchLatestPrice` returns `0.0` on failure — so the failed lookup was **cached as 0.0 for the JVM's lifetime**. Once any sector scan touched a bare symbol earlier in the day, the 15:22 outcome run got the poisoned 0.0 with no broker call and no log line at all.

**Fix**:
- Normalise at the single capture choke point — [RecommendationTracker.java](src/main/java/com/example/trading/intelligence/recommendation/RecommendationTracker.java) prefixes `NSE:` when no exchange is present. Fixes all current and future engines without touching the DTOs and email templates that legitimately use bare names.
- One-shot backfill of the 1,247 existing rows in [SchemaMigrationRunner.java](src/main/java/com/example/trading/persistence/SchemaMigrationRunner.java) (idempotent — matches only unprefixed rows).
- [MarketDataService.java](src/main/java/com/example/trading/marketdata/MarketDataService.java) no longer caches a non-positive price, so a failed lookup is retried instead of poisoning the cache permanently.
- [RecommendationOutcomeScheduler.java](src/main/java/com/example/trading/intelligence/recommendation/RecommendationOutcomeScheduler.java) now tallies per source and emits a **WARN when a source skips 100% of its due picks**. Also split the market-hours guard onto the `@Scheduled` entry point so the manual `POST /api/accuracy/refresh-outcomes` actually works — it previously returned `{"status":"ok"}` having silently no-opped outside 09:15–15:30.

**Verification** (live):
```
Schema migration: prefixed 1247 bare recommendation symbols with 'NSE:' (B-022)
Recommendation outcomes: persisted=2185, skipped=151
Recommendation outcomes: SECTOR_REVERSAL -> persisted=1435, skipped=0
Recommendation outcomes: MULTIBAGGER     -> persisted=737,  skipped=151
Recommendation outcomes: QUANT_DISCOVERY -> persisted=13,   skipped=0
```
`by-source/SECTOR_REVERSAL` now returns sampleSize **1114** @30d (hit rate 53.9%, IC −0.061) and **321** @90d (54.8%, IC −0.047).

**Blast radius pre-fix**: a third of the recommendation engine was flying blind. Worse, the newly-visible numbers show SECTOR_REVERSAL's IC is **negative at both horizons** — its score is mildly *inversely* related to realised return, so it was actively unhelpful and nobody could have known.

---

### B-021 — Delivery-% wealth signal dead for the entire universe  `[P1]`  `RESOLVED 2026-08-22`

**Symptom**: `deliveryPercent` null for **287/287** screened stocks, disabling the delivery-% arm of the wealth-signal bonus (SPEC §12.7: STRONG_HANDS +2 / SPECULATIVE −1) and the "Delivery %" line in Deep Research.

**Root cause**: sourced from `/api/quote-equity?section=trade_info`, which NSE bot-walled (B-018). It also burned **722 doomed HTTP calls per screening run** (two per stock).

**Fix**: new [NseDeliveryDataService](src/main/java/com/example/trading/ai/NseDeliveryDataService.java) reading NSE's daily full bhavcopy at `nsearchives.nseindia.com/products/content/sec_bhavdata_full_DDMMYYYY.csv`, field `DELIV_PER`. Strictly better than what it replaces:
- **One request covers the whole market** (~3,470 symbols) instead of ~300 per-stock calls — a full run costs a single ~400ms fetch.
- No cookie jar or session warm-up; the archive host needs only a browser User-Agent.
- Averages over 5 sessions, smoothing the single-day noise that could flip a STRONG_HANDS/SPECULATIVE verdict.

**Gotchas encoded in the implementation**:
- `BE`/`BZ` trade-to-trade rows carry a literal `-` for delivery — parsed as null, not zero.
- **HTTP 200 does not imply fresh data**: Sunday 16-Aug-2026 returns a complete CSV whose `DATE1` is `14-Aug` — a silently stale copy of the prior Friday. The parser validates `DATE1` against the requested date and skips mismatches, otherwise a session would be double-counted into the average.
- The file publishes after close, so a same-day fetch during market hours 404s; data is T-1 onward.

**Verification**: `Delivery data: loaded 2647 symbols averaged over 5 session(s)`; RELIANCE 57.49% (single-day 20-Aug value 47.55% cross-checked identical to the per-symbol `historicalOR` feed).

---

### B-019 — Multibagger scoring weights sum to 1.15, inflating every composite by 15%  `[P0]`  `RESOLVED 2026-08-22`

**Symptom**: the daily screen flagged **201 of 291 stocks (69%)** as candidates on 2026-08-20 and 211 of 296 (71%) on 2026-08-18. A screen that passes ~70% of its universe has no selectivity. 41% of the universe earned `STRONG_MULTIBAGGER`; 30% earned grade A+.

**Root cause**: the eight scoring weights are `@ConfigurationProperties`, so [application.yml](src/main/resources/application.yml) overrides them **individually** — any dimension omitted from the yml silently keeps its Java default. The yml block was written before the Financial Quality dimension was added (SPEC §12.5 rebalance, 2026-04-19) and listed only the original seven weights, which sum to exactly 1.00. `financial-quality-weight` was never added, so it kept `MultibaggerConfig`'s default of `0.15`.

Effective sum = **1.15**, i.e. `composite = 1.15 × (weighted mean of the 8 dimensions)`. The yml's own comment said "must sum to 1.0", which is what made it invisible — the seven listed values do.

Consequence: every threshold meant something 15% looser than it read.

| stated threshold | actual dimension-average required |
|---|---|
| 60 (candidate) | 52.2 |
| 65 (§23 recommendation capture) | 56.5 |
| 80 (`STRONG_MULTIBAGGER`) | 69.6 |

**Fix**: set all eight weights explicitly in the yml, matching the SPEC §12.5 rebalance (0.18/0.12/0.12/0.12/0.13/0.10/0.08/0.15 = 1.00), and added a `@PostConstruct` guard in [MultibaggerConfig.java](src/main/java/com/example/trading/multibagger/MultibaggerConfig.java) that **refuses to boot** if the sum drifts more than 0.001 from 1.0. Failing fast is deliberate — a silently mis-scaled score produces plausible-looking but systematically wrong recommendations, and the §23 accuracy loop cannot detect a uniform scale factor (it shifts every score equally, so relative ranking looks fine).

**Blast radius pre-fix**: every `multibagger_scores` row ever written carries an inflated composite. The `recommendations` table captured picks at an effective threshold of 56.5 rather than 65, so the §23 hit-rate and IC statistics were computed over a far less selective pick set than intended — which is consistent with the measured 30-day IC of 0.075, below the 0.10 "useful signal" bar. Historical scores are not retroactively comparable to post-fix ones.

---

### B-020 — HIGH_RISK composite cap applied before the bonuses it is meant to gate  `[P1]`  `RESOLVED 2026-08-22`

**Symptom**: SPEC §12.5 guarantees a `HIGH_RISK` financial-quality stock is "hard-capped at 54, so structurally fragile balance sheets can never cross the 65-point recommendation threshold". On the 2026-08-20 run, 4 of 15 HIGH_RISK stocks finished **above** the cap: MPHASIS 62, INDIGO 60 (ROE −34%), SHOPERSTOP 59 (ROE −12%), PVRINOX 55.

**Root cause**: the cap ran at the top of the bonus chain, before six post-composite adjustments worth up to **+47** (market cap +5, earnings +13, insider +7, analyst +5, wealth +10, capital efficiency +12). A stock capped to 54 could immediately claw back past the threshold. `QuantitativeDiscoveryService` already applies its equivalent cap after all scoring — the two engines disagreed.

**Fix**: moved the cap to after the entire bonus chain in [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java), with a comment at the old site explaining why it must stay last.

**Blast radius pre-fix**: fragile balance sheets could be emitted as candidates. None crossed 65 on the sampled run, so §23 capture was not yet polluted — but MPHASIS at 62 was three points away, and the guarantee SPEC advertises was simply not true.

---

### B-018 — NSE `quote-equity` 403s for every stock, nulling PE / market cap / industry and killing the reverse-DCF outright  `[P0]`  `RESOLVED 2026-08-22`

**Symptom**: `Using hardcoded Sector PE fallback for {symbol}` WARN for **all 374 distinct symbols** in the 18–20 Aug audit window. Underneath it, at DEBUG level: `NSE API call failed for {symbol}: 403 Forbidden from GET https://www.nseindia.com/api/quote-equity` — **1,898 calls, 1,898 failures, zero successes**. Also visible as `MarketCap=null Cr` ×104.

The warning badly under-sold the damage. It reads like a minor sector-PE degradation, but `fetchFromNSE` returns null *as a whole* on failure, so **stock PE, market cap, EPS and industry were all null for every stock**, for an unknown period before 18 Aug.

**Root cause**: NSE put `/api/quote-equity` behind Akamai bot protection. This is endpoint-specific, not a session problem — verified empirically: with one warmed cookie jar, `/api/fiidiiTradeReact` returns 200 while `/api/quote-equity` returns 403 on the very next request. Sibling endpoints `equity-meta-info`, `equity-stockIndices` and `search/autocomplete` now 404 (NSE restructured their API surface). Header/referer/`Sec-Fetch-*` tuning and warming `get-quotes/equity?symbol=X` first were all tried and all still 403.

**Fix**: stop depending on a hostile endpoint. Valuation is now **computed from data the app already fetches reliably**:
- Shares outstanding = `PaidUpValueOfEquityShareCapital / FaceValueOfEquityShareCapital`, read from the integrated-filing XBRL (B-017). Present in **both** the `INDAS` and `BANKING` taxonomies. Exact, and immune to exceptional items — unlike back-solving shares from profit÷EPS, which overstated Reliance's market cap by 18% (₹21.0 L cr vs the correct ₹17.8 L cr).
- `marketCapCr = price × sharesCr`, price from Kite via `MarketDataService`.
- `stockPe = marketCapCr / ttmProfit` — deliberately *not* `price / EPS`, so PE still resolves for filers whose EPS element we can't parse.
- Added the BANKING taxonomy's EPS aliases (`BasicEarningsPerShareAfterExtraordinaryItems`, `...BeforeExtraordinaryItems`). Without these, EPS was null for **every bank**.
- Out-of-bounds guard (PE ≤0 or >500, mcap <₹10 cr or >₹30 L cr) discards implausible results rather than letting them poison a score.
- **Circuit breaker** on the NSE call: opens after 10 consecutive failures, re-arms after 6h. Stops ~1,100 doomed HTTP calls per screening run while still auto-recovering if NSE ever unblocks.
- Sector PE can now be a **live median of peer PEs** when the caller supplies a sector hint (`getValuationData(symbol, sectorHint)`), falling back to the hardcoded table below 5 samples. Bucketing and lookup use the same taxonomy by construction, avoiding the mismatch behind CLAUDE.md "Critical Bug Fixes" #9.

Files: [StockValuationService.java](src/main/java/com/example/trading/holdings/StockValuationService.java), [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) (share count + bank EPS aliases), [MultibaggerScreenerService.java](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java) (passes sector hint).

**Verification** (live, post-restart — share counts cross-checked against real outstanding shares):

| Symbol | Shares (cr) | Price | Market cap | PE | Was |
|---|---|---|---|---|---|
| RELIANCE | 1,353.3 | 1,316.0 | ₹17,80,943 cr | 20.2 | null |
| HDFCBANK | 1,540.1 | 726.95 | ₹11,19,598 cr | 13.8 | null (no bank EPS) |
| ICICIBANK | 717.5 | 1,420.0 | ₹10,18,807 cr | 17.1 | null |
| SBIN | 923.1 | 1,048.7 | ₹9,68,013 cr | 11.0 | null |
| ITC | 1,253.0 | 269.4 | ₹3,37,545 cr | 16.7 | null |

`GET /api/research/valuation/NSE:RELIANCE` returns a real verdict again instead of `INSUFFICIENT_DATA` — the reverse-DCF had been dead for every stock in the universe (it hard-bails on a null market cap at [IntrinsicValuationService.java:62](src/main/java/com/example/trading/ai/IntrinsicValuationService.java#L62)).

**Blast radius pre-fix** — comparable to B-003 in severity:
- **Reverse-DCF returned `INSUFFICIENT_DATA` for 100% of stocks**, so the Valuation dimension's DCF half (50% of a 13%-weight dimension) contributed nothing and `multibagger_scores.dcf_*` were all null
- PE-deviation — the other half of that dimension — was also null
- Market-cap category wrong for everything, so the small-cap +5 / large-cap −3 bonus misfired universe-wide
- PEG (wealth-signal bonus) uncomputable
- `valuation.getIndustry()` null broke the NBFC/financial industry hint that `analyzeCapitalEfficiency` relies on to suppress misleading ROCE/D-E for lenders
- Peer-comparison PE/market-cap columns blank in Deep Research

**Caveats**:
- PE uses trailing twelve months including exceptional items — standard for trailing PE, but a demerger/one-off will distort it for a quarter.
- Loss-making companies return null (PE meaningless); the DCF already treats them as `NOT_APPLICABLE`.
- Sector PE stays hardcoded for callers that pass no sector hint (e.g. the single-symbol research endpoints). Only the screener passes one today. The hardcoded table can be badly wrong — ITC computes PE 16.7 against a hardcoded FMCG sector PE of 50, implying a −67% "cheap" deviation that the live median corrects.

### B-001 — `DataCleanupScheduler` throws every day at 15:28 IST  `[P0]`  `RESOLVED 2026-05-10`

**Symptom**: Daily scheduled cleanup at 15:28 IST aborted with `InvalidDataAccessApiUsageException: Argument [LocalDateTime] did not match parameter type [LocalDate]`. Caught in May 8 logs at line 19047. Cleanup of `signal_performance_tracking` and any subsequent table never ran.

**Root cause**: `SignalPerformanceEntity.signalDate` is `LocalDate`, but the JPA delete query bound the parameter as `LocalDateTime`. Hibernate refused to coerce.

**Fix**: Repository signature changed to `LocalDate`, caller updated. ([SignalPerformanceRepository.java:86](src/main/java/com/example/trading/analytics/SignalPerformanceRepository.java#L86), [DataCleanupScheduler.java:214-220](src/main/java/com/example/trading/scheduler/DataCleanupScheduler.java#L214))

**Verification**: Compiles cleanly. Empirical proof = next 15:28 IST Mon-Fri scheduler run with no exception.

**Blast radius pre-fix**: Tables grew unbounded — `signal_performance_tracking`, plus any cleanup steps that ran after `cleanupSignalPerformance()` in `performDailyCleanup()`. Not directly affecting investment decisions, but DB health was degrading silently.

---

### B-002 — Sector Reversal weekly model retrain fails on save `[P1]`  `RESOLVED 2026-05-10`

**Symptom**: Friday 15:20 IST trainer ran end-to-end, evaluated successfully (Acc=0.79, AUC=0.75), then died at the save step with `TypeError: _estimator_type undefined. Please use appropriate mixin to define estimator type.` Java logged ERROR + script exit code 1, then misleadingly emitted `=== SECTOR REVERSAL MODEL TRAINING COMPLETED ===` from a `finally` block. Model on disk never updated.

**Root cause**: Python 3.14 + newer xgboost dropped a sklearn-mixin attribute that `XGBClassifier.save_model()` relies on. The other ML scripts (`train_holdings_models.py`, `train_holdings_simple.py`) already used the booster path (`model.get_booster().save_model(...)`) and were unaffected.

**Fix**: One-line change to use the booster API. ([scripts/train_sector_reversal_model.py:212](scripts/train_sector_reversal_model.py#L212))

**Verification**: Reproduced the same call pattern in a Python REPL — `xgb.XGBClassifier(...).fit(X,y).get_booster().save_model('/tmp/test_xgb.json')` succeeds on the same Python 3.14 install.

**Blast radius pre-fix**: Sector reversal model was stuck on whatever was on disk before the breakage (likely from when older xgboost was installed). Sector reversal predictions stayed on a frozen model — degraded but not actively wrong.

---

### B-003 — NSE quarterly-results endpoint silently returned `INSUFFICIENT_DATA` for 100% of stocks `[P0]`  `RESOLVED 2026-05-10`

**Symptom**: Every `Earnings growth analysis for {symbol}: verdict=INSUFFICIENT_DATA, QoQ revenue=null%, YoY profit=null%` — 516 of 516 calls in the May 8 audit window. Even for stocks where 8 quarters were "fetched" successfully.

**Root cause**: NSE changed their schema (~2026-04). The legacy endpoint `/api/corporates-financial-results?index=equities&symbol=...` now returns only filing **metadata** (filing date, format, broadcast time, XBRL link) — the actual numeric fields (`revenueOperations`, `proLossAftTax`, `basicEPS`, etc.) were removed and the numbers moved into separate XBRL files.

**Fix**: Switched to `/api/results-comparision?index=equities&symbol=...` which returns 5 quarters of comparison data with field names like `re_net_sale`, `re_con_pro_loss`, `re_basic_eps_for_cont_dic_opr`, `re_int_new`, `re_oth_exp`, `re_staff_cost`, `re_rawmat_consump`. Values are in **lakhs** — converted to **crore** (÷100) before returning, since `IntrinsicValuationService` and the multibagger pipeline expect crore. Also case-insensitive `dd-MMM-yyyy` parser to handle `"31-DEC-2024"` (uppercase). ([NseDataService.java:108-200](src/main/java/com/example/trading/ai/NseDataService.java#L108))

**Verification (real numbers cross-checked against company reports)**:
- `GET /api/research/earnings/NSE:RELIANCE` → revenue=₹1,28,260 cr, profit=₹8,721 cr, EPS=6.44 (matches Reliance Q3 FY25 standalone)
- `GET /api/research/earnings/NSE:TCS` → YoY revenue +5.98%, YoY profit +10% (matches TCS Q3 FY25)
- `GET /api/research/earnings/NSE:INFY` → YoY revenue +7.46%, latest net margin 18.2% (matches Infosys reporting)

**Blast radius pre-fix** — *this was the most damaging bug*:
- Multibagger Earnings Growth Bonus (up to +8 pts) always neutralised
- Holdings report's "Earnings Trend-Break Alerts" never fired
- Deep Research dimension 12 (Earnings) was empty
- DCF intrinsic valuation lacked the historical-CAGR reference, treating all stocks as INSUFFICIENT_DATA for comparison
- **Investment shortlist was ranking on partial signals for ~3 months**

**Caveats** (also tracked as B-009, B-010):
- Banks: `re_net_sale` not populated; profit growth works, revenue is N/A
- Depreciation: not in JSON, falls back to net-profit-only FCF proxy in DCF

---

### B-004 — NSE shareholding endpoint 404 for every stock (1,253 calls, 0 successes) `[P0]`  `RESOLVED 2026-05-10`

**Symptom**: `Shareholding history fetch failed for {symbol}: 404 Not Found from GET https://www.nseindia.com/api/corporate-shareholding`. 923 occurrences May 8 + 330 May 10. Across 383 distinct symbols. Zero successful fetches.

**Root cause**: NSE deprecated `/api/corporate-shareholding` in favour of `/api/corporate-share-holdings-master?index=equities&symbol=...`. The new endpoint returns a list of filing records with summary fields (`pr_and_prgrp` for promoter %, `public_val` for public %, `date`) and an XBRL link for granular data.

**Fix**: Switched to the new endpoint in both `fetchShareholdingHistory` (used by multibagger Insider Activity Bonus + Institutional Interest dimension + thesis-drift) and the legacy `fetchShareholding` method. ([NseDataService.java:732, 263](src/main/java/com/example/trading/ai/NseDataService.java#L732))

**Verification**:
- `GET /api/research/shareholding/NSE:RELIANCE` → 8 quarters tracked, promoter change −0.24%, insider signal SELL (Reliance promoters did slightly trim — plausible)
- `GET /api/research/shareholding/NSE:HDFCBANK` → 8 quarters, promoter 0% (correct — HDFC Bank has no promoter holding, fully institutional)

**Blast radius pre-fix**:
- Multibagger Institutional Interest dimension (10% weight) was stuck at neutral 40 for every stock
- Multibagger Insider Activity Bonus (up to ±5 pts) always neutral
- Deep Research dimension 13 (Shareholding) was empty
- HoldingsDecayService and thesis-drift had no insider trigger
- Pledge tracking: silently absent — HIGH_RISK cap couldn't fire on pledge alone

**Caveats** (tracked as B-011, B-012):
- FII/DII split is now approximated 50/50 from the public bucket (XBRL has the real split — not parsed yet)
- Pledge % is `null` (XBRL has the boolean — not parsed yet)

---

### B-006 — FII/DII bulk/block deals parser missed the new `watp` price field `[P2 → effectively P1]`  `RESOLVED 2026-05-11`

**Symptom**: `Parsed 0 institutional BULK/BLOCK deals` on every run, going back at least to the May 8 audit. Sector-flow analysis silently degraded — the multibagger Institutional Interest dimension lost half its data, and the daily FII/DII email's "Bulk/Block Deals" section was empty.

**Root cause**: NSE's `/api/snapshot-capital-market-largedeal` endpoint changed the price field name. Code looked for `tradedPrice`, `tradePrice`, `wghtAvgPrice` — none present. The current key is `watp` (weighted-average traded price). Missing field → price=0 → value=0 → `if (value < 10) continue;` filter dropped every single deal.

**Fix**: Added `watp` to the price-field fallback chain in `parseDeals`. ([FiiDiiDataService.java:507-513](src/main/java/com/example/trading/fiidii/FiiDiiDataService.java#L507))

**Verification**: Endpoint now returns `Parsed 1 institutional BULK deals` + `Parsed 45 institutional BLOCK deals` for 2026-05-08 (from a raw 78 bulk + 106 block deals; the rest correctly filtered out as non-institutional client names like "JUNOMONETA FINSOL"). Trigger: `POST /api/fiidii/trigger-report` returns `fiiNet=-4110.6, diiNet=+6748.13` cr.

**Blast radius pre-fix**: Multibagger Institutional Interest dimension lost the bulk-deal signal, sector-flow analysis ran on empty data, FII/DII email's deal sections were blank. The same NSE schema flip that broke quarterly results (B-003) also broke this — it's worth grepping for more `tradedPrice`/legacy field references during the next audit.

---

### B-009 — Bank stocks silently lost YoY revenue growth signal `[P2 → effectively P1]`  `RESOLVED 2026-05-11`

**Symptom**: HDFCBANK, ICICIBANK, SBIN, and other banks returned `yoyRevenueGrowth: N/A` from `/api/research/earnings/...`, biasing their multibagger composite scores downward. Profit growth and EPS worked, so the composite wasn't fully broken — just systematically penalised banks' Earnings Growth dimension.

**Root cause**: NSE's `results-comparision` populates **different fields by industry**. Corporates use `re_net_sale`; banks use `re_int_earned` (interest income) + `re_oth_inc` (other income), aggregated as `re_tot_inc`. The parser only read `re_net_sale`.

**Fix**: Added `re_tot_inc` as the fallback when `re_net_sale` is null. Also added `re_net_profit` as profit fallback (banks populate `re_net_profit` directly when `re_con_pro_loss` is missing) and `re_oper_exp_bef_pro_cont` as the bank-specific operating-profit field (Indian banks' Pre-Provision Operating Profit). ([NseDataService.java:174-217](src/main/java/com/example/trading/ai/NseDataService.java#L174))

**Verification**:
- HDFCBANK: `yoyRevenueGrowth: 7.02%`, `yoyProfitGrowth: 2.22%`, `latestNetMargin: 19.13%` (was N/A). Matches HDFC Bank's reported Q3 FY25 standalone total income of ₹87,460 cr vs prior-year ₹81,720 cr ≈ 7% growth.
- ICICIBANK: `yoyRevenueGrowth: 13.03%`, `yoyProfitGrowth: 14.81%`, `growthVerdict: MODERATE_GROWTH`. Matches their reported Q3 FY25.

**Blast radius pre-fix**: All bank holdings (HDFCBANK, ICICIBANK, SBIN, KOTAKBANK, AXISBANK, INDUSINDBK, IDFCFIRSTB, FEDERALBNK, BANDHANBNK, BANKBARODA, CANBK, PNB) had their multibagger composite score under-weighted on the Earnings Growth dimension. With YoY revenue missing, the verdict defaulted toward STAGNANT — a real systematic bias in the recommendation engine for the financial sector.

---

### B-011 — Pledge % silently absent; HIGH_RISK promoter pledge flag never fired `[P2 → effectively P1]`  `RESOLVED 2026-05-11`

**Symptom**: `pledgePercent` was always null on every stock's shareholding history. `FinancialQuality.scoreLeverage` and `scorePledgeAndTrend` (which check `pledge > 50` and `< 50`) silently fell through, treating every stock as "no pledge". Promoter-pledged companies — the textbook profile of debt-trapped Indian small/mid-caps — could cross the 65-point multibagger threshold unchallenged.

**Root cause**: NSE's new shareholding endpoint (`/api/corporate-share-holdings-master`) doesn't include pledge in the JSON. The numeric percentage lives in a per-record XBRL file at `<EncumberedShareUnderPledgedAsPercentageOfTotalNumberOfShares contextRef="ShareholdingOfPromoterAndPromoterGroup_ContextI">`. The old code returned null for pledge unconditionally.

**Fix**: Added `fetchPledgePercentFromXbrl(xbrlUrl)` that:
1. Fetches the XBRL file (~300 KB; required a 2 MB WebClient buffer — same DataBufferLimitException class as the Kite instruments CSV fix)
2. Reads `WhetherAnySharesHeldByPromotersAreEncumberedUnderPledgedForPromoterAndPromoterGroup`. If `false`, returns 0.0 (explicit "no pledge").
3. Otherwise parses `EncumberedShareUnderPledgedAsPercentageOfTotalNumberOfShares` with the promoter context, multiplies by 100 (XBRL stores ratios, system uses percent).
4. Called only for the latest quarter to keep network cost bounded — one XBRL fetch per stock per 30-min cache TTL.

[NseDataService.java:303-417](src/main/java/com/example/trading/ai/NseDataService.java#L303)

**Verification**:
- ADANIENT: `pledgePercent: 0.8` (matches probed XBRL value of 0.008 ratio × 100)
- RELIANCE: `pledgePercent: 0.0` (boolean=false → explicit zero, not null)
- ZEEL: `pledgePercent: 5.38` (a real, non-zero value on a stock known to have promoter pledge issues)

**Known caveat**: The XBRL value is "pledged as % of TOTAL shares", not "as % of promoter holding". For ADANIENT (promoter=74.67%), 0.8% of total ≈ 1.07% of promoter holding. FinancialQuality's `pledge > 50` check is therefore now a stricter threshold than originally intended — it will only fire at extreme pledge levels (50% of total shares = ~100% of a 50%-promoter holding). Tracked as a follow-up calibration; the immediate win is that pledge is no longer invisible.

**Blast radius pre-fix**: Any stock with high promoter pledge could quietly cross the multibagger recommendation threshold. This is the classic profile of speculative small/mid-caps where the promoter has secured loans against equity — exactly the stocks the HIGH_RISK cap was built to filter out.

---

### B-005 — 23 stale stock symbols polluting multibagger screening `[P1]`  `RESOLVED 2026-05-10`

**Symptom**: Multibagger run summary `Screened: 317, Failed: 23` — about 7% of the universe failing token resolution every run. ERROR-level log spam: `Token resolution failed. Available keys in response: []` for `NSE:LTIM, NSE:KWIL-BE, NSE:LAKSHMIMACH, NSE:AEGISCHEM, NSE:LAXMIORG, NSE:MINDAIND, NSE:RANEENGINE, NSE:TVSSUPRA, NSE:WABCOINDIA, NSE:SEQUENT, NSE:STRIDES, NSE:SHANKARA, NSE:V-MART, NSE:VARUNBEV, NSE:WELSPUNIND, NSE:SUBEX, NSE:EQUITAS, NSE:IIFLWAM, NSE:MAS, NSE:ERAMAT, NSE:MAITHAN, NSE:TATAMETALI, NSE:RHI, NSE:GMRINFRA, NSE:TATAMOTORS, NSE:PGHH`.

**Root cause**: Mix of corporate actions (TATAMOTORS demerger → TMPV, GMRINFRA → GMRAIRPORT, IIFLWAM → 360ONE, VARUNBEV → VBL, EQUITAS → EQUITASBNK), renames (LAKSHMIMACH → LMW, MINDAIND → UNOMINDA, RHI → RHIM, WABCOINDIA → ZFCVINDIA), series moves (KWIL-BE), and possibly delisted (SUBEX, ERAMAT). For some, the new symbols already existed in another tier (NIFTY_NEXT_50 / NIFTY_MIDCAP_100).

**Fix (conservative)**: Removed all 23 from the universe lists. *No replacements added* — wrong replacement would mean analysing the wrong company. ([Nifty200WatchlistService.java:96-151](src/main/java/com/example/trading/scanner/Nifty200WatchlistService.java#L96), [MultibaggerScreenerService.java:85, 136](src/main/java/com/example/trading/multibagger/MultibaggerScreenerService.java#L85), [SectorReversalConfig.java:37-40](src/main/java/com/example/trading/scanner/sector/SectorReversalConfig.java#L37))

**Verification**: End-to-end multibagger screening run on 2026-05-10 18:49 IST: `Screened: 286, Quality-rejected: 82, Failed: 0, Candidates (score>=60): 161`. Compared to baseline May 8: `Screened: 317, Quality-rejected: 52, Failed: 23, Candidates: 182`.

**Blast radius pre-fix**: Each run wasted ~30 seconds on dead Kite calls (incidentally adding to 429 risk on adjacent stocks). Failed stocks were silently absent from screening — an investor scanning the candidate list would never know that 23 stocks weren't even evaluated.

**Follow-up** (tracked as B-013): Re-add verified replacements after confirming each against the Kite instruments cache.

---

## Coverage Improvements (not bugs, but tracked for history)

### C-001 — Added Chemicals and Housing sector tracking `2026-05-11`

**What changed**: Added `NIFTY CHEMICALS` and `NIFTY HOUSING` to the sector reversal scanner ([SectorReversalConfig.java](src/main/java/com/example/trading/scanner/sector/SectorReversalConfig.java)). Previously the scanner tracked only 10 sectors; chemical stocks (PI Industries, Deepak Nitrite, SRF, etc.) and housing-finance stocks (PNB Housing, LIC Housing, Aptus, SBFC, etc.) were ignored at the sector level — they could only surface via the multibagger universe.

**Verified live**: First scan after deployment produced real picks — NIFTY HOUSING surfaced SBFC (STRONG_BUY, score 80), PNBHOUSING (BUY, 66), APTUS (BUY, 66). NIFTY CHEMICALS surfaced PIIND (BUY, 69), DEEPAKNTR (BUY, 66), SRF (BUY, 66).

**Side fixes**:
- Added proxy stocks (PIIND, LICHSGFIN) in [NiftySectorService.getProxySymbol](src/main/java/com/example/trading/scanner/sector/NiftySectorService.java) so sector-level reversal analysis still works when the Kite index quote endpoint is rate-limited.

**Still open** (intentionally not addressed in this change): the multibagger `STOCK_SECTOR_MAP` and `FiiDiiConfig.sectorMapping` still under-tag chemical and HFC stocks (only 3 chemicals + 0 HFCs are sector-tagged). This degrades the Sector Tailwind dimension of the multibagger composite for those stocks. Tracked as a separate follow-up — ask if needed.

---

### B-014 — Single-threaded scheduler starves late-afternoon jobs (recommendation outcomes, weekly accuracy email, tax-lot capture) `[P1]`  `RESOLVED 2026-05-23`

**Symptom**: On Fri 2026-05-22, three scheduled jobs failed to run despite the app being up until 15:59:
- 15:22 recommendation-outcome update — no log line all day (SPEC §23 calibration data not updated)
- 15:25 weekly recommendation-accuracy email — never sent
- 15:28 tax-lot auto-capture — slipped to 15:31:19 then aborted with `"TaxLot auto-capture: market closed — skipping"`, so that day's BUY/SELL fills were never captured into the tax-lot ledger (SPEC §9.3).

Found while auditing 5 days of logs. The `scheduling-1` thread logged 580–740 lines/second *continuously* from 15:17 through 15:31 — 100% saturated by a multibagger screen the entire window.

**Root cause**: Spring's default `@Scheduled` executor is **single-threaded** (one `scheduling-1` thread for all ~50 jobs — no `TaskScheduler` bean was defined). The 15:00–15:30 IST window is densely packed (15:00 breakout scan → 15:15 holdings ×2 → multibagger screen → 15:22 recommendation outcome → 15:25 accuracy email → 15:28 tax capture). A long-running scan (multibagger/holdings can run 14+ min) serialises every later job behind it. Because every job's first line is the mandatory `MarketHoursService.isMarketOpen()` guard (CLAUDE.md), a job pushed past the 15:30 close then **silently self-aborts** — the lateness converts into a skip. Hits the Friday accuracy report *every* week, and the 15:22/15:28 jobs on any day the afternoon scan runs long.

**Fix**: Added a multi-threaded `TaskScheduler` bean (pool size 4, `sched-` prefix, wait-for-completion-on-shutdown 30s) in [SchedulingConfig.java](src/main/java/com/example/trading/config/SchedulingConfig.java). The lightweight, time-critical afternoon jobs (recommendation outcome, tax capture, accuracy email — all quick DB / single-price reads) now get a thread even while a heavy Kite-bound scan occupies another. Pool deliberately kept small (4, not large) so several Kite-heavy scans never run in parallel and trip the broker 429 limit. `@Async` was intentionally NOT enabled (no `@EnableAsync` exists; enabling it would silently change `SignalTrackingIntegrator`'s two `@Async` methods from sync to async).

**Verification**: `mvn compile` → BUILD SUCCESS. On restart, expect `Scheduler pool initialized: 4 threads (prefix 'sched-')` and scheduled work now logging on `sched-1..4` threads instead of `scheduling-1`. Empirical proof = next Fri 15:22 recommendation-outcome update **and** 15:25 accuracy email both fire, and tax-lot capture completes at ~15:28 (not skipped) on a day with a long afternoon scan.

**Blast radius pre-fix**: SPEC §23 recommendation-accuracy calibration silently stopped updating on busy afternoons (skewing hit-rate / IC history); the weekly accuracy email was missed every Friday it coincided with a long scan; and tax-lot capture gaps distort the LTCG-aware profit-booking suggestions in the holdings email (SPEC §9.4) — the user could be told to "book now" on a lot whose true holding period was never recorded.

---

### B-015 — XGBoost parser applied sigmoid to the regression risk model (constant 0.5000) + synthetic MAE target `[P2]`  `RESOLVED 2026-05-23` (code) / forward-only (data)

**Symptom**: Holdings risk model emitted exactly `0.5000` for every holding (350× over 4 days), surfacing as a uniform MEDIUM risk for the whole portfolio. Found while digging into B-007.

**Root cause** (two stacked bugs):
1. **Parser objective-blind** — [XGBoostModelParser.predict()](src/main/java/com/example/trading/ml/XGBoostModelParser.java) applied `sigmoid()` to *every* model and never added `base_score` into the margin (only used it as a no-trees fallback). That's fine for `binary:logistic` (price/recommendation/sector-reversal/trap-detector all have `base_score=0.5` → `logit(0.5)=0`), but **wrong for the `reg:squarederror` risk model**: a regressor's tree margins centre near 0, so `sigmoid(Σtrees) ≈ sigmoid(0) = 0.5000` for every input.
2. **Synthetic risk target** — [HoldingsTrainingDataCollector.labelRecord()](src/main/java/com/example/trading/ml/holdings/HoldingsTrainingDataCollector.java) set the `mae` (max adverse excursion) label to a placeholder `-|actualReturn|/2` ("simplified without intraday data"). That target has near-zero variance, so XGBoost found no split worth making and the risk model collapsed to single-leaf stumps (`risk_assessment.json` tree 0 = 1 node, leaf `-0.0`). Even with a correct parser it would predict the constant `base_score` (0.0085).

**Fix**:
- Parser is now objective-aware: `logistic` objectives return `sigmoid(logit(base_score) + Σtrees)`, regression objectives return `base_score + Σtrees` raw. Binary models with `base_score=0.5` are byte-identical (verified). [XGBoostModelParser.java](src/main/java/com/example/trading/ml/XGBoostModelParser.java)
- MAE label now computes the real deepest daily-close drawdown from entry over the observation window via `findBySymbolAndRecordDateBetween`, falling back to the old estimate only if history is missing. [HoldingsTrainingDataCollector.java](src/main/java/com/example/trading/ml/holdings/HoldingsTrainingDataCollector.java)

**Verification**: `mvn compile` BUILD SUCCESS. Python cross-check of the corrected math on the real JSONs: `risk_assessment` raw output `0.5000 → 0.00855` (true regression value); `recommendation`/`price_movement` unchanged (`0.072`/`0.046`), confirming binary models are unaffected. The corrected risk value (0.0085) is `< 0.02`, so `HoldingsMLService`'s degenerate-output guard now routes risk to the (informative) rule-based path via the correct branch. **Caveat**: the MAE label fix is *forward-only* — existing CSVs keep the placeholder target, so the risk regressor stays degenerate until enough new labels accumulate. Empirical proof of a non-degenerate risk model requires re-collection + retrain over coming weeks.

**Blast radius pre-fix**: every holding shown as MEDIUM risk in the daily holdings email regardless of true risk; the ML risk score, optimal-stop-loss, and drawdown-probability outputs were all meaningless. Did not corrupt other engines (risk model is holdings-only).

**Related**: B-007 (the label-imbalance problem, now resolved below).

---

### B-007 — Holdings price/recommendation models collapse to majority class (label imbalance) `[P2]`  `RESOLVED 2026-05-23`

**Symptom**: Every holding fell back to rule-based for ML recommendation (raw probabilities all <0.10). Open since 2026-05-08; workaround was just "retrain", which didn't help because the data was the problem.

**Root cause**: Outcome labels used a ±5% move over a **5-day** horizon. For a buy-and-hold portfolio that yields **92% NEUTRAL / 88% HOLD** — the binary models correctly learn the ~3% base rate and emit uniformly low probabilities, which `HoldingsMLService`'s `<0.10` uncalibrated-guard then routes to rule-based for everyone. (Feature alignment was *not* the issue — the 48 features match `toFloatArray`; the stale 18-entry `feature_names.json` is unused.)

**Fix** (Option A — longer horizon + tighter thresholds, chosen by the user):
- Labeling horizon **5d → 30d**, thresholds **±5% → ±4%**, in both [application.yml](src/main/resources/application.yml) (`trading.ml.holdings.label-after-days`, `price-movement.up/down-threshold`) and the `HoldingsMLConfig` Java defaults. (The yml overrides the Java defaults — both were changed.)
- Labeler now reads the close **at the horizon** (recordDate+30) rather than the latest close, so labels are horizon-accurate and historical re-labeling is correct. New `relabelAllRecords()` + `POST /api/trading/holdings/relabel-training`. [HoldingsTrainingDataCollector.java](src/main/java/com/example/trading/ml/holdings/HoldingsTrainingDataCollector.java)
- Recommendation label boundaries (BUY/SELL) now track the ±4% thresholds; STRONG_* reserved for ±10% monthly moves.

**Verification** (empirical, 2026-05-23): re-labeled 1,639 historical records → class balance went from 92% NEUTRAL to **47% NEUTRAL / 29% UP / 24% DOWN** (recommendation: 88% HOLD → **47% HOLD**, 29% BUY-side, 24% SELL-side). Retrained on the balanced data: price-movement probability spread **std 0.35** (min 0.009 / max 0.972), recommendation spread **std 0.34** with predictions in every probability bucket (was all <0.10). Cross-check through the corrected parser on 6 varied inputs: recommendation 0.04–0.59, price-UP 0.06–0.70 — i.e. many holdings now cross the 0.10 guard and use ML instead of falling back. (Risk model's 100-tree non-degeneracy is under B-015.)

**Blast radius pre-fix**: holdings ML recommendation/price contributed nothing — every holding silently used the rule-based path, so the "ML-enhanced" holdings analysis and blended score were rule-based-only. No corruption (graceful fallback), just an unrealised feature.

**Caveat / follow-up**: balance is verified on re-labeled history; the *forward* labeler now needs ~30 days to accrue fresh labels per record. Whether the ML actually beats the rule-based engine is a separate quality question (measure via the holdings analysis once it runs on a market day), not a bug.

---

### B-016 — Exited / zero-quantity stocks appear in email reports `[P1]`  `RESOLVED 2026-05-23`

**Symptom**: Daily holdings email, morning briefing, exit alerts, etc. listed stocks the user no longer owns. Live DB had **17 of 51 holdings rows at quantity 0** (e.g. NSE:TATATECH, BSE:CIPLA — frozen at old `lastSyncedAt` dates Mar–May while real holdings synced 2026-05-22), plus a **stale non-zero phantom** `NSE:KWIL-BE qty=8` last synced 2026-02-27 (position exited / moved series, row never cleaned).

**Root cause** (two compounding gaps):
1. `HoldingsAnalysisService.syncHoldingsFromBroker()` only **upserted** the symbols the broker currently returns — it never removed local rows for stocks that fully exited (vanish from the broker list) or came back with quantity 0 on exit day. So exited holdings lingered forever.
2. Every report/analysis query (`findAll`, `findAllOrderByScoreDesc`, …) had **no `quantity > 0` filter**, so those lingering rows flowed straight into 20+ consumers (holdings report, morning briefing, exit alerts, allocation, conviction, multibagger, decay).

**Fix**:
- **Reconciliation** in `syncHoldingsFromBroker` ([HoldingsAnalysisService.java](src/main/java/com/example/trading/holdings/HoldingsAnalysisService.java)): skip zero-qty broker rows, track live (qty>0) symbols, and delete local holdings the broker no longer reports. **Guarded**: if the broker fetch is empty/throws, the whole sync is skipped — a token/API failure can never wipe the table. (Proven live: a `TokenException` during testing correctly left all rows intact.)
- **Active-only queries** `findActiveOrderByScoreDesc()` / `findActive()` ([HoldingsRepository.java](src/main/java/com/example/trading/persistence/HoldingsRepository.java)), wired into the report/analysis consumers (HoldingsReportService, MorningBriefingService, ExitTimingAlertService, HoldingsDecayService, HoldingsAnalysisService.analyzeAllHoldings/recordDailySnapshot, GET /holdings). Defense-in-depth that hides zero-qty rows **immediately, without a broker round-trip**.

**Verification**: `GET /api/trading/holdings` (same query the daily email uses) went from **51 rows / 17 zero-qty → 34 rows / 0 zero-qty** after the query-filter deploy. The reconciliation *delete*-path could not run live on 2026-05-23 because the Kite token had expired over the weekend (no auto-refresh outside market hours) — proving the empty-fetch guard (it left all rows intact). To tidy the table immediately, the 17 zero-qty rows **plus** the `NSE:KWIL-BE qty=8` stale phantom (−42.8%, last synced Feb 27) were purged directly via a transaction-wrapped JDBC delete (backed up to `holdings_bak_20260523` first; backup count verified == target before delete). Final state: **33 holdings, 0 zero-qty**. The reconciliation path itself will be exercised on the next successful broker sync (Mon) and keeps the table clean going forward; it is self-healing (re-adds any row that turns out to still be held).

**Blast radius pre-fix**: portfolio value/holding counts in every email were inflated by phantom rows; allocation/diversification (HHI) and conviction analysis computed over non-holdings; exit alerts and decay alerts could fire on stocks already sold. Aggregates (`SUM`/`COUNT` of value/PnL) were unaffected — zero-qty rows contribute 0.

---

### B-017 — NSE froze `results-comparision` + `corporates-financial-results` at Dec-2024; all fundamentals ~17 months stale `[P1]`  `RESOLVED 2026-05-24`

**Symptom**: User noticed the holdings email's Capital Efficiency section showed FY2023-24 on 24-May-2026. Investigation found *all* fundamental data was ~17 months stale: `results-comparision` (quarterly earnings) returned latest `re_to_dt=31-DEC-2024` (created 16-Jan-2025); `corporates-financial-results` (annual XBRL) topped out at 31-Mar-2024. Independent live sources confirmed the real date (Google News 23-May-2026, NSE FII/DII 22-May-2026) — so it was endpoint-specific, not a clock or global-outage issue.

**Root cause**: NSE migrated financial results to the **integrated-filing** system (~Jan 2025). The two endpoints we used still return HTTP 200 but serve frozen pre-migration data.

**Fix**: Migrated both NSE fundamental fetchers in [NseDataService.java](src/main/java/com/example/trading/ai/NseDataService.java) to `/api/integrated-filing-results?index=equities&symbol=X&period=Quarterly` (latest qe_Date now `31-MAR-2026`).
- New `fetchIntegratedFilings()` + `financialFilings(symbol, annualOnly)` (dedupe by quarter, Consolidated preferred, newest first).
- New reusable `fetchAndParseXbrl(url)` → `XbrlDoc` (facts map + span-resolved quarter/annual/instant contexts), cached per-URL 7 days. The integrated XBRL uses the SEBI **`in-capmkt`** namespace (was BSE `in-bse-fin`) but **identical Ind-AS local element names**; the parser is namespace-agnostic (matches local name) so it works for both, and the integrated XBRL has **reliable context dates** (OneD=89d quarter, FourD=364d year) so the span-based resolvers are exact.
- `fetchQuarterlyResults` rewritten to parse one integrated-filing XBRL per quarter (OneD context). Units changed lakhs→**rupees** (`crore()` = ÷1e7). Bonus: depreciation IS now exposed (`DepreciationDepletionAndAmortisationExpense`) — partially un-blocks B-010.
- `fetchAnnualFinancials` rewritten to pick the latest March integrated filing (FourD annual + OneI balance sheet). Banks detected via `INTEGRATED_FILING_BANKING` filename.

**Verification** (empirical, 2026-05-24, post-deploy): `GET /api/research/capital-efficiency/NSE:RELIANCE` → `financialYear: 01-Apr-2025 To 31-Mar-2026` (was 2023-24), ROE 8.82/ROCE 10.29/D-E 0.34/cash-conv 2.01 from FY26 statements (Equity ₹10.86 lakh cr). Earnings YoY revenue +12.9% from recent quarters. HDFCBANK → FY26, ROE 13.07%/ROA 1.55%. Multibagger screen surfaces fresh gross margin 32.7% / consistency from current quarters. No startup/DDL errors.

**Blast radius pre-fix**: every fundamental output (earnings growth, margins, Financial Quality, Wealth Signals, Capital Efficiency, reverse-DCF, multibagger Valuation/Institutional dimensions, holdings email sections, deep-research dims 12-20) ran on ~17-month-old financials — wrong buy/hold/sell inputs. **Caveat**: the integrated system began ~Mar-2025, so only ~5 quarters of history exist today — 8-quarter CAGR (`revenueCAGR`/`profitCAGR`) returns null until ~mid-2027; QoQ/YoY work now.

## Won't Fix

*(none)*

---

## Tracking conventions

- IDs are monotonically increasing across all states (Open / Resolved / Won't Fix). Once assigned, an ID never changes.
- Use `[P0]`, `[P1]`, `[P2]` tags in commit messages and PR titles when fixing — easier to grep history.
- A fix isn't "Resolved" until it's verified empirically — either by re-running the affected pipeline and observing the symptom is gone, or by reproducing the original failure conditions and confirming they no longer trigger.
- Append new bugs at the end of "Open Bugs". Don't reorder by severity — chronology is part of the audit trail.
