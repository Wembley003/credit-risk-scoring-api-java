package com.wembleyibarra.creditscoring.model;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/**
 * One loan application, as the API receives it.
 *
 * Field names are deliberately the same snake_case keys the Python scoring
 * engine uses, so the two engines accept the same JSON and answer with the
 * same numbers. An application that scores 623 in Python scores 623 here.
 * lgd_severidad and pd_originacion are optional: when absent, the calibrated
 * defaults (45% LGD, 3% origination PD) apply, exactly as in the Python engine.
 */
public record ScoreRequest(

        /** Monthly net income in MXN. The denominator of everything. */
        @NotNull(message = "ingreso_mensual_neto es obligatorio")
        @Positive(message = "ingreso_mensual_neto debe ser mayor que 0")
        Double ingreso_mensual_neto,

        /** Amount requested in MXN. This is the exposure at default (EAD). */
        @NotNull(message = "monto_solicitado es obligatorio")
        @Positive(message = "monto_solicitado debe ser mayor que 0")
        Double monto_solicitado,

        /** Term in months. */
        @NotNull(message = "plazo_meses es obligatorio")
        @Min(value = 1, message = "plazo_meses debe ser al menos 1")
        @Max(value = 360, message = "plazo_meses debe ser a lo sumo 360")
        Integer plazo_meses,

        /** Existing monthly debt payments in MXN. */
        @NotNull(message = "deudas_actuales_mensuales es obligatorio")
        @PositiveOrZero(message = "deudas_actuales_mensuales no puede ser negativo")
        Double deudas_actuales_mensuales,

        /** Worst historical delinquency in days. 90+ means default. */
        @NotNull(message = "max_dias_mora_historica es obligatorio")
        @Min(value = 0, message = "max_dias_mora_historica no puede ser negativo")
        Integer max_dias_mora_historica,

        /** Credit history length in months. */
        @NotNull(message = "antiguedad_crediticia_meses es obligatorio")
        @Min(value = 0, message = "antiguedad_crediticia_meses no puede ser negativo")
        Integer antiguedad_crediticia_meses,

        /** Months in the current job. Stability is evidence, not a formality. */
        @NotNull(message = "estabilidad_laboral_meses es obligatorio")
        @Min(value = 0, message = "estabilidad_laboral_meses no puede ser negativo")
        Integer estabilidad_laboral_meses,

        /** Loss given default, 0-1. Null means the calibrated 0.45. */
        @DecimalMin(value = "0.0", message = "lgd_severidad debe ser al menos 0")
        @DecimalMax(value = "1.0", message = "lgd_severidad debe ser a lo sumo 1")
        Double lgd_severidad,

        /** PD at origination, 0-1. Null means the calibrated 0.03. */
        @DecimalMin(value = "0.0", message = "pd_originacion debe ser al menos 0")
        @DecimalMax(value = "1.0", message = "pd_originacion debe ser a lo sumo 1")
        Double pd_originacion
) {
    public ScoreRequest {
        if (lgd_severidad == null) {
            lgd_severidad = 0.45;
        }
        if (pd_originacion == null) {
            pd_originacion = 0.03;
        }
    }
}
