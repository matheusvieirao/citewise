import type {
  DocumentReview,
  DocumentSubmissionRequest,
  Finding,
  PageResponse,
  ProblemDetails,
} from '../types'

const API_BASE = ((import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '').replace(/\/$/, '')

export class ApiError extends Error {
  readonly status: number
  readonly code: string | undefined

  constructor(message: string, status: number, code?: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
  }
}

async function safeJson(response: Response): Promise<unknown> {
  try {
    return await response.json()
  } catch {
    return null
  }
}

function asProblem(value: unknown): ProblemDetails {
  return value && typeof value === 'object' ? (value as ProblemDetails) : {}
}

function toApiError(response: Response, value: unknown): ApiError {
  const problem = asProblem(value)
  if (response.status === 401) {
    return new ApiError('Your session has expired or is missing. Sign in again.', 401, problem.code)
  }
  if (response.status === 403) {
    return new ApiError('Your account does not have permission for this action.', 403, problem.code)
  }
  const validation = problem.errors?.map((error) => `${error.field}: ${error.message}`).join('; ')
  const message =
    validation ||
    problem.detail ||
    problem.title ||
    `The request failed with status ${response.status}.`
  return new ApiError(message, response.status, problem.code)
}

async function request<T>(
  token: string,
  path: string,
  init: RequestInit = {},
  fetchImpl: typeof fetch = fetch,
): Promise<T> {
  const headers = new Headers(init.headers)
  headers.set('Authorization', `Bearer ${token}`)
  if (init.body !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }

  let response: Response
  try {
    response = await fetchImpl(`${API_BASE}${path}`, { ...init, headers })
  } catch {
    throw new ApiError('The Citewise API is unreachable. Check that the backend is running.', 0)
  }
  if (!response.ok) {
    throw toApiError(response, await safeJson(response))
  }
  return (await response.json()) as T
}

export function submitDocument(
  token: string,
  requestBody: DocumentSubmissionRequest,
  fetchImpl: typeof fetch = fetch,
): Promise<DocumentReview> {
  return request<DocumentReview>(
    token,
    '/api/v1/documents',
    { method: 'POST', body: JSON.stringify(requestBody) },
    fetchImpl,
  )
}

export function listDocuments(
  token: string,
  page: number,
  size: number,
  fetchImpl: typeof fetch = fetch,
): Promise<PageResponse<DocumentReview>> {
  const query = new URLSearchParams({ page: String(page), size: String(size) })
  return request<PageResponse<DocumentReview>>(
    token,
    `/api/v1/documents?${query.toString()}`,
    { method: 'GET' },
    fetchImpl,
  )
}

export function ignoreFinding(
  token: string,
  documentId: string,
  findingId: number,
  fetchImpl: typeof fetch = fetch,
): Promise<Finding> {
  return request<Finding>(
    token,
    `/api/v1/documents/${documentId}/findings/${findingId}/ignore`,
    { method: 'POST' },
    fetchImpl,
  )
}

export function applySuggestion(
  token: string,
  documentId: string,
  findingId: number,
  suggestionIndex: number,
  fetchImpl: typeof fetch = fetch,
): Promise<Finding> {
  return request<Finding>(
    token,
    `/api/v1/documents/${documentId}/findings/${findingId}/apply`,
    { method: 'POST', body: JSON.stringify({ suggestionIndex }) },
    fetchImpl,
  )
}

export function errorMessage(error: unknown): string {
  if (error instanceof ApiError) return error.message
  return 'Something went wrong while talking to Citewise. Please try again.'
}

export function errorStatus(error: unknown): number | undefined {
  return error instanceof ApiError ? error.status : undefined
}
