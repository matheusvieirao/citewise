import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router-dom'
import { describe, expect, it, vi } from 'vitest'
import { AuthContext } from '../auth/AuthContext'
import { authValue, jsonResponse, makeFinding, makeReview, problem } from '../test/fixtures'
import { HistoryPage } from './HistoryPage'

function renderHistory(auth = authValue()) {
  return render(
    <MemoryRouter>
      <AuthContext.Provider value={auth}>
        <HistoryPage />
      </AuthContext.Provider>
    </MemoryRouter>,
  )
}

describe('HistoryPage', () => {
  it('renders one page, shows finding decisions, and requests the next page', async () => {
    const first = makeReview({
      id: '11111111-1111-4111-8111-111111111111',
      findings: [
        makeFinding({
          id: 1,
          severity: 'ERROR',
          resolution: 'APPLIED',
          appliedSuggestion: 'NHR Art. 12, §3, item II',
        }),
        makeFinding({ id: 2, code: 'INVALID_DATE', resolution: 'IGNORED' }),
      ],
    })
    const second = makeReview({
      id: '22222222-2222-4222-8222-222222222222',
      submittedAt: '2026-03-13T10:15:30Z',
    })
    const fetchMock = vi.fn(async (input: string | URL | Request, _init?: RequestInit) => {
      const url = String(input)
      if (url === '/api/v1/documents?page=0&size=5') {
        return jsonResponse({ items: [first], page: 0, size: 5, totalElements: 2, totalPages: 2 })
      }
      if (url === '/api/v1/documents?page=1&size=5') {
        return jsonResponse({ items: [second], page: 1, size: 5, totalElements: 2, totalPages: 2 })
      }
      throw new Error(`Unexpected request: ${url}`)
    })
    vi.stubGlobal('fetch', fetchMock)
    const user = userEvent.setup()
    renderHistory()

    const firstCard = await screen.findByTestId(`history-review-${first.id}`)
    expect(within(firstCard).getByText('1 error')).toBeInTheDocument()
    expect(within(firstCard).getByText('1 warning')).toBeInTheDocument()
    expect(within(firstCard).getByText('0 open · 1 applied · 1 ignored')).toBeInTheDocument()
    expect(within(firstCard).getByText('Applied suggestion: NHR Art. 12, §3, item II')).toBeInTheDocument()
    expect(screen.getByText('Page 1 of 2')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled()

    await user.click(screen.getByRole('button', { name: 'Next page' }))

    await screen.findByTestId(`history-review-${second.id}`)
    expect(screen.getByText('Page 2 of 2')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Next page' })).toBeDisabled()
    expect(new Headers(fetchMock.mock.calls[1]?.[1]?.headers).get('Authorization')).toBe('Bearer test-access-token')
    await waitFor(() => expect(fetchMock).toHaveBeenCalledTimes(2))
  })

  it('shows the 403 problem from a history request', async () => {
    const fetchMock = vi.fn(async () => problem(403, 'ACCESS_DENIED', 'wrong role'))
    vi.stubGlobal('fetch', fetchMock)
    renderHistory()

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Your account does not have permission for this action.',
    )
    expect(screen.queryByRole('heading', { name: 'The saved review trail.' })).toBeInTheDocument()
  })
})
