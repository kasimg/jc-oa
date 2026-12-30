// @vitest-environment jsdom
// 结算聚合面板 (§3.1 前端行): 商务/PM 两分支 (调 /settleBizSummary vs /settleProjectSummary, 列显隐),
// 组头+执行环节+展开明细 (客户/供应商双小表), 未录入=未录入/—, 未归类组, 失败态, 门户不请求聚合。
// + 详情抽屉非门户按是否商务负责人分支挂面板。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  patch: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  upload: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: null }),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createPinia } from 'pinia'
import SettleSummaryPanel from '@/components/SettleSummaryPanel.vue'
import SettleDetailBizBar from '@/components/SettleDetailBizBar.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import { get } from '@/api/http'
import { PROJECTS, type Project } from '@/data/projects'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'
import type { SettleApply } from '@/data/settles'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'
const apps: Array<{ app: App, el: HTMLDivElement }> = []

function login(s: Record<string, unknown>): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify(s))
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountPanel(props: { project: string, month: string, biz: boolean }): HTMLDivElement {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(SettleSummaryPanel, props)
  app.mount(el)
  apps.push({ app, el })
  return el
}

function textOf(el: HTMLElement): string {
  return el.textContent ?? ''
}

function headersOf(el: HTMLElement): string[] {
  return [...el.querySelectorAll('thead th')].map((x) => (x.textContent ?? '').trim())
}

function topRows(el: HTMLElement): HTMLTableRowElement[] {
  const table = el.querySelector('table.tbl')
  if (!table) return []
  return [...table.querySelectorAll<HTMLTableRowElement>('tbody > tr')]
}

