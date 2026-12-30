// @vitest-environment jsdom
// 客户结算金额实时合计 (ticket 11): 客户金额列逐行到分 + 表尾跨页合计、奖惩列独立合计、
// 系数/奖惩只影响调整后及最终金额、含税总额模式只计确认总额、首次录入实时显示、翻页/执行明细不重复计数。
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
import { createPinia } from 'pinia'
import { get, post } from '@/api/http'
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  currentMonth,
  customerLineAmount,
  customerLineFinal,
  customerTotals,
  pricingKeyOf,
} from '@/biz/settleCustomer'
import type {
  SettleCustomerDetail,
  SettleCustomerLine,
  SettleCustomerPeriod,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()

const PROJECT = {
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

function mkLine(i: number, over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  const core = {
    customerStageId: String(i), customerStageName: `环节${i}`, stage: `执行${i}`,
    type: `类型${i}`, unit: '条', queue: '', pricingRemark: '',
    ar: 2, qty: 1, amount: 2, coef: 100, bonus: 0, remark: '',
    ...over,
  }
  return { ...core, pricingKey: over.pricingKey ?? pricingKeyOf(core) }
}

function mkView(over: Partial<SettleCustomerView> = {}): SettleCustomerView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: false, entered: false,
    total: 0, lines: [], apply: null, supplierTotal: 0, supplierLines: [], periods: [],
    customerCycle: {
      projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结',
      startDay: null, endDay: null,
    },
    ...over,
  }
}

interface Host { el: HTMLElement; app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

async function openWith(view: SettleCustomerView): Promise<HTMLElement> {
  getMock.mockImplementation(async (url: unknown) => {
    if (String(url).startsWith('/settleCustomer?')) {
      return { code: 'OK', message: 'ok', data: { rows: view } }
    }
    return { code: 'OK', message: 'ok', data: { rows: [] } }
  })
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDetailDrawer, {
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
      project: PROJECT,
      month: CUR,
    }),
  })
  app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  hosts.push({ el, app })
  state.open = true
  await tick()
  await tick()
  return el
}

function tables(el: HTMLElement): HTMLTableElement[] {
  return [...el.querySelectorAll<HTMLTableElement>('table')]
}

function heads(el: HTMLElement, tableIdx = 0): string[] {
  const tbl = tables(el)[tableIdx]
  return tbl ? [...tbl.querySelectorAll('thead th')].map((th) => (th.textContent ?? '').trim()) : []
}

function customerRows(el: HTMLElement): HTMLTableRowElement[] {
  return [...el.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-customer-row')]
}

function subRows(el: HTMLElement): HTMLTableRowElement[] {
  return [...el.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-subrow')]
}

function footRow(el: HTMLElement, tableIdx = 0): HTMLTableRowElement {
  const tbl = tables(el)[tableIdx]
  const row = tbl?.querySelector<HTMLTableRowElement>('tfoot tr')
  if (!row) throw new Error('表格缺少表尾合计行')
  return row
}

function cellAt(el: HTMLElement, row: HTMLTableRowElement, title: string): string {
  const idx = heads(el, 0).indexOf(title)
  if (idx < 0) throw new Error(`表头无「${title}」: ${heads(el, 0).join(' / ')}`)
  return (row.querySelectorAll('td')[idx]?.textContent ?? '').trim()
}

function footCell(el: HTMLElement, title: string): string {
  const row = footRow(el, 0)
  const tds = [...row.querySelectorAll('td')]
  if (title === '客户金额') return (tds[1]?.textContent ?? '').trim()
  if (title === '奖惩金额') return (tds[3]?.textContent ?? '').trim()
  if (title === '客户小计') return (tds[4]?.textContent ?? '').trim()
  return cellAt(el, row, title)
}

function inputOf(row: HTMLTableRowElement, label: string): HTMLInputElement {
  const input = row.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`行里找不到输入框「${label}」`)
  return input
}

async function setInput(input: HTMLInputElement, value: string): Promise<void> {
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
}

async function setRowInput(row: HTMLTableRowElement, label: string, value: string): Promise<void> {
  await setInput(inputOf(row, label), value)
}

async function clickButton(scope: HTMLElement, text: string): Promise<void> {
  const hit = [...scope.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => (b.textContent ?? '').trim() === text || b.getAttribute('aria-label') === text)
  if (!hit) throw new Error(`找不到按钮「${text}」`)
  hit.click()
  await tick()
}

async function pickMode(scope: HTMLElement, word: string): Promise<void> {
  const group = scope.querySelector('[role="group"][aria-label="录入方式"]')
  const btn = [...(group ?? scope).querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => (b.textContent ?? '').trim() === word)
  if (!btn) throw new Error(`找不到录入方式按钮「${word}」`)
  btn.click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } })
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: null })
})

