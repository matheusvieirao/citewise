import { describe, expect, it, vi } from 'vitest'
import { jsonResponse, makePage, makeReview, problem } from '../test/fixtures'
import { ApiError, applySuggestion, ignoreFinding, listDocuments, submitDocument } from './api'

describe('api client', () => {
  it('posts a document with the bearer token and parses the review', async () => {
    const review = makeReview()
    const fetchMock = vi.fn(async () => jsonResponse(review, 201))
    const response = await submitDocument(
      'token-1',
      { documentType: 'RESIDENT_NOTICE', text: 'hello' },
      fetchMock as unknown as typeof fetch,
    )

    expect(response).toEqual(review)
    const [url, init] = fetchMock.mock.calls[0] as unknown as [string, RequestInit]
    expect(url).toBe('/api/v1/documents')
    expect(init.method).toBe('POST')
    expect(new Headers(init.headers).get('Authorization')).toBe('Bearer token-1')
    expect(new Headers(init.headers).get('Content-Type')).toBe('application/json')
    expect(JSON.parse(init.body as string)).toEqual({ documentType: 'RESIDENT_NOTICE', text: 'hello' })
  })

  it('builds the paginated history URL and finding action URLs', async () => {
    const fetchMock = vi.fn(async () => jsonResponse(makePage([])))
    await listDocuments('token-1', 2, 5, fetchMock as unknown as typeof fetch)
    expect((fetchMock.mock.calls[0] as unknown as [string])[0]).toBe('/api/v1/documents?page=2&size=5')

    const finding = makeReview().findings[0]
    const actionFetch = vi.fn(async () => jsonResponse(finding))
    await ignoreFinding('token-1', 'doc-id', 42, actionFetch as unknown as typeof fetch)
    expect((actionFetch.mock.calls[0] as unknown as [string])[0]).toBe(
      '/api/v1/documents/doc-id/findings/42/ignore',
    )

    await applySuggestion('token-1', 'doc-id', 42, 1, actionFetch as unknown as typeof fetch)
    const [url, init] = actionFetch.mock.calls[1] as unknown as [string, RequestInit]
    expect(url).toBe('/api/v1/documents/doc-id/findings/42/apply')
    expect(JSON.parse(init.body as string)).toEqual({ suggestionIndex: 1 })
  })

  it('turns 401 and 403 problem responses into clear ApiErrors', async () => {
    const unauthorized = vi.fn(async () => problem(401, 'UNAUTHENTICATED', 'missing token'))
    await expect(submitDocument('bad', { documentType: 'RESIDENT_NOTICE', text: 'x' }, unauthorized as unknown as typeof fetch))
      .rejects.toMatchObject({
        name: 'ApiError',
        status: 401,
        message: 'Your session has expired or is missing. Sign in again.',
      })

    const forbidden = vi.fn(async () => problem(403, 'ACCESS_DENIED', 'wrong role'))
    const caught = await listDocuments('token', 0, 5, forbidden as unknown as typeof fetch).catch((error) => error)
    expect(caught).toBeInstanceOf(ApiError)
    expect(caught).toMatchObject({
      status: 403,
      message: 'Your account does not have permission for this action.',
    })
  })

  it('surfaces backend field validation details for 400 responses', async () => {
    const invalid = vi.fn(async () =>
      jsonResponse(
        {
          code: 'VALIDATION_FAILED',
          detail: 'One or more request fields are invalid.',
          errors: [{ field: 'suggestionIndex', message: 'suggestionIndex does not identify a suggestion.' }],
        },
        400,
      ),
    )
    await expect(applySuggestion('token', 'doc-id', 9, 99, invalid as unknown as typeof fetch)).rejects.toThrow(
      'suggestionIndex: suggestionIndex does not identify a suggestion.',
    )
  })
})