function rowWith(el: HTMLElement, text: string): HTMLTableRowElement {
  const tr = topRows(el).find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到行「${text}」`)
  return tr
}

function stageRow(el: HTMLElement, stage: string): HTMLTableRowElement {
  const tr = topRows(el).find((r) => (r.querySelector('td')?.textContent ?? '').trim() === stage)
  if (!tr) throw new Error(`找不到执行环节行「${stage}」`)
  return tr
}

async function clickExpand(el: HTMLElement, stage: string): Promise<void> {
  const tr = stageRow(el, stage)
  const btn = tr.querySelector<HTMLButtonElement>('button[aria-label="展开"]')
  if (!btn) throw new Error(`行「${stage}」找不到展开钮`)
  btn.click()
  await tick()
}

function summaryResponse(url: string, rows: unknown): { code: string, message: string, data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows: url.includes('Summary') ? rows : [] } }
}

const BIZ_SUMMARY = {
  project: 'PRJ-X',
  projectName: 'X项目',
  month: '2026-12',
  supplierTotal: 1500,
  pendingTotal: 600,
  customerEntered: true,
  customerTotal: 2000,
  diff: 500,
  balance: 500,
  groups: [
    {
      customerStageId: '1',
      customerStageName: '数据采集+标注',
      supplierAmount: 1200,
      pendingAmount: 450,
      customerAmount: 2000,
      diff: 800,
      stages: [
        {
          stage: '标注',
          supplierAmount: 1200,
          pendingAmount: 450,
          customerAmount: 2000,
          diff: 800,
          supplierLines: [
            { sup: 'S-001', supplierName: '成都云标', applyCode: 'SA-1', type: '内容审核', unit: '条', qty: 1000, price: 1, amount: 1000 },
            { sup: 'S-002', supplierName: '西安数联', applyCode: 'SA-2', type: '内容审核', unit: '条', qty: 200, price: 1, amount: 200 },
          ],
          customerLines: [{ type: '内容审核', unit: '条', qty: 1000, ar: 2, amount: 2000, remark: '客户核对' }],
        },
      ],
    },
    {
      customerStageId: '',
      customerStageName: '未归类',
      supplierAmount: 300,
      pendingAmount: 150,
      customerAmount: 0,
      diff: -300,
      stages: [
        {
          stage: '抽检',
          supplierAmount: 300,
          pendingAmount: 150,
          customerAmount: 0,
          diff: -300,
          supplierLines: [
            { sup: 'S-003', supplierName: '数点科技', applyCode: 'SA-3', type: '抽检', unit: '条', qty: 300, price: 1, amount: 300 },
          ],
          customerLines: [],
        },
      ],
    },
  ],
}

const PENDING_ONLY_SUMMARY = {
  project: 'PRJ-X',
  projectName: 'X项目',
  month: '2026-12',
  supplierTotal: 0,
  pendingTotal: 553619.67,
  customerEntered: true,
  customerTotal: 285600,
  diff: 285600,
  balance: 285600,
  groups: [
    {
      customerStageId: '5',
      customerStageName: '标注+质检',
      supplierAmount: 0,
      pendingAmount: 553619.67,
      customerAmount: 285600,
      diff: 285600,
      stages: [
        {
          stage: '标注',
          supplierAmount: 0,
          pendingAmount: 427012.85,
          customerAmount: 285600,
          diff: 285600,
          supplierLines: [],
          customerLines: [{ type: '关键帧抽取', unit: '帧', qty: 68000, ar: 4.2, amount: 285600, remark: '主线' }],
        },
      ],
    },
  ],
}

const PM_SUMMARY = {
  project: 'PRJ-X',
  projectName: 'X项目',
  month: '2026-12',
  supplierTotal: 1500,
  groups: [
    {
      customerStageId: '1',
      customerStageName: '数据采集+标注',
      supplierAmount: 1500,
      stages: [
        {
          stage: '标注',
          supplierAmount: 1500,
          supplierLines: [
            { sup: 'S-001', supplierName: '成都云标', applyCode: 'SA-1', type: '内容审核', unit: '条', qty: 1000, price: 1, amount: 1000 },
          ],
        },
      ],
    },
  ],
}

const NOT_ENTERED = {
  project: 'PRJ-X',
  projectName: 'X项目',
  month: '2026-12',
  supplierTotal: 1200,
  customerEntered: false,
  customerTotal: null,
  diff: null,
  groups: [
    {
      customerStageId: '1',
      customerStageName: '数据采集+标注',
      supplierAmount: 1200,
      customerAmount: null,
      diff: null,
      stages: [
        {
          stage: '标注',
          supplierAmount: 1200,
          customerAmount: null,
          diff: null,
          supplierLines: [
            { sup: 'S-001', supplierName: '成都云标', applyCode: 'SA-1', type: '内容审核', unit: '条', qty: 1000, price: 1.2, amount: 1200 },
          ],
          customerLines: [],
        },
      ],
    },
  ],
}

function applyFixture(): SettleApply {
  return {
    id: 'SA-T-1', at: '2026-12-01 10:00', pm: '沈枭雄', sup: 'S001', supplierName: '成都云标',
    proj: 'PRJ-X', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
    state: '待商务审批', ver: 1, note: '', steps: [], attachments: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
  } as unknown as SettleApply
}

const projectFixture = {
  id: 'PRJ-X', name: 'X项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', createdAt: '2026-01-01', parties: [], pricing: [],
  stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } })
  clearToasts()
  PROJECTS.splice(0, PROJECTS.length)
})

afterEach(() => {
  for (const m of apps.splice(0)) {
    m.app.unmount()
    m.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
  PROJECTS.splice(0, PROJECTS.length)
})

describe('SettleSummaryPanel 商务视角', () => {
  it('调 /settleBizSummary, 含客户/供应商/差额列; 组头+执行环节行; 展开见客户明细与供应商明细; 未归类组可见', async () => {
    getMock.mockImplementation(async (url: unknown) => summaryResponse(String(url), BIZ_SUMMARY))
    const el = mountPanel({ project: 'PRJ-X', month: '2026-12', biz: true })
    await tick()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toEqual(['/settleBizSummary?project=PRJ-X&month=2026-12'])
    expect(headersOf(el)).toEqual(['客户环节 / 执行环节', '客户结算（应收）', '已结算（应付）', '待结算（审批中）', '含待结算合计', '双侧差额（应收−已结算）', '明细'])
    const footText = el.querySelector('table.tbl > tfoot')?.textContent ?? ''
    expect(footText).toContain('全月合计')
    expect(footText).toContain('2,000.00')
    expect(footText).toContain('1,500.00')
    expect(footText).toContain('600.00')
    expect(footText).toContain('2,100.00')
    expect(footText).toContain('+500.00')
    expect(textOf(el)).toContain('已结算（应付） 1,500.00')
    expect(textOf(el)).toContain('待结算（审批中） 600.00')
    expect(textOf(el)).toContain('含待结算合计 2,100.00')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('2,000.00')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('1,200.00')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('450.00')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('1,650.00')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('+800.00')
    expect(textOf(rowWith(el, '未归类'))).toContain('未归类')
    expect(textOf(rowWith(el, '未归类'))).toContain('-300.00')
    await clickExpand(el, '标注')
    const expanded = el.querySelector('.oa-expand-row')
    expect(expanded?.textContent ?? '').toContain('客户明细')
    expect(expanded?.textContent ?? '').toContain('已结算供应商明细')
    expect(expanded?.textContent ?? '').toContain('成都云标')
    expect(expanded?.textContent ?? '').toContain('西安数联')
    expect(expanded?.textContent ?? '').toContain('SA-1')
    expect(expanded?.textContent ?? '').toContain('客户核对')
    expect(expanded?.textContent ?? '').toContain('2,000.00')
  })

  it('未录客户结算: 客户列显「未录入」, 差额「—」, 展开提示未录入但供应商明细照常', async () => {
    getMock.mockImplementation(async (url: unknown) => summaryResponse(String(url), NOT_ENTERED))
    const el = mountPanel({ project: 'PRJ-X', month: '2026-12', biz: true })
    await tick()
    const groupRow = rowWith(el, '数据采集+标注')
    expect(textOf(groupRow)).toContain('未录入')
    expect(textOf(groupRow)).toContain('—')
    expect(textOf(stageRow(el, '标注'))).toContain('未录入')
    await clickExpand(el, '标注')
    const expanded = el.querySelector('.oa-expand-row')
    expect(expanded?.textContent ?? '').toContain('本月客户结算未录入')
    expect(expanded?.textContent ?? '').toContain('成都云标')
  })

  it('读口失败显原句错误, 点重试后恢复渲染', async () => {
    let fail = true
    getMock.mockImplementation(async (url: unknown) => {
      if (String(url).includes('Summary')) {
        if (fail) return { code: 'STL-9999', message: '聚合服务暂时不可用', data: null }
        return summaryResponse(String(url), BIZ_SUMMARY)
      }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    const el = mountPanel({ project: 'PRJ-X', month: '2026-12', biz: true })
    await tick()
    expect(textOf(el)).toContain('聚合服务暂时不可用')
    fail = false
    const btn = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => (b.textContent ?? '').trim() === '重试')
    expect(btn).toBeTruthy()
    btn?.click()
    await tick()
    expect(textOf(el)).toContain('数据采集+标注')
    expect(textOf(el)).not.toContain('聚合服务暂时不可用')
  })
})

describe('SettleSummaryPanel PM 视角', () => {
  it('调 /settleProjectSummary, 无客户列; 展开只有供应商明细', async () => {
    getMock.mockImplementation(async (url: unknown) => summaryResponse(String(url), PM_SUMMARY))
    const el = mountPanel({ project: 'PRJ-X', month: '2026-12', biz: false })
    await tick()
    expect(getMock.mock.calls.map((c) => String(c[0]))).toEqual(['/settleProjectSummary?project=PRJ-X&month=2026-12'])
    expect(headersOf(el)).toEqual(['客户环节 / 执行环节', '已结算（应付）', '待结算（审批中）', '含待结算合计', '明细'])
    expect(headersOf(el)).not.toContain('客户结算（应收）')
    expect(headersOf(el)).not.toContain('双侧差额（应收−已结算）')
    expect(textOf(rowWith(el, '数据采集+标注'))).toContain('1,500.00')
    await clickExpand(el, '标注')
    const expanded = el.querySelector('.oa-expand-row')
    expect(expanded?.textContent ?? '').toContain('已结算供应商明细')
    expect(expanded?.textContent ?? '').not.toContain('客户明细')
    expect(expanded?.textContent ?? '').toContain('成都云标')
  })
})

describe('SettleDetailBizBar 拆分已结算/待结算/含待结算合计', () => {
  it('仅有审批中待结算时: 顶栏与展开表均分列展示, 且空明细提示区分待结算与无数据', async () => {
    getMock.mockImplementation(async (url: unknown) => summaryResponse(String(url), PENDING_ONLY_SUMMARY))
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(SettleDetailBizBar, { project: 'PRJ-X', months: ['2026-12'] })
    app.mount(el)
    apps.push({ app, el })
    await tick()
    expect(textOf(el)).toContain('应收 285,600.00')
    expect(textOf(el)).toContain('已结算 0.00')
    expect(textOf(el)).toContain('待结算 553,619.67')
    expect(textOf(el)).toContain('差额 +285,600.00')
    // 顶栏精简为一行：与待结算相同的含待结算合计、与差额相同的结余不在顶栏重复展示
    expect(textOf(el)).not.toContain('含待结算合计')
    expect(textOf(el)).not.toContain('结余')
    el.querySelector<HTMLElement>('[role="button"]')!.click()
    await tick()
    expect(headersOf(el)).toEqual(['客户环节 / 执行环节', '客户结算（应收）', '已结算（应付）', '待结算（审批中）', '含待结算合计', '双侧差额（应收−已结算）', '明细'])
    const mainFoot = el.querySelector('table.tbl > tfoot')?.textContent ?? ''
    expect(mainFoot).toContain('全月合计')
    expect(mainFoot).toContain('285,600.00')
    expect(mainFoot).toContain('0.00')
    expect(mainFoot).toContain('553,619.67')
    expect(mainFoot).toContain('+285,600.00')
    expect(textOf(rowWith(el, '标注+质检'))).toContain('0.00')
    expect(textOf(rowWith(el, '标注+质检'))).toContain('553,619.67')
    await clickExpand(el, '标注')
    const expandedEl = el.querySelector('.oa-expand-row')!
    expect(expandedEl.textContent ?? '').toContain('客户侧合计')
    expect(expandedEl.textContent ?? '').toContain('当前仅有审批中待结算金额，暂无已结算明细')
  })
})

describe('SettleDetailModal 挂载聚合面板 (非门户)', () => {
  function mountDetail(props: Record<string, unknown>): HTMLDivElement {
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp(SettleDetailModal as never, props)
    app.use(createPinia())
    app.mount(el)
    apps.push({ app, el })
    return el
  }

  it('门户形态不请求聚合接口, 不显示聚合区块', async () => {
    getMock.mockImplementation(async () => ({ code: 'OK', message: 'ok', data: { rows: [] } }))
    const el = mountDetail({ apply: applyFixture(), portal: true })
    await tick()
    const urls = getMock.mock.calls.map((c) => String(c[0]))
    expect(urls.some((u) => u.includes('Summary'))).toBe(false)
    expect(textOf(el)).not.toContain('结算聚合')
  })

  it('商务负责人 (项目 biz_owners 含本人) 调 /settleBizSummary; 非商务 PM 与门户零块 (2026-12-21 批次抽屉: 聚合仅 biz 出)', async () => {
    PROJECTS.push(projectFixture)
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.includes('Summary')) {
        return summaryResponse(u, u.includes('Biz') ? BIZ_SUMMARY : PM_SUMMARY)
      }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    login({ user: 'bai', name: '白慧娟', role: '商务专员', can: [] })
    const bizEl = mountDetail({ apply: applyFixture() })
    await tick()
    expect(textOf(bizEl)).toContain('结算聚合')
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/settleBizSummary?project=PRJ-X&month=2026-12')
    expect(getMock.mock.calls.map((c) => String(c[0]))).not.toContain('/settleProjectSummary?project=PRJ-X&month=2026-12')
    for (const m of apps.splice(0)) {
      m.app.unmount()
      m.el.remove()
    }
    localStorage.removeItem(SESSION_KEY)
    getMock.mockClear()
    login({ user: 'shen', name: '沈枭雄', role: '项目经理', can: [] })
    const pmEl = mountDetail({ apply: applyFixture() })
    await tick()
    expect(textOf(pmEl)).not.toContain('结算聚合')
    expect(getMock.mock.calls.map((c) => String(c[0]))).not.toContain('/settleProjectSummary?project=PRJ-X&month=2026-12')
    expect(getMock.mock.calls.map((c) => String(c[0]))).not.toContain('/settleBizSummary?project=PRJ-X&month=2026-12')
  })
})
