import { ruleLabel, type Finding, type FindingResolution, type FindingSeverity } from '../types'

const SEVERITY_WEIGHT: Record<FindingSeverity, number> = { ERROR: 3, WARNING: 2, INFO: 1 }

const CITATION_REPLACEMENT_CODES = new Set([
  'CITATION_NOT_FOUND',
  'CITATION_REPEALED',
  'CITATION_INCOMPLETE',
])

export interface FindingGroup {
  code: string
  label: string
  severity: FindingSeverity
  findings: Finding[]
}

export interface ResolutionCounts {
  open: number
  ignored: number
  applied: number
}

export function highestSeverity(findings: Finding[]): FindingSeverity {
  return findings.reduce<FindingSeverity>(
    (highest, finding) =>
      SEVERITY_WEIGHT[finding.severity] > SEVERITY_WEIGHT[highest] ? finding.severity : highest,
    'INFO',
  )
}

/** Similar findings share a rule code; groups keep the first-review order. */
export function groupFindings(findings: Finding[]): FindingGroup[] {
  const groups = new Map<string, Finding[]>()
  for (const finding of findings) {
    const existing = groups.get(finding.code)
    if (existing) existing.push(finding)
    else groups.set(finding.code, [finding])
  }
  return [...groups.entries()].map(([code, grouped]) => ({
    code,
    label: ruleLabel(code),
    severity: highestSeverity(grouped),
    findings: grouped,
  }))
}

export function resolutionCounts(findings: Finding[]): ResolutionCounts {
  return findings.reduce<ResolutionCounts>(
    (counts, finding) => {
      if (finding.resolution === 'IGNORED') counts.ignored += 1
      else if (finding.resolution === 'APPLIED') counts.applied += 1
      else counts.open += 1
      return counts
    },
    { open: 0, ignored: 0, applied: 0 },
  )
}

export function resolutionLabel(resolution: FindingResolution): string {
  if (resolution === 'IGNORED') return 'Ignored'
  if (resolution === 'APPLIED') return 'Applied'
  return 'Open'
}

/**
 * Suggestions from citation rules are canonical replacement strings for the
 * finding's span. Other rule suggestions are advisory prose, so the UI does
 * not insert them into the document automatically.
 */
export function canApplySuggestion(finding: Finding): boolean {
  return (
    finding.resolution === 'OPEN' &&
    CITATION_REPLACEMENT_CODES.has(finding.code) &&
    finding.suggestions.length > 0
  )
}

export function applySuggestionToText(text: string, finding: Finding, suggestion: string): string {
  const start = Math.max(0, Math.min(text.length, finding.start))
  const end = Math.max(start, Math.min(text.length, finding.end))
  return `${text.slice(0, start)}${suggestion}${text.slice(end)}`
}
