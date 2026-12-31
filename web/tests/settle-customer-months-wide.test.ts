// @vitest-environment jsdom
// 客户结算月份总览宽屏重构与顶部选月录入入口 (工单 02):
// 1) biz/settleCustomer 纯函数: defaultEntryMonth 最近未录月 / entryMonthInputError 未来月拦截;
// 2) SettleCustomerDrawer 升级至 SettleWideModal 居中宽弹窗 (z-50)、打开重拉、关窗连带收起子层、Esc 判脏隔离;
// 3) 顶部「+ 录入客户结算」展开 SettleModalCard(tone="accent") 选月条: 默认最近未录月、补录早于启动日历史月、拦截未来月;
// 4) 月份列表 SettleModalCard(tone="table") + OaTable + .sd-grid (仅客户结算列淡青蓝高亮 + tfoot 累计行) + 表下累计对账条;
// 5) 底部 SettleCustomerPeriodPanel (tone="plain") 默认折叠单行摘要, 点「修改周期」展开保存并刷新月份列表。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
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

import { createApp, h, nextTick, reactive } from 'vue'
import type { App } from 'vue'
import { createPinia, setActivePinia } from 'pinia'
import { get, post } from '@/api/http'
import SettleCustomerDrawer from '@/components/SettleCustomerDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import { currentMonth, defaultEntryMonth, entryMonthInputError, pricingKeyOf } from '@/biz/settleCustomer'
import type {
  SettleCustomerCycle,
  SettleCustomerMonthsView,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()

function prevMonthOf(ym: string, n = 1): string {
  const [y, m] = ym.split('-').map(Number) as [number, number]
  let year = y
  let mon = m - n
  while (mon <= 0) { mon += 12; year -= 1 }
  return `${year}-${String(mon).padStart(2, '0')}`
}

const PREV = prevMonthOf(CUR)
const PREV2 = prevMonthOf(CUR, 2)

const PROJECT = {
  id: 'PRJ-W02', name: '宽屏总览测试项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

const KEY = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })
const MONTHLY: SettleCustomerCycle = {
  projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null,
}

function makeMonthsView(over: Partial<SettleCustomerMonthsView> = {}): SettleCustomerMonthsView {
  return {
    project: PROJECT.id,
    projectName: PROJECT.name,
    customerTotal: 3200,
    supplierPayable: 1200,
    pendingTotal: 500,
    diff: 2000,
    customerCycle: MONTHLY,
    months: [
      {
        month: CUR, exists: true, entered: true, total: 2000, updatedAt: `${CUR}-20 10:00`,
        applyState: '已结算', periodCount: 1, needsVerify: false,
        startOn: `${CUR}-01`, endOn: `${CUR}-28`, supplierPayable: 800, pendingTotal: 0, diff: 1200,
      },
      {
        month: PREV, exists: false, entered: false, total: 0, updatedAt: '',
        applyState: '待商务审批', periodCount: 0, needsVerify: false,
        startOn: `${PREV}-01`, endOn: `${PREV}-28`, supplierPayable: 0, pendingTotal: 500, diff: null,
      },
      {
        month: PREV2, exists: true, entered: true, total: 1200, updatedAt: `${PREV2}-28 10:00`,
        applyState: '已结算', periodCount: 1, needsVerify: false,
        startOn: `${PREV2}-01`, endOn: `${PREV2}-28`, supplierPayable: 400, pendingTotal: 0, diff: 800,
      },
    ],
    ...over,
  }
}

function makeDetailView(month: string): SettleCustomerView {
  return {
    project: PROJECT.id,
    projectName: PROJECT.name,
    month,
    exists: false,
    entered: false,
    total: 0,
    lines: [{
      pricingKey: KEY, customerStageId: '1', customerStageName: '标注', stage: '标注',
      type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
      ar: 2, qty: 0, amount: 0, coef: 100, bonus: 0, finalAmount: 0, remark: '',
    }],
    apply: null,
    supplierTotal: 0,
    supplierLines: [],
    periods: [],
    customerCycle: MONTHLY,
    needsVerify: false,
  }
}

