# Recalibration on real LendingClub data — 4 December 2026

The scorecard was recalibrated on real loans. The previous calibration was
synthetic (invented weights on invented borrowers); this one is anchored
to 50,000 resolved LendingClub loans. The recalibration adopted here is
the one the author's ADK agent already published
(`credit-risk-agent-adk`, commit `69aecf45`), so the whole credit column
shares one scorecard. An independent WoE analysis was also run (appendix);
it informed the discussion but its weights were **not** adopted — the
column decision was an intercept-only correction, and this document says
why.

## Source

- **Portfolio:** LendingClub, personal unsecured loans, `issue_d` 2007-07
  to 2018-03. File `lendingclub-zyplai-train.parquet`, 50,000 loans × 112
  columns, 7,116,352 bytes.
- **Origin:** Hugging Face dataset `zyplai/stabilization-uplift`,
  `lending_club/train.parquet` — a documented subset of the original
  LendingClub data.
  <https://huggingface.co/datasets/zyplai/stabilization-uplift/resolve/main/lending_club/train.parquet>
- **Downloaded:** 4 December 2026. **SHA-256:**
  `5780cb1819e822325946db81ad2280e6bbab92c1c0412e9ac4d5f234d4eb69ab`.
- **Total funded:** $721,548,750. Total recoveries (post-charge-off
  column): $11,804,810. Total collected (`total_pymnt`): see LGD section.
- **Same portfolio for the whole credit column:** this is the shared
  real portfolio for the author's credit-risk repositories
  (dashboard, Spark ETL, Azure lake, ADK agent, Python scoring engine,
  portfolio analytics). The canonical full file
  (`codesignal/lending-club-loan-accepted`, 1.67 GB, ~1.35M–2.26M loans)
  was deliberately not downloaded.

## The adopted recalibration: intercept only

The old scorecard, applied to the 50,000 real loans, predicted a mean PD
of **13.17%** when the observed default rate is **19.41%**. The
correction is of level, not of shape:

- **Intercept: −1.8 → −1.2069** (shift +0.5931).
- **Band weights: untouched.** DTI (above 50% +1.35, 40–50% +0.70,
  below 25% −0.55), delinquency (90+ days +2.20, 30+ days +1.10, clean
  −0.60), history (36+ months −0.50, under 12 months +0.45), stability
  (24+ months −0.40, under 6 months +0.50).
- **Decision thresholds: untouched** (reject 520, conditional 580, auto
  680), because a score of 680 still means the same thing (PD 2.44%).
- **LGD default: untouched at 45%** — the contract default shared with
  the Python engine and the ADK agent. Origination-PD default: untouched
  at 3%.
- **Every score drops 34.25 points.** Reference cases: 658 → 623,
  349 → 315, 689 → 655, 467 → 433, 565 → 531, 580 → 545.

Independent check run for this repo (`~/workspace/real-data/
verify_adk_alignment.py`): scoring all 50,000 loans with the old
weights gives a mean predicted PD of 12.96% with the old intercept and
19.14% with the new one, against 19.41% observed. The small gap against
the ADK's 13.17% comes from the delinquency mapping (the ADK agent maps
`loan_status` histories differently; this check uses the proxy in the
appendix). The direction and magnitude confirm the level correction.

Two honest consequences, stated in the ADK publication and adopted here:

1. The reference application (case A) now lands in **Stage 2**: its
   6.26% PD is 2.09x the 3% origination PD.
2. The best achievable score is **655** and the auto-approval threshold
   stays at 680, so **no profile is automatically approved** for now.
   Lowering the threshold to recover the automatic tier would approve
   riskier loans with the same stamp. The worst profile hits the 300
   rail. Achievable range: **300–655** (was 311–689).

## Reference cases (contract for the Python engine)

Same inputs as before; new outputs. These values are identical to the
ADK agent's published table (commit `69aecf45`) and were reproduced
exactly by an independent replica in this repo. The Python engine
(`credit-risk-scoring-engine`) is migrated in a later wave and must
reproduce these exact numbers. EL uses the LGD default (45%) unless the
case states `lgd_severidad` explicitly.

