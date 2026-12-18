INSERT INTO nhr_clauses (id, article, paragraph, item, status, replaced_by_id) VALUES
    (1, 1, NULL, NULL, 'ACTIVE', NULL),
    (2, 5, 1, 'I', 'ACTIVE', NULL),
    (3, 7, 1, 'I', 'ACTIVE', NULL),
    (4, 7, 2, 'II', 'ACTIVE', NULL),
    (5, 8, 3, NULL, 'ACTIVE', NULL),
    (6, 9, 2, 'III', 'ACTIVE', NULL),
    (7, 12, NULL, NULL, 'ACTIVE', NULL),
    (8, 12, 3, 'I', 'ACTIVE', NULL),
    (9, 12, 3, 'II', 'ACTIVE', NULL),
    (10, 13, 2, 'IV', 'REPEALED', 11),
    (11, 14, 1, 'I', 'ACTIVE', NULL),
    (12, 15, 4, 'II', 'REPEALED', 13),
    (13, 16, 2, 'I', 'ACTIVE', NULL),
    (14, 20, 3, 'II', 'ACTIVE', NULL),
    (15, 22, 3, 'II', 'REPEALED', 9),
    (16, 25, 3, 'II', 'ACTIVE', NULL),
    (17, 30, 1, NULL, 'ACTIVE', NULL),
    (18, 30, 2, 'I', 'ACTIVE', NULL),
    (19, 33, 1, 'III', 'REPEALED', 18),
    (20, 40, 5, 'IV', 'ACTIVE', NULL),
    (21, 41, 2, 'I', 'ACTIVE', NULL),
    (22, 41, 2, 'II', 'REPEALED', 21),
    (23, 45, NULL, NULL, 'ACTIVE', NULL),
    (24, 45, 1, 'V', 'ACTIVE', NULL);

SELECT setval(
    pg_get_serial_sequence('nhr_clauses', 'id'),
    (SELECT max(id) FROM nhr_clauses)
);

INSERT INTO analysis_profiles (name, document_type, channel) VALUES
    ('web-lease-amendment-default', 'LEASE_AMENDMENT', 'WEB'),
    ('web-expense-report-default', 'EXPENSE_REPORT', 'WEB'),
    ('web-resident-notice-default', 'RESIDENT_NOTICE', 'WEB'),
    ('batch-lease-amendment-default', 'LEASE_AMENDMENT', 'BATCH'),
    ('batch-expense-report-default', 'EXPENSE_REPORT', 'BATCH'),
    ('batch-resident-notice-default', 'RESIDENT_NOTICE', 'BATCH');

INSERT INTO analysis_profile_rules (profile_id, rule_code, severity_override)
SELECT
    profile.id,
    rules.rule_code,
    NULL
FROM analysis_profiles AS profile
CROSS JOIN (
    VALUES
        ('AMOUNT_WORDS_MISMATCH'),
        ('INVALID_TAX_ID'),
        ('MISSING_REQUIRED_FIELD'),
        ('INVALID_DATE'),
        ('CITATION_NOT_FOUND'),
        ('CITATION_REPEALED'),
        ('CITATION_INCOMPLETE'),
        ('HEADER_INCONSISTENCY')
) AS rules (rule_code);
