// 工单 10：B 批（财务全模块 / 人事全模块）残留横向页签条与重复关键词搜索框清零守卫测试
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

const SRC_ROOT = resolve(import.meta.dirname, '../src')

function readSrc(rel: string): string {
  return readFileSync(resolve(SRC_ROOT, rel), 'utf8')
}

const BATCH_B_NO_SEARCH_ENABLED = [
  // 财务模块
  'views/ar/index.vue',
  'views/ap/index.vue',
  'views/invoices/index.vue',
  'views/bank/index.vue',
  'views/reconcile/index.vue',
  'views/reconcileexceptions/index.vue',
  'views/reim/index.vue',
  'views/coacct/index.vue',
  'views/acctsubject/index.vue',
  // 人事模块
  'views/personnel/index.vue',
  'views/personnelcontract/index.vue',
  'views/personnelcontract/ContractLedgerTab.vue',
  'views/personneldeparture/index.vue',
  'views/personneldynamic/index.vue',
  'views/personnelintent/index.vue',
  'views/personnelprobation/index.vue',
  'views/personneltransfer/index.vue',
  'views/attendanceconfig/CardTab.vue',
  'views/attendanceconfig/GroupTab.vue',
  'views/attendanceconfig/HolidayTab.vue',
  'views/attendanceconfig/ScheduleTab.vue',
  'views/attendanceconfig/ShiftTab.vue',
  'views/attendanceleave/index.vue',
  'views/recruitment/index.vue',
  'views/recruitment/CandidateTab.vue',
  'views/recruitment/OfferTab.vue',
  'views/recruitment/TalentpoolTab.vue',
  'views/orglabels/index.vue',
  'views/orgworkplace/WorkplaceListPane.vue',
  'views/social/index.vue',
] as const

const BATCH_B_NO_DIRECT_PAGE_TABS = [
  // 财务模块
  'views/ar/index.vue',
  'views/ap/index.vue',
  'views/invoices/index.vue',
  'views/bank/index.vue',
  'views/coacct/index.vue',
  'views/acctsubject/index.vue',
  // 人事模块
  'views/personnelcare/index.vue',
  'views/personnelcontract/index.vue',
  'views/personneldeparture/index.vue',
  'views/personnelintent/index.vue',
  'views/personneltransfer/index.vue',
  'views/orgpositions/index.vue',
] as const

describe('工单 10：B 批财务与人事模块残留控件清零', () => {
  describe('内容区零残留 ListPane search-enabled', () => {
    for (const rel of BATCH_B_NO_SEARCH_ENABLED) {
      it(`${rel} 不再向 ListPane 传递 search-enabled`, () => {
        const src = readSrc(rel)
        expect(src).not.toMatch(/\bsearch-enabled\b/)
      })
    }
  })

  describe('内容区零直接渲染 PageTabs（统一收编至 OptionalPageTabs + FilterRail/useSubTabs）', () => {
    for (const rel of BATCH_B_NO_DIRECT_PAGE_TABS) {
      it(`${rel} 不再直接使用 <PageTabs>`, () => {
        const src = readSrc(rel)
        expect(src).not.toMatch(/<PageTabs\b/)
      })
    }
  })

  it('reconcile/index.vue 内容区不再残留 <OaSearch>', () => {
    const src = readSrc('views/reconcile/index.vue')
    expect(src).not.toMatch(/<OaSearch\b/)
  })

  it('attendanceconfig/index.vue 与子签已统一收编关键词搜索到 FilterRail', () => {
    const src = readSrc('views/attendanceconfig/index.vue')
    expect(src).toMatch(/useFilterRail/)
  })
})
