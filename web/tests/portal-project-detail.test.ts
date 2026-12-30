// 门户项目详情/列表口径单测 (F140, SRC pages/portal/PortalProject.vue + PortalProjects.vue + biz/portal.js)
// mock 种子未铺日报行 → 页面对账页签 mock 轨恒空态, 派生与对账纯逻辑在此用 fixture 钉住 (同 F136 先例)
import { describe, expect, it } from 'vitest'
import { itemDoneDerived, portalReconRows, portalReconTotal, type ProjParty } from '@/data/projects'
import { itemApNow } from '@/biz/pricing'

const base = {
  id: 'PRJ-T', name: 'T', customer: 'C101', pm: '张云', state: '执行中', started: '2026-08-01', deadline: '',
  createdAt: '', accuracy: 98, logs: [], urges: [], pricingLogs: [], daily: [],
} as Parameters<typeof itemDoneDerived>[0] & Record<string, unknown>

function proj(daily: unknown[]): Parameters<typeof itemDoneDerived>[0] {
  return { ...base, daily } as Parameters<typeof itemDoneDerived>[0]
}

const party: ProjParty = {
  sup: 'S001',
  items: [
    { type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 100, baseDone: 100 },
    { type: '违规归类', unit: '条', stage: '质检', ap: null, done: 0, baseDone: 0 },
  ],
}

describe('F140 itemDoneDerived (SRC partyDoneItems/dailyDoneMap)', () => {
  it('done = baseDone + 日报累计(同 type|unit); 恒等式口径, 存值不被读', () => {
    const p = proj([
      { date: '2026-09-01', sup: 'S001', by: 'x', quality: 99, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 20 }] },
      { date: '2026-09-02', sup: 'S001', by: 'x', quality: 97, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 30 }] },
    ])
    expect(itemDoneDerived(p, party)[0]).toBe(150) // 100(baseDone) + 20 + 30
    expect(itemDoneDerived(p, party)[1]).toBe(0) // 无日报无 baseDone
  })
  it('他方供应商日报不计入; 重复组合(type|unit)只记第一行', () => {
    const p = proj([
      { date: '2026-09-01', sup: 'S002', by: 'x', quality: 99, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 999 }] },
    ])
    const dup: ProjParty = { sup: 'S001', items: [
      { type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 5 },
      { type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 7 },
    ] }
    expect(itemDoneDerived(p, party)[0]).toBe(100) // S002 的 999 不算
    const d = itemDoneDerived(p, dup)
    expect(d[0]).toBe(5)
    expect(d[1]).toBe(0) // 第二行 0 (SRC used 集合)
  })
})

describe('F140 portalReconRows/Total (SRC biz/portal reconRows/reconTotal)', () => {
  const p = proj([
    { date: '2026-09-05', sup: 'S001', by: 'x', quality: 99, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 20 }] },
    { date: '2026-09-20', sup: 'S001', by: 'x', quality: 97, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 30 }] },
    { date: '2026-10-02', sup: 'S001', by: 'x', quality: 98, heads: {}, items: [{ type: '语音转写', unit: '条', qty: 5 }] },
  ])

  it('只认该月日报: qty=同组合合计, amount=qty×ap; 无日报的组合不出行', () => {
    const rows = portalReconRows(p, party, '2026-09')
    expect(rows).toHaveLength(1) // 违规归类 qty=0 不出行
    expect(rows[0]).toMatchObject({ type: '语音转写', unit: '条', qty: 50, ap: 10, amount: 500 })
    expect(portalReconRows(p, party, '2026-10')[0]!.qty).toBe(5)
  })
  it('一档没有价: amount=null(不是 0), total 也不给 —— 少算一档的总数比没有总数更糟', () => {
    const rows = portalReconRows(p, party, '2026-09')
    const withNull = [...rows, { ...rows[0]!, type: '违规归类', ap: null, amount: null }]
    expect(portalReconTotal(rows)).toBe(500)
    expect(portalReconTotal(withNull)).toBeNull()
    expect(portalReconTotal([])).toBeNull() // 空行不给合计
  })
  it('hasPrice 口径: 组合里任一价非 null 即显价格列 (itemApNow 现价)', () => {
    const anyPrice = portalReconRows(p, party, '2026-09').some((r) => r.ap != null)
    expect(anyPrice).toBe(true)
  })
  it('itemApNow: 无 ranges 条目回退条目价, 种子档即当前价', () => {
    expect(itemApNow(party.items[0]!)).toBe(10)
  })
  it('同类型+单位多环节: 日报量只记第一行, 不翻倍且行 key 唯一', () => {
    const dupParty: ProjParty = { sup: 'S001', items: [
      { type: '语音转写', unit: '条', stage: '标注', ap: 10, done: 0, baseDone: 0, comboId: 'c1' },
      { type: '语音转写', unit: '条', stage: '质检', ap: 0, done: 0, baseDone: 0, comboId: 'c2' },
    ] }
    const rows = portalReconRows(p, dupParty, '2026-09')
    expect(rows).toHaveLength(1)
    expect(rows[0]).toMatchObject({ stage: '标注', qty: 50, key: 'c1' })
  })
})
