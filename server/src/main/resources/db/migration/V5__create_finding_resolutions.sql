ALTER TABLE document_findings
    ADD COLUMN resolution VARCHAR(16) NOT NULL DEFAULT 'OPEN',
    ADD COLUMN resolved_at TIMESTAMP WITH TIME ZONE,
    ADD COLUMN resolved_by VARCHAR(255),
    ADD COLUMN applied_suggestion TEXT;

ALTER TABLE document_findings
    ADD CONSTRAINT chk_document_findings_resolution CHECK (
        (
            resolution = 'OPEN'
            AND resolved_at IS NULL
            AND resolved_by IS NULL
            AND applied_suggestion IS NULL
        )
        OR (
            resolution = 'IGNORED'
            AND resolved_at IS NOT NULL
            AND resolved_by IS NOT NULL
            AND applied_suggestion IS NULL
        )
        OR (
            resolution = 'APPLIED'
            AND resolved_at IS NOT NULL
            AND resolved_by IS NOT NULL
            AND applied_suggestion IS NOT NULL
        )
    );
