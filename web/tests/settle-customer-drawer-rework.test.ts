// @vitest-environment jsdom
// 客户结算抽屉重构 (ticket 06): 首页累计/期间/双方金额/差额/适用操作与空月区分;
// 明细唯一归属月标题、去除切月联动与新增结算期; 存量多笔主动选择原记录与切换脏保护;
// 自然月/跨月只读实际或预计期间、手动指定输入、调整期间/恢复默认/取消调整、跨年/闰月、保存回显;
// 周期设置集中在首页 (项目级)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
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
import { currentMonth, cyclePeriodOf, pricingKeyOf } from '@/biz/settleCustomer'
import type {
  SettleCustomerCycle,
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerPeriod,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()
const LAST_DAY = cyclePeriodOf('monthly', null, null, CUR)!.endOn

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
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

const KEY = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })
const MONTHLY: SettleCustomerCycle = {
  projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null,
}
const CUSTOM: SettleCustomerCycle = {
  projectId: PROJECT.id, projectName: PROJECT.name, type: 'custom', label: '每月21日至次月20日', startDay: 21, endDay: 20,
}
const MANUAL: SettleCustomerCycle = {
  projectId: PROJECT.id, projectName: PROJECT.name, type: 'manual', label: '手动指定', startDay: null, endDay: null,
}

function line(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    pricingKey: KEY, customerStageId: '1', customerStageName: '数据采集+标注', stage: '标注',
    type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '', ar: 2, qty: 10, amount: 20, remark: '',
    coef: 100, bonus: 0, finalAmount: 20, ...over,
  }
}

function period(over: Partial<SettleCustomerPeriod> = {}): SettleCustomerPeriod {
  return {
    id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 20, lineCount: 1,
    legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
    lines: [line()], version: 1, createdAt: `${CUR}-01 09:00`, updatedAt: `${CUR}-01 09:00`,
    ...over,
  }
}

function viewOf(month: string, over: Partial<SettleCustomerView> = {}): SettleCustomerView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, month, exists: false, entered: false, total: 0,
    lines: [line({ qty: 0, amount: 0, finalAmount: 0, ar: 2 })],
    apply: null, supplierTotal: 0, supplierLines: [], periods: [], customerCycle: MONTHLY, needsVerify: false,
    ...over,
  }
}

function monthsPayload(over: Partial<SettleCustomerMonthsView> = {}): SettleCustomerMonthsView {
  return {
    project: PROJECT.id, projectName: PROJECT.name,
    customerTotal: 30, supplierPayable: 9, diff: 21, customerCycle: MONTHLY,
    months: [
      {
        month: CUR, exists: false, entered: false, total: 0, updatedAt: '', applyState: null,
        periodCount: 0, needsVerify: false, startOn: `${CUR}-01`, endOn: LAST_DAY,
        supplierPayable: 0, diff: null,
      },
      {
        month: PREV, exists: true, entered: true, total: 0, updatedAt: `${PREV}-28 10:00`,
        applyState: null, periodCount: 1, needsVerify: false, startOn: `${PREV}-01`, endOn: `${PREV}-10`,
        supplierPayable: 0, diff: 0,
      },
      {
        month: PREV2, exists: true, entered: true, total: 30, updatedAt: `${PREV2}-28 10:00`,
        applyState: '已结算', periodCount: 2, needsVerify: false,
        startOn: `${PREV2}-01`, endOn: `${PREV2}-20`, supplierPayable: 9, diff: 21,
      },
    ],
    ...over,
  }
}

interface Host { el: HTMLDivElement, app: App, state: { open: boolean } }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

