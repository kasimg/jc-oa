// @vitest-environment jsdom
// 跨月对账异常与待办中心主站交互 (reconcile ticket 10):
// 列表渲染/筛选查询 (查询月切换仍保留历史未处理事项与处理记录)、详情抽屉 (事件/确认快照/统一时间线链接)、
// 权限点显隐、填写差异说明与财务确认走既有差异写端点并刷新列表/详情.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import type { Component } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/composables/useKeepAliveRefresh', () => ({
  useKeepAliveRefresh: (fn: () => void) => { fn() },
}))

vi.mock('@/data/reconcileExceptions', async () => {
  const { reactive } = await import('vue')
  return {
    EMPTY_RECONCILE_EXCEPTION_FILTERS: {
      kind: '', category: '', project: '', checkStatus: '', progressStatus: '',
      onlyOpen: '', month: '', asOf: '',
    },
    RECONCILE_EXCEPTION_ROWS: reactive<Record<string, unknown>[]>([]),
    RECONCILE_EXCEPTION_HIDDEN: reactive({ list: [] as string[], detail: [] as string[] }),
    RECONCILE_EXCEPTION_DETAIL: reactive<{ value: Record<string, unknown> | null }>({ value: null }),
    loadReconcileExceptions: vi.fn(),
    loadReconcileExceptionDetail: vi.fn(),
  }
})

vi.mock('@/data/reconDiff', () => ({
  explainReconDiff: vi.fn(),
  confirmReconDiff: vi.fn(),
  recheckReconDiff: vi.fn(),
}))

