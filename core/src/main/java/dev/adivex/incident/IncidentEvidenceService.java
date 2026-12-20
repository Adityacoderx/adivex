package dev.adivex.incident;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IncidentEvidenceService {

    private final IncidentService incidentService;
    private final IncidentEvidenceRepository evidenceRepository;

    public IncidentEvidenceService(
            IncidentService incidentService,
            IncidentEvidenceRepository evidenceRepository) {

        this.incidentService = incidentService;
        this.evidenceRepository = evidenceRepository;
    }

    @Transactional(readOnly = true)
    public Optional<List<IncidentEvidence>> getEvidence(
            Long incidentId) {

        return incidentService.getIncidentById(incidentId)
                .map(incident ->
                        evidenceRepository.findByIncidentId(
                                incident.id()));
    }
}