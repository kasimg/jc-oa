import { describe, expect, it } from 'vitest'
import { custTabPoint, defaultCustTab, visibleCustTabs } from '@/data/customerTabs'

const allow = (...points: string[]) => (p: string): boolean => points.includes(p)

describe('客户页签纯函数', () => {
  it('custTabPoint 生成 customer.tab.<key>', () => {
    expect(custTabPoint('biz')).toBe('customer.tab.biz')
    expect(custTabPoint('all')).toBe('customer.tab.all')
  })

  it('同时有 biz 和 all 时按固定顺序返回两签, 默认 all (ADR 0028)', () => {
    const has = allow('customer.tab.all', 'customer.tab.biz')
    expect(visibleCustTabs(has).map((t) => t.key)).toEqual(['biz', 'all'])
    expect(defaultCustTab(has)).toBe('all')
  })

  it('仅有 biz 时不渲染「全部」, 默认 biz', () => {
    const has = allow('customer.tab.biz')
    expect(visibleCustTabs(has).map((t) => t.key)).toEqual(['biz'])
    expect(defaultCustTab(has)).toBe('biz')
  })

  it('仅有 all 时只返回「全部」, 默认 all', () => {
    const has = allow('customer.tab.all')
    expect(visibleCustTabs(has).map((t) => t.key)).toEqual(['all'])
    expect(defaultCustTab(has)).toBe('all')
  })

  it('两签均无权限点时返回空数组, 默认 null', () => {
    const has = allow('customer.edit')
    expect(visibleCustTabs(has)).toEqual([])
    expect(defaultCustTab(has)).toBeNull()
  })
})
