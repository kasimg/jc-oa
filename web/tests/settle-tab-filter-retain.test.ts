// @vitest-environment jsdom
// 结算管理一级签互切筛选保留 + 子签切换重置 (ADR 0018 / Ticket 05):
// ① 结算记录填搜索 + 表头筛选 + 排序 → 切一级签「结算单」→ 切回「结算记录」: 搜索、表头筛选胶囊与排序均保留;
// ② 结算单填搜索 + 表头筛选 + 排序 → 切一级签「结算记录」→ 切回「结算单」: 搜索、表头筛选胶囊与排序均保留;
// ③ 结算记录内部视角子签互切: 维持现设计 —— 清空搜索、表头筛选、排序与勾选并回第一页。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn(),
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import { get } from '@/api/http'
import SettlePage from '@/views/settle/index.vue'
import { BOOT_ERRORS } from '@/data/helpers'
import { SETTLE_BILLS, type SettleApply, type SettleBill } from '@/data/settles'
import {
  MY_SETTLE_ALL_VISIBLE, MY_SETTLE_MINE, MY_SETTLE_PENDING, MY_SETTLE_TAB_ROWS,
  resetMySettlesBoot,
} from '@/data/settleStore'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)

const SESSION_KEY = 'oa-copy.session'
const ALL_TABS = [
  'settle.tab.record', 'settle.tab.bill', 'settle.tab.urge',
  'settle.record.all', 'settle.bill.all',
]
const BILL_BACKUP = SETTLE_BILLS.map((b) => ({ ...b }))

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
}

function mkApply(id: string, supName: string): SettleApply {
  return {
    id, at: '2026-12-01 10:00', pm: '白慧娟', sup: 'S001', supplierName: supName,
    proj: 'P1', month: '2026-11', payMonth: '2026-12', payer: '镇江嘉创', way: '月末全付',
    state: '待商务审批', ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 1, amount: 100, coef: 100, bonus: 0, note: '' }],
  } as SettleApply
}

function mkBill(id: string, payer: string): SettleBill {
  return {
    id, sup: 'S001', supplierName: '云标数据', payer, month: '2026-11', payMonth: '2026-12',
    amount: 100, bonus: 0, state: '待付款', mid: 0, end: 100, bank: '工行', acct: '6222',
    applies: [], released: [], genAt: '2026-12-01 10:00', genBy: '测试',
    batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '',
    periods: ['2026-11'], supplement: false, ver: 1, rejectNote: '',
    stampFiles: [], invFiles: [], logs: [], rounds: [],
  } as unknown as SettleBill
}

async function mountSettle(): Promise<Host> {
  login(ALL_TABS)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/settle', name: 'settle', component: SettlePage }],
  })
  await router.push('/settle')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(SettlePage as never)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

function tabButton(el: HTMLElement, label: string): HTMLButtonElement {
  const hit = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === label)
  if (!hit) throw new Error(`找不到签按钮「${label}」; 实有: ${[...el.querySelectorAll('button')].map((b) => b.textContent?.trim()).join(' / ')}`)
  return hit
}

function searchInput(el: HTMLElement): HTMLInputElement {
  const hit = el.querySelector<HTMLInputElement>('input[type="search"]')
  if (!hit) throw new Error('找不到搜索框')
  return hit
}

async function typeSearch(el: HTMLElement, value: string): Promise<void> {
  const input = searchInput(el)
  input.value = value
  input.dispatchEvent(new Event('input'))
  await new Promise((r) => setTimeout(r, 350)) // OaSearch 300ms 防抖落值
  await tick()
}

async function pickHeaderFilter(el: HTMLElement, colKey: string, labelPrefix: string): Promise<void> {
  const trigger = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)
  if (!trigger) throw new Error(`找不到列头触发器 ${colKey}`)
  trigger.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
  const chk = [...pop.querySelectorAll<HTMLLabelElement>('label')]
    .find((l) => (l.textContent?.trim() ?? '').startsWith(labelPrefix))
    ?.querySelector<HTMLInputElement>('input[type="checkbox"]')
  if (!chk) throw new Error(`列 ${colKey} 找不到候选项 ${labelPrefix}`)
  chk.click()
  await tick()
  const okBtn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '确定')!
  okBtn.click()
  await tick()
}

