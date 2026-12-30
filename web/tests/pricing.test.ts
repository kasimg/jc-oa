// 计价区间取价 — 数据层口径单测 (侦察见 docs/dom/pricing-ranges.md)
import { describe, expect, it, vi } from 'vitest'

// C7 退役: 缺省(未设置 VITE_API_DOMAINS)=全实 API, mock 口径单测须显式 stub 'mock' (src/utils/apiDomains.ts)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { PROJECTS, type ProjItem } from '@/data/projects'
import { displayRanges, itemApNow, priceAtMonth, projectAp, rangeAtMonth } from '@/biz/pricing'

const item = (over: Partial<ProjItem>): ProjItem => ({
  type: 'T', unit: '条', stage: '', ap: null, done: 0, ...over,
})

const withRanges = item({
  ap: 2.1,
  ranges: [{ ap: 2.1, ar: null, from: '2026-08-06', to: '2099-12-31' }],
})

describe('rangeAtMonth 月级重叠', () => {
  it('区间从月中起也命中所在周期月 (原站实测 2026-08-06~ 命中 2026-08)', () => {
    expect(rangeAtMonth(withRanges, '2026-08')?.ap).toBe(2.1)
  })
  it('周期月在区间前则不命中', () => {
    expect(rangeAtMonth(withRanges, '2026-07')).toBeNull()
  })
  it('非法周期返回 null', () => {
    expect(rangeAtMonth(withRanges, '')).toBeNull()
  })
})

describe('priceAtMonth 结算取价', () => {
  it('有区间且命中 → 取区间价', () => {
    expect(priceAtMonth(withRanges, '2026-09')).toBe(2.1)
  })
  it('有区间但未命中 → null (无价格, 不是回退 flat ap)', () => {
    expect(priceAtMonth(withRanges, '2026-01')).toBeNull()
  })
  it('无区间 legacy 条目 → 长期有效读 flat ap', () => {
    expect(priceAtMonth(item({ ap: 10 }), '2020-01')).toBe(10)
  })
})

describe('itemApNow 现金口径现价', () => {
  it('今天落在区间取区间价', () => {
    expect(itemApNow(item({
      ap: 1, done: 0,
      ranges: [{ ap: 99, ar: null, from: '2000-01-01', to: '2099-12-31' }],
    }), '2026-09-22')).toBe(99)
  })
  it('无生效区间回退 flat ap', () => {
    expect(itemApNow(item({ ap: 3, ranges: [{ ap: 1, ar: null, from: '2020-01-01', to: '2020-12-31' }] }), '2026-09-22')).toBe(3)
  })
})

describe('displayRanges 时间线展示', () => {
  it('legacy 单一价渲染伪区间 1970~2099', () => {
    const rs = displayRanges(item({ ap: 10 }))
    expect(rs).toHaveLength(1)
    expect(rs[0]?.from).toBe('1970-01-01')
    expect(rs[0]?.to).toBe('2099-12-31')
  })
  it('价未定且无区间 → 空时间线', () => {
    expect(displayRanges(item({ ap: null, ranges: [] }))).toHaveLength(0)
  })
})

describe('projectAp 按供应商独立算 (演示种子 D101)', () => {
  const d101 = PROJECTS.find((p) => p.id === 'PRJ-D101')!
  it('done × 当前生效区间价: 186000×0.9 + 42000×1.2', () => {
    // 今天(2026-09) 落在 09-01 起的新档价; 老档 0.8/1.0 不参与
    expect(projectAp(d101)).toBe(186000 * 0.9 + 42000 * 1.2)
  })
})