afterEach(() => {
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  document.body.innerHTML = ''
})

describe('客户结算金额实时合计', () => {
  it('首次录入: 两行 1×2 与 3×1 保存前立即显示逐行金额与表尾 5.00 合计', async () => {
    const el = await openWith(mkView({
      lines: [mkLine(1, { ar: '', qty: 0, amount: 0 }), mkLine(2, { ar: '', qty: 0, amount: 0 })],
    }))
    expect(customerRows(el)).toHaveLength(2)
    expect(footCell(el, '客户金额')).toBe('0.00')

    await setRowInput(customerRows(el)[0]!, '数量', '1')
    await setRowInput(customerRows(el)[0]!, 'AR', '2')
    await setRowInput(customerRows(el)[1]!, '数量', '3')
    await setRowInput(customerRows(el)[1]!, 'AR', '1')

    const rows = customerRows(el)
    expect(cellAt(el, rows[0]!, '客户金额')).toBe('2.00')
    expect(cellAt(el, rows[1]!, '客户金额')).toBe('3.00')
    expect(footCell(el, '客户金额')).toBe('5.00')
    expect(el.textContent).toContain('客户金额：5.00 元')
    expect(el.textContent).toContain('最终客户合计：5.00 元')
    expect(el.textContent).not.toContain('客户合计：未结算')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('新增/编辑行即时更新合计; 奖惩列单独合计; 系数/奖惩只影响调整后与最终金额', async () => {
    const el = await openWith(mkView({
      lines: [mkLine(1, { ar: 2, qty: 1, amount: 2 })],
    }))
    expect(footCell(el, '客户金额')).toBe('2.00')

    await clickButton(customerRows(el)[0]!, '同项加一行')
    expect(customerRows(el)).toHaveLength(2)
    await setRowInput(customerRows(el)[1]!, '数量', '2')
    expect(cellAt(el, customerRows(el)[1]!, '客户金额')).toBe('4.00')
    expect(footCell(el, '客户金额')).toBe('6.00')

    await setRowInput(customerRows(el)[0]!, '数量', '4')
    expect(cellAt(el, customerRows(el)[0]!, '客户金额')).toBe('8.00')
    expect(footCell(el, '客户金额')).toBe('12.00')

    await setRowInput(customerRows(el)[0]!, '系数', '50')
    await setRowInput(customerRows(el)[0]!, '奖惩金额', '1.5')
    await setRowInput(customerRows(el)[1]!, '奖惩金额', '-0.5')
    const rows = customerRows(el)
    expect(cellAt(el, rows[0]!, '客户小计')).toBe('5.50')
    expect(cellAt(el, rows[1]!, '客户小计')).toBe('3.50')
    expect(footCell(el, '客户金额')).toBe('12.00')
    expect(footCell(el, '奖惩金额')).toBe('1.00')
    expect(footCell(el, '客户小计')).toBe('9.00')
    expect(el.textContent).toContain('客户金额：12.00 元')
    expect(el.textContent).toContain('×系数后：8.00 元')
    expect(el.textContent).toContain('奖惩：+1.00 元')
    expect(el.textContent).toContain('最终客户合计：9.00 元')
  })

  it('入账舍入算例: 1×1.0050 @50% 最终 0.50; 两行各 1.0050 @100% 最终合计 2.02', async () => {
    expect(customerLineAmount(1, '1.0050')).toBe(1.01)
    expect(customerLineFinal({ qty: 1, ar: '1.0050', coef: 50, bonus: 0 })).toBe(0.5)
    const two = customerTotals([
      { qty: 1, ar: '1.0050', coef: 100, bonus: 0 },
      { qty: 1, ar: '1.0050', coef: 100, bonus: 0 },
    ])
    expect(two.amount).toBe(2.02)
    expect(two.final).toBe(2.02)

    const el = await openWith(mkView({
      lines: [
        mkLine(1, { ar: 1.005, qty: 1, amount: 1.01, coef: 50 }),
        mkLine(2, { ar: 1.005, qty: 1, amount: 1.01, coef: 50 }),
      ],
    }))
    const rows = customerRows(el)
    expect(cellAt(el, rows[0]!, '客户金额')).toBe('1.01')
    expect(cellAt(el, rows[0]!, '客户小计')).toBe('0.50')
    expect(el.textContent).toContain('最终客户合计：1.00 元')

    await setRowInput(rows[0]!, '系数', '100')
    await setRowInput(customerRows(el)[1]!, '系数', '100')
    expect(footCell(el, '客户金额')).toBe('2.02')
    expect(footCell(el, '客户小计')).toBe('2.02')
    expect(el.textContent).toContain('最终客户合计：2.02 元')
  })

  it('含税总额模式只显示并计入确认总额, 保留 9 列对齐骨架并隐藏加行列; 切换方式不重复累计', async () => {
    const el = await openWith(mkView({
      lines: [mkLine(1, { ar: 2, qty: 1, amount: 2 })],
    }))
    expect(footCell(el, '客户金额')).toBe('2.00')
    expect(heads(el)).toHaveLength(10)
    await pickMode(el, '含税总额')
    await setInput(el.querySelector<HTMLInputElement>('input[aria-label="含税总额"]')!, '88.88')
    expect(el.textContent).toContain('含税总额：88.88 元')
    expect(cellAt(el, customerRows(el)[0]!, '客户金额')).toBe('—')
    expect(cellAt(el, customerRows(el)[0]!, '客户小计')).toBe('—')
    expect(footCell(el, '客户金额')).toBe('—')
    expect(footCell(el, '客户小计')).toBe('88.88')
    expect(el.textContent).not.toContain('客户金额：2.00 元')
    expect(heads(el)).toHaveLength(9)
    expect(heads(el)).toContain('客户小计')

    await pickMode(el, '按明细')
    expect(heads(el)).toHaveLength(10)
    expect(el.textContent).toContain('客户金额：2.00 元')
    expect(footCell(el, '客户金额')).toBe('2.00')
    expect(el.textContent).not.toContain('88.88')
  })

  it('保存重开回显与试算口径一致: 两行各 1.0050 @100% 显示 2.02', async () => {
    const lines = [
      mkLine(1, { ar: 1.005, qty: 1, amount: 1.01, coef: 100, finalAmount: 1.01 }),
      mkLine(2, { ar: 1.005, qty: 1, amount: 1.01, coef: 100, finalAmount: 1.01 }),
    ]
    const period: SettleCustomerPeriod = {
      id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-28`, mode: 'detail',
      amount: 2.02, lineCount: 2, legacy: false, needsVerify: false, pendingVerify: [],
      snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
      lines, version: 1, createdAt: '', updatedAt: '',
    }
    const el = await openWith(mkView({ exists: true, entered: true, total: 2.02, lines, periods: [period] }))
    const rows = customerRows(el)
    expect(cellAt(el, rows[0]!, '客户金额')).toBe('1.01')
    expect(cellAt(el, rows[0]!, '客户小计')).toBe('1.01')
    expect(footCell(el, '客户金额')).toBe('2.02')
    expect(footCell(el, '客户小计')).toBe('2.02')
    expect(el.textContent).toContain('最终客户合计：2.02 元')
  })

  it('翻页与展开执行明细不重复计数: 表尾始终合计全部客户行', async () => {
    const lines = Array.from({ length: 25 }, (_, i) => mkLine(i + 1, { ar: 1, qty: 1, amount: 1 }))
    const el = await openWith(mkView({ lines }))
    expect(customerRows(el)).toHaveLength(20)
    expect(footCell(el, '客户金额')).toBe('25.00')
    await clickButton(el, '下一页')
    expect(customerRows(el)).toHaveLength(5)
    expect(footCell(el, '客户金额')).toBe('25.00')
    expect(footCell(el, '客户小计')).toBe('25.00')
  })

  it('执行明细子行不参与客户金额与奖惩合计', async () => {
    const detailRow: SettleCustomerDetail = {
      detailId: 'd1', comboId: 'c1', stage: '执行', type: '执行类型', unit: '条',
      queue: '', pricingRemark: '', supplierTotal: 99, supplierLines: [],
    }
    const el = await openWith(mkView({
      exists: true,
      entered: true,
      lines: [
        mkLine(1, { ar: 2, qty: 1, amount: 2, bonus: 1, details: [detailRow] }),
        mkLine(2, { ar: 1, qty: 3, amount: 3, details: [detailRow] }),
      ],
      apply: { key: 'BT-1', state: '待商务审批', supplierCount: 1, rows: [] },
    }))
    expect(customerRows(el)).toHaveLength(2)
    expect(subRows(el).length).toBeGreaterThanOrEqual(1)
    expect(footCell(el, '客户金额')).toBe('5.00')
    expect(footCell(el, '奖惩金额')).toBe('1.00')
    expect(footCell(el, '客户小计')).toBe('6.00')
  })
})