import ReconcileExceptionsPage from '@/views/reconcileexceptions/index.vue'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import FilterRail from '@/components/FilterRail.vue'
import {
  RECONCILE_EXCEPTION_DETAIL, RECONCILE_EXCEPTION_ROWS,
  loadReconcileExceptionDetail, loadReconcileExceptions,
} from '@/data/reconcileExceptions'
import { confirmReconDiff, explainReconDiff } from '@/data/reconDiff'
import { exceptionAsDiff } from '@/biz/reconcileExceptions'
import { timelineRowOf } from '@/data/bizTimeline'
import type { ReconcileException } from '@/data/reconcileExceptions'
import { useAuthStore } from '@/stores/auth'
import { toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const DIFF_ROW: ReconcileException = {
  key: 'INVOICE_DIFF:7', category: 'INVOICE_DIFF', categoryText: '逐票结算开票差异',
  kind: 'EXCEPTION', kindText: '异常', proj: 'PRJ-A', projectName: '项目A',
  projectCodes: ['PRJ-A'], customerName: '客户全称', customerShort: '客户简称',
  refType: 'invoice', refId: '7', docNo: 'INV-001', month: '2026-10', period: '',
  dueDate: '', overdueDays: null, checkStatus: '待确认', progressStatus: '处理中',
  basisVersion: 3, invoiceAmount: '100.00', linkedAmount: '100.01', diffAmount: '0.01',
  diffSide: '结算较高', confirmedDiff: '', explanation: '差异系结算录入尾差',
  explainedBy: '商务甲', explainedAt: '2026-12-01 10:00:00', confirmedBy: '', confirmedAt: '',
  confirmedReason: '', confirmedConclusion: '', receivableAmount: '', settleAmount: '',
  customerSettledAmount: '', overAmount: '', applyAmount: '', billAmount: '', paidAmount: '',
  unpaidAmount: '', supplierPaidAmount: '', supplierName: '', payerName: '', open: true,
  events: [{
    id: 'e1', eventType: 'EXPLAIN', eventText: '补充差异说明', fromCheckStatus: '待确认',
    toCheckStatus: '待确认', fromProgressStatus: '待处理', toProgressStatus: '处理中',
    basisVersion: 3, note: '差异系结算录入尾差', actorName: '商务甲', at: '2026-12-01 10:00:00',
  }],
  snapshots: [],
  timeline: [],
}

const OVERDUE_ROW: ReconcileException = {
  ...DIFF_ROW,
  key: 'INVOICE_OVERDUE:2', category: 'INVOICE_OVERDUE', categoryText: '已开票未回款（逾期）',
  kind: 'EXCEPTION', kindText: '异常', refType: 'receivable', refId: '2', docNo: 'INV-002',
  month: '2026-09', checkStatus: '', progressStatus: '', basisVersion: null,
  invoiceAmount: '', linkedAmount: '', diffAmount: '', diffSide: '', explanation: '',
  explainedBy: '', explainedAt: '', receivableAmount: '66.00', dueDate: '2026-10-10',
  overdueDays: 15, events: [], snapshots: [],
}

const TODO_ROW: ReconcileException = {
  ...DIFF_ROW,
  key: 'BILL_UNPAID:9', category: 'BILL_UNPAID', categoryText: '结算单未付清',
  kind: 'TODO', kindText: '待办', refType: 'bill', refId: '9', docNo: 'SB-009',
  month: '2026-11', checkStatus: '', progressStatus: '', basisVersion: null,
  invoiceAmount: '', linkedAmount: '', diffAmount: '', diffSide: '', explanation: '',
  explainedBy: '', explainedAt: '', billAmount: '200.00', paidAmount: '80.00',
  unpaidAmount: '120.00', supplierName: '供应商甲', events: [], snapshots: [],
}

const RECEIPT_ROW: ReconcileException = {
  ...DIFF_ROW,
  key: 'RECEIPT_DIFF:8', category: 'RECEIPT_DIFF', categoryText: '回款金额差异',
  kind: 'EXCEPTION', kindText: '异常', refType: 'invoice', refId: '8', docNo: 'INV-008',
  month: '2026-10', checkStatus: '', progressStatus: '', basisVersion: null,
  invoiceAmount: '99.99', linkedAmount: '', diffAmount: '0.01', diffSide: '',
  explanation: '', explainedBy: '', explainedAt: '', receivableAmount: '100.00',
  events: [], snapshots: [],
}

const DETAIL_ROW: ReconcileException = {
  ...DIFF_ROW,
  checkStatus: '已确认', progressStatus: '已确认',
  explanation: '差异系结算录入尾差', confirmedBy: '财务乙', confirmedAt: '2026-12-02 11:00:00',
  confirmedReason: '尾差属实可接受', confirmedConclusion: '接受差异', confirmedDiff: '0.01',
  snapshots: [{
    trailId: 't9', occurredOn: '2026-12-02', operatedAt: '2026-12-02 11:00:00',
    confirmedBy: '财务乙', confirmedAt: '2026-12-02 11:00:00', reason: '尾差属实可接受',
    conclusion: '接受差异', diff: '0.01', ruleVersion: 'RECON_DIFF_V1',
    documents: [{ docType: 'sales_invoice', docTypeText: '销项发票', docId: '7', docCode: 'INV-001', docVersion: 2 }],
    relations: null,
    basis: { formula: '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计' },
    amounts: [{ label: '结算开票差额', field: 'diffAmount', value: '0.01', sensitivity: 'AMOUNT', masked: false }],
  }],
  timeline: [timelineRowOf({
    id: 'tl1', kind: 'CONFIRM_SNAPSHOT', kindText: '对账确认快照', action: 'CONFIRM', actionText: '确认',
    docType: 'reconcile_confirm', docTypeText: '对账确认', docId: '1', docCode: 'INV-001',
    docVersion: 1, projectCode: 'PRJ-A', projectName: '项目A', projectCodes: ['PRJ-A'],
    occurredOn: '2026-12-02', operatedAt: '2026-12-02 11:00:00', actorName: '财务乙',
    reason: '确认差异',
  })],
}

function button(host: HTMLElement, text: string): HTMLButtonElement | undefined {
  return [...host.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes(text))
}

async function mountPage(can: string[] = ['reconcile.explain', 'reconcile.confirm']) {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const pinia = createPinia()
  setActivePinia(pinia)
  const auth = useAuthStore()
  auth.adopt({ user: 'u1', name: '测试账号', role: '测试', can })
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/reconcileexceptions', name: 'reconcileexceptions', component: { render: () => null } },
      { path: '/timeline', name: 'timeline', component: { render: () => null } },
    ],
  })
  await router.push('/reconcileexceptions')
  await router.isReady()
  const Shell = defineComponent({
    setup() {
      const topbar = provideTopbarActions()
      const rail = provideFilterRail()
      return () => h('div', [
        h(TopbarActionsBar, { actions: topbar.actions.value }),
        rail.config.value ? h(FilterRail, { config: rail.config.value }) : null,
        h(ReconcileExceptionsPage as Component),
      ])
    },
  })
  const app = createApp(Shell)
  app.use(pinia)
  app.use(router)
  app.mount(host)
  await flushPromises()
  await nextTick()
  return { host, router, unmount: () => { app.unmount(); host.remove() } }
}

