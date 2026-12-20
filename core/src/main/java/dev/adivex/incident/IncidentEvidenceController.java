package dev.adivex.incident;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/incidents")
public class IncidentEvidenceController {

    private final IncidentEvidenceService evidenceService;

    public IncidentEvidenceController(
            IncidentEvidenceService evidenceService) {

        this.evidenceService = evidenceService;
    }

    @GetMapping("/{id}/evidence")
    public ResponseEntity<List<IncidentEvidence>> getEvidence(
            @PathVariable("id") Long id) {

        return ResponseEntity.of(
                evidenceService.getEvidence(id));
    }
}