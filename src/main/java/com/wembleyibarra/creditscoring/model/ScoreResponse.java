package com.wembleyibarra.creditscoring.model;

/**
 * The answer to one application. Same keys as the Python scoring engine,
 * so a client can compare both engines field by field.
 */
public record ScoreResponse(
        String timestamp,
        /** FICO-style score, 300-850. */
        int score,
        /** 12-month probability of default, in percent. */
        double probabilidad_default_12m_pct,
        /** IFRS 9 stage: STAGE_1_PERFORMING_12M, STAGE_2_LIFETIME_SICR or STAGE_3_DEFAULT. */
        String ifrs9_stage,
        /** Expected credit loss in MXN: EAD x effective PD x LGD. */
        double expected_loss_ecl_mxn,
        /** APROBADO_AUTOMATICO, APROBADO_CONDICIONADO, REVISION_MANUAL or RECHAZADO. */
        String decision,
        String motivo,
        /** Estimated monthly instalment in MXN at the 35% annual rate. */
        double cuota_mensual_estimada,
        /** Debt-to-income ratio, in percent, including the new instalment. */
        double ratio_dti_pct,
        /** Largest amount the policy lets through for this applicant, in MXN. */
        double monto_maximo_sugerido
) {
}
