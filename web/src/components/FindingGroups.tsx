import { canApplySuggestion, groupFindings, resolutionLabel } from '../lib/findings'
import { RULE_META, SEVERITY_LABELS, type Finding } from '../types'

interface FindingGroupsProps {
  findings: Finding[]
  stale: boolean
  decidingFindingId: number | null
  selectedFindingId: number | null
  onSelectFinding: (findingId: number) => void
  onIgnore: (finding: Finding) => void
  onApply: (finding: Finding, suggestionIndex: number) => void
}

function FindingItem({
  finding,
  stale,
  decidingFindingId,
  selected,
  onSelectFinding,
  onIgnore,
  onApply,
}: {
  finding: Finding
  stale: boolean
  decidingFindingId: number | null
  selected: boolean
  onSelectFinding: (findingId: number) => void
  onIgnore: (finding: Finding) => void
  onApply: (finding: Finding, suggestionIndex: number) => void
}) {
  const decisionPending = decidingFindingId !== null
  const actionsLocked = stale || decisionPending
  return (
    <li
      className={`finding-item resolution-${finding.resolution.toLowerCase()}${selected ? ' is-selected' : ''}`}
      data-testid={`finding-${finding.id}`}
    >
      <div className="finding-meta">
        <span className="offset-tag">
          offset {finding.start}–{finding.end}
        </span>
        <span className={`severity-chip severity-${finding.severity.toLowerCase()}`}>
          {SEVERITY_LABELS[finding.severity]}
        </span>
        <span className={`resolution-chip resolution-${finding.resolution.toLowerCase()}`}>
          {resolutionLabel(finding.resolution)}
        </span>
        <button
          type="button"
          className="button-link locate-button"
          onClick={() => onSelectFinding(finding.id)}
          aria-label={`Locate finding ${finding.id} in the highlighted text`}
        >
          Locate
        </button>
      </div>
      <p className="finding-message">{finding.message}</p>
      {finding.excerpt ? (
        <blockquote className="finding-excerpt">“{finding.excerpt}”</blockquote>
      ) : (
        <p className="finding-empty-span">This finding points to an empty span (insertion point) at offset {finding.start}.</p>
      )}

      {finding.suggestions.length > 0 ? (
        <div className="suggestion-block">
          <p className="suggestion-title">Suggestions</p>
          <ul className="suggestion-list">
            {finding.suggestions.map((suggestion, suggestionIndex) => (
              <li key={`${finding.id}-${suggestionIndex}`} className="suggestion-row">
                <span className="suggestion-text">{suggestion}</span>
                {canApplySuggestion(finding) ? (
                  <button
                    type="button"
                    className="button subtle"
                    aria-label={`Apply suggestion ${suggestionIndex + 1} to finding ${finding.id}: ${suggestion}`}
                    onClick={() => onApply(finding, suggestionIndex)}
                    disabled={actionsLocked}
                  >
                    Apply suggestion
                  </button>
                ) : null}
              </li>
            ))}
          </ul>
          {finding.resolution === 'OPEN' && !canApplySuggestion(finding) ? (
            <p className="field-help">
              This suggestion is advisory. Edit the draft manually; only citation suggestions can be applied here.
            </p>
          ) : null}
          {finding.resolution === 'APPLIED' && finding.appliedSuggestion ? (
            <p className="applied-suggestion">Applied suggestion: {finding.appliedSuggestion}</p>
          ) : null}
        </div>
      ) : null}

      {finding.resolution === 'OPEN' ? (
        <div className="finding-actions">
          <button
            type="button"
            className="button subtle danger-outline"
            aria-label={`Ignore finding ${finding.id}`}
            onClick={() => onIgnore(finding)}
            disabled={actionsLocked}
          >
            Ignore finding
          </button>
        </div>
      ) : (
        <p className="resolution-note">
          {finding.resolution === 'IGNORED'
            ? 'Recorded as ignored. This decision is stored with the review.'
            : 'Recorded as applied with the suggestion shown above.'}
        </p>
      )}
    </li>
  )
}

export function FindingGroups({
  findings,
  stale,
  decidingFindingId,
  selectedFindingId,
  onSelectFinding,
  onIgnore,
  onApply,
}: FindingGroupsProps) {
  const groups = groupFindings(findings)
  if (findings.length === 0) {
    return (
      <section className="panel findings-panel" aria-labelledby="findings-heading">
        <div className="section-heading">
          <div>
            <p className="eyebrow">Results</p>
            <h2 id="findings-heading">No findings</h2>
          </div>
        </div>
        <p className="muted">The deterministic rules found nothing in the reviewed text.</p>
      </section>
    )
  }

  return (
    <section className="panel findings-panel" aria-labelledby="findings-heading">
      <div className="section-heading">
        <div>
          <p className="eyebrow">Results</p>
          <h2 id="findings-heading">Grouped findings</h2>
        </div>
        <span className="pill">{findings.length} {findings.length === 1 ? 'finding' : 'findings'}</span>
      </div>
      <p className="muted">
        Similar findings are grouped by rule code. Choose a suggestion or record a decision; every change is stored with
        this review.
      </p>
      <div className="finding-groups">
        {groups.map((group) => (
          <article
            key={group.code}
            className={`finding-group severity-${group.severity.toLowerCase()}`}
            aria-labelledby={`group-${group.code}`}
            data-testid={`finding-group-${group.code}`}
          >
            <header className="finding-group-head">
              <div className="finding-group-title">
                <p className="eyebrow">Rule group</p>
                <h3 id={`group-${group.code}`}>{group.label}</h3>
                <code>{group.code}</code>
              </div>
              <div className="group-meta">
                <span className={`severity-chip severity-${group.severity.toLowerCase()}`}>
                  {SEVERITY_LABELS[group.severity]}
                </span>
                <span className="count-badge">
                  {group.findings.length} {group.findings.length === 1 ? 'occurrence' : 'occurrences'}
                </span>
              </div>
            </header>
            <p className="group-description">
              {RULE_META[group.code]?.description ?? 'Deterministic finding from the Northwind House Rules.'}
            </p>
            <ol className="finding-list">
              {group.findings.map((finding) => (
                <FindingItem
                  key={finding.id}
                  finding={finding}
                  stale={stale}
                  decidingFindingId={decidingFindingId}
                  selected={selectedFindingId === finding.id}
                  onSelectFinding={onSelectFinding}
                  onIgnore={onIgnore}
                  onApply={onApply}
                />
              ))}
            </ol>
          </article>
        ))}
      </div>
    </section>
  )
}
