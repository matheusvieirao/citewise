import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { ErrorAlert, type UiError } from '../components/Feedback'
import { errorMessage, errorStatus, listDocuments } from '../lib/api'
import { resolutionCounts, resolutionLabel } from '../lib/findings'
import {
  DOCUMENT_TYPE_LABELS,
  SEVERITY_LABELS,
  type DocumentReview,
  type PageResponse,
} from '../types'

const PAGE_SIZE = 5

function toUiError(error: unknown): UiError {
  return { message: errorMessage(error), status: errorStatus(error) }
}

export function HistoryPage() {
  const { user, login } = useAuth()
  if (!user) {
    return (
      <section className="landing history-landing">
        <div className="landing-copy">
          <p className="eyebrow">Review history</p>
          <h1>Your saved review trail.</h1>
          <p className="lede">Sign in with Keycloak to browse persisted reviews, their findings, and recorded decisions.</p>
          <button type="button" className="button primary" onClick={() => void login()}>
            Sign in with Keycloak
          </button>
        </div>
      </section>
    )
  }
  return <HistoryWorkspace token={user.access_token} login={login} />
}

function HistoryWorkspace({ token, login }: { token: string; login: () => Promise<void> }) {
  const [page, setPage] = useState(0)
  const [data, setData] = useState<PageResponse<DocumentReview> | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<UiError | null>(null)

  const load = useCallback(
    async (requestedPage: number) => {
      setLoading(true)
      setError(null)
      try {
        setData(await listDocuments(token, requestedPage, PAGE_SIZE))
      } catch (caught) {
        setError(toUiError(caught))
      } finally {
        setLoading(false)
      }
    },
    [token],
  )

  useEffect(() => {
    void load(page)
  }, [load, page])

  return (
    <div className="history-page">
      <header className="page-intro">
        <p className="eyebrow">Review history</p>
        <h1>The saved review trail.</h1>
        <p className="lede">
          Newest submissions first. Each review keeps its findings and decisions; source text is not retained for WEB
          documents.
        </p>
        <Link to="/" className="text-link">
          ← Start a new review
        </Link>
      </header>

      <ErrorAlert error={error} onSignInAgain={() => void login()} />

      {data ? (
        <div className="history-toolbar">
          <span>
            {data.totalElements} {data.totalElements === 1 ? 'review' : 'reviews'}
          </span>
          {loading ? <span role="status">Refreshing…</span> : null}
        </div>
      ) : null}

      {loading && !data ? (
        <div className="panel empty-panel" role="status">
          Loading review history…
        </div>
      ) : null}

      {data && data.items.length === 0 ? (
        <div className="panel empty-panel">
          <p className="eyebrow">No reviews yet</p>
          <h2>Your first saved review will appear here.</h2>
          <p className="muted">Paste a fictional Northwind document in the review workspace to begin.</p>
          <Link to="/" className="button primary">
            Open the review workspace
          </Link>
        </div>
      ) : null}

      {data && data.items.length > 0 ? (
        <div className="history-list">
          {data.items.map((review) => (
            <HistoryCard key={review.id} review={review} />
          ))}
        </div>
      ) : null}

      {data ? (
        <nav className="pagination" aria-label="History pagination">
          <button
            type="button"
            className="button secondary"
            onClick={() => setPage((current) => Math.max(0, current - 1))}
            disabled={loading || data.page <= 0}
          >
            Previous page
          </button>
          <span className="pagination-status">
            {data.totalPages === 0 ? 'Page 0 of 0' : `Page ${data.page + 1} of ${data.totalPages}`}
          </span>
          <button
            type="button"
            className="button secondary"
            onClick={() => setPage((current) => current + 1)}
            disabled={loading || data.page + 1 >= data.totalPages}
          >
            Next page
          </button>
        </nav>
      ) : null}
    </div>
  )
}

function HistoryCard({ review }: { review: DocumentReview }) {
  const counts = resolutionCounts(review.findings)
  const submitted = new Date(review.submittedAt).toLocaleString()
  return (
    <article className="panel history-card" data-testid={`history-review-${review.id}`}>
      <header className="history-card-head">
        <div>
          <p className="eyebrow">
            {DOCUMENT_TYPE_LABELS[review.documentType]} · review {review.id.slice(0, 8)}
          </p>
          <h2>{submitted}</h2>
        </div>
        <span className={`status-chip status-${review.status.toLowerCase()}`}>{review.status}</span>
      </header>

      <div className="history-summary-row">
        <span className="severity-chip severity-error">
          {review.severityCounts.error} {review.severityCounts.error === 1 ? 'error' : 'errors'}
        </span>
        <span className="severity-chip severity-warning">
          {review.severityCounts.warning} {review.severityCounts.warning === 1 ? 'warning' : 'warnings'}
        </span>
        <span className="severity-chip severity-info">{review.severityCounts.info} info</span>
        <span className="history-decisions">
          {counts.open} open · {counts.applied} applied · {counts.ignored} ignored
        </span>
      </div>

      {review.findings.length === 0 ? (
        <p className="muted">No findings were reported for this review.</p>
      ) : (
        <details className="history-findings">
          <summary>
            Findings ({review.findings.length}) <span className="summary-hint">— expanded details are read-only</span>
          </summary>
          <ul className="history-finding-list">
            {review.findings.map((finding) => (
              <li key={finding.id} className="history-finding">
                <div className="history-finding-head">
                  <code>{finding.code}</code>
                  <span className={`severity-chip severity-${finding.severity.toLowerCase()}`}>
                    {SEVERITY_LABELS[finding.severity]}
                  </span>
                  <span className={`resolution-chip resolution-${finding.resolution.toLowerCase()}`}>
                    {resolutionLabel(finding.resolution)}
                  </span>
                  <span className="offset-tag">
                    offset {finding.start}–{finding.end}
                  </span>
                </div>
                <p>{finding.message}</p>
                {finding.excerpt ? <blockquote className="finding-excerpt">“{finding.excerpt}”</blockquote> : null}
                {finding.appliedSuggestion ? (
                  <p className="applied-suggestion">Applied suggestion: {finding.appliedSuggestion}</p>
                ) : null}
              </li>
            ))}
          </ul>
        </details>
      )}
    </article>
  )
}
