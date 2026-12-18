import type { DocumentSubmissionRequest } from '../types'

export const EXAMPLE_REQUEST: DocumentSubmissionRequest = {
  documentType: 'RESIDENT_NOTICE',
  text: [
    'HEADER',
    'Property: Northwind Residences - Pine Terrace',
    'Reporting Period: 2026-03-01 to 2026-03-31',
    'Document Date: 2026-03-14',
    'Recipient: Jordan Example',
    'Unit: C-301',
    'Notice Type: Inspection Notice',
    '',
    'BODY',
    'This fictional notice explains an inspection and refers to NHR Art. 30, §1. See §3, item II.',
    '',
    'SIGNATURES',
    'Property: Northwind Residences - Pine Terrace',
    'Reporting Period: 2026-03-01 to 2026-03-31',
  ].join('\n'),
  metadata: {
    propertyName: 'Northwind Residences - Pine Terrace',
    reportingPeriod: { start: '2026-03-01', end: '2026-03-31' },
  },
}
