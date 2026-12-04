package com.wembleyibarra.creditscoring.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.wembleyibarra.creditscoring.config.ScorecardProperties;
import com.wembleyibarra.creditscoring.model.ScoreRequest;
import com.wembleyibarra.creditscoring.model.ScoreResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The scoring math, checked against the reference cases. The expected
 * numbers below were computed independently from the scorecard
 * specification, so a bug in the service cannot hide behind its own
 * arithmetic: the test knows the answer before the code runs.
 *
 * Recalibrated 4 Dec 2026 on real LendingClub loans (see
 * docs/recalibration-2026-12-04.md): intercept only, -1.8 to -1.2069.
 * The old reference scores (658 / 349 / 689 / 467 / 565 / 580) are gone
 * on purpose, and every score drops 34.25 points. The values below match
 * the ADK agent's published table (credit-risk-agent-adk, commit
 * 69aecf45) exactly.
 */
class ScoringServiceTest {

    private static final double DELTA = 0.01;

    private ScoringService service;

    @BeforeEach
    void setUp() {
        service = new ScoringService(new ScorecardProperties());
    }

    private static ScoreRequest request(double income, double amount, int term, double debts,
                                        int mora, int history, int stability) {
        return new ScoreRequest(income, amount, term, debts, mora, history, stability, null, null);
    }

    // Case A: the reference application from the Python engine.
    // 58,000 income, 180,000 requested, 24 months, 6,500 debts, clean record.
    // Its PD (6.26%) is 2.09x the 3% origination PD, so it lands in Stage 2
    // even though nothing is past due: that is what SICR means.
    @Test
    void referenceApplicationScores623AndIsConditionallyApproved() {
        ScoreResponse r = service.score(request(58000, 180000, 24, 6500, 0, 48, 30));
        assertEquals(623, r.score());
        assertEquals(6.26, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_2_LIFETIME_SICR", r.ifrs9_stage());
        assertEquals(9818.83, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals("APROBADO_CONDICIONADO", r.decision());
        assertEquals(10533.35, r.cuota_mensual_estimada(), DELTA);
        assertEquals(29.37, r.ratio_dti_pct(), DELTA);
        assertEquals(180000.0, r.monto_maximo_sugerido(), DELTA);
    }

    // Case B: 120 days past due. Default is not a probability here, it is a
    // fact: Stage 3, effective PD 1.0, the whole exposure is at risk.
    @Test
    void severeDelinquencyIsStage3AndRejected() {
        ScoreResponse r = service.score(request(30000, 100000, 12, 5000, 120, 6, 3));
        assertEquals(315, r.score());
        assertEquals(93.36, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_3_DEFAULT", r.ifrs9_stage());
        assertEquals(45000.0, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals("RECHAZADO", r.decision());
        assertEquals(0.0, r.monto_maximo_sugerido(), DELTA);
    }

    // Case C: strong profile, low DTI, long history. Good - 655 - but the
    // auto tier still starts at 680, and the best achievable score is 655,
    // so even the strongest profile is conditionally approved, not automatic.
    // That is the honest consequence of a portfolio that charges off one
    // loan in five; lowering the threshold to recover the automatic tier
    // would approve riskier loans with the same stamp.
    @Test
    void strongProfileIsConditionallyApproved() {
        ScoreResponse r = service.score(request(90000, 120000, 12, 2000, 0, 60, 48));
        assertEquals(655, r.score());
        assertEquals(3.71, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_1_PERFORMING_12M", r.ifrs9_stage());
        assertEquals(2002.31, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals("APROBADO_CONDICIONADO", r.decision());
        assertEquals(120000.0, r.monto_maximo_sugerido(), DELTA);
    }

    // Case D: 45 days past due doubles the PD against origination, so the
    // horizon becomes the lifetime of the loan (Stage 2), and the score
    // still fails the 520 floor, so the answer is no.
    @Test
    void sicrMovesToStage2WithLifetimePd() {
        ScoreRequest req = new ScoreRequest(40000.0, 200000.0, 36, 8000.0, 45, 24, 12, 0.5, 0.02);
        ScoreResponse r = service.score(req);
        assertEquals(433, r.score());
        assertEquals(64.41, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_2_LIFETIME_SICR", r.ifrs9_stage());
        assertEquals(95491.09, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals("RECHAZADO", r.decision());
    }

    // Case E: middle of the road - not strong enough for conditional
    // approval, not weak enough to reject. A human looks at the documents.
    @Test
    void middleProfileGoesToManualReview() {
        ScoreResponse r = service.score(request(50000, 150000, 18, 10000, 0, 18, 10));
        assertEquals(531, r.score());
        assertEquals(24.84, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_2_LIFETIME_SICR", r.ifrs9_stage());
        assertEquals(23521.42, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals("REVISION_MANUAL", r.decision());
        assertEquals(112500.0, r.monto_maximo_sugerido(), DELTA);
    }

    // Case F: the score is 545, but the DTI is 83.89%. The DTI veto fires
    // before the score is even considered.
    @Test
    void dtiAbove60RejectsRegardlessOfScore() {
        ScoreResponse r = service.score(request(20000, 150000, 24, 8000, 0, 48, 36));
        assertEquals(545, r.score());
        assertEquals(20.47, r.probabilidad_default_12m_pct(), DELTA);
        assertEquals("STAGE_2_LIFETIME_SICR", r.ifrs9_stage());
        assertEquals(24810.90, r.expected_loss_ecl_mxn(), DELTA);
        assertEquals(83.89, r.ratio_dti_pct(), DELTA);
        assertEquals("RECHAZADO", r.decision());
        assertEquals(0.0, r.monto_maximo_sugerido(), DELTA);
    }

    @Test
    void omittedLgdAndPdOriginacionUseCalibratedDefaults() {
        ScoreResponse withDefaults = service.score(request(58000, 180000, 24, 6500, 0, 48, 30));
        ScoreRequest explicit = new ScoreRequest(58000.0, 180000.0, 24, 6500.0, 0, 48, 30, 0.45, 0.03);
        ScoreResponse withExplicit = service.score(explicit);
        assertEquals(withExplicit.score(), withDefaults.score());
        assertEquals(withExplicit.expected_loss_ecl_mxn(), withDefaults.expected_loss_ecl_mxn(), DELTA);
    }

    @Test
    void batchScoresEveryApplicationInOrder() {
        List<ScoreResponse> results = service.scoreBatch(List.of(
                request(58000, 180000, 24, 6500, 0, 48, 30),
                request(30000, 100000, 12, 5000, 120, 6, 3)));
        assertEquals(2, results.size());
        assertEquals(623, results.get(0).score());
        assertEquals(315, results.get(1).score());
    }

    @Test
    void scoreStaysInsideThe300To850Scale() {
        // The scorecard's weights bound the logit: the best possible evidence
        // (DTI under 25%, no delinquency, 10+ years of history and job
        // stability) gives logit -3.26, and the worst gives +3.29. On the
        // 600-at-10:1, PDO-40 ruler that is 655 and 277 - but the scale
        // clips at 300, so the worst profile lands exactly on the rail.
        // What matters is that no input escapes the rails.
        ScoreResponse best = service.score(request(500000, 10000, 12, 0, 0, 120, 120));
        ScoreResponse worst = service.score(request(5000, 500000, 12, 20000, 365, 0, 0));
        assertEquals(655, best.score());
        assertEquals(300, worst.score());
        assertTrue(best.score() <= 850 && best.score() >= 300);
        assertTrue(worst.score() <= 850 && worst.score() >= 300);
    }
}
