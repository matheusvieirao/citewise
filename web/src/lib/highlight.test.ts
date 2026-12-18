import { describe, expect, it } from 'vitest'
import { buildHighlightModel } from './highlight'

const warning = { id: 1, code: 'A', severity: 'WARNING' as const, start: 1, end: 4 }
const error = { id: 2, code: 'B', severity: 'ERROR' as const, start: 3, end: 6 }

describe('buildHighlightModel', () => {
  it('splits text at every boundary, preserves every character, and marks overlapping spans together', () => {
    const model = buildHighlightModel('abcdefgh', [warning, error])

    expect(
      model.segments.map((segment) => ({
        text: segment.text,
        ids: segment.findingIds,
        severity: segment.severity,
        overlap: segment.overlap,
      })),
    ).toEqual([
      { text: 'a', ids: [], severity: null, overlap: false },
      { text: 'bc', ids: [1], severity: 'WARNING', overlap: false },
      { text: 'd', ids: [1, 2], severity: 'ERROR', overlap: true },
      { text: 'ef', ids: [2], severity: 'ERROR', overlap: false },
      { text: 'gh', ids: [], severity: null, overlap: false },
    ])
    expect(model.segments.map((segment) => segment.text).join('')).toBe('abcdefgh')
    expect(model.zeroWidthMarkers).toEqual([])
  })

  it('combines identical and nested spans and takes the highest severity for an overlap', () => {
    const model = buildHighlightModel('abcd', [
      { id: 10, code: 'OUTER', severity: 'ERROR', start: 0, end: 4 },
      { id: 11, code: 'INNER', severity: 'INFO', start: 1, end: 3 },
      { id: 12, code: 'INNER_AGAIN', severity: 'WARNING', start: 1, end: 3 },
    ])

    expect(model.segments.map((segment) => [segment.text, segment.findingIds, segment.severity])).toEqual([
      ['a', [10], 'ERROR'],
      ['bc', [10, 11, 12], 'ERROR'],
      ['d', [10], 'ERROR'],
    ])
    expect(model.segments[1].overlap).toBe(true)
    expect(model.segments[1].codes).toEqual(['OUTER', 'INNER', 'INNER_AGAIN'])
  })

  it('represents zero-length findings as boundary markers without consuming text', () => {
    const model = buildHighlightModel('abcd', [
      { id: 1, code: 'SPAN', severity: 'WARNING', start: 0, end: 4 },
      { id: 9, code: 'MISSING_REQUIRED_FIELD', severity: 'ERROR', start: 2, end: 2 },
    ])

    expect(model.segments.map((segment) => segment.text)).toEqual(['ab', 'cd'])
    expect(model.zeroWidthMarkers).toEqual([
      {
        offset: 2,
        findingIds: [9],
        codes: ['MISSING_REQUIRED_FIELD'],
        severity: 'ERROR',
        overlap: false,
      },
    ])
  })

  it('clamps out-of-range spans and ignores reversed spans', () => {
    const model = buildHighlightModel('abc', [
      { id: 1, code: 'TOO_BIG', severity: 'INFO', start: -5, end: 99 },
      { id: 2, code: 'REVERSED', severity: 'ERROR', start: 2, end: 1 },
    ])

    expect(model.segments).toHaveLength(1)
    expect(model.segments[0]).toMatchObject({ start: 0, end: 3, findingIds: [1], severity: 'INFO' })
  })
})