function okRows(rows: unknown): { code: string, message: string, data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

type ViewFn = (month: string) => SettleCustomerView
function serve(months: () => SettleCustomerMonthsView, view: ViewFn, postFn?: (url: string, body: Record<string, unknown>) => unknown): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return okRows(months())
    if (u.startsWith('/settleCustomer?')) {
      const month = new URLSearchParams(u.split('?')[1] ?? '').get('month') ?? CUR
      return okRows(view(month))
    }
    return okRows([])
  })
  postMock.mockImplementation(async (url: unknown, body: unknown) => {
    const u = String(url)
    const b = (body ?? {}) as Record<string, unknown>
    const data = postFn ? postFn(u, b) : (u === '/settle/customer-save' ? view(String(b.month ?? CUR)) : null)
    return { code: 'OK', message: 'ok', data }
  })
}

function roots(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
}
function parentRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[var(--z-modal)]'))
  if (!hit) throw new Error('月份列表抽屉未打开')
  return hit
}
function detailRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[60]'))
  if (!hit) throw new Error('明细抽屉未打开')
  return hit
}
function tableRows(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr')]
}
function heads(root: HTMLElement): string[] {
  return [...root.querySelectorAll('thead th')].map((th) => (th.textContent ?? '').trim())
}
function cellByTitle(root: HTMLElement, row: HTMLTableRowElement, title: string): string {
  const idx = heads(root).indexOf(title)
  if (idx < 0) throw new Error(`表头无「${title}」: ${heads(root).join(' / ')}`)
  return (row.querySelectorAll('td')[idx]?.textContent ?? '').trim()
}
function buttons(scope: HTMLElement): HTMLButtonElement[] {
  return [...scope.querySelectorAll<HTMLButtonElement>('button')]
}
function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = buttons(scope).find((b) => (b.textContent ?? '').trim() === text)
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${buttons(scope).map((b) => (b.textContent ?? '').trim()).filter(Boolean).join(' / ')}`)
  }
  return hit
}
function buttonContaining(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = buttons(scope).find((b) => (b.textContent ?? '').includes(text))
  if (!hit) throw new Error(`找不到含「${text}」的按钮`)
  return hit
}
function hasButton(scope: HTMLElement, text: string): boolean {
  return buttons(scope).some((b) => (b.textContent ?? '').trim() === text)
}
async function click(scope: HTMLElement, text: string): Promise<void> {
  buttonIn(scope, text).click()
  await tick()
}
async function setInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (input) {
    input.value = value
    input.dispatchEvent(new Event('input'))
    await tick()
    return
  }
  const combo = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!combo) throw new Error(`找不到输入框「${label}」`)
  combo.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  if (!pop) throw new Error(`日期弹层未打开: ${label}`)
  for (let i = 0; i < 24; i += 1) {
    const dayBtn = pop.querySelector<HTMLButtonElement>(`[data-date="${value}"]`)
    if (dayBtn) {
      dayBtn.click()
      await tick()
      return
    }
    const cells = pop.querySelectorAll<HTMLButtonElement>('[data-date]')
    const curYm = (cells[15] ?? cells[0])?.getAttribute('data-date')?.slice(0, 7) ?? ''
    const nextBtn = pop.querySelector<HTMLButtonElement>(value.slice(0, 7) > curYm ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]')
    if (!nextBtn) break
    nextBtn.click()
    await tick()
  }
  throw new Error(`未在日历弹层中找到日期 ${value}`)
}
function inputOf(scope: HTMLElement, label: string): { value: string } | null {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (input) return input
  const combo = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!combo) return null
  const valSpan = combo.querySelector('.text-ink')
  return { value: valSpan ? (valSpan.textContent?.trim() ?? '') : '' }
}
async function pickCycle(scope: HTMLElement, word: string): Promise<void> {
  const box = scope.querySelector<HTMLElement>('[aria-label="结算周期"]')
  if (!box) throw new Error('找不到结算周期下拉')
  box.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await tick()
  const pop = document.getElementById(box.getAttribute('aria-controls') ?? '') ?? document.body
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')].find((o) => (o.textContent ?? '').trim() === word)
  if (!opt) throw new Error(`找不到周期选项「${word}」`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await tick()
}

async function mountParent(): Promise<Host> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project: PROJECT, open: state.open, 'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(el)
  const host = { el, app, state }
  hosts.push(host)
  state.open = true
  await tick()
  return host
}
async function openMonthRow(host: Host, month: string): Promise<HTMLElement> {
  const row = tableRows(parentRoot(host.el)).find((r) => (r.textContent ?? '').includes(month))
  if (!row) throw new Error(`月份列表找不到「${month}」`)
  row.click()
  await tick()
  return detailRoot(host.el)
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  clearDocument()
})
afterEach(() => {
  for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
  document.body.innerHTML = ''
})

function clearDocument(): void {
  document.body.innerHTML = ''
}

describe('首页累计、月份列表与入口', () => {
  it('展示累计客户结算/供应商应付/双侧差额; 月份行含期间、双方金额、差额、适用操作; 空月与已录零元可区分', async () => {
    serve(() => monthsPayload(), (month) => viewOf(month))
    const host = await mountParent()
    const root = parentRoot(host.el)
    expect(root.textContent).toContain('累计客户结算：30.00 元')
    expect(root.textContent).toContain('供应商应付：9.00 元')
    expect(root.textContent).toContain('双侧结算差额：+21.00 元')
    expect(heads(root)).toEqual(['归属月', '期间', '客户结算', '供应商应付', '双侧差额', '供应商申请', '操作'])
    const rows = tableRows(root)
    expect(rows).toHaveLength(3)
    expect(cellByTitle(root, rows[0]!, '归属月')).toBe(CUR)
    expect(cellByTitle(root, rows[0]!, '期间')).toBe(`${CUR}-01 ~ ${LAST_DAY}`)
    expect(cellByTitle(root, rows[0]!, '客户结算')).toBe('未录')
    expect(cellByTitle(root, rows[0]!, '供应商应付')).toBe('0.00')
    expect(cellByTitle(root, rows[0]!, '双侧差额')).toBe('—')
    expect(cellByTitle(root, rows[0]!, '操作')).toBe('录入')

    expect(cellByTitle(root, rows[1]!, '客户结算')).toBe('0.00')
    expect(rows[1]!.textContent).not.toContain('未录')
    expect(cellByTitle(root, rows[1]!, '双侧差额')).toBe('0.00')
    expect(cellByTitle(root, rows[1]!, '操作')).toBe('修改')

    expect(cellByTitle(root, rows[2]!, '期间')).toContain(`${PREV2}-01 ~ ${PREV2}-20`)
    expect(cellByTitle(root, rows[2]!, '期间')).toContain('存量2笔')
    expect(cellByTitle(root, rows[2]!, '客户结算')).toBe('30.00')
    expect(cellByTitle(root, rows[2]!, '供应商应付')).toBe('9.00')
    expect(cellByTitle(root, rows[2]!, '双侧差额')).toBe('+21.00')
    expect(cellByTitle(root, rows[2]!, '操作')).toBe('逐笔更正')
  })

  it('周期设置集中在首页: 跨月保存后按月重新预览, 项目级语义不变; 明细不再含周期设置', async () => {
    let cycle = MONTHLY
    const savedCycles: Array<Record<string, unknown>> = []
    serve(
      () => monthsPayload({
        customerCycle: cycle,
        months: monthsPayload().months.map((m) => m.month === CUR
          ? { ...m, startOn: cycle.type === 'custom' ? cyclePeriodOf('custom', 21, 20, CUR)!.startOn : m.startOn, endOn: cycle.type === 'custom' ? cyclePeriodOf('custom', 21, 20, CUR)!.endOn : m.endOn }
          : m),
      }),
      (month) => viewOf(month, { customerCycle: cycle }),
      (url, body) => {
        if (url !== '/settle/customer-cycle-save') return null
        savedCycles.push(body)
        cycle = CUSTOM
        return CUSTOM
      },
    )
    const host = await mountParent()
    const root = parentRoot(host.el)
    await click(root, '修改周期')
    await pickCycle(root, '跨月')
    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期起始日"]')?.value).toBe('21')
    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期结束日"]')?.value).toBe('20')
    const preview = cyclePeriodOf('custom', 21, 20, CUR)!
    expect(root.textContent).toContain(preview.startOn)
    expect(root.textContent).toContain(preview.endOn)
    await click(root, '保存周期')
    expect(savedCycles).toEqual([{ project: PROJECT.id, type: 'custom', startDay: 21, endDay: 20 }])
    const after = tableRows(parentRoot(host.el))[0]!
    expect(cellByTitle(parentRoot(host.el), after, '期间')).toBe(`${preview.startOn} ~ ${preview.endOn}`)

    const detail = await openMonthRow(host, CUR)
    expect(detail.querySelector('[aria-label="结算周期"]')).toBeNull()
  })
})

describe('明细唯一归属月与期间', () => {
  it('录入标题显示唯一归属月, 无切月控件; 空月自然月只读展示预计期间, 保存直接带默认期间', async () => {
    serve(() => monthsPayload(), (month) => viewOf(month))
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    expect(detail.textContent).toContain(`客户结算 · ${CUR}`)
    expect(detail.querySelector('input[type="month"]')).toBeNull()
    expect(hasButton(detail, '新增结算期')).toBe(false)
    expect(detail.textContent).toContain('预计期间')
    expect(detail.textContent).toContain(`${CUR}-01 ~ ${LAST_DAY}`)
    expect(inputOf(detail, '开始日期')).toBeNull()
    expect(inputOf(detail, '结束日期')).toBeNull()
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ project: PROJECT.id, month: CUR, startOn: `${CUR}-01`, endOn: LAST_DAY })
    expect(body).not.toHaveProperty('recordId')
  })

  it('跨年与闰月按项目周期只读预览', async () => {
    const crossView = (month: string) => viewOf(month, { customerCycle: CUSTOM })
    const leapView = (month: string) => viewOf(month, { customerCycle: MONTHLY })
    serve(() => monthsPayload({
      customerCycle: CUSTOM,
      months: [
        { month: '2027-01', exists: false, entered: false, total: 0, updatedAt: '', applyState: null, periodCount: 0, needsVerify: false, startOn: '2026-12-21', endOn: '2027-01-20', supplierPayable: 0, diff: null },
        { month: '2028-02', exists: false, entered: false, total: 0, updatedAt: '', applyState: null, periodCount: 0, needsVerify: false, startOn: '2028-02-01', endOn: '2028-02-29', supplierPayable: 0, diff: null },
      ],
    }), (month) => (month === '2028-02' ? leapView(month) : crossView(month)))
    const host = await mountParent()
    const cross = await openMonthRow(host, '2027-01')
    expect(cross.textContent).toContain('2026-12-21 ~ 2027-01-20')
    expect(inputOf(cross, '开始日期')).toBeNull()
    await click(cross, '返回月份列表')
    const leap = await openMonthRow(host, '2028-02')
    expect(leap.textContent).toContain('2028-02-01 ~ 2028-02-29')
  })

  it('已保存月重新打开显示实际期间并标识已调整; 调整期间/取消调整/恢复默认, 保存后回显实际期间', async () => {
    let savedStart = `${CUR}-01`
    let savedEnd = `${CUR}-10`
    let savedReason = ''
    const view = (month: string): SettleCustomerView => viewOf(month, {
      exists: true, entered: true, total: 20, lines: [line()],
      periods: [period({ startOn: savedStart, endOn: savedEnd, lines: [line()] })],
      customerCycle: MONTHLY,
    })
    serve(() => monthsPayload(), view, (url, body) => {
      if (url !== '/settle/customer-save') return null
      savedStart = String(body.startOn)
      savedEnd = String(body.endOn)
      savedReason = String(body.reason ?? '')
      return view(CUR)
    })
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    expect(detail.textContent).toContain('实际期间')
    expect(detail.textContent).toContain(`${CUR}-01 ~ ${CUR}-10`)
    expect(detail.textContent).toContain('已调整')
    expect(inputOf(detail, '开始日期')).toBeNull()

    await click(detail, '调整期间')
    expect(inputOf(detail, '开始日期')?.value).toBe(`${CUR}-01`)
    expect(inputOf(detail, '结束日期')?.value).toBe(`${CUR}-10`)
    await setInput(detailRoot(host.el), '开始日期', `${CUR}-02`)
    await click(detailRoot(host.el), '取消调整')
    expect(inputOf(detailRoot(host.el), '开始日期')).toBeNull()
    expect(detailRoot(host.el).textContent).toContain(`${CUR}-01 ~ ${CUR}-10`)
    await click(detailRoot(host.el), '返回月份列表')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(host.el.textContent).not.toContain('放弃未保存的修改？')

    const again = await openMonthRow(host, CUR)
    await click(again, '调整期间')
    await setInput(detailRoot(host.el), '结束日期', `${CUR}-15`)
    await click(detailRoot(host.el), '恢复默认')
    expect(inputOf(detailRoot(host.el), '开始日期')?.value).toBe(`${CUR}-01`)
    expect(inputOf(detailRoot(host.el), '结束日期')?.value).toBe(LAST_DAY)
    expect(detailRoot(host.el).textContent).not.toContain('已调整')

    await setInput(detailRoot(host.el), '结束日期', `${CUR}-20`)
    expect(detailRoot(host.el).textContent).toContain('已调整')
    await setInput(detailRoot(host.el), '更正原因', '期间调整')
    await click(detailRoot(host.el), '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '期间调整', startOn: `${CUR}-01`, endOn: `${CUR}-20` })
    expect(savedReason).toBe('期间调整')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)

    const reopened = await openMonthRow(host, CUR)
    expect(reopened.textContent).toContain('实际期间')
    expect(reopened.textContent).toContain(`${CUR}-01 ~ ${CUR}-20`)
    expect(reopened.textContent).toContain('已调整')
  })

  it('手动指定直接显示起止日期输入; 新录入校验合法日期; 存量缺失日期保持待核实', async () => {
    let view = viewOf(CUR, { customerCycle: MANUAL })
    serve(() => monthsPayload({ customerCycle: MANUAL }), () => view)
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    expect(inputOf(detail, '开始日期')?.value).toBe('')
    expect(inputOf(detail, '结束日期')?.value).toBe('')
    expect(hasButton(detail, '调整期间')).toBe(false)
    await click(detail, '保存')
    expect(postMock).not.toHaveBeenCalled()
    expect(detail.textContent).toContain('请填写客户结算起止日期')
    await setInput(detail, '开始日期', `${CUR}-20`)
    await setInput(detail, '结束日期', `${CUR}-05`)
    await click(detail, '保存')
    expect(postMock).not.toHaveBeenCalled()
    expect(detail.textContent).toContain('结束日期不能早于开始日期')
    await setInput(detail, '开始日期', `${CUR}-05`)
    await setInput(detail, '结束日期', `${CUR}-28`)
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).toMatchObject({ month: CUR, startOn: `${CUR}-05`, endOn: `${CUR}-28` })

    // 存量缺失日期: 手动周期也标待核实, 未补日期仍可只改备注保存
    view = viewOf(CUR, {
      exists: true, entered: true, total: 20, lines: [line()],
      customerCycle: MANUAL,
      periods: [period({ startOn: '', endOn: '', legacy: true, needsVerify: true, pendingVerify: ['startOn', 'endOn'] })],
    })
    postMock.mockClear()
    const legacy = await openMonthRow(host, CUR)
    expect(legacy.textContent).toContain('待核实')
    expect(inputOf(legacy, '开始日期')?.value).toBe('')
    await setInput(legacy, '备注', '只改备注')
    await click(legacy, '保存')
    expect(postMock).not.toHaveBeenCalled()
    await setInput(legacy, '更正原因', '补充明细备注')
    await click(legacy, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, legacyBody] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(legacyBody).toMatchObject({ recordId: 'p1', startOn: '', endOn: '', reason: '补充明细备注' })
  })
})

describe('存量同月多笔选择与脏保护', () => {
  it('存量同月多笔点选前逐笔展示创建人/创建时间/结算说明; 未选中汇总栏显示已保存整月合计与差额一致, 选中后切回单笔试算', async () => {
    const p1 = period({
      id: 'p1', startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 10, version: 1,
      createdByName: '白慧娟', createdAt: `${CUR}-01 09:00`, remark: '第一批说明',
      lines: [line({ qty: 5, amount: 10, finalAmount: 10 })],
    })
    const p2 = period({
      id: 'p2', startOn: `${CUR}-11`, endOn: `${CUR}-20`, amount: 20, version: 3,
      createdByName: '张三', createdAt: `${CUR}-02 10:00`,
      lines: [line({ qty: 10, amount: 20, finalAmount: 20 })],
    })
    const view: SettleCustomerView = viewOf(CUR, {
      exists: true, entered: true, total: 30, lines: [line({ qty: 15, amount: 30, finalAmount: 30 })],
      periods: [p1, p2],
      apply: { key: 'BT-1', state: '待商务审批', supplierCount: 1, rows: [] },
      supplierTotal: 25,
      supplierLines: [{
        pricingKey: KEY, customerStageId: '1', stage: '标注', sup: 'S-001', supplierName: '成都云标',
        applyCode: 'SA-1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
        qty: 25, price: 1, amount: 25,
      }],
    })
    serve(() => monthsPayload(), () => view)
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    const p1Btn = buttonContaining(detail, '#p1')
    const p2Btn = buttonContaining(detail, '#p2')
    expect(p1Btn.textContent).toContain('白慧娟')
    expect(p1Btn.textContent).toContain(`${CUR}-01 09:00`)
    expect(p1Btn.textContent).toContain('第一批说明')
    expect(p2Btn.textContent).toContain('张三')
    expect(p2Btn.textContent).toContain(`${CUR}-02 10:00`)
    expect(p2Btn.textContent).not.toContain('第一批说明')
    expect(detail.textContent).toContain('最终客户合计：30.00 元')
    expect(detail.textContent).toContain('差额：+5.00 元')
    expect(detail.textContent).not.toContain('客户金额：0.00')

    p2Btn.click()
    await tick()
    expect(detailRoot(host.el).textContent).toContain('最终客户合计：20.00 元')
    expect(detailRoot(host.el).textContent).toContain('差额：+5.00 元')
  })

  it('空白月首次录入即可填写选填结算说明, 保存提交 remark 且重开回显', async () => {
    let saved = viewOf(CUR)
    serve(() => monthsPayload(), () => saved, (url, body) => {
      if (url !== '/settle/customer-save') return null
      const savedLines = [line({ qty: 10, amount: 20, finalAmount: 20 })]
      saved = viewOf(CUR, {
        exists: true, entered: true, total: 20, lines: savedLines,
        periods: [period({ remark: String(body.remark ?? ''), lines: savedLines })],
      })
      return saved
    })
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    expect(inputOf(detail, '结算说明')).toBeTruthy()
    await setInput(detail, '结算说明', '首次结算说明')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ month: CUR, remark: '首次结算说明' })
    expect(body).not.toHaveProperty('recordId')

    const reopened = await openMonthRow(host, CUR)
    expect(inputOf(reopened, '结算说明')?.value).toBe('首次结算说明')
  })

  it('表单未保存改动时禁用调整归属月并提示; 无改动时可正常发起', async () => {
    const view = viewOf(CUR, {
      exists: true, entered: true, total: 20, lines: [line()],
      periods: [period({ lines: [line()] })],
    })
    serve(() => monthsPayload(), () => view)
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    const moveBtn = buttonIn(detail, '调整归属月')
    expect(moveBtn.disabled).toBe(false)

    await setInput(detailRoot(host.el), 'AR', '3')
    const dirtyDetail = detailRoot(host.el)
    expect(buttonIn(dirtyDetail, '调整归属月').disabled).toBe(true)
    expect(dirtyDetail.textContent).toContain('当前有未保存改动')
    buttonIn(dirtyDetail, '调整归属月').click()
    await tick()
    expect(inputOf(dirtyDetail, '目标归属月')).toBeNull()

    await setInput(dirtyDetail, 'AR', '2')
    expect(buttonIn(dirtyDetail, '调整归属月').disabled).toBe(false)

    await setInput(dirtyDetail, '结算说明', '补充说明')
    expect(buttonIn(dirtyDetail, '调整归属月').disabled).toBe(true)

    await setInput(dirtyDetail, '结算说明', '')
    buttonIn(dirtyDetail, '调整归属月').click()
    await tick()
    expect(inputOf(dirtyDetail, '目标归属月')).toBeTruthy()
  })

  it('不默认选中任何记录; 主动选择原记录后更正; 切换记录时保护未保存内容', async () => {
    const p1 = period({
      id: 'p1', startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 10, version: 1,
      lines: [line({ qty: 5, amount: 10, finalAmount: 10 })],
    })
    const p2 = period({
      id: 'p2', startOn: `${CUR}-11`, endOn: `${CUR}-20`, amount: 20, version: 3,
      lines: [line({ qty: 10, amount: 20, finalAmount: 20 })],
    })
    const view: SettleCustomerView = viewOf(CUR, {
      exists: true, entered: true, total: 30, lines: [line({ qty: 15, amount: 30, finalAmount: 30 })],
      periods: [p1, p2],
    })
    serve(() => monthsPayload(), () => view)
    const host = await mountParent()
    const detail = await openMonthRow(host, CUR)
    expect(detail.textContent).toContain('存量同月多笔')
    expect(hasButton(detail, '新增结算期')).toBe(false)
    expect(inputOf(detail, 'AR')).toBeNull()
    const p1Btn = buttonContaining(detail, '#p1')
    const p2Btn = buttonContaining(detail, '#p2')
    expect(p1Btn.textContent).toContain('10.00')
    expect(p2Btn.textContent).toContain('20.00')
    expect(buttonIn(detail, '保存').disabled).toBe(true)
    p2Btn.click()
    await tick()
    expect(inputOf(detailRoot(host.el), '数量')?.value).toBe('10')
    await setInput(detailRoot(host.el), 'AR', '3')
    await click(detailRoot(host.el), '切换记录')
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await click(host.el, '继续编辑')
    expect(inputOf(detailRoot(host.el), 'AR')?.value).toBe('3')
    await click(detailRoot(host.el), '切换记录')
    await click(host.el, '放弃改动')
    expect(inputOf(detailRoot(host.el), 'AR')).toBeNull()
    expect(detailRoot(host.el).textContent).toContain('存量同月多笔')
    buttonContaining(detailRoot(host.el), '#p1').click()
    await tick()
    expect(inputOf(detailRoot(host.el), '数量')?.value).toBe('5')
    await setInput(detailRoot(host.el), '数量', '6')
    await setInput(detailRoot(host.el), '更正原因', '第一笔补录')
    await click(detailRoot(host.el), '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).toMatchObject({
      recordId: 'p1', version: 1, reason: '第一笔补录', month: CUR,
      startOn: `${CUR}-01`, endOn: `${CUR}-10`,
    })
  })
})
