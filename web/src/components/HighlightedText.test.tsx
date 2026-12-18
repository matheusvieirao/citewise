import { render, screen } from '@testing-library/react'
import { describe, expect, it } from 'vitest'
import { makeFinding } from '../test/fixtures'
import { HighlightedText } from './HighlightedText'

describe('HighlightedText', () => {
  it('highlights the exact end-exclusive offset span in the source text', () => {
    const text = 'The quick brown fox'
    const finding = makeFinding({ id: 7, code: 'INVALID_DATE', start: 4, end: 9, severity: 'WARNING' })
    const { container } = render(<HighlightedText text={text} findings={[finding]} />)

    const mark = screen.getByTestId('highlight-segment')
    expect(mark).toHaveTextContent('quick')
    expect(mark).toHaveAttribute('data-finding-ids', '7')
    expect(mark).toHaveAttribute('data-codes', 'INVALID_DATE')
    expect(container.querySelector('[data-testid="highlighted-document"]')?.textContent).toBe(text)
  })

  it('uses one combined mark for overlapping findings instead of nesting marks', () => {
    const text = 'The quick brown fox'
    const findings = [
      makeFinding({ id: 1, code: 'FIRST', severity: 'WARNING', start: 4, end: 15 }),
      makeFinding({ id: 2, code: 'SECOND', severity: 'ERROR', start: 10, end: 19 }),
    ]
    const { container } = render(<HighlightedText text={text} findings={findings} />)

    const marks = screen.getAllByTestId('highlight-segment')
    const combined = marks.find((mark) => mark.getAttribute('data-finding-ids') === '1 2')
    expect(combined).toHaveTextContent('brown')
    expect(combined).toHaveClass('has-overlap')
    expect(combined).toHaveClass('severity-error')
    expect(container.querySelector('[data-testid="highlighted-document"]')?.textContent).toBe(text)
  })

  it('renders zero-length findings as a marker at the insertion boundary', () => {
    const finding = makeFinding({
      id: 5,
      code: 'MISSING_REQUIRED_FIELD',
      severity: 'ERROR',
      start: 2,
      end: 2,
      excerpt: '',
    })
    const { container } = render(<HighlightedText text="abc" findings={[finding]} />)

    const marker = screen.getByTestId('zero-width-marker')
    expect(marker).toHaveTextContent('!')
    expect(marker).toHaveAttribute('data-finding-ids', '5')
    expect(marker).toHaveAttribute('title', expect.stringContaining('offset 2'))
    expect(container.querySelector('[data-testid="highlighted-document"]')?.textContent).toBe('ab!c')
  })
})
