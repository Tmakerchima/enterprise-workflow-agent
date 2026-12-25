import { describe, it, expect } from 'vitest'
import {
  formatBytes,
  formatDurationMs,
  formatPercent,
  safeJsonParse,
  WORKFLOW_STATE_META
} from '@/utils/format'

describe('utils/format', () => {
  it('formats durations across ms, seconds, and minutes', () => {
    expect(formatDurationMs(null)).toBe('—')
    expect(formatDurationMs(420)).toBe('420ms')
    expect(formatDurationMs(1550)).toBe('1.55s')
    expect(formatDurationMs(125000)).toBe('2m 5s')
  })

  it('formats byte sizes and percentages accurately', () => {
    expect(formatBytes(512)).toBe('512 B')
    expect(formatBytes(2048)).toBe('2.0 KB')
    expect(formatBytes(2 * 1024 * 1024)).toBe('2.00 MB')
    expect(formatPercent(0.95)).toBe('95.0%')
    expect(formatPercent(1)).toBe('100.0%')
  })

  it('safely parses JSON strings and falls back for invalid JSON', () => {
    expect(safeJsonParse('{"a":1}')).toEqual({ a: 1 })
    expect(safeJsonParse('not-json')).toBe('not-json')
    expect(safeJsonParse(null)).toBeNull()
  })

  it('covers all 17 canonical WorkflowState values in WORKFLOW_STATE_META', () => {
    const canonicalStates = [
      'START',
      'LOAD_CUSTOMER',
      'LOAD_REQUIREMENTS',
      'INSPECT_DOCUMENTS',
      'CLASSIFY_DOCUMENTS',
      'VALIDATE_COMPLETENESS',
      'GENERATE_MISSING_LIST',
      'GENERATE_NOTIFICATION',
      'HUMAN_APPROVAL',
      'SEND_NOTIFICATION',
      'WAIT_FOR_UPLOAD',
      'RECHECK',
      'COMPLETED',
      'WAITING_MANUAL_DOCUMENT_REVIEW',
      'APPROVAL_REJECTED',
      'FAILED',
      'CANCELLED'
    ]
    for (const s of canonicalStates) {
      expect(WORKFLOW_STATE_META[s]).toBeDefined()
      expect(WORKFLOW_STATE_META[s].zh.length).toBeGreaterThan(0)
    }
  })
})
