export interface UiError {
  message: string
  status?: number
}

export function ErrorAlert({
  error,
  onSignInAgain,
}: {
  error: UiError | null
  onSignInAgain?: () => void
}) {
  if (!error) return null
  return (
    <div className="error-banner" role="alert">
      <span>{error.message}</span>
      {error.status === 401 && onSignInAgain ? (
        <button type="button" className="button-link" onClick={onSignInAgain}>
          Sign in again
        </button>
      ) : null}
    </div>
  )
}
