// 计价/应付口径层单测 (OPT-13): 纯函数直连 @/biz/pricing, 不经全局 mock
import { describe, expect, it } from 'vitest'
import { comboApText, displayRanges, itemApNow, priceAtMonth, projPeople, projectAp, projectDone, projectEst, projSupplierPeople, rangeAtMonth } from '@/biz/pricing'
import type { PriceRange, ProjItem, Project } from '@/data/projects'

const item = (over: Partial<ProjItem>): ProjItem => ({ type: 'T', unit: '条', stage: '', ap: null, done: 0, ...over })
const range = (over: Partial<PriceRange>): PriceRange => ({ ap: 1, ar: null, from: '2026-01-01', to: '2026-12-31', ...over })

describe('rangeAtMonth 自然月与区间重叠', () => {
  it('区间从月中起也命中所在周期月', () => {
    expect(rangeAtMonth(item({ ranges: [range({ ap: 2.1, from: '2026-08-06', to: '2099-12-31' })] }), '2026-08')?.ap).toBe(2.1)
  })
  it('区间整月在前/在后都不命中', () => {
    const it2 = item({ ranges: [range({ from: '2026-01-01', to: '2026-03-31' })] })
    expect(rangeAtMonth(it2, '2026-04')).toBeNull()
    expect(rangeAtMonth(it2, '2025-12')).toBeNull()
  })
  it('非法周期返回 null', () => {
    expect(rangeAtMonth(item({ ranges: [range({})] }), '')).toBeNull()
    expect(rangeAtMonth(item({ ranges: [range({})] }), 'abc')).toBeNull()
  })
})

describe('priceAtMonth 结算取价', () => {
  const withRanges = item({ ap: 2.1, ranges: [range({ ap: 2.1, from: '2026-08-06', to: '2026-12-31' })] })
  it('命中 → 区间价', () => {
    expect(priceAtMonth(withRanges, '2026-09')).toBe(2.1)
  })
  it('有区间未命中 → null (价未定, 不回落 flat ap)', () => {
    expect(priceAtMonth(withRanges, '2026-07')).toBeNull()
  })
  it('无区间 legacy → 长期有效读 flat ap', () => {
    expect(priceAtMonth(item({ ap: 10, ranges: [] }), '2020-01')).toBe(10)
  })
})

describe('itemApNow 现金口径现价', () => {
  it('今天落在哪个区间就取哪档价', () => {
    const it2 = item({ ap: 9, ranges: [range({ ap: 0.8, from: '2026-01-01', to: '2026-08-31' }), range({ ap: 0.9, from: '2026-09-01', to: '2026-12-31' })] })
    expect(itemApNow(it2, '2026-06-01')).toBe(0.8)
    expect(itemApNow(it2, '2026-09-01')).toBe(0.9)
  })
  it('无区间命中 → 回退条目价; 皆空 → null', () => {
    expect(itemApNow(item({ ap: 3, ranges: [range({ from: '2020-01-01', to: '2020-12-31' })] }), '2026-09-22')).toBe(3)
    expect(itemApNow(item({ ap: null }), '2026-09-22')).toBeNull()
  })
})

describe('projectAp / projectDone / projectEst 现算', () => {
  const p = {
    parties: [
      { sup: 'S001', items: [item({ done: 100, ap: 2 })] },
      { sup: 'S002', items: [item({ done: 50, ap: 4 }), item({ done: 10, ap: null })] },
    ],
    pricing: [{ est: 300, people: 1, type: 'T', unit: '条', stage: '' }, { est: '', people: 1, type: 'T', unit: '条', stage: '' }],
  } as unknown as Project
  it('应付按供应商独立累加, 价未定条目记 0', () => {
    expect(projectAp(p)).toBe(100 * 2 + 50 * 4)
  })
  it('完成量跨供应商跨条目求和', () => {
    expect(projectDone(p)).toBe(160)
  })
  it('预估量把空串当 0 (未填不等于 NaN)', () => {
    expect(projectEst(p)).toBe(300)
  })
})

describe('displayRanges 时间线展示', () => {
  it('legacy 单一价 → 伪区间 1970~2099', () => {
    const rs = displayRanges(item({ ap: 10 }))
    expect(rs).toHaveLength(1)
    expect(rs[0]).toMatchObject({ from: '1970-01-01', to: '2099-12-31' })
  })
  it('价未定且无区间 → 空时间线', () => {
    expect(displayRanges(item({ ap: null, ranges: [] }))).toHaveLength(0)
  })
})

// F71 成员页签统计口径 (SRC ProjectDetail.vue:1207-1209 + biz/settle.js:267)
describe('projSupplierPeople / projPeople 人数现算', () => {
  const priced = (rows: Array<Partial<{ people: number | string }>>, insiders = 0): Project =>
    ({ pricing: rows, insiders }) as unknown as Project

  it('供应商人数 = 各计价行 people 之和 (空表 0, 非数值当 0)', () => {
    expect(projSupplierPeople(priced([{ people: 3 }, { people: 1 }]))).toBe(4)
    expect(projSupplierPeople(priced([]))).toBe(0)
    expect(projSupplierPeople(priced([{ people: 2 }, {}, { people: '' as unknown as number }]))).toBe(2)
  })

  it('总人力 = 内部成员 + 供应商人数 (原站「内部成员数」不叠加的旧口径作废)', () => {
    expect(projPeople(priced([{ people: 3 }], 4))).toBe(7)
    expect(projPeople(priced([], 4))).toBe(4)
    expect(projPeople(priced([{ people: 2 }]))).toBe(2)
  })
})

describe('comboApText 单价展示 (effectiveText 口径)', () => {
  it('≤2 位补足两位, >2 位保留完整精度, 空值价未定', () => {
    expect(comboApText(1.5)).toBe('1.50')
    expect(comboApText('0.0055')).toBe('0.0055')
    expect(comboApText('20')).toBe('20.00')
    expect(comboApText(null)).toBe('价未定')
  })
})
