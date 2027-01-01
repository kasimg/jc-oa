import { describe, expect, it } from 'vitest'
import { defaultContractTab, visibleContractTabs } from './contractTabs'

describe('contractTabs', () => {
  it('both owner and all points -> owner first, default all (ADR 0028)', () => {
    const has = (p: string) => p === 'contract.tab.owner' || p === 'contract.tab.all'
    expect(visibleContractTabs(has).map((t) => t.key)).toEqual(['owner', 'all'])
    expect(defaultContractTab(has)).toBe('all')
  })

  it('only owner point -> hides all', () => {
    const has = (p: string) => p === 'contract.tab.owner'
    expect(visibleContractTabs(has).map((t) => t.key)).toEqual(['owner'])
    expect(defaultContractTab(has)).toBe('owner')
  })

  it('only all point -> shows only all and defaults to all', () => {
    const has = (p: string) => p === 'contract.tab.all'
    expect(visibleContractTabs(has).map((t) => t.key)).toEqual(['all'])
    expect(defaultContractTab(has)).toBe('all')
  })

  it('no points -> empty list and null default', () => {
    const has = () => false
    expect(visibleContractTabs(has)).toEqual([])
    expect(defaultContractTab(has)).toBeNull()
  })
})