function clickRow(host: HTMLElement, index = 0): void {
  const rows = host.querySelectorAll('tbody tr')
  ;(rows[index] as HTMLElement | undefined)?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
}

beforeEach(() => {
  vi.mocked(loadReconcileExceptions).mockReset()
  vi.mocked(loadReconcileExceptionDetail).mockReset()
  vi.mocked(explainReconDiff).mockReset()
  vi.mocked(confirmReconDiff).mockReset()
  RECONCILE_EXCEPTION_ROWS.splice(0, RECONCILE_EXCEPTION_ROWS.length, DIFF_ROW, OVERDUE_ROW, TODO_ROW)
  RECONCILE_EXCEPTION_DETAIL.value = null
  localStorage.clear()
})

afterEach(() => {
  document.body.innerHTML = ''
  toasts.splice(0, toasts.length)
  vi.clearAllMocks()
})

describe('对账异常中心列表与筛选', () => {
  it('首挂按当前筛选真拉列表; 待办与异常分开展示金额/进度/约定回款; 切换查询月仍保留历史事项与处理记录', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    const m = await mountPage()
    expect(loadReconcileExceptions).toHaveBeenCalledTimes(1)
    expect(vi.mocked(loadReconcileExceptions).mock.calls[0]?.[0]).toMatchObject({
      kind: '', category: '', project: '', checkStatus: '', progressStatus: '', onlyOpen: '', month: '',
    })
    const text = m.host.textContent ?? ''
    // 常规页不再重复渲染与面包屑同名的 h1「对账异常中心」，仅断言页面业务内容与操作
    expect(text).not.toContain('对账异常中心')
    for (const s of ['刷新', '逐票结算开票差异', 'INV-001', '结算开票差额 0.01', '待确认', '处理中',
      '已开票未回款（逾期）', 'INV-002', '未回款金额 66.00', '逾期 15 天', '结算单未付清', 'SB-009',
      '未付清金额 120.00', '异常', '待办']) {
      expect(text).toContain(s)
    }

    const searchInput = m.host.querySelector('[data-test="filter-rail-search"] input') as HTMLInputElement
    searchInput.value = 'PRJ-A'
    searchInput.dispatchEvent(new Event('input'))
    searchInput.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await nextTick()
    const monthInput = m.host.querySelector('input[placeholder="查询月 YYYY-MM"]') as HTMLInputElement
    monthInput.value = '2027-01'
    monthInput.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '查询')!.click()
    await flushPromises()
    expect(loadReconcileExceptions).toHaveBeenCalledTimes(2)
    expect(vi.mocked(loadReconcileExceptions).mock.calls[1]?.[0]).toMatchObject({
      month: '2027-01',
    })
    // 换查询月后历史未处理事项与处理记录仍在列表 (服务端按非月份口径返回, 前端不裁历史)
    expect(m.host.textContent).toContain('INV-001')
    expect(m.host.textContent).toContain('INV-002')
    expect(m.host.textContent).toContain('SB-009')
    // 仅看未关闭快捷开关与表头交叉分面联动
    button(m.host, '仅看未关闭')!.click()
    await flushPromises()
    expect(loadReconcileExceptions).toHaveBeenCalledTimes(3)
    expect(vi.mocked(loadReconcileExceptions).mock.calls[2]?.[0]).toMatchObject({
      onlyOpen: 'true', month: '2027-01',
    })
    m.unmount()
  })
})

