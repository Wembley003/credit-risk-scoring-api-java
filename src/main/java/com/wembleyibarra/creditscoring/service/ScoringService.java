package com.wembleyibarra.creditscoring.service;

import com.wembleyibarra.creditscoring.config.ScorecardProperties;
import com.wembleyibarra.creditscoring.model.ScoreRequest;
import com.wembleyibarra.creditscoring.model.ScoreResponse;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * The scorecard itself: pure arithmetic, no HTTP, no database.
 *
 * The pipeline is the same one the Python scoring engine runs, step by step,
 * so both engines agree on every application:
 * instalment -> debt-to-income -> log-odds -> probability of default ->
 * 300-850 score -> IFRS 9 stage -> expected loss -> underwriting decision.
 *
 * A probability of default is a frequency, not a verdict: out of 100
 * identical applications, this is how many we expect to stop paying. The
 * logistic function is just the smooth way to turn a sum of evidence (the
 * logit) into a number between 0 and 1 - the same sigmoid that shows up in
 * Fermi-Dirac statistics, for the same reason: bounded output from
 * unbounded input.
 */
@Service
public class ScoringService {

    private final ScorecardProperties props;

    public ScoringService(ScorecardProperties props) {
        this.props = props;
    }

    public ScoreResponse score(ScoreRequest req) {
        double monthlyPayment = monthlyPayment(req.monto_solicitado(), req.plazo_meses());

        // Debt-to-income is the applicant's energy budget: income in, debt
        // service out. It is computed with the new instalment included,
        // because the question is whether they can carry the loan they are
        // asking for, not the debts they already have.
        double dti = req.ingreso_mensual_neto() > 0
                ? (req.deudas_actuales_mensuales() + monthlyPayment) / req.ingreso_mensual_neto()
                : 1.0;

        double logit = logit(req, dti);

        // The sigmoid: exp(-logit) is the odds against default, inverted.
        double pd12m = 1.0 / (1.0 + Math.exp(-logit));
        double odds = (1.0 - pd12m) / Math.max(pd12m, 1e-9);
        int score = scoreFromOdds(odds);

        // IFRS 9 staging: Stage 2 is the model admitting the world changed.
        // When the 12-month PD has doubled against origination (SICR) or the
        // borrower is 30+ days past due, the horizon stretches from 12 months
        // to the whole life of the loan. The lifetime PD is the survival
        // probability compounded over the remaining years: 1 - (1 - PD)^years.
        boolean sicrTriggered = (pd12m / Math.max(req.pd_originacion(), 1e-6)) >= 2.0
                || req.max_dias_mora_historica() >= props.getMoraMildDays();
        String stage;
        double effectivePd;
        if (req.max_dias_mora_historica() >= props.getMoraSevereDays()) {
            stage = "STAGE_3_DEFAULT";
            effectivePd = 1.0;
        } else if (sicrTriggered) {
            stage = "STAGE_2_LIFETIME_SICR";
            double years = Math.max(req.plazo_meses() / 12.0, 1.0);
            effectivePd = 1.0 - Math.pow(1.0 - pd12m, years);
        } else {
            stage = "STAGE_1_PERFORMING_12M";
            effectivePd = pd12m;
        }

        // Expected loss is the price of the risk, in pesos: exposure x
        // probability of default x loss given default. It is an expectation
        // value in the physics sense - the average over many identical loans -
        // not a prediction about this one loan.
        double expectedLoss = req.monto_solicitado() * effectivePd * req.lgd_severidad();

        Decision decision = decide(req, dti, score);

        return new ScoreResponse(
                OffsetDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                score,
                round2(pd12m * 100.0),
                stage,
                round2(expectedLoss),
                decision.name(),
                decision.reason(),
                round2(monthlyPayment),
                round2(dti * 100.0),
                round2(decision.maxAmount())
        );
    }

    public List<ScoreResponse> scoreBatch(List<ScoreRequest> requests) {
        return requests.stream().map(this::score).toList();
    }

    /**
     * The annuity instalment: a loan is a geometric series, and the monthly
     * payment is the amount that makes the present value of all instalments
     * equal the principal at the monthly rate.
     */
    double monthlyPayment(double amount, int termMonths) {
        double monthlyRate = props.getAnnualRate() / 12.0;
        if (monthlyRate > 0 && termMonths > 0) {
            return (amount * monthlyRate) / (1.0 - Math.pow(1.0 + monthlyRate, -termMonths));
        }
        return amount / Math.max(termMonths, 1);
    }

