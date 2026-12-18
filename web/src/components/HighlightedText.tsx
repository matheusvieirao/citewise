import { Fragment, useMemo, type ReactNode } from 'react'
import { buildHighlightModel, type HighlightInput, type ZeroWidthMarker } from '../lib/highlight'
import type { Finding } from '../types'

interface HighlightedTextProps {
  text: string
  findings: Finding[]
  selectedFindingId?: number | null
}

function toInput(finding: Finding): HighlightInput {
  return {
    id: finding.id,
    code: finding.code,
    severity: finding.severity,
    start: finding.start,
    end: finding.end,
  }
}

function zeroMarkerTitle(marker: ZeroWidthMarker): string {
  const codes = marker.codes.join(', ')
  return `Zero-width finding at offset ${marker.offset}: ${codes}`
}

export function HighlightedText({ text, findings, selectedFindingId = null }: HighlightedTextProps) {
  const model = useMemo(
    () => buildHighlightModel(text, findings.map(toInput)),
    [text, findings],
  )

  const markersByOffset = useMemo(() => {
    const grouped = new Map<number, ZeroWidthMarker[]>()
    for (const marker of model.zeroWidthMarkers) {
      const existing = grouped.get(marker.offset)
      if (existing) existing.push(marker)
      else grouped.set(marker.offset, [marker])
    }
    return grouped
  }, [model.zeroWidthMarkers])

  const renderMarkers = (offset: number): ReactNode =>
    markersByOffset.get(offset)?.map((marker) => (
      <mark
        key={`zero-${offset}-${marker.findingIds.join('-')}`}
        className={`zero-highlight severity-${marker.severity.toLowerCase()}${marker.overlap ? ' has-overlap' : ''}`}
        data-testid="zero-width-marker"
        data-finding-ids={marker.findingIds.join(' ')}
        data-codes={marker.codes.join(' ')}
        title={zeroMarkerTitle(marker)}
        aria-label={zeroMarkerTitle(marker)}
      >
        !
      </mark>
    ))

  if (model.segments.length === 0) {
    return (
      <pre className="highlight-surface" aria-label="Highlighted document" data-testid="highlighted-document">
        {renderMarkers(0)}
      </pre>
    )
  }

  return (
    <pre className="highlight-surface" aria-label="Highlighted document" data-testid="highlighted-document">
      {model.segments.map((segment) => {
        const selected = selectedFindingId !== null && segment.findingIds.includes(selectedFindingId)
        return (
          <Fragment key={`segment-${segment.start}-${segment.end}`}>
            {renderMarkers(segment.start)}
            {segment.findingIds.length === 0 || segment.severity === null ? (
              <Fragment>{segment.text}</Fragment>
            ) : (
              <mark
                className={`highlight-segment severity-${segment.severity.toLowerCase()}${segment.overlap ? ' has-overlap' : ''}${selected ? ' is-selected' : ''}`}
                data-testid="highlight-segment"
                data-finding-ids={segment.findingIds.join(' ')}
                data-codes={segment.codes.join(' ')}
                title={`${segment.severity}: ${segment.codes.join(', ')}`}
              >
                {segment.text}
              </mark>
            )}
          </Fragment>
        )
      })}
      {renderMarkers(text.length)}
    </pre>
  )
}
