package com.wembleyibarra.creditscoring.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Every number the scorecard believes, in one place and out of the code.
 *
 * A credit model is only auditable if a risk officer can read its weights
 * without opening a source file. These are the exact calibration constants
 * of the Python scoring engine this API mirrors, so both engines answer
 * with the same score for the same application. Change a weight here and
 * the whole API re-prices; change it in code and nobody can find it.
 *
 * Recalibrated 4 Dec 2026 on real LendingClub loans (see
 * docs/recalibration-2026-12-04.md): intercept only, -1.8 to -1.2069.
 * The band weights below are the original ones, kept on purpose - the
 * recalibration is a level correction, not a new model, and it matches
 * the ADK agent's published recalibration for the whole credit column.
 */
@Component
@ConfigurationProperties(prefix = "scorecard")
public class ScorecardProperties {

    /** Score at the anchor odds (base score of the 300-850 scale). */
    private double baseScore = 600.0;
    /** Points that double the odds of being good (PDO). */
    private double pdo = 40.0;
    /** Anchor odds, good:bad, at the base score. */
    private double targetOdds = 10.0;
    /** Annual nominal rate used to build the monthly instalment (35%). */
    private double annualRate = 0.35;
    /** Logit intercept: the prior before any evidence is weighed. */
    private double logitIntercept = -1.2069;

    private double dtiHigh = 0.50;
    private double dtiHighWeight = 1.35;
    private double dtiMid = 0.40;
    private double dtiMidWeight = 0.70;
    private double dtiLow = 0.25;
    private double dtiLowWeight = -0.55;

    private int moraSevereDays = 90;
    private double moraSevereWeight = 2.20;
    private int moraMildDays = 30;
    private double moraMildWeight = 1.10;
    private double moraCleanWeight = -0.60;

    private int historyLongMonths = 36;
    private double historyLongWeight = -0.50;
    private int historyShortMonths = 12;
    private double historyShortWeight = 0.45;

    private int stabilityLongMonths = 24;
    private double stabilityLongWeight = -0.40;
    private int stabilityShortMonths = 6;
    private double stabilityShortWeight = 0.50;

    /** Loss given default when the request does not state one (45%).
     * The contract default shared with the Python engine and the ADK
     * agent; the observed LGD of the calibration portfolio is 46.26%
     * (see docs/recalibration-2026-12-04.md for the definition). */
    private double lgdDefault = 0.45;
    /** Origination PD when the request does not state one (3%). */
    private double pdOriginacionDefault = 0.03;

    /** Below this score the answer is always no, whatever else looks fine. */
    private int rejectScore = 520;
    private int autoScore = 680;
    private double autoDtiMax = 0.35;
    private int conditionalScore = 580;
    private double conditionalDtiMax = 0.45;
    /** Above this debt-to-income there is no slack left for a shock. */
    private double rejectDti = 0.60;