    /**
     * The log-odds: each piece of evidence pushes the logit up (riskier) or
     * down (safer). The weights are calibrated, not guessed - a DTI above
     * 50% adds 1.35 to the logit because, historically, that is how much
     * more often those borrowers default. The bands are step functions on
     * purpose: underwriting wants thresholds a human can explain. The
     * intercept (-1.2069) is the one recalibrated 4 Dec 2026 on real
     * LendingClub loans; the weights were kept, because the recalibration
     * is a level correction, not a new model.
     */
    double logit(ScoreRequest req, double dti) {
        double logit = props.getLogitIntercept();
        if (dti > props.getDtiHigh()) {
            logit += props.getDtiHighWeight();
        } else if (dti > props.getDtiMid()) {
            logit += props.getDtiMidWeight();
        } else if (dti < props.getDtiLow()) {
            logit += props.getDtiLowWeight();
        }
        if (req.max_dias_mora_historica() >= props.getMoraSevereDays()) {
            logit += props.getMoraSevereWeight();
        } else if (req.max_dias_mora_historica() >= props.getMoraMildDays()) {
            logit += props.getMoraMildWeight();
        } else if (req.max_dias_mora_historica() == 0) {
            logit += props.getMoraCleanWeight();
        }
        if (req.antiguedad_crediticia_meses() >= props.getHistoryLongMonths()) {
            logit += props.getHistoryLongWeight();
        } else if (req.antiguedad_crediticia_meses() < props.getHistoryShortMonths()) {
            logit += props.getHistoryShortWeight();
        }
        if (req.estabilidad_laboral_meses() >= props.getStabilityLongMonths()) {
            logit += props.getStabilityLongWeight();
        } else if (req.estabilidad_laboral_meses() < props.getStabilityShortMonths()) {
            logit += props.getStabilityShortWeight();
        }
        return logit;
    }

    /**
     * The 300-850 scale is a log-odds ruler: every PDO points (40) doubles
     * the odds of being good. Base 600 at 10:1 odds is the anchor; everything
     * else is measured from there. The clip at 300 and 850 is honesty, not
     * generosity: beyond those odds the model is extrapolating, and a score
     * should not pretend to know more than the data does.
     */
    int scoreFromOdds(double odds) {
        double factor = props.getPdo() / Math.log(2.0);
        double offset = props.getBaseScore() - factor * Math.log(props.getTargetOdds());
        double raw = offset + factor * Math.log(odds);
        return (int) Math.min(850, Math.max(300, Math.round(raw)));
    }

    /**
     * The underwriting policy, in the order it is actually applied. Rejection
     * is checked first and is absolute: a 90+ day delinquency, a DTI above
     * 60% or a score below 520 means the loan is outside appetite, and no
     * other strength rescues it. Above 60% DTI there is no slack left for a
     * shock - a missed paycheck, a medical bill - so the model stops lending,
     * whatever the score says.
     */
    Decision decide(ScoreRequest req, double dti, int score) {
        if (req.max_dias_mora_historica() >= props.getMoraSevereDays()
                || dti > props.getRejectDti()
                || score < props.getRejectScore()) {
            return new Decision("RECHAZADO",
                    "Riesgo crediticio fuera de apetito (DTI elevado o morosidad severa).", 0.0);
        }
        if (score >= props.getAutoScore() && dti <= props.getAutoDtiMax()) {
            return new Decision("APROBADO_AUTOMATICO",
                    "Perfil con excelente solvencia y bajo riesgo de cartera.",
                    req.monto_solicitado());
        }
        if (score >= props.getConditionalScore() && dti <= props.getConditionalDtiMax()) {
            return new Decision("APROBADO_CONDICIONADO",
                    "Aprobado con ajuste de monto para mantener DTI saludable.",
                    Math.min(req.monto_solicitado(),
                            req.ingreso_mensual_neto() * 0.35 * req.plazo_meses()));
        }
        return new Decision("REVISION_MANUAL",
                "Requiere análisis documental complementario por área de riesgos.",
                Math.min(req.monto_solicitado() * 0.75,
                        req.ingreso_mensual_neto() * 0.30 * req.plazo_meses()));
    }

    static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    record Decision(String name, String reason, double maxAmount) {
    }
}
