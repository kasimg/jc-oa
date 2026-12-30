// 看板口径层单测 (OPT-13): 时间分段 / 时间桶 / 合格率 — 全部纯函数, 不 stub mock 轨
import { beforeAll, describe, expect, it, vi } from 'vitest'
import { boardLSRead, boardLSWrite, bucketOf, bucketWord, dailyQty, headsOf, projIncome, qualityOf, segs, spanBuckets, spanValid } from '@/biz/board'
import type { DailyEntry, Project } from '@/data/projects'

const daily = (qty: number, quality: number | '', heads: Record<string, number> = {}): DailyEntry => ({
  date: '2026-09-01', sup: 'S001', by: 'x', quality, items: [{ type: 'T', unit: '条', qty }], heads,
})

describe('segs 时间分段', () => {
  it('today 由调用方给, 四档 from 依次回退 0/9/4/2 年', () => {
    const s = segs(new Date(2026, 8, 26))
    expect(s.map((x) => x.from)).toEqual(['2026-01-01', '2017-01-01', '2022-01-01', '2024-01-01'])
    expect(s[0]!.to).toBe('2026-09-26')
  })
})

describe('spanBuckets 不足 3 个年份按月 / ≥3 个年份按年 (F132 改齐 SRC y1-y0>=2)', () => {
  it('同一年内出月份桶', () => {
    const r = spanBuckets('2026-03-01', '2026-07-31')
    expect(r.by).toBe('month')
    expect(r.keys).toEqual(['2026-03', '2026-04', '2026-05', '2026-06', '2026-07'])
  })
  it('跨 3 个年份按年 (2024~2026, y1-y0=2)', () => {
    const r = spanBuckets('2024-01-01', '2026-12-31')
    expect(r.by).toBe('year')
    expect(r.keys).toEqual(['2024', '2025', '2026'])
  })
  it('恰好跨 2 个自然年仍按月 (y1-y0=1 < 2, 手选区间才出得来的分歧点)', () => {
    const r = spanBuckets('2025-06-01', '2026-06-01')
    expect(r.by).toBe('month')
    expect(r.keys).toHaveLength(13)
    expect(r.keys[0]).toBe('2025-06')
    expect(r.keys[12]).toBe('2026-06')
  })
  it('同一年同月退化为单桶', () => {
    expect(spanBuckets('2026-05-01', '2026-05-31')).toEqual({ by: 'month', keys: ['2026-05'] })
  })
})

describe('bucketOf / bucketWord', () => {
  it('按年取年前 4 位, 按月取年前 7 位', () => {
    expect(bucketOf('2026-09-26', 'year')).toBe('2026')
    expect(bucketOf('2026-09-26', 'month')).toBe('2026-09')
  })
  it('粒度词与 spanBuckets 同一条判据 (两视图不再各抄一遍)', () => {
    expect(bucketWord('2026-01-01', '2026-09-26')).toBe('按月')
    expect(bucketWord('2024-01-01', '2026-09-26')).toBe('按年')
    expect(bucketWord('2025-06-01', '2026-06-01')).toBe('按月')
  })
})

describe('qualityOf 产量加权', () => {
  it('按产量加权而非算术平均: 10 件 60% + 90 件 100% = 96%', () => {
    expect(qualityOf([daily(10, 60), daily(90, 100)])).toBe(96)
  })
  it('无日报返回空串而不是 0 — 「没数据」不等于「合格率 0」', () => {
    expect(qualityOf([])).toBe('')
    expect(qualityOf([daily(10, '')])).toBe('')
  })
  it('零产量行不参与加权 (除零保护)', () => {
    expect(qualityOf([daily(0, 1), daily(5, 80)])).toBe(80)
  })
})

describe('dailyQty / headsOf / projIncome', () => {
  it('产量合计跨条目累加', () => {
    expect(dailyQty({ date: '', sup: '', by: '', quality: '', items: [{ type: 'a', unit: 'u', qty: 3 }, { type: 'b', unit: 'u', qty: 4 }], heads: {} })).toBe(7)
  })
  it('投入人力 = 日报 heads 之和, 不含项目内部成员', () => {
    expect(headsOf([daily(1, 99, { 标注: 5, 质检: 2 }), daily(1, 99, { 标注: 3 })])).toBe(10)
  })
  it('收入 = 承接价 ar × done, 价未定记 0', () => {
    const p = { pricing: [{ ar: 2, done: 10 }, { ar: null, done: 7 }] } as unknown as Project
    expect(projIncome(p)).toBe(20)
  })
})

describe('spanValid 时间区间合法性 (F131)', () => {
  it('起止都有且 to>=from 才合法，空串/缺省/倒挂都不合法', () => {
    expect(spanValid({ from: '2026-01-01', to: '2026-09-30' })).toBe(true)
    expect(spanValid({ from: '2026-01-01', to: '2026-01-01' })).toBe(true)
    expect(spanValid({ from: '', to: '2026-09-30' })).toBe(false)
    expect(spanValid({ from: '2026-01-01', to: '' })).toBe(false)
    expect(spanValid({ from: '2026-09-30', to: '2026-01-01' })).toBe(false)
    expect(spanValid(null)).toBe(false)
  })
})

describe('boardLSRead / boardLSWrite (F131 看板状态本地化)', () => {
  const mem = new Map<string, string>()
  beforeAll(() => {
    // node 环境无 localStorage，塞一个最小实现（biz 层只碰 getItem/setItem）
    vi.stubGlobal('localStorage', {
      getItem: (k: string) => mem.get(k) ?? null,
      setItem: (k: string, v: string) => void mem.set(k, v),
    })
  })
  it('round-trip 写读一致，键前缀 oa.board.', () => {
    boardLSWrite('span', { from: '2026-01-01', to: '2026-09-30' })
    expect(localStorage.getItem('oa.board.span')).toBe(JSON.stringify({ from: '2026-01-01', to: '2026-09-30' }))
    expect(boardLSRead('span', null)).toEqual({ from: '2026-01-01', to: '2026-09-30' })
  })
  it('坏 JSON / 缺键回落默认值，不抛错', () => {
    localStorage.setItem('oa.board.proj', '{oops')
    expect(boardLSRead('proj', [])).toEqual([])
    expect(boardLSRead('cust', ['x'])).toEqual(['x'])
  })
  it('null 值也回落默认（JSON.parse("null")=null ?? d）', () => {
    localStorage.setItem('oa.board.pm', 'null')
    expect(boardLSRead('pm', ['a'])).toEqual(['a'])
  })
})
