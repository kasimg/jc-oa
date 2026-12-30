// @vitest-environment jsdom
// 历史计价台账数据/菜单/路由接线测试 (operating-accounts ticket 06).
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import {
  EMPTY_PRICING_HISTORY_QUERY, PRICING_HISTORY_ROWS, pricingHistoryConditionsText,
  pricingHistoryMissingText, pricingHistoryQueryString, pricingHistoryRowOf,
} from '@/data/pricingHistory'
import { flattenMenuGroups } from '@/menus'
import { router } from '@/router'
import { PT } from '@/permPoints'

const wireRow = (over: Record<string, unknown> = {}): Record<string, unknown> => ({
  id: '1', side: 'execution', sideText: '执行侧', entryKind: 'execution_settlement',
  entryKindText: '执行结算', bizDate: '2026-12-05', period: '2026-12',
  applicableFrom: '2026-11-15', applicableTo: '2099-12-31', counterpartyName: '供应商甲',
  supplierName: '供应商甲', projectCode: 'PRJ-A', projectName: '项目A', industry: '数据标注',
  owner: 'PM甲', pm: 'PM甲', stage: '标注', dataType: '语音转写', unit: '条', queue: 'Q-S',
  conditions: [{ name: '人员资质', value: '3年以上' }], rawNote: '备注',
  sourceDocKind: 'settle_apply', sourceDocKindText: '结算申请', sourceDocCode: 'SA-1', sourceDocId: '9',
  execRefPrice: '0.335', execSettlePrice: '0.335', qty: '3', coef: 50, bonus: '0.00',
  finalAmount: '0.50', priceBasis: '供应商时段参考价', missing: ['price_source'],
  calcBasis: { ruleVersion: 'MONEY_RULE_V1' }, snapshot: { status: 5 },
  ...over,
})

describe('pricingHistory 数据层/接线', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('查询串空条件不落键, 有值去空白', () => {
    expect(pricingHistoryQueryString({})).toBe('')
    expect(pricingHistoryQueryString({
      ...EMPTY_PRICING_HISTORY_QUERY, project: ' PRJ-A ', unit: '条', side: 'execution',
    })).toBe('?project=PRJ-A&unit=%E6%9D%A1&side=execution')
  })

  it('行归一/条件与缺失文案', () => {
    const row = pricingHistoryRowOf(wireRow())
    expect(row.finalAmount).toBe('0.50')
    expect(row.manualOverride).toBe(false)
    expect(row.calcBasis).toEqual({ ruleVersion: 'MONEY_RULE_V1' })
    expect(pricingHistoryConditionsText(row)).toBe('人员资质=3年以上')
    expect(pricingHistoryMissingText(row)).toBe('取价来源缺失')
    const bare = pricingHistoryRowOf({ id: '2' })
    expect(bare.missing).toEqual([])
    expect(bare.conditions).toEqual([])
    expect(PRICING_HISTORY_ROWS).toEqual([])
  })

  it('菜单/路由/导出点接线', async () => {
    expect(flattenMenuGroups().find((x) => x.item.name === 'pricinghistory')?.item.title)
      .toBe('历史计价台账')
    expect(router.getRoutes().some((r) => r.name === 'pricinghistory')).toBe(true)
    expect(PT['pricingHistory.export']).toBe('pricingHistory.export')
  })
})