| Case | Inputs (income, amount, term, debts, mora, history, stability, lgd, pd_orig) | Score | PD 12m % | Stage | EL (MXN) | Decision | Max amount |
|---|---|---|---|---|---|---|---|
| A | 58000, 180000, 24, 6500, 0, 48, 30, –, – | **623** | 6.26 | STAGE_2 | 9818.83 | APROBADO_CONDICIONADO | 180000.00 |
| B | 30000, 100000, 12, 5000, 120, 6, 3, –, – | **315** | 93.36 | STAGE_3 | 45000.00 | RECHAZADO | 0.00 |
| C | 90000, 120000, 12, 2000, 0, 60, 48, –, – | **655** | 3.71 | STAGE_1 | 2002.31 | APROBADO_CONDICIONADO | 120000.00 |
| D | 40000, 200000, 36, 8000, 45, 24, 12, 0.50, 0.02 | **433** | 64.41 | STAGE_2 | 95491.09 | RECHAZADO | 0.00 |
| E | 50000, 150000, 18, 10000, 0, 18, 10, –, – | **531** | 24.84 | STAGE_2 | 23521.42 | REVISION_MANUAL | 112500.00 |
| F | 20000, 150000, 24, 8000, 0, 48, 36, –, – | **545** | 20.47 | STAGE_2 | 24810.90 | RECHAZADO | 0.00 |
| BEST | 500000, 10000, 12, 0, 0, 120, 120, –, – | **655** | 3.71 | STAGE_1 | 166.86 | APROBADO_CONDICIONADO | 10000.00 |
| WORST | 5000, 500000, 12, 20000, 365, 0, 0, –, – | **300** | 96.42 | STAGE_3 | 225000.00 | RECHAZADO | 0.00 |

Old reference scores for the record (synthetic calibration, retired):
658 / 349 / 689 / 467 / 565 / 580.

Derived values for the cases (same in both engines): cuota mensual A
10533.35, B 9996.30, C 11995.56, D 9047.21, E 10829.61, F 8777.79;
DTI % A 29.37, B 49.99, C 15.55, D 42.62, E 41.66, F 83.89.

## Loss given default — definition (read this before quoting the number)

**Primary LGD = 46.26%.** This is the column's shared definition,
ruled in the 4 December coordination notice and published by the ADK
agent:

> LGD = 1 − recoveries / outstanding-principal-at-default, where
> recoveries = `total_pymnt` (everything collected: instalments,
> interest, fees and post-charge-off recoveries) and
> outstanding-principal-at-default = `funded_amnt` aggregated over the
> defaulted loans. Per loan the loss is
> `max(funded_amnt − total_pymnt, 0)`.

In one line: **Σ max(funded_amnt − total_pymnt, 0) / Σ funded_amnt**
over the defaulted loans = **0.4626** (verified in this repo:
`verify_adk_alignment.py`).

**Denominator, explicitly: the `funded_amnt` of the defaulted loans,
not of the whole portfolio and not `out_prncp`.** The column named
`out_prncp` cannot be the denominator in this file: it is the live
remaining balance and is 0 for all 9,680 Charged Off loans (it is > 0
only for Late / In Grace Period / Default loans still on the books).
Using it literally gives division by zero.

**Default definition for the LGD:** 9,703 loans (19.41%) — Charged Off
9,680 + Default 2 + the 21 "Does not meet the credit policy.
Status:Charged Off", because a charge-off is a charge-off whatever the
note says. Same definition as `credit-risk-portfolio-analytics`.

**Portfolio EL at the primary LGD: $67,720,539.36** (ADK, computed
grade by grade) / **$67,645,508.69** (portfolio-analytics, by segment).
The $75,031 difference (0.11%) is the segmentation, not the formula.
Realised loss on the defaulted loans: $69,132,969.80 — the primary EL
sits 2.0% below what was actually lost, because PD and LGD are
multiplied on averages by grade, not loan by loan.

