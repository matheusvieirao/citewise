import { useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ErrorAlert, type UiError } from '../components/Feedback'
import { FindingGroups } from '../components/FindingGroups'
import { HighlightedText } from '../components/HighlightedText'
import { applySuggestion, errorMessage, errorStatus, ignoreFinding, submitDocument } from '../lib/api'
import { EXAMPLE_REQUEST } from '../lib/example'
import { applySuggestionToText, resolutionCounts } from '../lib/findings'
import {
  DOCUMENT_TYPE_LABELS,
  SEVERITY_LABELS,
  type DocumentReview,
  type DocumentSubmissionRequest,
  type DocumentType,
  type Finding,
} from '../types'

function toUiError(error: unknown): UiError {
  return { message: errorMessage(error), status: errorStatus(error) }
}

export function ReviewPage() {
  const { user, login } = useAuth()
  if (!user) return <SignedOutLanding login={login} />
  return <ReviewWorkspace token={user.access_token} login={login} />
}

function SignedOutLanding({ login }: { login: () => Promise<void> }) {
  return (
    <section className="landing">
      <div className="landing-copy">
        <p className="eyebrow">Citewise review workspace</p>
        <h1>Traceable review for the rules your documents cite.</h1>
        <p className="lede">
          Sign in with your Northwind Keycloak account, paste a plain-text resident notice, lease amendment, or expense
          report, and get deterministic findings with the exact character spans behind them.
        </p>
        <div className="landing-actions">
          <button type="button" className="button primary" onClick={() => void login()}>
            Sign in with Keycloak
          </button>
          <span className="field-help">OIDC Authorization Code + PKCE. Local demo accounts are in the README.</span>
        </div>
      </div>
      <div className="landing-cards" aria-label="What the workspace does">
        <article className="landing-card">
          <span className="card-number">01</span>
          <h2>See the evidence</h2>
          <p>Findings are grouped by rule code and marked against the original text using end-exclusive offsets.</p>
        </article>
        <article className="landing-card">
          <span className="card-number">02</span>
          <h2>Decide deliberately</h2>
          <p>Apply a citation suggestion to your draft, or ignore a finding. Both decisions are recorded with the review.</p>
        </article>
        <article className="landing-card">
          <span className="card-number">03</span>
          <h2>Keep the trail</h2>
          <p>Every WEB review is saved with metadata, findings, and a source hash. The source text stays in your tab.</p>
        </article>
      </div>
    </section>
  )
}

