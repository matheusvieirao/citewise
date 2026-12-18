import { Link, NavLink, Route, Routes } from 'react-router-dom'
import { displayName, useAuth } from './auth/AuthContext'
import { CallbackPage } from './pages/CallbackPage'
import { HistoryPage } from './pages/HistoryPage'
import { ReviewPage } from './pages/ReviewPage'

export function App() {
  const { user, isLoading, login, logout } = useAuth()

  return (
    <div className="app-shell">
      <header className="topbar">
        <Link to="/" className="brand" aria-label="Citewise home">
          <span className="brand-mark" aria-hidden="true">
            C
          </span>
          <span className="brand-copy">
            <span className="brand-name">Citewise</span>
            <span className="brand-tagline">document review, traceable by design</span>
          </span>
        </Link>
        <nav className="topnav" aria-label="Primary">
          {user ? (
            <>
              <NavLink to="/" end>
                Review
              </NavLink>
              <NavLink to="/history">History</NavLink>
            </>
          ) : null}
        </nav>
        <div className="session-area">
          {isLoading ? (
            <span role="status" className="session-loading">
              Checking session…
            </span>
          ) : user ? (
            <>
              <span className="session-user">{displayName(user)}</span>
              <button type="button" className="button ghost small" onClick={() => void logout()}>
                Sign out
              </button>
            </>
          ) : (
            <button type="button" className="button primary small" onClick={() => void login()}>
              Sign in
            </button>
          )}
        </div>
      </header>

      <main className="content">
        {isLoading ? (
          <div className="panel empty-panel" role="status">
            Loading your Citewise session…
          </div>
        ) : (
          <Routes>
            <Route path="/" element={<ReviewPage />} />
            <Route path="/history" element={<HistoryPage />} />
            <Route path="/callback" element={<CallbackPage />} />
            <Route path="*" element={<NotFound />} />
          </Routes>
        )}
      </main>

      <footer className="site-footer">
        <span>Citewise · deterministic document review</span>
        <span>All documents, people, and identifiers are fictional.</span>
      </footer>
    </div>
  )
}

function NotFound() {
  return (
    <section className="panel empty-panel">
      <p className="eyebrow">404</p>
      <h1>That page is not part of this workspace.</h1>
      <Link to="/" className="button primary">
        Back to the review workspace
      </Link>
    </section>
  )
}
