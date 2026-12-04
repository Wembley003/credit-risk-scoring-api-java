package com.wembleyibarra.creditscoring.web;

import com.wembleyibarra.creditscoring.model.ScoreRequest;
import com.wembleyibarra.creditscoring.model.ScoreResponse;
import com.wembleyibarra.creditscoring.service.ScoringService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The HTTP surface: three endpoints, nothing else.
 * Scoring is a pure function of the request body, so POST is the honest
 * verb here - the same application scored twice returns the same answer,
 * and GET would force a decision into a query string.
 */
@RestController
@RequestMapping("/api/v1")
@Validated
public class ScoringController {

    private final ScoringService scoringService;

    public ScoringController(ScoringService scoringService) {
        this.scoringService = scoringService;
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of(
                "status", "UP",
                "service", "credit-risk-scoring-api-java",
                "version", "1.0.0");
    }

    @PostMapping("/score")
    public ResponseEntity<ScoreResponse> score(@Valid @RequestBody ScoreRequest request) {
        return ResponseEntity.ok(scoringService.score(request));
    }

    /**
     * Batch scoring for portfolios: the same scorecard, one application per
     * element. Each element is validated on its own; one bad application
     * fails the whole batch with a 400 that names the field, because a
     * portfolio scored with a silent skip is a portfolio mispriced.
     */
    @PostMapping("/score/batch")
    public ResponseEntity<List<ScoreResponse>> scoreBatch(
            @Valid @RequestBody List<@Valid ScoreRequest> requests) {
        return ResponseEntity.ok(scoringService.scoreBatch(requests));
    }
}
