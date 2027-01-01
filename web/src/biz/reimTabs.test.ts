import { describe, expect, it } from 'vitest'
import { defaultReimTab, visibleReimTabs } from './reimTabs'

describe('reimTabs', () => {
  it('both mine and all points -> mine first, default all (ADR 0028)', () => {
    const has = (p: string) => p === 'reim.tab.mine' || p === 'reim.tab.all'
    expect(visibleReimTabs(has).map((t) => t.key)).toEqual(['mine', 'all'])
    expect(defaultReimTab(has)).toBe('all')
  })

  it('only mine point -> hides all', () => {
    const has = (p: string) => p === 'reim.tab.mine'
    expect(visibleReimTabs(has).map((t) => t.key)).toEqual(['mine'])
    expect(defaultReimTab(has)).toBe('mine')
  })

  it('only all point -> shows only all and defaults to all', () => {
    const has = (p: string) => p === 'reim.tab.all'
    expect(visibleReimTabs(has).map((t) => t.key)).toEqual(['all'])
    expect(defaultReimTab(has)).toBe('all')
  })

  it('no points -> empty list and null default', () => {
    const has = () => false
    expect(visibleReimTabs(has)).toEqual([])
    expect(defaultReimTab(has)).toBeNull()
  })
})
