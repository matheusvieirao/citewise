export type DocumentType = 'LEASE_AMENDMENT' | 'EXPENSE_REPORT' | 'RESIDENT_NOTICE'
export type FindingSeverity = 'ERROR' | 'WARNING' | 'INFO'
export type FindingResolution = 'OPEN' | 'IGNORED' | 'APPLIED'
export type ReviewStatus = 'RECEIVED' | 'PROCESSING' | 'COMPLETED' | 'FAILED'

export interface ReportingPeriod {
  start: string
  end: string
}

export interface DocumentMetadata {
  propertyName?: string | null
  reportingPeriod?: ReportingPeriod | null
}

export interface DocumentSubmissionRequest {
  documentType: DocumentType
  text: string
  metadata?: DocumentMetadata | null
}

export interface Finding {
  id: number
  code: string
  severity: FindingSeverity
  start: number
  end: number
  excerpt: string
  message: string
  suggestions: string[]
  resolution: FindingResolution
  resolvedAt: string | null
  resolvedBy: string | null
  appliedSuggestion: string | null
}

export interface SeverityCounts {
  error: number
  warning: number
  info: number
}

export interface DocumentReview {
  id: string
  documentType: DocumentType
  status: ReviewStatus
  submittedAt: string
  completedAt: string | null
  findings: Finding[]
  severityCounts: SeverityCounts
}

export interface PageResponse<T> {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}

export interface ProblemFieldError {
  field: string
  message: string
}

export interface ProblemDetails {
  status?: number
  code?: string
  title?: string
  detail?: string
  errors?: ProblemFieldError[]
}

export const DOCUMENT_TYPE_LABELS: Record<DocumentType, string> = {
  LEASE_AMENDMENT: 'Lease amendment',
  EXPENSE_REPORT: 'Expense report',
  RESIDENT_NOTICE: 'Resident notice',
}

export const SEVERITY_LABELS: Record<FindingSeverity, string> = {
  ERROR: 'Error',
  WARNING: 'Warning',
  INFO: 'Info',
}

export const RULE_META: Record<string, { label: string; description: string }> = {
  AMOUNT_WORDS_MISMATCH: {
    label: 'Amount in words mismatch',
    description: 'The numeric amount and the amount written beside it disagree.',
  },
  INVALID_TAX_ID: {
    label: 'Invalid tax ID',
    description: 'A CPF or CNPJ fails its check-digit validation.',
  },
  MISSING_REQUIRED_FIELD: {
    label: 'Missing required field',
    description: 'A HEADER field required for this document type is missing or blank.',
  },
  INVALID_DATE: {
    label: 'Invalid or out-of-period date',
    description: 'A date is impossible or falls outside the declared reporting period.',
  },
  CITATION_NOT_FOUND: {
    label: 'Citation not found',
    description: 'The cited Northwind House Rules clause does not exist in the catalog.',
  },
  CITATION_REPEALED: {
    label: 'Repealed citation',
    description: 'The cited clause is repealed; the catalog may name its replacement.',
  },
  CITATION_INCOMPLETE: {
    label: 'Incomplete citation',
    description: 'A citation is missing part of its article, paragraph, or item path.',
  },
  HEADER_INCONSISTENCY: {
    label: 'HEADER inconsistency',
    description: 'HEADER values disagree with SIGNATURES or the submitted metadata.',
  },
}

export function ruleLabel(code: string): string {
  return RULE_META[code]?.label ?? code.replaceAll('_', ' ').toLowerCase()
}
