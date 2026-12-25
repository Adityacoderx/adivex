-- Keep all three fields NULL for legacy evidence and manually submitted metrics.
ALTER TABLE public.incident_evidence
    ADD COLUMN simulation_scenario VARCHAR(40),
    ADD COLUMN failure_rate_percent INTEGER,
    ADD COLUMN simulation_seed BIGINT,
    ADD CONSTRAINT chk_evidence_simulation_config CHECK (
        (
            simulation_scenario IS NULL
            AND failure_rate_percent IS NULL
            AND simulation_seed IS NULL
        )
        OR
        (
            simulation_scenario IS NOT NULL
            AND failure_rate_percent IS NOT NULL
            AND simulation_seed IS NOT NULL
            AND orders BETWEEN 1 AND 100000
            AND failure_rate_percent BETWEEN 0 AND 100
            AND simulation_scenario IN (
                'NONE',
                'REQUEST_LOST_BEFORE_CHARGE',
                'RESPONSE_LOST_AFTER_CHARGE'
            )
            AND (simulation_scenario <> 'NONE' OR failure_rate_percent = 0)
        )
    );