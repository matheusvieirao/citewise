import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { AuthContext } from '../auth/AuthContext'
import { authValue, jsonResponse, makeFinding, makeReview, problem } from '../test/fixtures'
import { ReviewPage } from './ReviewPage'

function renderPage(auth = authValue()) {
  return render(
    <MemoryRouter>
      <AuthContext.Provider value={auth}>
        <ReviewPage />
      </AuthContext.Provider>
    </MemoryRouter>,
  )
}

function textarea(): HTMLTextAreaElement {
  return screen.getByLabelText('Document text') as HTMLTextAreaElement
}

async function renderCompletedReview(fetchMock: ReturnType<typeof vi.fn>) {
  vi.stubGlobal('fetch', fetchMock)
  const user = userEvent.setup()
  renderPage()
  fireEvent.change(textarea(), { target: { value: 'ABCDEFGHIJ' } })
  await user.click(screen.getByRole('button', { name: 'Analyze document' }))
  await screen.findByRole('heading', { name: 'Grouped findings' })
  return user
}

describe('ReviewPage', () => {
  it('submits pasted text, shows grouped findings and highlighted offsets, then applies a citation suggestion to the draft', async () => {
    const finding = makeFinding({ id: 1, start: 2, end: 5, excerpt: 'CDE', severity: 'WARNING' })
    const review = makeReview({ findings: [finding] })
    const fetchMock = vi.fn(async (input: string | URL | Request, init?: RequestInit): Promise<Response> => {
      const url = String(input)
      if (url === '/api/v1/documents' && init?.method === 'POST') return jsonResponse(review, 201)
      if (url === `/api/v1/documents/${review.id}/findings/1/apply`) {
        return jsonResponse(
          makeFinding({
            ...finding,
            resolution: 'APPLIED',
            resolvedAt: '2026-03-14T10:15:31Z',
            resolvedBy: 'analyst-subject',
            appliedSuggestion: 'NHR Art. 12, §3, item II',
          }),
        )
      }
      throw new Error(`Unexpected request: ${url}`)
    })

    const user = await renderCompletedReview(fetchMock)

    expect(screen.getByTestId('finding-group-CITATION_INCOMPLETE')).toBeInTheDocument()
    expect(screen.getAllByTestId('highlight-segment').map((mark) => mark.textContent).join('')).toBe('CDE')
    expect(screen.getByText('The citation §3, item II is missing its article.')).toBeInTheDocument()
    expect(screen.getByText('NHR Art. 12, §3, item II')).toBeInTheDocument()

    const [postUrl, postInit] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
    expect(postUrl).toBe('/api/v1/documents')
    expect(new Headers(postInit.headers).get('Authorization')).toBe('Bearer test-access-token')
    expect(JSON.parse(postInit.body as string).text).toBe('ABCDEFGHIJ')

    await user.click(
      screen.getByRole('button', {
        name: /Apply suggestion 1 to finding 1: NHR Art\. 12, §3, item II/,
      }),
    )

    await waitFor(() =>
      expect(textarea()).toHaveValue('ABNHR Art. 12, §3, item IIFGHIJ'),
    )
    expect(screen.getByRole('status')).toHaveTextContent('Suggestion applied to the draft')
    expect(screen.queryByRole('heading', { name: 'Grouped findings' })).not.toBeInTheDocument()

    const [applyUrl, applyInit] = fetchMock.mock.calls[1] as unknown as [string, RequestInit]
    expect(applyUrl).toBe(`/api/v1/documents/${review.id}/findings/1/apply`)
    expect(JSON.parse(applyInit.body as string)).toEqual({ suggestionIndex: 0 })
  })

  it('records an ignored finding and removes its action buttons', async () => {
    const finding = makeFinding({ id: 1, start: 2, end: 5, excerpt: 'CDE' })
    const review = makeReview({ findings: [finding] })
    const fetchMock = vi.fn(async (input: string | URL | Request, init?: RequestInit): Promise<Response> => {
      const url = String(input)
      if (url === '/api/v1/documents' && init?.method === 'POST') return jsonResponse(review, 201)
      if (url === `/api/v1/documents/${review.id}/findings/1/ignore`) {
        return jsonResponse(
          makeFinding({
            ...finding,
            resolution: 'IGNORED',
            resolvedAt: '2026-03-14T10:15:31Z',
            resolvedBy: 'analyst-subject',
          }),
        )
      }
      throw new Error(`Unexpected request: ${url}`)
    })

    const user = await renderCompletedReview(fetchMock)
    await user.click(screen.getByRole('button', { name: 'Ignore finding 1' }))

    await waitFor(() => expect(screen.getByText(/Recorded as ignored/)).toBeInTheDocument())
    expect(screen.queryByRole('button', { name: 'Ignore finding 1' })).not.toBeInTheDocument()
    expect(
      screen.queryByRole('button', { name: /Apply suggestion 1 to finding 1/ }),
    ).not.toBeInTheDocument()
    expect(fetchMock.mock.calls[1][0]).toBe(`/api/v1/documents/${review.id}/findings/1/ignore`)
  })

  it('shows a 401 problem with a sign-in-again action', async () => {
    const login = vi.fn(async () => undefined)
    const fetchMock = vi.fn(async () => problem(401, 'UNAUTHENTICATED', 'missing bearer token'))
    vi.stubGlobal('fetch', fetchMock)
    const user = userEvent.setup()
    renderPage(authValue({ login }))

    fireEvent.change(textarea(), { target: { value: 'ABCDEFGHIJ' } })
    await user.click(screen.getByRole('button', { name: 'Analyze document' }))

    const alert = await screen.findByRole('alert')
    expect(alert).toHaveTextContent('Your session has expired or is missing. Sign in again.')
    await user.click(screen.getByRole('button', { name: 'Sign in again' }))
    expect(login).toHaveBeenCalledTimes(1)
    expect(screen.queryByRole('heading', { name: 'Grouped findings' })).not.toBeInTheDocument()
  })

  it('shows a 403 problem without pretending the review completed', async () => {
    const fetchMock = vi.fn(async () => problem(403, 'ACCESS_DENIED', 'wrong role'))
    vi.stubGlobal('fetch', fetchMock)
    const user = userEvent.setup()
    renderPage()

    fireEvent.change(textarea(), { target: { value: 'ABCDEFGHIJ' } })
    await user.click(screen.getByRole('button', { name: 'Analyze document' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Your account does not have permission for this action.',
    )
    expect(screen.queryByRole('heading', { name: 'Grouped findings' })).not.toBeInTheDocument()
    expect(screen.queryByTestId('highlighted-document')).not.toBeInTheDocument()
  })

  it('marks a review stale when the draft changes and disables finding actions until re-analysis', async () => {
    const review = makeReview()
    const fetchMock = vi.fn(async () => jsonResponse(review, 201))
    vi.stubGlobal('fetch', fetchMock)
    const user = userEvent.setup()
    renderPage()
    fireEvent.change(textarea(), { target: { value: 'ABCDEFGHIJ' } })
    await user.click(screen.getByRole('button', { name: 'Analyze document' }))
    await screen.findByRole('heading', { name: 'Grouped findings' })

    fireEvent.change(textarea(), { target: { value: 'ABCDEFGHIJK' } })

    expect(screen.getByText(/The draft changed since this review/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Ignore finding 1' })).toBeDisabled()
    expect(
      screen.getByRole('button', { name: /Apply suggestion 1 to finding 1/ }),
    ).toBeDisabled()
    expect(screen.getByTestId('highlighted-document')).toHaveTextContent('ABCDEFGHIJ')
  })
})
