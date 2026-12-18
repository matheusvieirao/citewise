import { describe, expect, it } from 'vitest'
import { makeFinding } from '../test/fixtures'
import {
  applySuggestionToText,
  canApplySuggestion,
  groupFindings,
  highestSeverity,
  resolutionCounts,
} from './findings'

describe('finding helpers', () => {
  it('groups similar findings by rule code while preserving first-seen order', () => {
    const findings = [
      makeFinding({ id: 1, code: 'INVALID_DATE', severity: 'WARNING' }),
      makeFinding({ id: 2, code: 'INVALID_TAX_ID', severity: 'ERROR' }),
      makeFinding({ id: 3, code: 'INVALID_DATE', severity: 'WARNING' }),
    ]

    const groups = groupFindings(findings)

    expect(groups.map((group) => [group.code, group.findings.length])).toEqual([
      ['INVALID_DATE', 2],
      ['INVALID_TAX_ID', 1],
    ])
    expect(groups[0].severity).toBe('WARNING')
    expect(groups[0].findings.map((finding) => finding.id)).toEqual([1, 3])
    expect(highestSeverity(findings)).toBe('ERROR')
  })

  it('counts open, applied, and ignored decisions', () => {
    const findings = [
      makeFinding({ id: 1 }),
      makeFinding({ id: 2, resolution: 'APPLIED', appliedSuggestion: 'x' }),
      makeFinding({ id: 3, resolution: 'IGNORED' }),
      makeFinding({ id: 4, resolution: 'IGNORED' }),
    ]
    expect(resolutionCounts(findings)).toEqual({ open: 1, ignored: 2, applied: 1 })
  })

  it('only offers literal apply for a citation suggestion on an open finding', () => {
    expect(canApplySuggestion(makeFinding())).toBe(true)
    expect(canApplySuggestion(makeFinding({ code: 'INVALID_DATE', suggestions: ['guidance'] }))).toBe(false)
    expect(canApplySuggestion(makeFinding({ resolution: 'IGNORED' }))).toBe(false)
    expect(canApplySuggestion(makeFinding({ suggestions: [] }))).toBe(false)
  })

  it('replaces exactly the finding span with the chosen suggestion', () => {
    const text = 'ABCDEFGHIJ'
    const finding = makeFinding({ start: 2, end: 5 })
    expect(applySuggestionToText(text, finding, 'XYZ')).toBe('ABXYZFGHIJ')
  })
})
