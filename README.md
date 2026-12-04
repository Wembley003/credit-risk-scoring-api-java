# credit-risk-scoring-api-java

A standalone credit-risk scoring API in Java and Spring Boot. Send one loan
application, get back a FICO-style score, a probability of default, an
expected loss, an IFRS 9 stage and an underwriting decision — the same
answer, every time, for the same application.

The scorecard is calibrated on **real LendingClub loans** (50,000 loans,
2007–2018; see [Data & calibration](#data--calibration)). The scoring
model mirrors the Python project
[`credit-risk-scoring-engine`](https://github.com/Wembley003/credit-risk-scoring-engine)
so both engines agree on every application: an application that scores 623
in Python scores 623 here. The Python engine is the model this API mirrors,
not its parent — this is a Java project in its own right, with its own
architecture, endpoints, demo and tests. **Note:** the Python engine still
runs the previous calibration (658/349/689); it is migrated in a later wave
and must reproduce the reference cases in this README exactly. The
recalibration adopted here is the one the author's ADK agent
(`credit-risk-agent-adk`, commit `69aecf45`) already published, so the
whole credit column shares one scorecard.

## Why this matters

A lender that scores applications by hand — or with a spreadsheet that only
one person understands — cannot explain its decisions, cannot repeat them,
and cannot scale them. This API fixes that:

- **One consistent decision per application.** The same inputs always
  produce the same score, PD, expected loss and decision. Two analysts, two
  branches, two months apart: same answer.
- **Auditable by reading one file.** Every weight and threshold lives in
  `src/main/resources/application.yml`. A risk officer can read the
  calibration without reading Java. The full evidence — the level
  correction, the LGD definition, the WoE analysis that was *not* applied
  — is in [`docs/recalibration-2026-12-04.md`](docs/recalibration-2026-12-04.md).
- **A number for every decision.** Each application returns its 12-month
  probability of default and its expected loss in pesos (EAD x PD x LGD),
  so the cost of the risk is visible before the money moves. Example: a
  $180,000 loan to a borrower with $58,000 monthly income, no delinquency
  and 48 months of history scores **623**, with a 12-month PD of **6.26%**
  and an expected loss of **$9,818.83**. The same loan scored 658 with a
  $2,881.27 loss under the retired synthetic calibration — the real
  portfolio charges off 19.4% of loans, and the recalibration says so.
- **Batch scoring for portfolios.** `POST /api/v1/score/batch` scores a
  whole list in one call, so a portfolio can be repriced the same way it
  was originated. The calibration portfolio itself carries EAD
  $721,548,750 across 50,000 loans, with an expected loss of $67.7M at
  the column's LGD; the same EL math, applied loan by loan, is what this
  API runs per application.
- **An agent can call it.** The author's ADK credit-risk agent
  (`credit-risk-agent-adk`) has a `calificar_solicitud_credito` tool that
  calls this API for real-time scoring and falls back to an embedded copy
  of the same scorecard when the API is not running. Agent plus API: the
  agent talks, the API counts.

## For hiring managers

Stack: **Java 17, Spring Boot 4.0.0, Spring WebMVC, Bean Validation,
JUnit 5, MockMvc, GitHub Actions**. What it proves: REST design with a
clean service layer (the controller does no math), config-driven model
weights, input validation with field-level 400 errors, tests that pin the
scoring math to independently computed values, and CI that runs the suite
on every push.

Run the demo in one command:

```bash
./mvnw spring-boot:run
```

Then score an application:

```bash
curl -X POST http://localhost:8080/api/v1/score \
  -H 'Content-Type: application/json' \
  -d '{"ingreso_mensual_neto":58000,"monto_solicitado":180000,"plazo_meses":24,"deudas_actuales_mensuales":6500,"max_dias_mora_historica":0,"antiguedad_crediticia_meses":48,"estabilidad_laboral_meses":30}'
```

## For consulting

This API is a deployable starting point for a lender or fintech that needs
a scoring service: the scorecard, thresholds and decision policy are
configuration, so scoping, customization to a different portfolio, and
integration with existing portfolio data are the work — not a rewrite.
Contact: wembleibarra@gmail.com.

## The scoring model

A FICO-style scorecard, recalibrated 4 December 2026 on real LendingClub
loans. The recalibration is a **level correction only**: the logit
intercept moved from -1.8 to **-1.2069** (shift +0.5931) so the mean
predicted PD on the 50,000 real loans matches the observed default rate
(13.17% predicted before, 19.41% observed). The band weights and the
decision thresholds (520/580/680) are untouched, because a score of 680
still means the same thing (PD 2.44%). Every score drops 34.25 points.
Full detail in `docs/recalibration-2026-12-04.md`.

- **Scorecard.** Base score 600 at 10:1 odds, PDO 40 (every 40 points
  doubles the odds of being good), clipped to the 300-850 scale. The logit
  starts at -1.2069 and moves with the evidence: debt-to-income bands
  (above 50% adds 1.35, below 25% subtracts 0.55), delinquency (90+ days
  adds 2.20, a clean record subtracts 0.60), credit history (36+ months
  subtracts 0.50) and job stability (24+ months subtracts 0.40).
- **PD.** The logit becomes a 12-month probability of default through the
  sigmoid — the same S-curve that turns a sum of evidence into a number
  between 0 and 1. The score and the PD are two views of the same odds.
- **Expected loss.** `EL = EAD x PD x LGD`: exposure, times the chance of
  default, times the share lost when it happens. It is an average over
  many identical loans, not a prediction about one loan. **LGD defaults
  to 45%** — the contract default shared with the Python engine and the
  ADK agent. The observed LGD of the calibration portfolio is **46.26%**,
  defined as the realised loss on defaulted loans (see [Data &
  calibration](#data--calibration) for the exact formula and denominator).
- **IFRS 9 staging.** Stage 3 when delinquency reaches 90 days (effective
  PD 1.0). Stage 2 on a significant increase in credit risk — the 12-month
  PD doubled against origination, or 30+ days past due — with a lifetime
  PD compounded over the life of the loan, `1 - (1 - PD)^years`.
  Otherwise Stage 1, 12-month horizon. Note the reference application now
  lands in Stage 2: its 6.26% PD is 2.09x the 3% origination PD.
- **Decision.** Rejected when delinquency is 90+ days, DTI exceeds 60% or
  the score is below 520. Automatic approval at 680+ with DTI at most 35%.
  Conditional approval at 580+ with DTI at most 45%. Anything else goes
  to manual review, with a suggested maximum amount. **No profile reaches
  automatic approval right now:** the best achievable score is 655 and
  the threshold stays at 680. That is the honest consequence of a
  portfolio that charges off one loan in five; lowering the threshold to
  recover the automatic tier would approve riskier loans with the same
  stamp.

Defaults when a field is omitted: LGD 45%, origination PD 3%. The annual
rate for the instalment is 35%.

## Data & calibration

- **Portfolio:** LendingClub personal unsecured loans, 2007–2018.
  File `lendingclub-zyplai-train.parquet`, 50,000 loans × 112 columns,
  7,116,352 bytes, downloaded 4 December 2026.
- **Source:** Hugging Face `zyplai/stabilization-uplift`,
  `lending_club/train.parquet` —
  <https://huggingface.co/datasets/zyplai/stabilization-uplift/resolve/main/lending_club/train.parquet>
- **SHA-256:**
  `5780cb1819e822325946db81ad2280e6bbab92c1c0412e9ac4d5f234d4eb69ab`
- **Default definition (shared by the column):** `loan_status` in
  {Charged Off, Default} plus the 21 "Does not meet the credit policy.
  Status:Charged Off" — a charge-off is a charge-off whatever the note
  says. **9,703 loans, 19.41%.** EAD $721,548,750.
- **Same portfolio for the whole credit column** (dashboard, Spark ETL,
  Azure lake, ADK agent, Python scoring engine, portfolio analytics).
- **LGD, primary (column definition): 46.26%.** LGD = 1 − recoveries /
  outstanding-principal-at-default, where recoveries = `total_pymnt`
  (everything collected: instalments, interest, fees and post-charge-off
  recoveries) and outstanding-principal-at-default = `funded_amnt`
  aggregated over the defaulted loans. Per loan the loss is
  `max(funded_amnt − total_pymnt, 0)`. **Denominator, explicitly: the
  `funded_amnt` of the defaulted loans, not of the whole portfolio and
  not `out_prncp`** — the `out_prncp` column of charged-off loans is
  zero (it is the live balance), so it cannot be the denominator. The
  accounting identity is verified in the file: `total_pymnt =
  total_rec_prncp + total_rec_int + total_rec_late_fee + recoveries`
  to within one cent of rounding. Portfolio EL at this LGD:
  **$67,720,539.36** (ADK, by grade) / $67,645,508.69
  (portfolio-analytics, by segment) — the $75,031 difference (0.11%)
  is the segmentation, not the formula.
- **LGD, secondary: 92.1%.** LGD = 1 − recoveries / `funded_amnt`, with
  recoveries = only the `recoveries` column (post-charge-off). It
  measures what is recovered *after* charge-off and ignores the ~$70M
  defaulted borrowers did pay in instalments before charging off.
  Portfolio EL at this LGD: $134,845,541.51 (the ~$135M of the
  dashboard). Reported separately, never mixed into the primary EL.
- **Limitations:** unsecured personal loans — no LTV or mortgage UPB;
  the delinquency input is a proxy in the WoE analysis (see the
  recalibration document); the mora bands over-weight delinquency in
  this portfolio (predicted 7.2% / 27.4% / 50.2% by band against 18.6% /
  20.2% / 21.0% observed) — changing them would be estimating another
  model, so it stays as documented future work.

## Endpoints

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/v1/health` | Service status and version |
| POST | `/api/v1/score` | Score one application |
| POST | `/api/v1/score/batch` | Score a list of applications, in order |

### Request

One application, JSON, with the same snake_case keys the Python engine
uses:

```json
{
  "ingreso_mensual_neto": 58000,
  "monto_solicitado": 180000,
  "plazo_meses": 24,
  "deudas_actuales_mensuales": 6500,
  "max_dias_mora_historica": 0,
  "antiguedad_crediticia_meses": 48,
  "estabilidad_laboral_meses": 30
}
```

`lgd_severidad` and `pd_originacion` are optional (defaults 0.45 and
0.03). All other fields are required; missing or out-of-range fields
return 400 with one message per field.

### Response

```json
{
  "score": 623,
  "probabilidad_default_12m_pct": 6.26,
  "ifrs9_stage": "STAGE_2_LIFETIME_SICR",
  "expected_loss_ecl_mxn": 9818.83,
  "decision": "APROBADO_CONDICIONADO",
  "motivo": "Aprobado con ajuste de monto para mantener DTI saludable.",
  "cuota_mensual_estimada": 10533.35,
  "ratio_dti_pct": 29.37,
  "monto_maximo_sugerido": 180000.0
}
```

### Examples

A borrower 120 days past due — same shape, different answer:

```bash
curl -X POST http://localhost:8080/api/v1/score \
  -H 'Content-Type: application/json' \
  -d '{"ingreso_mensual_neto":30000,"monto_solicitado":100000,"plazo_meses":12,"deudas_actuales_mensuales":5000,"max_dias_mora_historica":120,"antiguedad_crediticia_meses":6,"estabilidad_laboral_meses":3}'
```

```json
{
  "score": 315,
  "probabilidad_default_12m_pct": 93.36,
  "ifrs9_stage": "STAGE_3_DEFAULT",
  "expected_loss_ecl_mxn": 45000.0,
  "decision": "RECHAZADO",
  "cuota_mensual_estimada": 9996.3,
  "ratio_dti_pct": 49.99,
  "monto_maximo_sugerido": 0.0
}
```

Batch scoring takes a JSON array and returns an array in the same order:

```bash
curl -X POST http://localhost:8080/api/v1/score/batch \
  -H 'Content-Type: application/json' \
  -d '[{"ingreso_mensual_neto":58000,"monto_solicitado":180000,"plazo_meses":24,"deudas_actuales_mensuales":6500,"max_dias_mora_historica":0,"antiguedad_crediticia_meses":48,"estabilidad_laboral_meses":30}]'
```

### Reference cases (contract for the Python engine)

Same inputs as the original six cases, new outputs after recalibration.
These values are identical to the ADK agent's published table
(`credit-risk-agent-adk`, commit `69aecf45`); the Python engine must
reproduce them exactly.

| Case | Inputs (income, amount, term, debts, mora, history, stability, lgd, pd_orig) | Score | PD 12m % | Stage | EL | Decision |
|---|---|---|---|---|---|---|
| A | 58000, 180000, 24, 6500, 0, 48, 30, –, – | 623 | 6.26 | STAGE_2 | 9818.83 | APROBADO_CONDICIONADO |
| B | 30000, 100000, 12, 5000, 120, 6, 3, –, – | 315 | 93.36 | STAGE_3 | 45000.00 | RECHAZADO |
| C | 90000, 120000, 12, 2000, 0, 60, 48, –, – | 655 | 3.71 | STAGE_1 | 2002.31 | APROBADO_CONDICIONADO |
| D | 40000, 200000, 36, 8000, 45, 24, 12, 0.50, 0.02 | 433 | 64.41 | STAGE_2 | 95491.09 | RECHAZADO |
| E | 50000, 150000, 18, 10000, 0, 18, 10, –, – | 531 | 24.84 | STAGE_2 | 23521.42 | REVISION_MANUAL |
| F | 20000, 150000, 24, 8000, 0, 48, 36, –, – | 545 | 20.47 | STAGE_2 | 24810.90 | RECHAZADO |

Old reference scores (synthetic calibration, retired): 658 / 349 / 689 /
467 / 565 / 580. Best / worst achievable now: 655 / 300 (the worst
profile hits the 300 rail).

## How to run

Requirements: Java 17 or newer. No local Maven install is needed — the
Maven Wrapper (`mvnw`) downloads it.

```bash
./mvnw spring-boot:run
```

The API listens on `http://localhost:8080`. Change the port in
`src/main/resources/application.yml` (`server.port`).

## Tests

```bash
./mvnw test
```

18 tests: the scoring math (the reference cases above, including the
623 / 315 / 655 / 433 / 531 / 545 cases), validation errors, the batch
endpoint and the application context. GitHub Actions runs the same suite
on every push (`.github/workflows/ci.yml`).

## Integration with the author's other projects

- **ADK agent (`credit-risk-agent-adk`) — wired, and the recalibration
  source.** The agent's `calificar_solicitud_credito` tool POSTs to this
  API (`SCORING_API_URL`, default `http://localhost:8080`) and falls back
  to an embedded copy of the same scorecard when the API is not running,
  so the agent always answers and always says which path it used. This is
  the integration that was built: the agent talks, the API counts. The
  agent published the recalibration first (commit `69aecf45`); this repo
  adopts its intercept (-1.2069) and its reference table.
- **Portfolio dashboard (`credit-risk-portfolio-dashboard`) —
  documented, not wired.** The dashboard is a static site on GitHub
  Pages, so it cannot call this API until the API is deployed somewhere
  reachable and CORS is enabled for the dashboard's origin. The contract
  it would use is the one above: `POST {api-base}/api/v1/score` with
  `Content-Type: application/json`, the request and response JSON shown
  in this README, and a 400 body with a `fields` object when an
  application is invalid.
- **Python engine (`credit-risk-scoring-engine`) — the model source,
  migration pending.** This API was a clean-room Java port of its
  scorecard; both engines take the same JSON keys and return the same
  numbers. The Python engine is migrated in a later wave and must match
  the reference cases above exactly.
- **Spark ETL (`spark-credit-risk-etl`) — batch consumer.** A batch
  pipeline can call `POST /api/v1/score/batch` to score a portfolio with
  the same model that scores single applications.

## Project layout

```text
src/main/java/com/wembleyibarra/creditscoring/
  CreditRiskScoringApiJavaApplication.java   # entry point
  config/ScorecardProperties.java            # weights and thresholds, bound to application.yml
  model/ScoreRequest.java                    # input, Bean Validation
  model/ScoreResponse.java                   # output
  model/ApiError.java                        # error body
  service/ScoringService.java                # the scorecard: pure arithmetic, no HTTP
  web/ScoringController.java                 # the three endpoints
  web/GlobalExceptionHandler.java            # 400s with field messages, 500s without leaking internals
src/test/java/.../service/ScoringServiceTest.java
src/test/java/.../web/ScoringControllerTest.java
docs/recalibration-2026-12-04.md             # level correction, LGD definition, WoE appendix
```
