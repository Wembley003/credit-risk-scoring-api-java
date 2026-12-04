# credit-risk-scoring-api-java

A standalone credit-risk scoring API in Java and Spring Boot. Send one loan
application, get back a FICO-style score, a probability of default, an
expected loss, an IFRS 9 stage and an underwriting decision — the same
answer, every time, for the same application.

The scoring model mirrors the Python project
[`credit-risk-scoring-engine`](https://github.com/Wembley003/credit-risk-scoring-engine)
so both engines agree on every application: an application that scores 658
in Python scores 658 here. The Python engine is the model this API mirrors,
not its parent — this is a Java project in its own right, with its own
architecture, endpoints, demo and tests.

## Why this matters

A lender that scores applications by hand — or with a spreadsheet that only
one person understands — cannot explain its decisions, cannot repeat them,
and cannot scale them. This API fixes that:

- **One consistent decision per application.** The same inputs always
  produce the same score, PD, expected loss and decision. Two analysts, two
  branches, two months apart: same answer.
- **Auditable by reading one file.** Every weight and threshold lives in
  `src/main/resources/application.yml`. A risk officer can read the
  calibration without reading Java.
- **A number for every decision.** Each application returns its 12-month
  probability of default and its expected loss in pesos (EAD x PD x LGD),
  so the cost of the risk is visible before the money moves. Example: a
  $180,000 loan to a borrower with $58,000 monthly income, no delinquency
  and 48 months of history scores **658**, with a 12-month PD of **3.56%**
  and an expected loss of **$2,881.27**.
- **Batch scoring for portfolios.** `POST /api/v1/score/batch` scores a
  whole list in one call, so a portfolio can be repriced the same way it
  was originated. For scale, the sample portfolio behind the author's
  credit-risk dashboard work carries EAD $17,955,000 with an expected loss
  of $358,595 — the same EL math, applied loan by loan, is what this API
  runs per application.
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

A FICO-style scorecard, calibrated like the Python engine it mirrors:

- **Scorecard.** Base score 600 at 10:1 odds, PDO 40 (every 40 points
  doubles the odds of being good), clipped to the 300-850 scale. The logit
  starts at -1.8 and moves with the evidence: debt-to-income bands
  (above 50% adds 1.35, below 25% subtracts 0.55), delinquency (90+ days
  adds 2.20, a clean record subtracts 0.60), credit history (36+ months
  subtracts 0.50) and job stability (24+ months subtracts 0.40).
- **PD.** The logit becomes a 12-month probability of default through the
  sigmoid — the same S-curve that turns a sum of evidence into a number
  between 0 and 1. The score and the PD are two views of the same odds.
- **Expected loss.** `EL = EAD x PD x LGD`: exposure, times the chance of
  default, times the share lost when it happens. It is an average over
  many identical loans, not a prediction about one loan. LGD defaults to
  45%.
- **IFRS 9 staging.** Stage 3 when delinquency reaches 90 days (effective
  PD 1.0). Stage 2 on a significant increase in credit risk — the 12-month
  PD doubled against origination, or 30+ days past due — with a lifetime
  PD compounded over the life of the loan, `1 - (1 - PD)^years`.
  Otherwise Stage 1, 12-month horizon.
- **Decision.** Rejected when delinquency is 90+ days, DTI exceeds 60% or
  the score is below 520. Automatic approval at 680+ with DTI at most 35%.
  Conditional approval at 580+ with DTI at most 45%. Anything else goes
  to manual review, with a suggested maximum amount.

Defaults when a field is omitted: LGD 45%, origination PD 3%. The annual
rate for the instalment is 35%.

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
  "score": 658,
  "probabilidad_default_12m_pct": 3.56,
  "ifrs9_stage": "STAGE_1_PERFORMING_12M",
  "expected_loss_ecl_mxn": 2881.27,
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
  "score": 349,
  "probabilidad_default_12m_pct": 88.59,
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

18 tests: the scoring math (the same example cases as the Python engine,
including the 658 / 349 / 689 / 467 / 565 / 580 cases), validation errors,
the batch endpoint and the application context. GitHub Actions runs the
same suite on every push (`.github/workflows/ci.yml`).

## Integration with the author's other projects

- **ADK agent (`credit-risk-agent-adk`) — wired.** The agent's
  `calificar_solicitud_credito` tool POSTs to this API
  (`SCORING_API_URL`, default `http://localhost:8080`) and falls back to
  an embedded copy of the same scorecard when the API is not running, so
  the agent always answers and always says which path it used. This is
  the integration that was built: the agent talks, the API counts.
- **Portfolio dashboard (`credit-risk-portfolio-dashboard`) —
  documented, not wired.** The dashboard is a static site on GitHub
  Pages, so it cannot call this API until the API is deployed somewhere
  reachable and CORS is enabled for the dashboard's origin. The contract
  it would use is the one above: `POST {api-base}/api/v1/score` with
  `Content-Type: application/json`, the request and response JSON shown
  in this README, and a 400 body with a `fields` object when an
  application is invalid.
- **Python engine (`credit-risk-scoring-engine`) — the model source.**
  This API is a clean-room Java port of its scorecard; both engines take
  the same JSON keys and return the same numbers.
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
```
