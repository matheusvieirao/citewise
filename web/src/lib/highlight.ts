import type { FindingSeverity } from '../types'

export interface HighlightInput {
  id: number
  code: string
  severity: FindingSeverity
  start: number
  end: number
}

export interface HighlightSegment {
  start: number
  end: number
  text: string
  findingIds: number[]
  codes: string[]
  severity: FindingSeverity | null
  overlap: boolean
}

export interface ZeroWidthMarker {
  offset: number
  findingIds: number[]
  codes: string[]
  severity: FindingSeverity
  overlap: boolean
}

export interface HighlightModel {
  segments: HighlightSegment[]
  zeroWidthMarkers: ZeroWidthMarker[]
}

const SEVERITY_WEIGHT: Record<FindingSeverity, number> = { ERROR: 3, WARNING: 2, INFO: 1 }

function stronger(left: FindingSeverity | null, right: FindingSeverity): FindingSeverity {
  return left === null || SEVERITY_WEIGHT[right] > SEVERITY_WEIGHT[left] ? right : left
}

function unique<T>(values: T[]): T[] {
  return [...new Set(values)]
}

function clamp(value: number, low: number, high: number): number {
  return Math.max(low, Math.min(high, value))
}

/**
 * Splits the text at every finding boundary. Each non-empty piece knows all
 * findings covering it, so overlapping ranges become one combined mark rather
 * than invalid nested DOM. Zero-length findings (e.g. missing HEADER fields)
 * become markers at the boundary where they apply.
 */
export function buildHighlightModel(text: string, findings: HighlightInput[]): HighlightModel {
  const zeroWidthByOffset = new Map<number, HighlightInput[]>()
  const spans: HighlightInput[] = []

  for (const finding of findings) {
    const start = clamp(finding.start, 0, text.length)
    const end = clamp(finding.end, 0, text.length)
    if (end === start) {
      const list = zeroWidthByOffset.get(start)
      if (list) list.push(finding)
      else zeroWidthByOffset.set(start, [finding])
    } else if (end > start) {
      spans.push({ ...finding, start, end })
    }
  }

  const boundaries = new Set<number>([0, text.length])
  for (const span of spans) {
    boundaries.add(span.start)
    boundaries.add(span.end)
  }
  for (const offset of zeroWidthByOffset.keys()) boundaries.add(offset)
  const sortedBoundaries = [...boundaries].sort((left, right) => left - right)

  const segments: HighlightSegment[] = []
  for (let index = 0; index < sortedBoundaries.length - 1; index += 1) {
    const start = sortedBoundaries[index]
    const end = sortedBoundaries[index + 1]
    if (end <= start) continue
    const active = spans.filter((span) => span.start <= start && span.end >= end)
    const findingIds = active.map((finding) => finding.id)
    const severity = active.reduce<FindingSeverity | null>(
      (current, finding) => stronger(current, finding.severity),
      null,
    )
    segments.push({
      start,
      end,
      text: text.slice(start, end),
      findingIds,
      codes: unique(active.map((finding) => finding.code)),
      severity,
      overlap: active.length > 1,
    })
  }

  const zeroWidthMarkers = [...zeroWidthByOffset.entries()]
    .map(([offset, group]) => ({
      offset,
      findingIds: group.map((finding) => finding.id),
      codes: unique(group.map((finding) => finding.code)),
      severity: group.reduce<FindingSeverity>(
        (current, finding) => stronger(current, finding.severity) ?? finding.severity,
        group[0].severity,
      ),
      overlap: group.length > 1,
    }))
    .sort((left, right) => left.offset - right.offset)

  return { segments, zeroWidthMarkers }
}
