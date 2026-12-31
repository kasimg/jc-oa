// @vitest-environment jsdom
// 主业务基础域表头合并排序筛选与交叉分面联动测试 (Ticket 04 / ADR 0018):
// ① 客户列表行业 multi 拆值 + 客户详情「应收余额」指标卡快捷下钻与表头候选项联动收窄；
// ② 供应商详情项目参与记录 multi 标签筛选与表底合计跟随、承接与结算三表独立分面；
// ③ 询报价记录、历史计价台账与项目计价明细受字段 ACL 隐藏列不可渲染不可筛选排序；
// ④ 历史计价台账服务端日期范围参数 (from/to) 与前端表头交叉分面协同联动；
// ⑤ 项目日报勾选在改筛选时清空、仅改排序时保留。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
  fetchBlob: vi.fn(),
}))

import { KeepAlive, createApp, h, nextTick, type App, type Component } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import CustomersPage from '@/views/customers/index.vue'
import CustomerDetailPage from '@/views/customer/index.vue'
import InquiryPage from '@/views/inquiry/index.vue'
import PricingHistoryPage from '@/views/pricinghistory/index.vue'
import SupplierProjLogTab from '@/components/SupplierProjLogTab.vue'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import ProjPricingTab from '@/components/ProjPricingTab.vue'
import { get } from '@/api/http'
import { PT } from '@/permPoints'
import { vOaTip } from '@/components/oaTip'
import { CUSTOMERS, ensureCustomersBoot, resetCustomersBoot } from '@/data/customers'
import { PROJECTS, PROJ_HIDDEN_FIELDS, type Project } from '@/data/projects'
import { INVOICES } from '@/data/invoices'
import { RECEIVABLES } from '@/data/receivables'
import { SETTLE_APPLIES } from '@/data/settles'
import { INQUIRIES, INQUIRY_HIDDEN } from '@/data/inquiries'
import { PRICING_HISTORY_HIDDEN, PRICING_HISTORY_ROWS, pricingHistoryRowOf } from '@/data/pricingHistory'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

interface Host { el: HTMLDivElement; app: App; router?: Router }
const hosts: Host[] = []

function login(can: string[] = []): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '商务', can }))
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

async function mountView(cmp: Component, props: Record<string, unknown> = {}, routePath = '/'): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', component: { template: '<div />' } },
      { path: '/customers', name: 'customers', component: { template: '<div />' } },
      { path: '/customer/:id', name: 'customer-detail', component: cmp as never },
      { path: '/project/:id', name: 'project-detail', component: { template: '<div />' } },
      { path: '/inquiry', name: 'inquiry', component: cmp as never },
      { path: '/pricinghistory', name: 'pricinghistory', component: cmp as never },
    ],
  })
  await router.push(routePath)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(KeepAlive, null, { default: () => h(cmp, props) }) })
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

function triggerOf(el: HTMLElement, colKey: string): HTMLElement {
  const trg = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trg) throw new Error(`找不到列头触发器「${colKey}」`)
  return trg
}

function popover(): HTMLElement {
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')
  if (!pop) throw new Error('表头浮层未打开')
  return pop
}

async function pickOaDate(trigger: HTMLElement, ymd: string): Promise<void> {
  trigger.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  if (!pop) throw new Error('自绘日期弹层未打开')
  const [targetY, targetM] = ymd.split('-').map(Number)
  const match = /(\d{4})年\s*(\d{1,2})月/.exec(pop.textContent ?? '')
  if (!match) throw new Error(`无法解析日期弹层年月: ${pop.textContent}`)
  const diff = (targetY! - Number(match[1])) * 12 + (targetM! - Number(match[2]))
  const stepLabel = diff > 0 ? '下个月' : '上个月'
  for (let i = 0; i < Math.abs(diff); i++) {
    const stepBtn = pop.querySelector<HTMLButtonElement>(`button[aria-label="${stepLabel}"]`)
    if (!stepBtn) throw new Error(`找不到「${stepLabel}」按钮`)
    stepBtn.click()
  }
  if (diff !== 0) await tick()
  const dayBtn = pop.querySelector<HTMLButtonElement>(`button[data-date="${ymd}"]`)
  if (!dayBtn) throw new Error(`日期弹层中找不到 ${ymd}`)
  dayBtn.click()
  await tick()
}