function ReviewWorkspace({
  token,
  login,
}: {
  token: string
  login: () => Promise<void>
}) {
  const [documentType, setDocumentType] = useState<DocumentType>('RESIDENT_NOTICE')
  const [text, setText] = useState('')
  const [propertyName, setPropertyName] = useState('')
  const [periodStart, setPeriodStart] = useState('')
  const [periodEnd, setPeriodEnd] = useState('')
  const [review, setReview] = useState<DocumentReview | null>(null)
  const [reviewedText, setReviewedText] = useState<string | null>(null)
  const [selectedFindingId, setSelectedFindingId] = useState<number | null>(null)
  const [busy, setBusy] = useState(false)
  const [decidingFindingId, setDecidingFindingId] = useState<number | null>(null)
  const [error, setError] = useState<UiError | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const stale = review !== null && reviewedText !== null && text !== reviewedText
  const counts = useMemo(() => (review ? resolutionCounts(review.findings) : null), [review])

  const handleLoadExample = () => {
    setDocumentType(EXAMPLE_REQUEST.documentType)
    setText(EXAMPLE_REQUEST.text)
    setPropertyName(EXAMPLE_REQUEST.metadata?.propertyName ?? '')
    setPeriodStart(EXAMPLE_REQUEST.metadata?.reportingPeriod?.start ?? '')
    setPeriodEnd(EXAMPLE_REQUEST.metadata?.reportingPeriod?.end ?? '')
    setReview(null)
    setReviewedText(null)
    setSelectedFindingId(null)
    setError(null)
    setNotice('Loaded the fictional Northwind example. Analyze it to see findings.')
  }

  const handleClear = () => {
    setDocumentType('RESIDENT_NOTICE')
    setText('')
    setPropertyName('')
    setPeriodStart('')
    setPeriodEnd('')
    setReview(null)
    setReviewedText(null)
    setSelectedFindingId(null)
    setError(null)
    setNotice(null)
  }

  const handleSubmit = async (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    if (!text.trim()) {
      setError({ message: 'Paste a document before analyzing.' })
      return
    }
    if ((periodStart && !periodEnd) || (!periodStart && periodEnd)) {
      setError({ message: 'Enter both dates of the reporting period, or leave both empty.' })
      return
    }

    const metadata: DocumentSubmissionRequest['metadata'] =
      propertyName.trim() || (periodStart && periodEnd)
        ? {
            propertyName: propertyName.trim() || null,
            reportingPeriod: periodStart && periodEnd ? { start: periodStart, end: periodEnd } : null,
          }
        : null
    const request: DocumentSubmissionRequest = { documentType, text, metadata }

    setBusy(true)
    setError(null)
    setNotice(null)
    setReview(null)
    setReviewedText(null)
    setSelectedFindingId(null)
    try {
      const result = await submitDocument(token, request)
      setReview(result)
      setReviewedText(text)
      setNotice(
        `Review completed with ${result.findings.length} ${result.findings.length === 1 ? 'finding' : 'findings'}.`,
      )
    } catch (caught) {
      setError(toUiError(caught))
    } finally {
      setBusy(false)
    }
  }

  const handleIgnore = async (finding: Finding) => {
    if (!review || stale || decidingFindingId !== null) return
    setDecidingFindingId(finding.id)
    setError(null)
    setNotice(null)
    try {
      const updated = await ignoreFinding(token, review.id, finding.id)
      setReview((current) =>
        current
          ? { ...current, findings: current.findings.map((row) => (row.id === updated.id ? updated : row)) }
          : current,
      )
      setNotice(`Finding ${finding.id} was recorded as ignored.`)
    } catch (caught) {
      setError(toUiError(caught))
    } finally {
      setDecidingFindingId(null)
    }
  }

  const handleApply = async (finding: Finding, suggestionIndex: number) => {
    if (!review || !reviewedText || stale || decidingFindingId !== null) return
    setDecidingFindingId(finding.id)
    setError(null)
    setNotice(null)
    try {
      const updated = await applySuggestion(token, review.id, finding.id, suggestionIndex)
      const suggestion = updated.appliedSuggestion ?? finding.suggestions[suggestionIndex]
      const nextText = applySuggestionToText(reviewedText, finding, suggestion)
      setText(nextText)
      setReview(null)
      setReviewedText(null)
      setSelectedFindingId(null)
      setNotice(
        `Suggestion applied to the draft; finding ${finding.id} was recorded as applied. Analyze the updated text to verify it.`,
      )
    } catch (caught) {
      setError(toUiError(caught))
    } finally {
      setDecidingFindingId(null)
    }
  }

  return (
    <div className="review-page">
      <header className="page-intro">
        <p className="eyebrow">Review workspace</p>
        <h1>Turn document text into decisions.</h1>
        <p className="lede">
          Paste a plain-text Northwind document. Citewise runs the deterministic rules, highlights each finding by its
          character offsets, and keeps your decisions with the review.
        </p>
      </header>

      <ErrorAlert error={error} onSignInAgain={() => void login()} />
      {notice ? (
        <div className="notice-banner" role="status">
          {notice}
        </div>
      ) : null}

      <div className="review-grid">
        <form className="panel editor-panel" onSubmit={handleSubmit} aria-label="Document input">
          <div className="section-heading">
            <div>
              <p className="eyebrow">01 / Draft</p>
              <h2>Paste the document</h2>
            </div>
            <span className="privacy-tag">Source stays in this tab</span>
          </div>

          <div className="field">
            <label htmlFor="document-type">Document type</label>
            <select
              id="document-type"
              value={documentType}
              onChange={(event) => setDocumentType(event.target.value as DocumentType)}
              disabled={busy}
            >
              {(Object.keys(DOCUMENT_TYPE_LABELS) as DocumentType[]).map((type) => (
                <option key={type} value={type}>
                  {DOCUMENT_TYPE_LABELS[type]}
                </option>
              ))}
            </select>
          </div>

          <div className="field">
            <label htmlFor="document-text">Document text</label>
            <textarea
              id="document-text"
              value={text}
              onChange={(event) => setText(event.target.value)}
              rows={18}
              spellCheck={false}
              placeholder={'Paste the document here…\n\nHEADER\nProperty: …\n…'}
              aria-describedby="document-help"
              disabled={busy}
            />
            <p id="document-help" className="field-help">
              Plain text with HEADER, BODY, and SIGNATURES sections. For this WEB review, Citewise stores the source hash,
              metadata, findings, and decisions — not the source text.
            </p>
          </div>

          <details className="metadata-box">
            <summary>Optional metadata</summary>
            <div className="metadata-grid">
              <div className="field">
                <label htmlFor="property-name">Property name</label>
                <input
                  id="property-name"
                  value={propertyName}
                  onChange={(event) => setPropertyName(event.target.value)}
                  disabled={busy}
                />
              </div>
              <div className="field">
                <label htmlFor="period-start">Reporting period start</label>
                <input
                  id="period-start"
                  type="date"
                  value={periodStart}
                  onChange={(event) => setPeriodStart(event.target.value)}
                  disabled={busy}
                />
              </div>
              <div className="field">
                <label htmlFor="period-end">Reporting period end</label>
                <input
                  id="period-end"
                  type="date"
                  value={periodEnd}
                  onChange={(event) => setPeriodEnd(event.target.value)}
                  disabled={busy}
                />
              </div>
            </div>
          </details>

          <div className="button-row">
            <button type="submit" className="button primary" disabled={busy || !text.trim()}>
              {busy ? 'Analyzing…' : 'Analyze document'}
            </button>
            <button type="button" className="button secondary" onClick={handleLoadExample} disabled={busy}>
              Load example
            </button>
            <button type="button" className="button ghost" onClick={handleClear} disabled={busy}>
              Clear
            </button>
          </div>
        </form>

        <section className="panel preview-panel" aria-labelledby="preview-heading">
          <div className="section-heading">
            <div>
              <p className="eyebrow">02 / Evidence</p>
              <h2 id="preview-heading">Highlighted text</h2>
            </div>
            <span className="pill">{review ? `review ${review.id.slice(0, 8)}` : 'No review yet'}</span>
          </div>

          {!review || reviewedText === null ? (
            <div className="preview-empty">
              <span className="empty-ornament" aria-hidden="true">
                ¶
              </span>
              <h3>Your evidence will appear here.</h3>
              <p className="muted">
                After analysis, the returned offsets light up the exact text beside them. Findings that overlap share a
                striped mark; missing-field findings show a small marker where the field belongs.
              </p>
            </div>
          ) : (
            <>
              <div className="review-facts" aria-label="Review summary">
                <div className="stat">
                  <span className="stat-label">Findings</span>
                  <span className="stat-value">{review.findings.length}</span>
                </div>
                <div className="stat">
                  <span className="stat-label">Errors</span>
                  <span className="stat-value">{review.severityCounts.error}</span>
                </div>
                <div className="stat">
                  <span className="stat-label">Warnings</span>
                  <span className="stat-value">{review.severityCounts.warning}</span>
                </div>
                <div className="stat">
                  <span className="stat-label">Info</span>
                  <span className="stat-value">{review.severityCounts.info}</span>
                </div>
              </div>
              {counts ? (
                <div className="resolution-strip" aria-label="Finding decisions">
                  <span className="resolution-chip resolution-open">{counts.open} open</span>
                  <span className="resolution-chip resolution-applied">{counts.applied} applied</span>
                  <span className="resolution-chip resolution-ignored">{counts.ignored} ignored</span>
                </div>
              ) : null}
              <div className="legend" aria-label="Highlight legend">
                <span><i className="legend-swatch severity-error" />Error</span>
                <span><i className="legend-swatch severity-warning" />Warning</span>
                <span><i className="legend-swatch severity-info" />Info</span>
                <span><i className="legend-swatch legend-overlap" />Overlap</span>
                <span><i className="legend-zero">!</i>Zero-length finding</span>
              </div>
              <HighlightedText text={reviewedText} findings={review.findings} selectedFindingId={selectedFindingId} />
              <p className="field-help">
                Offsets are applied to the reviewed snapshot. A zero-length finding (for example a missing field) is an
                insertion point, so it has no highlighted characters. This review is already saved — browse{' '}
                <Link to="/history">review history</Link>.
              </p>
            </>
          )}
        </section>
      </div>

      {stale ? (
        <div className="notice-banner warning" role="status">
          The draft changed since this review. Analyze again to refresh the highlights and actions.
        </div>
      ) : null}

      {review ? (
        <FindingGroups
          findings={review.findings}
          stale={stale}
          decidingFindingId={decidingFindingId}
          selectedFindingId={selectedFindingId}
          onSelectFinding={setSelectedFindingId}
          onIgnore={handleIgnore}
          onApply={handleApply}
        />
      ) : null}
    </div>
  )
}