async function sortHeader(el: HTMLElement, colKey: string, dirLabel: string): Promise<void> {
  const trigger = el.querySelector<HTMLElement>(`[data-col-key="${colKey}"]`)!
  trigger.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-hf-popover"]')!
  const btn = [...pop.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === dirLabel)!
  btn.click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } } as never)
  for (const k of ['mine', 'pending', 'biz', 'all'] as const) MY_SETTLE_TAB_ROWS[k].splice(0)
  MY_SETTLE_MINE.clear()
  MY_SETTLE_PENDING.clear()
  MY_SETTLE_ALL_VISIBLE.value = false
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  resetMySettlesBoot()
  delete BOOT_ERRORS.mySettles
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

describe('结算管理一级签互切筛选保留与子签重置', () => {
  it('结算记录填搜索 + 表头筛选 + 排序 → 切「结算单」→ 切回「结算记录」: 全部保留', async () => {
    const rows = [
      mkApply('SA-R1', '云标甲'),
      mkApply('SA-R2', '云标乙'),
      mkApply('SA-R3', '数联丙'),
    ]
    getMock.mockImplementation(async (url: unknown) => (String(url).includes('/mySettleApplies?tab=mine')
      ? { code: 'OK', message: 'ok', data: { rows, mine: ['SA-R1', 'SA-R2', 'SA-R3'], pending: [], allVisible: true } }
      : { code: 'OK', message: 'ok', data: { rows: [] } }) as never)
    const host = await mountSettle()
    await typeSearch(host.el, '云标')
    await pickHeaderFilter(host.el, 'sup', '云标甲')
    await sortHeader(host.el, 'total', '从大到小')

    expect(searchInput(host.el).value).toBe('云标')
    expect(host.el.querySelector('[data-testid="filter-chip-open"]')?.textContent).toContain('供应商：云标甲')
    expect(host.el.querySelector<HTMLElement>('[data-col-key="total"]')?.dataset.filterState).toBe('sort')

    tabButton(host.el, '结算单').click()
    await tick()
    tabButton(host.el, '结算记录').click()
    await tick()

    expect(searchInput(host.el).value).toBe('云标')
    expect(host.el.querySelector('[data-testid="filter-chip-open"]')?.textContent).toContain('供应商：云标甲')
    expect(host.el.querySelector<HTMLElement>('[data-col-key="total"]')?.dataset.filterState).toBe('sort')
    expect(host.el.textContent).toContain('共 1 条')
  })

  it('结算单填搜索 + 表头筛选 + 排序 → 切「结算记录」→ 切回「结算单」: 全部保留', async () => {
    const bills = [
      mkBill('SB-T1', '镇江嘉创'),
      mkBill('SB-T2', '南京嘉创'),
    ]
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...bills)
    getMock.mockImplementation(async (url: unknown) => (String(url).includes('/settleBillTabs?tab=all')
      ? { code: 'OK', message: 'ok', data: { rows: bills } }
      : { code: 'OK', message: 'ok', data: { rows: [] } }) as never)
    const host = await mountSettle()
    tabButton(host.el, '结算单').click()
    await tick()
    await typeSearch(host.el, '云标')
    await pickHeaderFilter(host.el, 'payer', '镇江嘉创')
    await sortHeader(host.el, 'amount', '从大到小')

    tabButton(host.el, '结算记录').click()
    await tick()
    tabButton(host.el, '结算单').click()
    await tick()

    expect(searchInput(host.el).value).toBe('云标')
    expect(host.el.querySelector('[data-testid="filter-chip-open"]')?.textContent).toContain('打款公司：镇江嘉创')
    expect(host.el.querySelector<HTMLElement>('[data-col-key="amount"]')?.dataset.filterState).toBe('sort')
    expect(host.el.textContent).toContain('SB-T1')
    expect(host.el.textContent).not.toContain('SB-T2')
  })

  it('结算记录 3 子签互切: 搜索、表头筛选与排序照旧清空并回第一页', async () => {
    const rows = [mkApply('SA-R1', '云标甲')]
    getMock.mockImplementation(async (url: unknown) => (String(url).includes('/mySettleApplies?tab=mine')
      ? { code: 'OK', message: 'ok', data: { rows, mine: ['SA-R1'], pending: [], allVisible: true } }
      : { code: 'OK', message: 'ok', data: { rows: [] } }) as never)
    const host = await mountSettle()
    await typeSearch(host.el, '云标')
    await pickHeaderFilter(host.el, 'sup', '云标甲')
    await sortHeader(host.el, 'total', '从大到小')

    tabButton(host.el, '待我处理').click()
    await tick()

    expect(searchInput(host.el).value).toBe('')
    expect(host.el.querySelectorAll('[data-testid="filter-chip-open"]')).toHaveLength(0)
    expect(host.el.querySelector<HTMLElement>('[data-col-key="total"]')?.dataset.filterState).toBe('idle')
  })
})
