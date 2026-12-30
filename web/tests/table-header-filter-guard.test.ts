// 表头合并排序筛选防回潮守卫 (Ticket 01 / ADR 0018):
// ① 只减不增基线: 追踪全仓尚传旧式 ListPane :filters 的未迁移页（Ticket 03-12 逐域迁移并删条，Ticket 13 清零）；
// ② 已迁移标杆页禁止回潮旧式 :filters / #filter- / 顶栏 OaSelect；
// ③ 公共表头筛选组件与引擎禁止引入 Pinia 或 stores/，保证供应商门户 (web/portal/) 无痛复用。
import { describe, expect, it } from 'vitest'
import { readdirSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { join } from 'node:path'

const WEB = fileURLToPath(new URL('..', import.meta.url))
const read = (rel: string): string => readFileSync(join(WEB, rel), 'utf8')

function listVue(dir: string): string[] {
  const full = join(WEB, dir)
  return readdirSync(full, { withFileTypes: true }).flatMap((e) =>
    e.isDirectory() ? listVue(`${dir}/${e.name}`) : (e.name.endsWith('.vue') ? [`${dir}/${e.name}`] : []),
  )
}

/** 未迁移旧式 ListPane :filters 存量基线（0 文件；Ticket 01 迁出 projects，Ticket 03 迁出 personnel，Ticket 04 迁出主业务基础域 10 文件，Ticket 05 迁出结算管理 2 文件，Ticket 06 迁出财务与对账域 16 文件，Ticket 07 迁出基地/资产/系统管理/个人等 25 文件，Ticket 08 迁出审批中心与待办/申请/记录/模板 5 文件，Ticket 09 迁出需求/工作汇报/组织岗位 5 文件，Ticket 10 迁出人事流转/合同/招聘/社保/行政资产 14 文件，Ticket 11 迁出考勤与基地考勤 6 文件，Ticket 12 迁出总部/基地薪酬 11 文件，至此全仓清零） */
const LEGACY_LISTPANE_FILTER_BASELINE: readonly string[] = []

function scanLegacyListPaneFilters(): string[] {
  const files = [...listVue('src/views'), ...listVue('src/components'), ...listVue('portal/src/views')].sort()
  return files.filter((f) => {
    const src = read(f)
    const tags = src.match(/<ListPane\b[\s\S]*?>/g) ?? []
    const hasLegacyTagAttr = tags.some((tag) =>
      /(?:\s|:)filters\s*=/.test(tag)
      || /(?:\s|v-model:|:)values\s*=/.test(tag)
      || /@query\s*=/.test(tag))
    const hasLegacySlot = /<ListPane\b[\s\S]*?(?:#|v-slot:)filter-/.test(src)
    return hasLegacyTagAttr || hasLegacySlot
  })
}

const MIGRATED_HEADER_FILTER_PAGES: readonly string[] = [
  'src/views/projects/index.vue',
  'src/views/personnel/index.vue',
  'src/views/customers/index.vue',
  'src/views/customer/index.vue',
  'src/views/contracts/index.vue',
  'src/views/suppliers/index.vue',
  'src/views/supplier/index.vue',
  'src/components/SupplierChangeTab.vue',
  'src/components/SupplierProjLogTab.vue',
  'src/components/SupplierSettleTab.vue',
  'src/views/inquiry/index.vue',
  'src/views/pricinghistory/index.vue',
  'src/views/project/ProjInquiriesTab.vue',
  'src/views/project/BaseTasksTab.vue',
  'src/components/ProjDailyTab.vue',
  'src/components/ProjPartiesTab.vue',
  'src/components/ProjPricingTab.vue',
  'src/components/SettleRecordPanel.vue',
  'src/views/settle/index.vue',
  'portal/src/views/projects/index.vue',
  'portal/src/views/settle/index.vue',
  'src/components/ApBaseExpenseTodoPanel.vue',
  'src/components/ApInvoiceTab.vue',
  'src/components/ApReimList.vue',
  'src/components/ArInvoiceListPanel.vue',
  'src/components/BankBatchPanel.vue',
  'src/views/acctsubject/index.vue',
  'src/views/ap/index.vue',
  'src/views/ar/index.vue',
  'src/views/invoices/index.vue',
  'src/views/reconcile/index.vue',
  'src/views/reconcileexceptions/index.vue',
  'src/views/reim/index.vue',
  'src/views/timeline/index.vue',
  'src/views/approval/index.vue',
  'src/components/ApprovalTemplateList.vue',
  'src/components/FlowRecPanel.vue',
  'src/components/MyRequestsPanel.vue',
  'src/components/MyTodoPanel.vue',
  'src/views/demand/index.vue',
  'src/components/WorkReportQueryList.vue',
  'src/components/WorkReportList.vue',
  'src/components/OrgPositionPanel.vue',
  'src/components/OrgDeptPositionPanel.vue',
  'src/components/OrgJobPositionPanel.vue',
  'src/views/orgworkplace/WorkplaceListPane.vue',
  'src/views/adminasset/index.vue',
  'src/views/econtract/index.vue',
  'src/views/social/index.vue',
  'src/views/recruitment/index.vue',
  'src/views/recruitment/CandidateTab.vue',
  'src/views/recruitment/OfferTab.vue',
  'src/views/recruitment/TalentpoolTab.vue',
  'src/views/personnelcontract/index.vue',
  'src/views/personnelcontract/ContractLedgerTab.vue',
  'src/views/personnelintent/index.vue',
  'src/views/personnelprobation/index.vue',
  'src/views/personneldeparture/index.vue',
  'src/views/personneltransfer/index.vue',
  'src/views/personneldynamic/index.vue',
  'src/views/personnelcare/index.vue',
]

const SHARED_HEADER_FILTER_MODULES: readonly string[] = [
  'src/biz/tableFilter.ts',
  'src/composables/useTableHeaderFilter.ts',
  'src/composables/useServerTableFilter.ts',
  'src/components/oaTableTypes.ts',
  'src/components/oaTableBulk.ts',
  'src/components/OaTable.vue',
  'src/components/OaHeaderFilterTrigger.vue',
  'src/components/OaHeaderFilterPopover.vue',
  'src/components/OaHeaderFilterDatePanel.vue',
  'src/components/OaHeaderFilterNumPanel.vue',
  'src/components/OaActiveFilterBar.vue',
  'src/components/ListPane.vue',
]

describe('表头合并排序筛选防回潮守卫', () => {
  it('旧式 ListPane :filters 基线只减不增（新增必红，迁移后同步删条目）', () => {
    const actual = scanLegacyListPaneFilters()
    const fresh = actual.filter((f) => !LEGACY_LISTPANE_FILTER_BASELINE.includes(f))
    const migrated = LEGACY_LISTPANE_FILTER_BASELINE.filter((f) => !actual.includes(f))
    expect(fresh, `新增了旧式 ListPane :filters 页面（新页一律用 header-filter）:\n${fresh.join('\n')}`).toEqual([])
    expect(migrated, `以下页面已迁离旧式 :filters，请从 LEGACY_LISTPANE_FILTER_BASELINE 中删掉:\n${migrated.join('\n')}`).toEqual([])
  })

  it('已迁移标杆页禁止回潮旧式 :filters / #filter- / 顶栏 OaSelect', () => {
    for (const f of MIGRATED_HEADER_FILTER_PAGES) {
      const src = read(f)
      expect(src, f).toContain('header-filter')
      expect(src, f).not.toMatch(/<ListPane\b[\s\S]*?(?:\s|:)filters\s*=/)
      expect(src, f).not.toContain('#filter-')
      expect(src, f).not.toContain('<OaSelect')
      expect(src, f).not.toContain('<MultiSelect')
    }
  })

  it('ListPane.vue 已彻底移除旧式顶栏列筛选兼容分支（零双轨死代码）', () => {
    const src = read('src/components/ListPane.vue')
    expect(src).not.toContain('FilterItem')
    expect(src).not.toContain('FilterOption')
    expect(src).not.toContain('OaSelect')
    expect(src).not.toContain('OaDateField')
    expect(src).not.toMatch(/defineModel<[^>]*>\('values'/)
    expect(src).not.toContain('query: []')
    expect(src).not.toContain("startsWith('filter-')")
    expect(src).toContain('headerFilter: true')
  })

  it('业务列表 ListPane 禁止静默退出表头筛选（仅抽屉/弹窗/详情只读子表显式传 :header-filter="false"）', () => {
    const optOutAllow = new Set(['src/views/personneldetail/index.vue'])
    const files = [...listVue('src/views'), ...listVue('src/components'), ...listVue('portal/src/views')].sort()
    const bad = files.filter((f) => {
      if (f.startsWith('src/components/lab/') || /(?:Drawer|Modal)\.vue$/.test(f) || optOutAllow.has(f)) return false
      const tags = read(f).match(/<ListPane\b[\s\S]*?>/g) ?? []
      return tags.some((tag) => /:header-filter\s*=\s*['"]false['"]/.test(tag))
    })
    expect(bad).toEqual([])
  })

  it('公共表格/筛选底座无 Pinia / stores 依赖（门户共用安全）', () => {
    for (const f of SHARED_HEADER_FILTER_MODULES) {
      const src = read(f)
      expect(src, `${f} 不得引入 pinia`).not.toMatch(/from\s+['"]pinia['"]/)
      expect(src, `${f} 不得引入 stores/`).not.toMatch(/from\s+['"][^'"]*stores\//)
    }
  })
})
