// 日报结算起算月 UX: 早于起算月判断 + 默认月夹取 (纯函数边界).
import { describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn() }))

import { clampDefaultMonth, isBeforeStart } from '@/data/reportSettle'

describe('日报结算起算月', () => {
  it('早于起算月判断: 月前/等于/跨年', () => {
    expect(isBeforeStart(2026, 10, '2026-12')).toBe(true)
    expect(isBeforeStart(2026, 12, '2026-12')).toBe(false)
    expect(isBeforeStart(2027, 1, '2026-12')).toBe(false)
    expect(isBeforeStart(2026, 1, '2025-12')).toBe(false)
  })

  it('起算月空/脏 = 不作判 (服务端回落兜底)', () => {
    expect(isBeforeStart(2026, 10, '')).toBe(false)
    expect(isBeforeStart(2026, 10, 'bogus')).toBe(false)
    expect(isBeforeStart(2026, 10, '2026-13')).toBe(false)
  })

  it('默认月夹取: 起算月已到取 max(上月, 起算月)', () => {
    expect(clampDefaultMonth(2026, 11, '2026-12', 2026, 12)).toEqual({ year: 2026, month: 12 })
    expect(clampDefaultMonth(2026, 12, '2026-12', 2027, 1)).toEqual({ year: 2026, month: 12 })
    expect(clampDefaultMonth(2027, 1, '2026-12', 2027, 2)).toEqual({ year: 2027, month: 1 })
  })

  it('默认月夹取: 起算月未到保持上月, 不跳未来', () => {
    expect(clampDefaultMonth(2026, 10, '2026-12', 2026, 11)).toEqual({ year: 2026, month: 10 })
    expect(clampDefaultMonth(2026, 10, '', 2026, 11)).toEqual({ year: 2026, month: 10 })
  })
})