import { describe, expect, it } from 'vitest'
import { billBizRowsOf, billTabsOf, defaultBillTab } from './settleTabs'

describe('settle bill tabs', () => {
  it('filters biz/all tabs by permission points without mine tab', () => {
    expect(billTabsOf(() => true).map((t) => t.key)).toEqual(['biz', 'all'])
    expect(billTabsOf((p) => p === 'settle.bill.biz').map((t) => t.key)).toEqual(['biz'])
    expect(billTabsOf((p) => p === 'settle.bill.all').map((t) => t.key)).toEqual(['all'])
    expect(billTabsOf(() => false)).toEqual([])
  })

  it('defaults to all when permitted, else the first permitted tab or null when none (ADR 0028)', () => {
    expect(defaultBillTab(billTabsOf(() => true))).toBe('all')
    expect(defaultBillTab(billTabsOf((p) => p === 'settle.bill.biz'))).toBe('biz')
    expect(defaultBillTab(billTabsOf((p) => p === 'settle.bill.all'))).toBe('all')
    expect(defaultBillTab(billTabsOf(() => false))).toBeNull()
  })

  it('filters mock bill rows by linked project biz owner', () => {
    const projects = [
      { id: 'P1', bizOwners: ['张三'] },
      { id: 'P2', bizOwner: '李四' },
    ]
    const applies = [
      { id: 'SA-1', proj: 'P1' },
      { id: 'SA-2', proj: 'P2' },
    ]
    const bills = [
      { id: 'SB-1', applies: ['SA-1'] },
      { id: 'SB-2', applies: ['SA-2'] },
      { id: 'SB-3', applies: [] },
    ]
    expect(billBizRowsOf(bills, applies, projects, '张三').map((b) => b.id)).toEqual(['SB-1'])
    expect(billBizRowsOf(bills, applies, projects, '').map((b) => b.id)).toEqual([])
  })
})