**Secondary LGD = 92.1%: LGD = 1 − recoveries / `funded_amnt`, with
recoveries = only the `recoveries` column (post-charge-off).**
Verified in this repo: 0.9210. It measures what is recovered *after*
charge-off and ignores the ~$70M defaulted borrowers did pay in
instalments before charging off. Portfolio EL at this LGD:
$134,845,541.51 (the ~$135M of the dashboard). Reported separately,
never mixed into the primary EL.

The accounting identity is verified in the file: `total_pymnt =
total_rec_prncp + total_rec_int + total_rec_late_fee + recoveries` to
within $0.01 (cent rounding).

**Superseded:** an earlier draft of this recalibration computed a
"primary" LGD of 89% as 1 − recoveries / (funded_amnt −
total_rec_prncp), counting only the post-charge-off `recoveries`
column against the principal still owed at charge-off. That figure is
retired: the column ruling defines recoveries as `total_pymnt` and the
denominator as the funded amount of the defaulted loans, which gives
46.26%. Do not quote 89% as the column LGD.

## Appendix — WoE analysis (run, not adopted)

Before the column ruled for the intercept-only correction, an
independent WoE/IV analysis was run on the 48,926 resolved loans
(Fully Paid vs Charged Off/Default; Late/Grace/policy-note excluded;
script `~/workspace/real-data/recalibrate_scorecard.py`). Its findings
stand as evidence; its weights were not adopted, because changing the
weights would be estimating another model, not recalibrating this one.

- **DTI** (API-equivalent, instalment at 35% included): IV 0.093.
  Bad rate 14.9% (<25%) → 32.4% (>50%).
- **Bureau score** (`fico_range_low`): IV 0.126 — the strongest single
  predictor. Bad rate 25.2% (<680) → 9.5% (≥740).
- **Delinquency history** (proxy: ever 120+ DPD on any trade =
  severe; `delinq_2yrs ≥ 1` = mild): IV 0.0045. Bad rate 19.0% clean
  vs 21.4% severe. The ADK publication reports the same finding in
  predicted terms: 7.2% / 27.4% / 50.2% by mora band against 18.6% /
  20.2% / 21.0% observed — the bands over-weight delinquency in this
  portfolio. The mapping is weak (`delinq_2yrs` covers only 2 years; a
  delinquent from 3 years ago looks clean) and LendingClub already
  screens at origination. Re-estimating the mora weights is future
  work, not a silent adjustment.
- **Credit history**: the shortest history in the portfolio is 37
  months, so the 12/36-month cuts cannot discriminate at all (IV 0.006
  even re-cut at 120/240 months).
- **Job stability**: IV 0.0002 — no signal at any cut.
- A WoE-logistic scorecard built from these variables scores
  AUC 0.6303 / KS 0.1870 (0.5934 without the bureau score). The
  portfolio's signal lives mostly in the bureau score, which this API
  does not take as an input — adding it is future work for the column,
  not part of this recalibration.

## What changed in the API

- Intercept −1.8 → −1.2069. Nothing else in `application.yml` changed.
- Reference cases re-pinned to 623 / 315 / 655 / 433 / 531 / 545;
  bounds test now pins 655 / 300 (worst hits the rail).
- 18 tests (unchanged count): the six original cases re-pinned,
  validation errors, the batch endpoint and the application context.
- The ADK agent's embedded scorecard is the source of this
  recalibration; the Python engine migrates in a later wave and must
  match the reference table above exactly.

## Limitations, stated plainly

- Unsecured personal loans, no collateral: there is no LTV or mortgage
  UPB in this portfolio, so the scorecard says nothing about secured
  lending.
- The bureau bands in the appendix are calibrated only on FICO 660–845
  (LendingClub accepted no one below 660 in this era).
- The delinquency proxy is coarse, and the mora bands over-weight
  delinquency (see above). If a future portfolio carries true
  days-past-due history, re-estimate the mora weights.
- The model is weak as a ranker (appendix AUC 0.63) and the intercept
  correction does not change that: it fixes the level (mean PD), not
  the ranking. It prices EL honestly at the portfolio level, but it is
  not a production underwriting model on its own.
