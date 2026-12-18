import type { User } from 'oidc-client-ts'
import { vi } from 'vitest'
import type { AuthValue } from '../auth/AuthContext'
import type { DocumentReview, Finding, PageResponse } from '../types'

export const testUser = {
  access_token: 'test-access-token',
  profile: { preferred_username: 'analyst', name: 'Northwind Analyst' },
} as unknown as User

export function authValue(overrides: Partial<AuthValue> = {}): AuthValue {
  return {
    user: testUser,
    isLoading: false,
    login: vi.fn(async () => undefined),
    logout: vi.fn(async () => undefined),
    completeLogin: vi.fn(async () => undefined),
    ...overrides,
  }
}

export function makeFinding(overrides: Partial<Finding> = {}): Finding {
  return {
    id: 1,
    code: 'CITATION_INCOMPLETE',
    severity: 'WARNING',
    start: 4,
    end: 9,
    excerpt: '§3, item II',
    message: 'The citation §3, item II is missing its article.',
    suggestions: ['NHR Art. 12, §3, item II', 'NHR Art. 20, §3, item II'],
    resolution: 'OPEN',
    resolvedAt: null,
    resolvedBy: null,
    appliedSuggestion: null,
    ...overrides,
  }
}

export function makeReview(overrides: Partial<DocumentReview> = {}): DocumentReview {
  const findings = overrides.findings ?? [makeFinding()]
  return {
    id: '8fc72b56-57cf-4a5d-a8c2-1fa863f0f9a8',
    documentType: 'RESIDENT_NOTICE',
    status: 'COMPLETED',
    submittedAt: '2026-03-14T10:15:30Z',
    completedAt: '2026-03-14T10:15:30.087Z',
    findings,
    severityCounts: {
      error: findings.filter((finding) => finding.severity === 'ERROR').length,
      warning: findings.filter((finding) => finding.severity === 'WARNING').length,
      info: findings.filter((finding) => finding.severity === 'INFO').length,
    },
    ...overrides,
  }
}

export function makePage(reviews: DocumentReview[], overrides: Partial<PageResponse<DocumentReview>> = {}): PageResponse<DocumentReview> {
  return {
    items: reviews,
    page: 0,
    size: 5,
    totalElements: reviews.length,
    totalPages: reviews.length === 0 ? 0 : 1,
    ...overrides,
  }
}

export function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

export function problem(status: number, code: string, detail: string): Response {
  return jsonResponse({ status, code, title: 'Problem', detail }, status)
}
