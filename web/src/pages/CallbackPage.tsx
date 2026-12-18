import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'

export function CallbackPage() {
  const { completeLogin } = useAuth()
  const navigate = useNavigate()
  const [failed, setFailed] = useState(false)
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    completeLogin()
      .then(() => navigate('/', { replace: true }))
      .catch(() => setFailed(true))
  }, [completeLogin, navigate])

  return (
    <section className="panel auth-callback" aria-live="polite">
      {failed ? (
        <>
          <p className="eyebrow">Sign-in callback</p>
          <h1>We could not complete sign-in.</h1>
          <p className="muted">The login response was incomplete or expired. Return to the workspace and try again.</p>
          <Link to="/" className="button primary">
            Back to the workspace
          </Link>
        </>
      ) : (
        <>
          <span className="loading-mark" aria-hidden="true">
            ◌
          </span>
          <p role="status">Completing sign-in with Keycloak…</p>
        </>
      )}
    </section>
  )
}
