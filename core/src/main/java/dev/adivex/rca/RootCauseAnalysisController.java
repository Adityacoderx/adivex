package dev.adivex.rca;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/incidents")
public class RootCauseAnalysisController {

    private final RootCauseAnalysisService analysisService;

    public RootCauseAnalysisController(
            RootCauseAnalysisService analysisService) {

        this.analysisService = analysisService;
    }

    @GetMapping("/{id}/analysis")
    public ResponseEntity<RootCauseAnalysisReport> analyze(
            @PathVariable("id") Long incidentId) {

        return ResponseEntity.of(
                analysisService.analyze(incidentId));
    }
}