    public double getBaseScore() { return baseScore; }
    public void setBaseScore(double baseScore) { this.baseScore = baseScore; }
    public double getPdo() { return pdo; }
    public void setPdo(double pdo) { this.pdo = pdo; }
    public double getTargetOdds() { return targetOdds; }
    public void setTargetOdds(double targetOdds) { this.targetOdds = targetOdds; }
    public double getAnnualRate() { return annualRate; }
    public void setAnnualRate(double annualRate) { this.annualRate = annualRate; }
    public double getLogitIntercept() { return logitIntercept; }
    public void setLogitIntercept(double logitIntercept) { this.logitIntercept = logitIntercept; }
    public double getDtiHigh() { return dtiHigh; }
    public void setDtiHigh(double dtiHigh) { this.dtiHigh = dtiHigh; }
    public double getDtiHighWeight() { return dtiHighWeight; }
    public void setDtiHighWeight(double dtiHighWeight) { this.dtiHighWeight = dtiHighWeight; }
    public double getDtiMid() { return dtiMid; }
    public void setDtiMid(double dtiMid) { this.dtiMid = dtiMid; }
    public double getDtiMidWeight() { return dtiMidWeight; }
    public void setDtiMidWeight(double dtiMidWeight) { this.dtiMidWeight = dtiMidWeight; }
    public double getDtiLow() { return dtiLow; }
    public void setDtiLow(double dtiLow) { this.dtiLow = dtiLow; }
    public double getDtiLowWeight() { return dtiLowWeight; }
    public void setDtiLowWeight(double dtiLowWeight) { this.dtiLowWeight = dtiLowWeight; }
    public int getMoraSevereDays() { return moraSevereDays; }
    public void setMoraSevereDays(int moraSevereDays) { this.moraSevereDays = moraSevereDays; }
    public double getMoraSevereWeight() { return moraSevereWeight; }
    public void setMoraSevereWeight(double moraSevereWeight) { this.moraSevereWeight = moraSevereWeight; }
    public int getMoraMildDays() { return moraMildDays; }
    public void setMoraMildDays(int moraMildDays) { this.moraMildDays = moraMildDays; }
    public double getMoraMildWeight() { return moraMildWeight; }
    public void setMoraMildWeight(double moraMildWeight) { this.moraMildWeight = moraMildWeight; }
    public double getMoraCleanWeight() { return moraCleanWeight; }
    public void setMoraCleanWeight(double moraCleanWeight) { this.moraCleanWeight = moraCleanWeight; }
    public int getHistoryLongMonths() { return historyLongMonths; }
    public void setHistoryLongMonths(int historyLongMonths) { this.historyLongMonths = historyLongMonths; }
    public double getHistoryLongWeight() { return historyLongWeight; }
    public void setHistoryLongWeight(double historyLongWeight) { this.historyLongWeight = historyLongWeight; }
    public int getHistoryShortMonths() { return historyShortMonths; }
    public void setHistoryShortMonths(int historyShortMonths) { this.historyShortMonths = historyShortMonths; }
    public double getHistoryShortWeight() { return historyShortWeight; }
    public void setHistoryShortWeight(double historyShortWeight) { this.historyShortWeight = historyShortWeight; }
    public int getStabilityLongMonths() { return stabilityLongMonths; }
    public void setStabilityLongMonths(int stabilityLongMonths) { this.stabilityLongMonths = stabilityLongMonths; }
    public double getStabilityLongWeight() { return stabilityLongWeight; }
    public void setStabilityLongWeight(double stabilityLongWeight) { this.stabilityLongWeight = stabilityLongWeight; }
    public int getStabilityShortMonths() { return stabilityShortMonths; }
    public void setStabilityShortMonths(int stabilityShortMonths) { this.stabilityShortMonths = stabilityShortMonths; }
    public double getStabilityShortWeight() { return stabilityShortWeight; }
    public void setStabilityShortWeight(double stabilityShortWeight) { this.stabilityShortWeight = stabilityShortWeight; }
    public double getLgdDefault() { return lgdDefault; }
    public void setLgdDefault(double lgdDefault) { this.lgdDefault = lgdDefault; }
    public double getPdOriginacionDefault() { return pdOriginacionDefault; }
    public void setPdOriginacionDefault(double pdOriginacionDefault) { this.pdOriginacionDefault = pdOriginacionDefault; }
    public int getRejectScore() { return rejectScore; }
    public void setRejectScore(int rejectScore) { this.rejectScore = rejectScore; }
    public int getAutoScore() { return autoScore; }
    public void setAutoScore(int autoScore) { this.autoScore = autoScore; }
    public double getAutoDtiMax() { return autoDtiMax; }
    public void setAutoDtiMax(double autoDtiMax) { this.autoDtiMax = autoDtiMax; }
    public int getConditionalScore() { return conditionalScore; }
    public void setConditionalScore(int conditionalScore) { this.conditionalScore = conditionalScore; }
    public double getConditionalDtiMax() { return conditionalDtiMax; }
    public void setConditionalDtiMax(double conditionalDtiMax) { this.conditionalDtiMax = conditionalDtiMax; }
    public double getRejectDti() { return rejectDti; }
    public void setRejectDti(double rejectDti) { this.rejectDti = rejectDti; }
}