interface Host { el: HTMLDivElement; app: App; state: { open: boolean } }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

function okRows(rows: unknown): { code: string; message: string; data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

async function mountParent(monthsFn: () => SettleCustomerMonthsView = () => makeMonthsView()): Promise<Host> {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return okRows(monthsFn())
    if (u.startsWith('/settleCustomer?')) {
      const m = new URLSearchParams(u.split('?')[1] ?? '').get('month') ?? CUR
      return okRows(makeDetailView(m))
    }
    return okRows([])
  })

  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  setActivePinia(pinia)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project: PROJECT,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.use(pinia)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, app, state }
  hosts.push(host)
  state.open = true
  await tick()
  return host
}

function roots(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
}

function parentRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[var(--z-modal)]'))
  if (!hit) throw new Error('找不到月份总览宽弹窗 z-[var(--z-modal)]')
  return hit
}

function dateFieldValue(scope: HTMLElement, label: string): string | null {
  const el = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!el) return null
  const valSpan = el.querySelector('.text-ink')
  return valSpan ? (valSpan.textContent?.trim() ?? '') : ''
}

async function pickMonthField(scope: HTMLElement, label: string, ym: string): Promise<void> {
  const combo = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!combo) throw new Error(`找不到月份选择框「${label}」`)
  combo.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  if (!pop) throw new Error(`月份弹层未打开: ${label}`)
  const targetYear = Number(ym.slice(0, 4))
  for (let i = 0; i < 120; i += 1) {
    const btn = pop.querySelector<HTMLButtonElement>(`[data-month="${ym}"]`)
    if (btn) {
      btn.click()
      await tick()
      return
    }
    const curYear = Number((pop.querySelector('[data-month]')?.getAttribute('data-month') ?? '').slice(0, 4))
    const navBtn = pop.querySelector<HTMLButtonElement>(targetYear > curYear ? 'button[aria-label="下一年"]' : 'button[aria-label="上一年"]')
    if (!navBtn) break
    navBtn.click()
    await tick()
  }
  throw new Error(`未在月份弹层中找到 ${ym}`)
}

function detailRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[60]'))
  if (!hit) throw new Error('找不到第二层单月明细抽屉 z-[60]')
  return hit
}

