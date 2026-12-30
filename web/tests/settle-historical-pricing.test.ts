// @vitest-environment jsdom
// 客户结算历史计价保留与补充明细 (ticket 09): 「添加计价项」默认仅启用项, 更正显式显示停用项后补录;
// 旧行条件/实际单价原样保留, 可明确改价; 新录入只保存主动添加的行, 不自动补零行。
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
import { get, post } from '@/api/http'
import SettleCustomerDrawer from '@/components/SettleCustomerDrawer.vue'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import type {
  SettleCustomerLine,
  SettleCustomerPeriod,
  SettleCustomerPricingOption,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()

const PROJECT = {
  id: 'PRJ-H09', name: '历史计价项目', pm: '沈枭雄', state: '执行中', customer: 'C1',
  customerShort: '客户', started: '2026-01-01', deadline: '', accuracy: '', insiders: 0,
  createdAt: '2026-01-01', parties: [], pricing: [], stages: [], tags: [], logs: [],
  bizOwners: ['白慧娟'],
} as unknown as Project

const KEY1 = pricingKeyOf({ customerStageId: '9201', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
const KEY2 = pricingKeyOf({ customerStageId: '9201', type: '语音采集', unit: '小时', queue: 'Q-02', pricingRemark: '夜间' })
const KEY3 = pricingKeyOf({ customerStageId: '9201', type: '违规归类', unit: '条', queue: 'Q-03', pricingRemark: '' })

function oldLine(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    id: 'L1', customerPricingId: 'cp1', pricingKey: KEY1, customerStageId: '9201',
    customerStageName: '标注+质检', stage: '标注', type: '内容审核', unit: '条',
    queue: 'Q-01', pricingRemark: '含返工', ar: 10, qty: 100, amount: 1000,
    coef: 100, bonus: 0, finalAmount: 1000, remark: '', ...over,
  }
}

function option(over: Partial<SettleCustomerPricingOption> = {}): SettleCustomerPricingOption {
  return {
    customerPricingId: 'cp1', pricingKey: KEY1, customerStageId: '9201',
    customerStageName: '标注+质检', stage: '标注', type: '内容审核', unit: '条',
    queue: 'Q-01', pricingRemark: '含返工', ar: 10, disabled: false, available: true, ...over,
  }
}

const disabledOption = option({
  customerPricingId: 'cp2', pricingKey: KEY2, stage: '采集', type: '语音采集', unit: '小时',
  queue: 'Q-02', pricingRemark: '夜间', ar: 5, disabled: true, available: false,
})
const enabledOption = option({
  customerPricingId: 'cp3', pricingKey: KEY3, stage: '质检', type: '违规归类', unit: '条',
  queue: 'Q-03', pricingRemark: '', ar: 8,
})

function periodView(lines: SettleCustomerLine[], total: number): SettleCustomerPeriod {
  const periodLines = lines.map((l) => ({
    id: l.id, customerPricingId: l.customerPricingId, pricingKey: l.pricingKey,
    customerStageId: l.customerStageId, customerStageName: l.customerStageName, stage: l.stage,
    type: l.type, unit: l.unit, queue: l.queue, pricingRemark: l.pricingRemark,
    ar: l.ar, qty: l.qty, amount: l.amount, coef: l.coef, bonus: l.bonus,
    finalAmount: l.finalAmount, remark: l.remark,
  }))
  return {
    id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-28`, amount: total,
    lineCount: periodLines.length, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: [] }, lines: periodLines, version: 1, createdAt: '', updatedAt: '',
  }
}

function viewOf(lines: SettleCustomerLine[], total: number, options: SettleCustomerPricingOption[], exists = true): SettleCustomerView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists, entered: exists, total,
    lines, apply: null, supplierTotal: 0, supplierLines: [],
    periods: exists ? [periodView(lines, total)] : [],
    customerCycle: { projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null },
    needsVerify: false, pricingOptions: options,
  }
}

interface Host { el: HTMLDivElement, app: App, state: { open: boolean } }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function serve(view: SettleCustomerView): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) {
      return { code: 'OK', message: 'ok', data: { rows: { project: PROJECT.id, projectName: PROJECT.name, months: [{ month: CUR, exists: view.exists, total: view.total, updatedAt: '', applyState: null }] } } }
    }
    if (u.startsWith('/settleCustomer?')) return { code: 'OK', message: 'ok', data: { rows: view } }
    return { code: 'OK', message: 'ok', data: { rows: [] } }
  })
}

async function openDetail(): Promise<HTMLElement> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project: PROJECT, open: state.open, 'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(el)
  hosts.push({ el, app, state })
  state.open = true
  await tick()
  const row = [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(CUR))
  if (!row) throw new Error('月份行未渲染')
  row.click()
  await tick()
  const detail = [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains('z-[60]'))
  if (!detail) throw new Error('明细抽屉未打开')
  return detail
}

function buttons(scope: HTMLElement): HTMLButtonElement[] {
  return [...scope.querySelectorAll<HTMLButtonElement>('button')]
}

function buttonWith(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = buttons(scope).find((b) => (b.textContent ?? '').trim() === text)
    ?? buttons(scope).find((b) => (b.textContent ?? '').includes(text))
  if (!hit) throw new Error(`找不到按钮「${text}」; 实有: ${buttons(scope).map((b) => (b.textContent ?? '').trim()).join(' / ')}`)
  return hit
}

async function click(scope: HTMLElement, text: string): Promise<void> {
  buttonWith(scope, text).click()
  await tick()
}

function customerRows(scope: HTMLElement): HTMLTableRowElement[] {
  return [...scope.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-customer-row')]
}

function inputOf(row: HTMLElement, label: string): HTMLInputElement {
  const input = row.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`行里找不到输入框「${label}」`)
  return input
}

async function setInput(input: HTMLInputElement, value: string): Promise<void> {
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
}

async function setDetailInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`找不到输入框「${label}」`)
  await setInput(input, value)
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: null })
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
  document.body.innerHTML = ''
  clearToasts()
})

describe('ticket 09 历史计价保留与补充明细', () => {
  it('更正可显式显示已停用项补行: 旧行保价保条件, 合计 1100, 新行单独保存', async () => {
    const view = viewOf([oldLine()], 1000, [option({ ar: 12 }), disabledOption, enabledOption])
    serve(view)
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const detail = await openDetail()
    expect(customerRows(detail)).toHaveLength(1)
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')
    expect(customerRows(detail)[0]!.textContent).toContain('Q-01')
    expect(customerRows(detail)[0]!.textContent).toContain('含返工')

    await click(detail, '添加计价项')
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('违规归类'))).toBe(true)
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('语音采集'))).toBe(false)
    const reveal = detail.querySelector<HTMLInputElement>('input[aria-label="显示已停用项"]')
    expect(reveal).toBeTruthy()
    reveal!.click()
    await tick()
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('语音采集'))).toBe(true)
    await click(detail, '语音采集')
    expect(customerRows(detail)).toHaveLength(2)
    const added = customerRows(detail)[1]!
    expect(inputOf(added, 'AR').value).toBe('5')
    await setInput(inputOf(added, '数量'), '20')
    expect(detail.textContent).toContain('最终客户合计：1,100.00 元')
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')

    await setDetailInput(detail, '更正原因', '补录历史工作')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '补录历史工作' })
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(2)
    expect(lines[0]).toMatchObject({ id: 'L1', customerPricingId: 'cp1', pricingKey: KEY1, ar: 10, qty: 100 })
    expect(lines[1]).toMatchObject({ customerPricingId: 'cp2', pricingKey: KEY2, ar: 5, qty: 20, remark: '' })
    expect(lines[1]!.id).toBeUndefined()
  })

  it('允许经办人明确修改旧行实际单价并原样提交其他旧行', async () => {
    const view = viewOf([oldLine(), oldLine({ id: 'L2', customerPricingId: 'cp3', pricingKey: KEY3, type: '违规归类', queue: 'Q-03', pricingRemark: '', ar: 12, qty: 10, amount: 120, finalAmount: 120 })], 1120, [option({ ar: 12 }), enabledOption])
    serve(view)
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const detail = await openDetail()
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '11')
    await setDetailInput(detail, '更正原因', '明确改价')
    await click(detail, '保存')
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(2)
    expect(lines[0]).toMatchObject({ id: 'L1', ar: 11, qty: 100, pricingKey: KEY1 })
    expect(lines[1]).toMatchObject({ id: 'L2', ar: 12, qty: 10, pricingKey: KEY3 })
  })

  it('重复打开保存原样提交旧行 id 与价格, 不追加零行', async () => {
    const view = viewOf([oldLine(), oldLine({ id: 'L2', customerPricingId: 'cp1', pricingKey: KEY1, ar: 11, qty: 20, amount: 220, finalAmount: 220 })], 1220, [option({ ar: 12 }), enabledOption])
    serve(view)
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const detail = await openDetail()
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body.reason ?? '').toBe('')
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(2)
    expect(lines.map((l) => [l.id, l.ar, l.qty])).toEqual([['L1', 10, 100], ['L2', 11, 20]])
  })

  it('新录入不自动铺零行: 「添加计价项」仅启用项可选, 只保存主动添加的行', async () => {
    const view = viewOf([], 0, [option(), disabledOption, enabledOption], false)
    serve(view)
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: viewOf([oldLine()], 50, [option(), disabledOption, enabledOption]) })
    const detail = await openDetail()
    expect(customerRows(detail)).toHaveLength(0)
    await click(detail, '添加计价项')
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('内容审核'))).toBe(true)
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('违规归类'))).toBe(true)
    expect(buttons(detail).some((b) => (b.textContent ?? '').includes('语音采集'))).toBe(false)
    expect(detail.querySelector('input[aria-label="显示已停用项"]')).toBeNull()
    await click(detail, '内容审核')
    expect(customerRows(detail)).toHaveLength(1)
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')
    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '5')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(1)
    expect(lines[0]).toMatchObject({ customerPricingId: 'cp1', pricingKey: KEY1, ar: 10, qty: 5 })
    expect(lines[0]!.id).toBeUndefined()
  })
})