async function checkOptionAndConfirm(colEl: HTMLElement, optionText: string): Promise<void> {
  colEl.click()
  await tick()
  const pop = popover()
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => l.textContent?.includes(optionText))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`浮层中找不到选项「${optionText}」; 实有: ${pop.textContent}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')
  if (!okBtn) throw new Error('浮层中找不到「确定」按钮')
  okBtn.click()
  await tick()
}

beforeEach(() => {
  login()
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } } as never)
  clearToasts()
})

afterEach(() => {
  for (const hst of hosts.splice(0)) hst.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  INQUIRIES.splice(0)
  INQUIRY_HIDDEN.list = []
  PRICING_HISTORY_ROWS.splice(0)
  PRICING_HISTORY_HIDDEN.list = []
  for (const k of Object.keys(PROJ_HIDDEN_FIELDS)) delete PROJ_HIDDEN_FIELDS[k]
  clearToasts()
})

describe('客户列表与客户详情指标卡下钻联动', () => {
  it('客户列表撤除旧下拉，行业 multi 拆单值筛选并联动状态分面', async () => {
    getMock.mockResolvedValue({
      code: 'OK',
      message: 'ok',
      data: {
        rows: [
          { id: 'C1', code: 'K-1', name: '甲客户有限公司', short: '甲客户', industry: '语音,视觉', status: '启用', invoices: [] },
          { id: 'C2', code: 'K-2', name: '乙客户有限公司', short: '乙客户', industry: '语音', status: '停用', invoices: [] },
          { id: 'C3', code: 'K-3', name: '丙客户有限公司', short: '丙客户', industry: '自动驾驶', status: '启用', invoices: [] },
        ],
      },
    } as never)
    login([PT['customer.tab.all']])
    resetCustomersBoot()
    await ensureCustomersBoot()

    const host = await mountView(CustomersPage, {}, '/customers')
    expect(host.el.querySelectorAll('.oas')).toHaveLength(0)

    await checkOptionAndConfirm(triggerOf(host.el, 'industry'), '语音')
    expect(host.el.textContent).toContain('甲客户')
    expect(host.el.textContent).toContain('乙客户')
    expect(host.el.textContent).not.toContain('丙客户')

    // 点开状态列: 仍有 启用(1) 与 停用(1)
    triggerOf(host.el, 'status').click()
    await tick()
    const stPop = popover()
    expect(stPop.textContent).toContain('启用')
    expect(stPop.textContent).toContain('停用')
  })

  it('客户详情点击「应收余额」KPI 卡下钻开票签，自动激活收款状态筛选并收窄发票号候选项', async () => {
    const keepCusts = [...CUSTOMERS]
    const keepInvs = [...INVOICES]
    const keepRecs = [...RECEIVABLES]
    try {
      const custRow = { id: 'C-KPI', code: 'K-KPI', name: '指标客户', short: '指标客户', industry: '语音', status: '启用', contacts: [], bizOwners: [], invoices: [], note: '' }
      const invRows = [
        { no: 'INV-UNPAID', dir: '销项', customer: 'C-KPI', date: '2026-10-01', proj: 'P1', type: '专票', amount: 1000, pay: '未收款' },
        { no: 'INV-PAID', dir: '销项', customer: 'C-KPI', date: '2026-10-02', proj: 'P1', type: '普票', amount: 2000, pay: '已收款' },
      ]
      const recRows = [
        { id: 'R1', customer: 'C-KPI', proj: 'P1', amount: 1000, state: '未回款', due: '2026-10-15' },
      ]
      getMock.mockImplementation(async (url: unknown) => {
        const u = String(url)
        if (u.startsWith('/customers')) return { code: 'OK', message: 'ok', data: { rows: [custRow] } } as never
        if (u.startsWith('/invoices')) return { code: 'OK', message: 'ok', data: { rows: invRows } } as never
        if (u.startsWith('/receivables')) return { code: 'OK', message: 'ok', data: { rows: recRows } } as never
        return { code: 'OK', message: 'ok', data: { rows: [] } } as never
      })
      CUSTOMERS.splice(0, CUSTOMERS.length, { ...custRow, industry: ['语音'] } as never)
      INVOICES.splice(0, INVOICES.length, ...(invRows as never[]))
      RECEIVABLES.splice(0, RECEIVABLES.length, ...(recRows as never[]))

      const host = await mountView(CustomerDetailPage, {}, '/customer/C-KPI')
      const kpiCard = [...host.el.querySelectorAll<HTMLElement>('div')]
        .find((d) => d.className.includes('cursor-pointer') && (d.textContent ?? '').includes('应收余额'))!
      expect(kpiCard).toBeTruthy()
      kpiCard.click()
      await tick()

      // 落到开票签，仅显示未收款发票，且顶栏出现合并胶囊「收款状态：未收款」
      expect(host.el.textContent).toContain('INV-UNPAID')
      expect(host.el.textContent).not.toContain('INV-PAID')
      expect(host.el.textContent).toContain('收款状态：未收款')
      expect(triggerOf(host.el, 'pay').dataset.filterState).toBe('filter')

      // 点开「发票号」表头: 交叉分面收窄为仅 INV-UNPAID（不含 INV-PAID）
      triggerOf(host.el, 'no').click()
      await tick()
      const noPop = popover()
      expect(noPop.textContent).toContain('INV-UNPAID')
      expect(noPop.textContent).not.toContain('INV-PAID')
    } finally {
      CUSTOMERS.splice(0, CUSTOMERS.length, ...keepCusts)
      INVOICES.splice(0, INVOICES.length, ...keepInvs)
      RECEIVABLES.splice(0, RECEIVABLES.length, ...keepRecs)
    }
  })
})

describe('供应商详情项目参与记录 multi 标签与表底合计跟随', () => {
  it('按项目标签筛选后 #foot 合计严格跟随筛选后可见行', async () => {
    const keepProjs = [...PROJECTS]
    const keepApplies = [...SETTLE_APPLIES]
    try {
      PROJECTS.splice(0, PROJECTS.length,
        { id: 'P-1', name: '项目一', tags: ['语音', '加急'], parties: [{ sup: 'S-T', items: [{ type: '标注', unit: '条', stage: '标', ap: 1, done: 100, baseDone: 100 }] }], daily: [] } as never,
        { id: 'P-2', name: '项目二', tags: ['图像'], parties: [{ sup: 'S-T', items: [{ type: '标注', unit: '条', stage: '标', ap: 1, done: 250, baseDone: 250 }] }], daily: [] } as never,
      )
      SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
        { id: 'SA-1', sup: 'S-T', proj: 'P-1', month: '2026-10', state: '已结算', lines: [{ type: '标注', unit: '条', qty: 100, price: 1, amount: '' }] } as never,
        { id: 'SA-2', sup: 'S-T', proj: 'P-2', month: '2026-10', state: '已结算', lines: [{ type: '标注', unit: '条', qty: 250, price: 2, amount: '' }] } as never,
      )

      const host = await mountView(SupplierProjLogTab, { id: 'S-T' })
      expect(host.el.querySelector('tfoot')?.textContent).toContain('350')
      expect(host.el.querySelector('tfoot')?.textContent).toContain('600.00')

      await checkOptionAndConfirm(triggerOf(host.el, 'tags'), '语音')
      expect(host.el.textContent).toContain('项目一')
      expect(host.el.textContent).not.toContain('项目二')
      expect(host.el.querySelector('tfoot')?.textContent).toContain('100')
      expect(host.el.querySelector('tfoot')?.textContent).toContain('100.00')
      expect(host.el.querySelector('tfoot')?.textContent).not.toContain('600.00')
    } finally {
      PROJECTS.splice(0, PROJECTS.length, ...keepProjs)
      SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...keepApplies)
    }
  })
})

describe('字段 ACL 隐藏列不可筛不可排 & 历史计价服务端范围协同', () => {
  it('询报价记录隐藏列不渲染表头触发器，且全局搜索不匹配隐藏列内容', async () => {
    getMock.mockResolvedValue({
      code: 'OK',
      message: 'ok',
      data: {
        hiddenColumns: { inquiries: ['customerName', 'quotePrice', 'quoteAmount'] },
        rows: [
          { id: '1', code: 'INQ-001', customerName: '绝密客户', stage: '标注', dataType: '语音', unit: '条', quotePrice: '9.99', quoteAmount: '999', status: 1, statusText: '草稿' },
        ],
      },
    } as never)

    const host = await mountView(InquiryPage, {}, '/inquiry')
    expect(host.el.querySelector('[data-col-key="customerName"]')).toBeNull()
    expect(host.el.querySelector('[data-col-key="quotePrice"]')).toBeNull()
    expect(host.el.querySelector('[data-col-key="quoteAmount"]')).toBeNull()
    expect(triggerOf(host.el, 'code')).toBeTruthy()

    const inp = host.el.querySelector<HTMLInputElement>('.card input[type="search"]')!
    inp.value = '绝密客户'
    inp.dispatchEvent(new Event('input', { bubbles: true }))
    inp.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }))
    await tick()
    expect(host.el.textContent).not.toContain('INQ-001')
  })

  it('历史计价台账服务端日期范围参数触发重拉且与前端表头交叉分面协同，隐藏价格列不渲染', async () => {
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.includes('from=2026-11-01')) {
        return {
          code: 'OK',
          message: 'ok',
          data: {
            hiddenColumns: { pricingHistory: ['arPrice', 'customerAmount'] },
            rows: [
              pricingHistoryRowOf({ id: 'ph-nov', bizDate: '2026-11-10', side: 'execution', sideText: '执行侧', projectCode: 'PRJ-NOV', dataType: '语音' }),
            ],
          },
        } as never
      }
      return {
        code: 'OK',
        message: 'ok',
        data: {
          hiddenColumns: { pricingHistory: ['arPrice', 'customerAmount'] },
          rows: [
            pricingHistoryRowOf({ id: 'ph-oct', bizDate: '2026-10-10', side: 'execution', sideText: '执行侧', projectCode: 'PRJ-OCT', dataType: '图像' }),
            pricingHistoryRowOf({ id: 'ph-nov', bizDate: '2026-11-10', side: 'execution', sideText: '执行侧', projectCode: 'PRJ-NOV', dataType: '语音' }),
          ],
        },
      } as never
    })

    const host = await mountView(PricingHistoryPage, {}, '/pricinghistory')
    expect(host.el.querySelector('[data-col-key="arPrice"]')).toBeNull()
    expect(host.el.querySelector('[data-col-key="customerAmount"]')).toBeNull()
    expect(host.el.textContent).toContain('PRJ-OCT')
    expect(host.el.textContent).toContain('PRJ-NOV')

    expect(host.el.querySelectorAll('input[type="date"]')).toHaveLength(0)
    const dateCombos = host.el.querySelectorAll<HTMLElement>('[role="combobox"]')
    expect(dateCombos).toHaveLength(2)
    await pickOaDate(dateCombos[0]!, '2026-11-01')

    expect(getMock).toHaveBeenCalledWith(expect.stringContaining('from=2026-11-01'))
    expect(host.el.textContent).not.toContain('PRJ-OCT')
    expect(host.el.textContent).toContain('PRJ-NOV')

    triggerOf(host.el, 'dataType').click()
    await tick()
    const dtPop = popover()
    expect(dtPop.textContent).toContain('语音')
    expect(dtPop.textContent).not.toContain('图像')
  })

  it('项目计价配置表按 PROJ_HIDDEN_FIELDS 隐藏承接价/执行价列', async () => {
    const p = {
      id: 'P-ACL', name: '脱敏项目', pricing: [], parties: [], lines: [], pricingLogs: [],
      pricingRows: [{
        customerStageId: '1', customerStageName: '标注', type: '语音', unit: '条',
        ar: 10, est: 100, people: 5, stages: [{ stage: '标', ap: 4, doneManual: 0, done: 0 }],
      }],
    } as unknown as Project
    PROJ_HIDDEN_FIELDS['P-ACL'] = ['ar', 'ap']

    const host = await mountView(ProjPricingTab, { project: p })
    expect(host.el.querySelector('[data-col-key="ar"]')).toBeNull()
    expect(host.el.querySelector('[data-col-key="ap"]')).toBeNull()
    expect(triggerOf(host.el, 'type')).toBeTruthy()
  })
})

describe('项目日报勾选安全: 筛选变更清空勾选、仅排序保留勾选', () => {
  it('切换排序保留已勾选日报，改变表头筛选自动清空已勾选日报', async () => {
    login([PT['project.daily']])
    const p = {
      id: 'P-DAILY', name: '日报项目', pricing: [], parties: [], lines: [], logs: [],
      daily: [
        { date: '2026-10-10', sup: '__ALL__', by: '测试', quality: 98, items: [{ type: '标注', unit: '条', qty: 40 }], heads: {} },
        { date: '2026-10-11', sup: '__ALL__', by: '测试', quality: 95, items: [{ type: '标注', unit: '条', qty: 10 }], heads: {} },
      ],
    } as unknown as Project
    const host = await mountView(ProjDailyTab, { project: p })

    const boxes = [...host.el.querySelectorAll<HTMLInputElement>('tbody input[type="checkbox"]')]
    expect(boxes).toHaveLength(2)
    boxes[0]!.checked = true
    boxes[0]!.dispatchEvent(new Event('change'))
    await tick()
    expect(host.el.textContent).toContain('已选 1 项')

    // 仅改排序 → 保留已选 1 项
    triggerOf(host.el, 'qty').click()
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '从小到大')!.click()
    await tick()
    expect(host.el.textContent).toContain('已选 1 项')

    // 改筛选 → 清空已选
    triggerOf(host.el, 'qty').click()
    await tick()
    const numInputs = popover().querySelectorAll<HTMLInputElement>('input[type="number"]')
    numInputs[0]!.value = '20'
    numInputs[0]!.dispatchEvent(new Event('input', { bubbles: true }))
    await tick()
    ;[...popover().querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!.click()
    await tick()
    expect(host.el.textContent).not.toContain('已选')
  })
})