describe('对账异常中心详情 (事件/确认快照/统一时间线)', () => {
  it('回款金额差异行展示发票金额/实际到账/差额, 详情提供原发票跳转', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    vi.mocked(loadReconcileExceptionDetail).mockImplementation(async () => {
      RECONCILE_EXCEPTION_DETAIL.value = RECEIPT_ROW
    })
    const m = await mountPage([])
    RECONCILE_EXCEPTION_ROWS.splice(0, RECONCILE_EXCEPTION_ROWS.length, RECEIPT_ROW)
    await flushPromises()
    await nextTick()
    expect(m.host.textContent).toContain('回款金额差异')
    expect(m.host.textContent).toContain('到账差额 0.01')
    clickRow(m.host, 0)
    await flushPromises()
    await nextTick()
    const text = m.host.textContent ?? ''
    for (const s of ['发票价税合计：99.99', '实际到账金额：100.00', '到账差额：0.01']) {
      expect(text).toContain(s)
    }
    const link = [...m.host.querySelectorAll('a')].find((a) => (a.textContent ?? '').includes('查看原发票详情'))
    expect(link?.getAttribute('href')).toBe('/ar?tab=invoices&doc=8')
    expect(button(m.host, '填写差异说明')).toBeUndefined()
    expect(button(m.host, '财务确认')).toBeUndefined()
    m.unmount()
  })

  it('行点击拉详情并展示金额/说明/确认/快照/处理记录/时间线, 提供统一时间线跳转', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    vi.mocked(loadReconcileExceptionDetail).mockImplementation(async (key: string) => {
      RECONCILE_EXCEPTION_DETAIL.value = key === 'INVOICE_DIFF:7' ? DETAIL_ROW : null
    })
    const m = await mountPage(['reconcile.explain', 'reconcile.confirm'])
    clickRow(m.host, 0)
    await flushPromises()
    await nextTick()
    expect(loadReconcileExceptionDetail).toHaveBeenCalledWith('INVOICE_DIFF:7', expect.objectContaining({ month: '' }))
    const text = m.host.textContent ?? ''
    for (const s of ['事项信息', '项目A（PRJ-A）', '客户全称', '差异说明', '差异系结算录入尾差',
      '财务确认', '财务乙', '接受差异', '尾差属实可接受', '确认快照 #1', '销项发票 INV-001（v2）',
      '结算开票差额', '0.01', 'RECON_DIFF_V1', '结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计',
      '处理记录', '补充差异说明', '统一业务时间线（1）', '对账确认', '确认差异']) {
      expect(text).toContain(s)
    }
    expect(button(m.host, '填写差异说明')).toBeUndefined() // 已确认差异不再出说明/确认钮
    expect(button(m.host, '财务确认')).toBeUndefined()
    const link = [...m.host.querySelectorAll('a')].find((a) => (a.textContent ?? '').includes('查看统一业务时间线'))
    expect(link?.getAttribute('href')).toBe('/timeline?project=PRJ-A&doc=INV-001')
    m.unmount()
  })
})

