package com.wembleyibarra.creditscoring.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ScoringControllerTest {

    private static final String REFERENCE_APPLICATION = """
            {
              "ingreso_mensual_neto": 58000,
              "monto_solicitado": 180000,
              "plazo_meses": 24,
              "deudas_actuales_mensuales": 6500,
              "max_dias_mora_historica": 0,
              "antiguedad_crediticia_meses": 48,
              "estabilidad_laboral_meses": 30
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void healthReturnsUp() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("credit-risk-scoring-api-java"));
    }

    @Test
    void scoreReturnsReferenceCase() throws Exception {
        mockMvc.perform(post("/api/v1/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REFERENCE_APPLICATION))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.score").value(658))
                .andExpect(jsonPath("$.probabilidad_default_12m_pct").value(3.56))
                .andExpect(jsonPath("$.ifrs9_stage").value("STAGE_1_PERFORMING_12M"))
                .andExpect(jsonPath("$.expected_loss_ecl_mxn").value(2881.27))
                .andExpect(jsonPath("$.decision").value("APROBADO_CONDICIONADO"))
                .andExpect(jsonPath("$.monto_maximo_sugerido").value(180000.0));
    }

    @Test
    void scoreRejectsNegativeIncomeWithFieldError() throws Exception {
        mockMvc.perform(post("/api/v1/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REFERENCE_APPLICATION.replace("58000", "-1000")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation failed"))
                .andExpect(jsonPath("$.fields.ingreso_mensual_neto").exists());
    }

    @Test
    void scoreRejectsMissingRequiredField() throws Exception {
        String missingAmount = """
                {
                  "ingreso_mensual_neto": 58000,
                  "plazo_meses": 24,
                  "deudas_actuales_mensuales": 6500,
                  "max_dias_mora_historica": 0,
                  "antiguedad_crediticia_meses": 48,
                  "estabilidad_laboral_meses": 30
                }
                """;
        mockMvc.perform(post("/api/v1/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(missingAmount))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.monto_solicitado").exists());
    }

    @Test
    void scoreRejectsLgdAboveOne() throws Exception {
        mockMvc.perform(post("/api/v1/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REFERENCE_APPLICATION.replace("}",
                                ", \"lgd_severidad\": 1.5}")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.lgd_severidad").exists());
    }

    @Test
    void scoreRejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/api/v1/score")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Malformed JSON request body"));
    }

    @Test
    void batchScoresTwoApplications() throws Exception {
        String batch = "[" + REFERENCE_APPLICATION + ","
                + """
                {
                  "ingreso_mensual_neto": 30000,
                  "monto_solicitado": 100000,
                  "plazo_meses": 12,
                  "deudas_actuales_mensuales": 5000,
                  "max_dias_mora_historica": 120,
                  "antiguedad_crediticia_meses": 6,
                  "estabilidad_laboral_meses": 3
                }
                """.strip() + "]";
        mockMvc.perform(post("/api/v1/score/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].score").value(658))
                .andExpect(jsonPath("$[1].score").value(349))
                .andExpect(jsonPath("$[1].decision").value("RECHAZADO"));
    }

    @Test
    void batchRejectsWhenOneApplicationIsInvalid() throws Exception {
        String batch = "[" + REFERENCE_APPLICATION + ","
                + """
                {
                  "ingreso_mensual_neto": -5,
                  "monto_solicitado": 100000,
                  "plazo_meses": 12,
                  "deudas_actuales_mensuales": 5000,
                  "max_dias_mora_historica": 0,
                  "antiguedad_crediticia_meses": 6,
                  "estabilidad_laboral_meses": 3
                }
                """.strip() + "]";
        mockMvc.perform(post("/api/v1/score/batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batch))
                .andExpect(status().isBadRequest());
    }
}