function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = [...scope.querySelectorAll<HTMLButtonElement>('button')].find((b) => (b.textContent ?? '').trim() === text)
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${[...scope.querySelectorAll<HTMLButtonElement>('button')]
      .map((b) => (b.textContent ?? '').trim()).filter(Boolean).join(' / ')}`)
  }
  return hit
}

function buttonContaining(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = [...scope.querySelectorAll<HTMLButtonElement>('button')].find((b) => (b.textContent ?? '').includes(text))
  if (!hit) throw new Error(`找不到包含「${text}」的按钮`)
  return hit
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
  clearToasts()
})

describe('biz/settleCustomer 选月录入规则', () => {
  const NOW = new Date('2026-12-15T10:00:00Z')

  it('defaultEntryMonth 默认取最近一个未录入月; 全已录或空表回落当月', () => {
    expect(defaultEntryMonth([
      { month: '2026-12', exists: true, entered: true },
      { month: '2026-11', exists: false, entered: false },
      { month: '2026-10', exists: false, entered: false },
    ], NOW)).toBe('2026-11')

    expect(defaultEntryMonth([
      { month: '2026-12', exists: true, entered: true },
      { month: '2026-11', exists: true, entered: true },
    ], NOW)).toBe('2026-12')

    expect(defaultEntryMonth([], NOW)).toBe('2026-12')
  })

  it('entryMonthInputError 允许当月与任意历史月, 拦截空值与晚于当月月份', () => {
    expect(entryMonthInputError('2026-12', NOW)).toBe('')
    expect(entryMonthInputError('2024-03', NOW)).toBe('')
    expect(entryMonthInputError('', NOW)).toBe('请选择客户结算归属月')
    expect(entryMonthInputError('2099-01', NOW)).toBe('客户结算月份不能晚于当月')
  })
})

describe('月份总览宽弹窗壳与子层生命周期', () => {
  it('切换至 SettleWideModal 居中宽弹窗 (z-50)、使用 OaDateField 选月、支持 Esc 关闭、重开重拉月份列表且不新增裸 <table>', async () => {
    const src = readFileSync(join(process.cwd(), 'src/components/SettleCustomerDrawer.vue'), 'utf8')
    expect(src).toContain('<SettleWideModal')
    expect(src).toContain('<OaDateField')
    expect(src).not.toMatch(/<input[^>]*type="month"/)
    expect(src).not.toMatch(/<table[\s>]/)

    const host = await mountParent()
    const root = parentRoot(host.el)
    expect(root.innerHTML).toContain('width: min(1600px, 96vw)')
    expect(root.innerHTML).toContain('bg-ink/35')

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await tick()
    expect(host.state.open).toBe(false)
    expect(roots(host.el)).toHaveLength(0)

    const beforeCalls = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    host.state.open = true
    await tick()
    const afterCalls = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    expect(afterCalls).toBe(beforeCalls + 1)
  })

  it('关闭第一层总览弹窗时连带收起第二层明细抽屉', async () => {
    const host = await mountParent()
    const root = parentRoot(host.el)
    root.querySelector('tbody tr')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await tick()
    expect(detailRoot(host.el)).toBeTruthy()

    host.state.open = false
    await tick()
    expect(roots(host.el)).toHaveLength(0)
  })
})

describe('顶部「+ 录入客户结算」选月条', () => {
  it('点击页头主按钮展开 SettleModalCard(tone="accent") 选月条: 默认最近未录月、可补录早于项目启动月的历史月、拦截未来月', async () => {
    const host = await mountParent()
    const root = parentRoot(host.el)
    const entryBtn = buttonContaining(root, '录入客户结算')
    entryBtn.click()
    await tick()

    const monthField = root.querySelector<HTMLElement>('[role="combobox"][aria-label="录入归属月"]')
    if (!monthField) throw new Error('找不到顶部选月输入框')
    // CUR 已录, PREV 未录, PREV2 已录 -> 默认带出最近未录月 PREV
    expect(dateFieldValue(root, '录入归属月')).toBe(PREV)

    // 拦截晚于当月的月份
    await pickMonthField(root, '录入归属月', '2099-01')
    buttonIn(root, '进入录入').click()
    await tick()
    expect(root.textContent).toContain('客户结算月份不能晚于当月')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)

    // 允许手选早于项目启动日 (2026-01-01) 的历史月 2024-05 直进第二层单月录入
    await pickMonthField(root, '录入归属月', '2024-05')
    buttonIn(root, '进入录入').click()
    await tick()

    const detail = detailRoot(host.el)
    expect(detail.textContent).toContain('2024-05')
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain(`/settleCustomer?project=${PROJECT.id}&month=2024-05`)
  })
})

describe('月份表 .sd-grid 高亮列、tfoot 合计行与表下累计对账条', () => {
  it('仅「客户结算」列挂 sub-col/sub-cell, 表尾 tfoot 按列对齐展示项目累计四项, 表下展示累计对账条', async () => {
    const host = await mountParent()
    const root = parentRoot(host.el)

    // 表格由 .sd-grid 包裹, 仅第 3 列「客户结算」高亮
    expect(root.querySelector('.sd-grid')).toBeTruthy()
    const ths = [...root.querySelectorAll('thead th')]
    expect(ths.map((t) => t.classList.contains('sub-col'))).toEqual([false, false, true, false, false, false, false])
    const firstRowTds = [...root.querySelectorAll('tbody tr')[0]!.querySelectorAll('td')]
    expect(firstRowTds.map((t) => t.classList.contains('sub-cell'))).toEqual([false, false, true, false, false, false, false])

    // 表尾 tfoot 按列对齐展示累计客户结算、供应商应付、待结算与双侧差额
    const tfoot = root.querySelector('tfoot')
    if (!tfoot) throw new Error('月份列表缺少表尾 tfoot 合计行')
    const footTds = [...tfoot.querySelectorAll('td')]
    expect(footTds[1]?.classList.contains('sub-foot')).toBe(true)
    expect(footTds[1]?.textContent?.trim()).toBe('3,200.00')
    expect(footTds[2]?.textContent).toContain('1,200.00')
    expect(footTds[2]?.textContent).toContain('待结算 500.00')
    expect(footTds[3]?.textContent?.trim()).toBe('+2,000.00')

    // 表下项目累计对账条 (SettleModalCard tone="accent")
    const reconBar = root.querySelector('[aria-label="项目累计结算"]')
    if (!reconBar) throw new Error('找不到表下项目累计对账条')
    expect(reconBar.className).toContain('border-accent/25')
    expect(reconBar.textContent).toContain('累计客户结算：3,200.00 元')
    expect(reconBar.textContent).toContain('供应商应付：1,200.00 元')
    expect(reconBar.textContent).toContain('待结算（审批中）：500.00 元')
    expect(reconBar.textContent).toContain('双侧结算差额：+2,000.00 元')
  })
})

describe('客户结算周期设置默认折叠与展开保存', () => {
  it('默认折叠为单行摘要条 (周期徽标 + 连续月份预览), 点「修改周期」展开并保存刷新月份列表', async () => {
    let cycle: SettleCustomerCycle = MONTHLY
    postMock.mockImplementation(async (url: unknown, body: unknown) => {
      if (url === '/settle/customer-cycle-save') {
        const b = body as Record<string, unknown>
        cycle = {
          projectId: PROJECT.id,
          projectName: PROJECT.name,
          type: b.type as SettleCustomerCycle['type'],
          label: '每月21日至次月20日',
          startDay: Number(b.startDay),
          endDay: Number(b.endDay),
        }
        return { code: 'OK', message: 'ok', data: cycle }
      }
      return { code: 'OK', message: 'ok', data: null }
    })

    const host = await mountParent(() => makeMonthsView({ customerCycle: cycle }))
    const root = parentRoot(host.el)

    // 默认折叠: 可见当前周期徽标与连续月份预览, 下拉与保存按钮收起
    expect(root.textContent).toContain('自然月结')
    expect(root.querySelector('[aria-label="连续月份预览"]')).toBeTruthy()
    expect(root.querySelector('[aria-label="结算周期"]')).toBeNull()
    expect([...root.querySelectorAll('button')].some((b) => (b.textContent ?? '').trim() === '保存周期')).toBe(false)

    // 点「修改周期」原地展开
    buttonIn(root, '修改周期').click()
    await tick()
    const selectBox = root.querySelector<HTMLElement>('[aria-label="结算周期"]')
    if (!selectBox) throw new Error('展开后找不到结算周期下拉')

    selectBox.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await tick()
    const selectPop = document.getElementById(selectBox.getAttribute('aria-controls') ?? '') ?? document.body
    const customOpt = [...selectPop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').trim() === '跨月')
    customOpt!.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await tick()

    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期起始日"]')?.value).toBe('21')
    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期结束日"]')?.value).toBe('20')

    const beforeRefresh = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    buttonIn(root, '保存周期').click()
    await tick()

    expect(postMock).toHaveBeenCalledWith('/settle/customer-cycle-save', {
      project: PROJECT.id,
      type: 'custom',
      startDay: 21,
      endDay: 20,
    })
    // 保存后收起并回显新周期 + 刷新月份列表
    expect(root.textContent).toContain('每月21日至次月20日')
    expect(root.querySelector('[aria-label="结算周期"]')).toBeNull()
    const afterRefresh = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    expect(afterRefresh).toBe(beforeRefresh + 1)
  })
})