describe('对账异常中心权限点与差异动作', () => {
  it('待确认差异按权限点显露填写说明/财务确认; 无点均不显露', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    vi.mocked(loadReconcileExceptionDetail).mockImplementation(async () => {
      RECONCILE_EXCEPTION_DETAIL.value = DIFF_ROW
    })
    const onlyExplain = await mountPage(['reconcile.explain'])
    clickRow(onlyExplain.host, 0)
    await flushPromises()
    await nextTick()
    expect(button(onlyExplain.host, '填写差异说明')).toBeTruthy()
    expect(button(onlyExplain.host, '财务确认')).toBeUndefined()
    onlyExplain.unmount()

    RECONCILE_EXCEPTION_DETAIL.value = null
    const onlyConfirm = await mountPage(['reconcile.confirm'])
    clickRow(onlyConfirm.host, 0)
    await flushPromises()
    await nextTick()
    expect(button(onlyConfirm.host, '填写差异说明')).toBeUndefined()
    expect(button(onlyConfirm.host, '财务确认')).toBeTruthy()
    onlyConfirm.unmount()

    RECONCILE_EXCEPTION_DETAIL.value = null
    const noPoint = await mountPage([])
    clickRow(noPoint.host, 0)
    await flushPromises()
    await nextTick()
    expect(button(noPoint.host, '填写差异说明')).toBeUndefined()
    expect(button(noPoint.host, '财务确认')).toBeUndefined()
    noPoint.unmount()
  })

  it('填写差异说明走既有差异写端点并刷新列表与详情', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    vi.mocked(loadReconcileExceptionDetail).mockImplementation(async () => {
      RECONCILE_EXCEPTION_DETAIL.value = DIFF_ROW
    })
    vi.mocked(explainReconDiff).mockResolvedValue({
      ...exceptionAsDiff(DIFF_ROW),
      explanation: '已核对结算期拆分',
    })
    const m = await mountPage(['reconcile.explain'])
    clickRow(m.host, 0)
    await flushPromises()
    await nextTick()
    button(m.host, '填写差异说明')!.click()
    await nextTick()
    const note = m.host.querySelector('textarea[aria-label="差异说明"]') as HTMLTextAreaElement
    note.value = '已核对结算期拆分'
    note.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '保存说明')!.click()
    await flushPromises()
    expect(explainReconDiff).toHaveBeenCalledWith('7', '已核对结算期拆分')
    expect(toasts.some((t) => t.msg.includes('差异说明已保存'))).toBe(true)
    expect(loadReconcileExceptions).toHaveBeenCalledTimes(2)
    expect(loadReconcileExceptionDetail).toHaveBeenCalledTimes(2)
    m.unmount()
  })

  it('财务确认提交打开时的核对依据版本/原因/结论并刷新列表与详情', async () => {
    vi.mocked(loadReconcileExceptions).mockResolvedValue(undefined)
    vi.mocked(loadReconcileExceptionDetail).mockImplementation(async () => {
      RECONCILE_EXCEPTION_DETAIL.value = DIFF_ROW
    })
    vi.mocked(confirmReconDiff).mockResolvedValue({
      ...exceptionAsDiff(DIFF_ROW),
      checkStatus: '已确认',
      progressStatus: '已确认',
    })
    const m = await mountPage(['reconcile.confirm'])
    clickRow(m.host, 0)
    await flushPromises()
    await nextTick()
    button(m.host, '财务确认')!.click()
    await nextTick()
    const reason = m.host.querySelector('input[aria-label="差异确认原因"]') as HTMLInputElement
    reason.value = '尾差属实'
    reason.dispatchEvent(new Event('input'))
    await nextTick()
    button(m.host, '确认差异')!.click()
    await flushPromises()
    expect(confirmReconDiff).toHaveBeenCalledWith('7', 3, '尾差属实', '接受差异')
    expect(toasts.some((t) => t.msg.includes('财务确认'))).toBe(true)
    expect(loadReconcileExceptions).toHaveBeenCalledTimes(2)
    expect(loadReconcileExceptionDetail).toHaveBeenCalledTimes(2)
    m.unmount()
  })
})
