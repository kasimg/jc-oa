// @vitest-environment jsdom
// 客户结算抽屉 (§3.1 W1–W8 + §3.3 纯函数): 月份列表列/倒序/空态跳转 + 嵌套明细 z-[60] 同表同轴/
// 执行侧/未结算与未匹配/空态隐藏列/保存与刷新/取消不刷新/脏保护 (切月/返回/取消/×/遮罩)/保存前校验;
// 另钉 ConfirmBox zIndex 缺省与覆盖。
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
import ConfirmBox from '@/components/ConfirmBox.vue'
import SettleCustomerDrawer from '@/components/SettleCustomerDrawer.vue'
import { vOaTip } from '@/components/oaTip'
import {
  customerDiff,
  currentMonth,
  customerInputError,
  groupSupplierLines,
  monthRangeOf,
  monthRowsOf,
  pricingKeyOf,
  supplierAmountByKey,
  supplierTotalOf,
  toSaveLines,
} from '@/biz/settleCustomer'
import type {
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerPeriod,
  SettleCustomerPeriodLine,
  SettleCustomerSupplierLine,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const PROJECT = {
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

const CUR = currentMonth()

function prevMonthOf(ym: string): string {
  const [y, m] = ym.split('-').map(Number) as [number, number]
  return m === 1 ? `${y - 1}-12` : `${y}-${String(m - 1).padStart(2, '0')}`
}
const OTHER = prevMonthOf(CUR)

const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工' })
const KEY2 = pricingKeyOf({ customerStageId: '2', type: '违规归类', unit: '条', queue: '', pricingRemark: '' })
const KEYX = pricingKeyOf({ customerStageId: '', type: '抽检', unit: '条', queue: '', pricingRemark: '' })

function line1(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    pricingKey: KEY1, customerStageId: '1', customerStageName: '数据采集+标注', stage: '标注',
    type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工',
    ar: 2, qty: 10, amount: 20, remark: '', ...over,
  }
}

function line2(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    pricingKey: KEY2, customerStageId: '2', customerStageName: '质量检查', stage: '质检',
    type: '违规归类', unit: '条', queue: '', pricingRemark: '',
    ar: '', qty: 0, amount: 0, remark: '', ...over,
  }
}

function supLine(over: Partial<SettleCustomerSupplierLine> = {}): SettleCustomerSupplierLine {
  return {
    pricingKey: KEY1, customerStageId: '1', stage: '标注', sup: 'S-001', supplierName: '成都云标',
    applyCode: 'SA-2612-001', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '含返工',
    qty: 10, price: 1, amount: 7, ...over,
  }
}

const APPLY = { key: 'BT-202612-001', state: '待商务审批', supplierCount: 2, rows: [] }

const VIEW_FULL: SettleCustomerView = {
  project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, total: 20,
  lines: [line1(), line2()],
  apply: APPLY,
  supplierTotal: 10,
  supplierLines: [
    supLine(),
    supLine({ sup: 'S-002', supplierName: '西安数联', applyCode: 'SA-2612-002', amount: 3 }),
  ],
}

const VIEW_NULL: SettleCustomerView = {
  project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, total: 0,
  lines: [line1()],
  apply: null,
  supplierTotal: 0,
  supplierLines: [],
}

const VIEW_UNMATCHED: SettleCustomerView = {
  project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, total: 0,
  lines: [line1(), line2({ ar: 1, qty: 5, amount: 5 })],
  apply: { ...APPLY, key: 'BT-202612-002' },
  supplierTotal: 20,
  supplierLines: [
    supLine(),
    supLine({
      pricingKey: KEYX, customerStageId: '', stage: '抽检', sup: 'S-003', supplierName: '数点科技',
      applyCode: 'SA-2612-003', type: '抽检', unit: '条', queue: '', pricingRemark: '', qty: 5, price: 2, amount: 13,
    }),
  ],
}

const MONTHS_VIEW: SettleCustomerMonthsView = {
  project: PROJECT.id, projectName: PROJECT.name,
  customerTotal: 1500, supplierPayable: 10, diff: 1490,
  customerCycle: { projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null },
  months: [
    {
      month: CUR, exists: false, entered: false, total: 0, updatedAt: '', applyState: null,
      periodCount: 0, needsVerify: false, startOn: `${CUR}-01`, endOn: `${CUR}-28`, supplierPayable: 0, diff: null,
    },
    {
      month: OTHER, exists: true, entered: true, total: 1500, updatedAt: '2026-11-30 10:20',
      applyState: '待供应商确认', periodCount: 1, needsVerify: false,
      startOn: `${OTHER}-01`, endOn: `${OTHER}-10`, supplierPayable: 10, diff: 1490,
    },
  ],
}

interface Host { el: HTMLDivElement, state: { open: boolean }, app: App }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function mountParent(): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project: PROJECT,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.use(createPinia())
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  const host = { el, state, app }
  hosts.push(host)
  return host
}

function mountConfirm(props: Record<string, unknown> = {}): { el: HTMLDivElement, app: App } {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(ConfirmBox, { title: '确认', ...props }) })
  app.mount(el)
  hosts.push({ el, state: { open: true }, app })
  return { el, app }
}

function okRows(rows: unknown): { code: string, message: string, data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

function serve(opts: {
  months?: SettleCustomerMonthsView | (() => unknown)
  customer?: SettleCustomerView | ((url: string) => unknown)
  failMonths?: string
}): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) {
      if (opts.failMonths) return { code: 'STL-0039', message: opts.failMonths, data: null }
      const payload = typeof opts.months === 'function' ? opts.months() : (opts.months ?? MONTHS_VIEW)
      return okRows(payload)
    }
    if (u.startsWith('/settleCustomer')) {
      const payload = typeof opts.customer === 'function' ? opts.customer(u) : (opts.customer ?? VIEW_FULL)
      return okRows(payload)
    }
    return { code: 'OK', message: 'ok', data: { rows: [] } }
  })
}

function roots(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
}

function parentRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[var(--z-modal)]') && (x.textContent ?? '').includes('累计客户结算'))
  if (!hit) throw new Error(`找不到月份列表抽屉; 现有浮层: ${roots(el).map((x) => x.className).join(' | ')}`)
  return hit
}

function detailRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[60]'))
  if (!hit) throw new Error(`找不到明细抽屉; 现有浮层: ${roots(el).map((x) => x.className).join(' | ')}`)
  return hit
}

function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = [...scope.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => (b.textContent ?? '').trim() === text || b.getAttribute('aria-label') === text)
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${[...scope.querySelectorAll<HTMLButtonElement>('button')].map((b) => (b.textContent ?? '').trim()).join(' / ')}`)
  }
  return hit
}

async function clickButton(scope: HTMLElement, text: string): Promise<void> {
  buttonIn(scope, text).click()
  await tick()
}

function tablesOf(root: HTMLElement): HTMLTableElement[] {
  return [...root.querySelectorAll<HTMLTableElement>('table')]
}

function heads(root: HTMLElement, tableIdx = 0): string[] {
  const tbl = tablesOf(root)[tableIdx]
  return tbl ? [...tbl.querySelectorAll('thead th')].map((th) => (th.textContent ?? '').trim()) : []
}

function tableRows(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr')]
}

function customerRows(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-customer-row')]
}

function subRows(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-subrow')]
}

function cellByTitle(root: HTMLElement, row: HTMLTableRowElement, title: string): string {
  const tbl = row.closest('table') ?? root
  const ths = [...tbl.querySelectorAll('thead th')].map((th) => (th.textContent ?? '').trim())
  const idx = ths.indexOf(title)
  if (idx < 0) throw new Error(`表头无「${title}」: ${ths.join(' / ')}`)
  return (row.querySelectorAll('td')[idx]?.textContent ?? '').trim()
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

async function pickDate(scope: HTMLElement, label: string, ymd: string): Promise<void> {
  const combo = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!combo) throw new Error(`找不到日期选择框「${label}」`)
  combo.click()
  await tick()
  const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
  if (!pop) throw new Error(`日期弹层未打开: ${label}`)
  for (let i = 0; i < 24; i += 1) {
    const dayBtn = pop.querySelector<HTMLButtonElement>(`[data-date="${ymd}"]`)
    if (dayBtn) {
      dayBtn.click()
      await tick()
      return
    }
    const cells = pop.querySelectorAll<HTMLButtonElement>('[data-date]')
    const curYm = (cells[15] ?? cells[0])?.getAttribute('data-date')?.slice(0, 7) ?? ''
    const nextBtn = pop.querySelector<HTMLButtonElement>(ymd.slice(0, 7) > curYm ? 'button[aria-label="下个月"]' : 'button[aria-label="上个月"]')
    if (!nextBtn) break
    nextBtn.click()
    await tick()
  }
  throw new Error(`未在日历弹层中找到日期 ${ymd}`)
}

async function setPeriodDates(scope: HTMLElement, startOn: string, endOn: string): Promise<void> {
  await pickDate(scope, '开始日期', startOn)
  await pickDate(scope, '结束日期', endOn)
}

async function openParent(host: Host): Promise<void> {
  host.state.open = true
  await tick()
}

async function setDetailInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`明细抽屉里找不到输入框「${label}」`)
  await setInput(input, value)
}

async function openDetail(host: Host, month = CUR): Promise<HTMLElement> {
  const row = tableRows(parentRoot(host.el)).find((r) => (r.textContent ?? '').includes(month))
  if (!row) throw new Error(`月份列表里找不到「${month}」行`)
  row.click()
  await tick()
  return detailRoot(host.el)
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } })
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: null })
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

describe('biz/settleCustomer 纯函数', () => {
  it('pricingKeyOf 去首尾空白拼 5 元组 JSON 数组串; 月范围倒序含首尾/缺失回落当月', () => {
    expect(pricingKeyOf({ customerStageId: ' 1 ', type: '内容审核', unit: '条', queue: ' Q-01 ', pricingRemark: '含返工' }))
      .toBe('["1","内容审核","条","Q-01","含返工"]')
    expect(pricingKeyOf({})).toBe('["","","","",""]')
    expect(monthRangeOf('2026-10-01', '2026-12')).toEqual(['2026-12', '2026-11', '2026-10'])
    expect(monthRangeOf('', '2026-12')).toEqual(['2026-12'])
    expect(monthRangeOf('2027-01-01', '2026-12')).toEqual(['2026-12'])
    expect(monthRowsOf(['2026-12'], [
      { month: '2026-09', exists: true, total: 30, updatedAt: '2026-09-30 10:00', applyState: '已结算' },
    ])).toEqual([
      { month: '2026-12', exists: false, total: 0, updatedAt: '', applyState: null },
      { month: '2026-09', exists: true, total: 30, updatedAt: '2026-09-30 10:00', applyState: '已结算' },
    ])
  })

  it('执行侧行匹配/汇总/差额与保存体/校验', () => {
    const lines = [
      supLine({ amount: 7 }),
      supLine({ sup: 'S-002', amount: 3 }),
      supLine({ pricingKey: KEYX, amount: 13 }),
    ]
    expect(groupSupplierLines(lines).get(KEY1)?.map((l) => l.sup)).toEqual(['S-001', 'S-002'])
    expect(supplierAmountByKey(lines, KEY1)).toBe(10)
    expect(supplierAmountByKey(lines, KEY2)).toBe(0)
    expect(supplierTotalOf(lines)).toBe(23)
    expect(customerDiff(25, 20)).toBe(5)
    expect(toSaveLines([line1({ id: 'L1', ar: '', qty: 0, remark: '  核对  ' })])).toEqual([
      { id: 'L1', pricingKey: KEY1, ar: null, qty: 0, coef: 100, bonus: 0, remark: '核对' },
    ])
    expect(toSaveLines([line1({ coef: 90, bonus: 5 })])[0]).toMatchObject({ coef: 90, bonus: 5 })
    expect(customerInputError([line1({ ar: 10, qty: 300 }), line1({ ar: 12, qty: 500 })])).toBe('')
    expect(customerInputError([line1({ ar: -1 })])).toBe('AR 不能为负数')
    expect(customerInputError([line1({ qty: -1 })])).toBe('数量不能为负数')
    expect(customerInputError([line1({ coef: 101 })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([line1({ coef: 50.5 })])).toBe('系数须为 0~100 的整数')
    expect(customerInputError([line1({ bonus: -21 })])).toBe('最终客户合计不能小于 0')
  })
})

describe('W1 月份列表抽屉', () => {
  it('拉 /settleCustomerMonths, 列 归属月/期间/客户结算/供应商应付/双侧差额/供应商申请/操作; 累计条与空月区分; 点行叠开 z-[60] 明细', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_NULL })
    const host = mountParent()
    await openParent(host)
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain(`/settleCustomerMonths?project=${PROJECT.id}`)
    const root = parentRoot(host.el)
    expect(root.textContent).toContain('累计客户结算：1,500.00 元')
    expect(root.textContent).toContain('供应商应付：10.00 元')
    expect(root.textContent).toContain('双侧结算差额：+1,490.00 元')
    expect(heads(root)).toEqual(['归属月', '期间', '客户结算', '供应商应付', '双侧差额', '供应商申请', '操作'])
    const rows = tableRows(root)
    expect(rows).toHaveLength(2)
    expect(rows[0]?.textContent).toContain(CUR)
    expect(cellByTitle(root, rows[0]!, '期间')).toBe(`${CUR}-01 ~ ${CUR}-28`)
    expect(cellByTitle(root, rows[0]!, '客户结算')).toBe('未录')
    expect(cellByTitle(root, rows[0]!, '供应商应付')).toBe('0.00')
    expect(cellByTitle(root, rows[0]!, '双侧差额')).toBe('—')
    expect(cellByTitle(root, rows[0]!, '供应商申请')).toBe('无申请')
    expect(cellByTitle(root, rows[0]!, '操作')).toBe('录入')
    expect(rows[1]?.textContent).toContain(OTHER)
    expect(cellByTitle(root, rows[1]!, '期间')).toBe(`${OTHER}-01 ~ ${OTHER}-10`)
    expect(cellByTitle(root, rows[1]!, '客户结算')).toBe('1,500.00')
    expect(cellByTitle(root, rows[1]!, '供应商应付')).toBe('10.00')
    expect(cellByTitle(root, rows[1]!, '双侧差额')).toBe('+1,490.00')
    expect(cellByTitle(root, rows[1]!, '供应商申请')).toBe('待供应商确认')
    expect(rows[1]!.querySelector('td:nth-child(6) .badge.warn')).toBeTruthy()
    expect(cellByTitle(root, rows[1]!, '操作')).toBe('修改')

    rows[0]!.click()
    await tick()
    const detail = detailRoot(host.el)
    expect(detail.className).toContain('z-[60]')
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain(`/settleCustomer?project=${PROJECT.id}&month=${CUR}`)
  })

  it('W2 供应商申请列渲染: 状态词徽标 / 无申请灰字 / 批内不一致 —', async () => {
    const THIRD = prevMonthOf(OTHER)
    serve({
      months: {
        project: PROJECT.id,
        projectName: PROJECT.name,
        months: [
          { month: CUR, exists: false, total: 0, updatedAt: '', applyState: '已结算' },
          { month: OTHER, exists: false, total: 0, updatedAt: '', applyState: null },
          { month: THIRD, exists: false, total: 0, updatedAt: '', applyState: '' },
        ],
      },
      customer: VIEW_NULL,
    })
    const host = mountParent()
    await openParent(host)
    const root = parentRoot(host.el)
    const rows = tableRows(root)
    expect(rows).toHaveLength(3)
    expect(cellByTitle(root, rows[0]!, '供应商申请')).toBe('已结算')
    expect(rows[0]!.querySelector('td:nth-child(6) .badge.up')).toBeTruthy()
    expect(cellByTitle(root, rows[1]!, '供应商申请')).toBe('无申请')
    expect(rows[1]!.querySelector('td:nth-child(6) .badge')).toBeNull()
    expect(cellByTitle(root, rows[2]!, '供应商申请')).toBe('—')
    expect(rows[2]!.querySelector('td:nth-child(6) .badge')).toBeNull()
  })

  it('加载失败显原句错误 + 重试恢复', async () => {
    serve({ failMonths: '仅该项目商务负责人可查看或维护客户结算' })
    const host = mountParent()
    await openParent(host)
    expect(parentRoot(host.el).textContent).toContain('仅该项目商务负责人可查看或维护客户结算')
    serve({ months: MONTHS_VIEW, customer: VIEW_NULL })
    await clickButton(parentRoot(host.el), '重试')
    expect(parentRoot(host.el).textContent).not.toContain('仅该项目商务负责人可查看或维护客户结算')
    expect(tableRows(parentRoot(host.el))).toHaveLength(2)
  })
})

describe('W2/W3 客/执双表与 9 列对齐', () => {
  it('客/执双表独立成卡且 9 列定宽对齐; 客户行输入常驻; 有申请月默认展开执行表; 改 AR/数量差额与合计实时重算', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)

    expect(tablesOf(detail)).toHaveLength(2)
    expect(heads(detail, 0)).toEqual([
      '客户环节 / 队列', '数据类型 / 单位 · 计价备注', '结算数量', '客户结算单价',
      '客户金额', '系数（%）', '奖惩金额', '客户小计', '备注', '',
    ])
    expect(heads(detail, 1)).toEqual([
      '执行环节 / 队列', '数据类型 / 单位 · 供应商', '执行数量', '执行结算单价',
      '执行金额', '系数（%）', '奖惩金额', '供应商小计', '双侧差额 / 备注',
    ])
    expect(detail.textContent).toContain('申请单号 BT-202612-001')
    expect(detail.textContent).toContain('待商务审批')
    expect(detail.textContent).toContain('供应商 2 家')

    expect(customerRows(detail)).toHaveLength(2)
    // 工单 03: 有申请月执行对照表默认展开
    expect(subRows(detail)).toHaveLength(2)

    const row0 = customerRows(detail)[0]!
    expect(row0.querySelectorAll('input')).toHaveLength(5)
    expect(inputOf(row0, '数量').value).toBe('10')
    expect(inputOf(row0, 'AR').value).toBe('2')
    expect(inputOf(row0, '系数').value).toBe('')
    expect(inputOf(row0, '系数').placeholder).toBe('100')
    expect(inputOf(row0, '奖惩金额').value).toBe('')
    expect(inputOf(row0, '奖惩金额').placeholder).toBe('0（罚填负数）')
    expect(inputOf(row0, '备注').value).toBe('')
    expect(cellByTitle(detail, row0, '客户金额')).toBe('20.00')
    expect(cellByTitle(detail, row0, '客户小计')).toBe('20.00')

    const sub0 = subRows(detail)[0]!
    expect(sub0.querySelectorAll('input')).toHaveLength(0)
    expect(cellByTitle(detail, sub0, '执行环节 / 队列')).toContain('标注')
    expect(cellByTitle(detail, sub0, '数据类型 / 单位 · 供应商')).toContain('成都云标')
    expect(cellByTitle(detail, sub0, '数据类型 / 单位 · 供应商')).toContain('SA-2612-001')
    expect(cellByTitle(detail, sub0, '执行结算单价')).toBe('1')
    expect(cellByTitle(detail, sub0, '供应商小计')).toBe('7.00')
    expect(cellByTitle(detail, sub0, '双侧差额 / 备注')).toBe('+10.00')
    expect(cellByTitle(detail, subRows(detail)[1]!, '供应商小计')).toBe('3.00')
    expect(cellByTitle(detail, subRows(detail)[1]!, '双侧差额 / 备注')).toBe('同项合并计')

    expect(detail.textContent).toContain('客户合计：20.00 元')
    expect(detail.textContent).toContain('供应商合计：10.00 元')
    expect(detail.textContent).toContain('差额：+10.00 元')

    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')
    expect(cellByTitle(detail, customerRows(detail)[0]!, '客户金额')).toBe('30.00')
    expect(cellByTitle(detail, subRows(detail)[0]!, '双侧差额 / 备注')).toBe('+20.00')
    expect(detail.textContent).toContain('客户合计：30.00 元')
    expect(detail.textContent).toContain('差额：+20.00 元')

    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '5')
    expect(cellByTitle(detail, customerRows(detail)[0]!, '客户金额')).toBe('15.00')
    expect(cellByTitle(detail, subRows(detail)[0]!, '双侧差额 / 备注')).toBe('+5.00')
    expect(detail.textContent).toContain('客户合计：15.00 元')
    expect(detail.textContent).toContain('差额：+5.00 元')
    expect(cellByTitle(detail, subRows(detail)[0]!, '供应商小计')).toBe('7.00')

    await setInput(inputOf(customerRows(detail)[0]!, '系数'), '90')
    await setInput(inputOf(customerRows(detail)[0]!, '奖惩金额'), '5')
    expect(cellByTitle(detail, customerRows(detail)[0]!, '客户小计')).toBe('18.50')
    expect(cellByTitle(detail, subRows(detail)[0]!, '双侧差额 / 备注')).toBe('+8.50')
    expect(detail.textContent).toContain('客户金额：15.00 元')
    expect(detail.textContent).toContain('×系数后：13.50 元')
    expect(detail.textContent).toContain('奖惩：+5.00 元')
    expect(detail.textContent).toContain('最终客户合计：18.50 元')
    expect(detail.textContent).toContain('差额：+8.50 元')
  })

  it('多期不同系数聚合视图 (coef=null): 展示后端 finalAmount 而非按单系数重算', async () => {
    const view: SettleCustomerView = {
      ...VIEW_FULL,
      total: 180,
      lines: [line1({ qty: 200, ar: 1, amount: 200, coef: null, bonus: 0, finalAmount: 180 })],
      supplierTotal: 100,
      supplierLines: [supLine({ amount: 100 })],
    }
    serve({ months: MONTHS_VIEW, customer: view })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    const row0 = customerRows(detail)[0]!
    expect(cellByTitle(detail, row0, '客户小计')).toBe('180.00')
    expect(cellByTitle(detail, subRows(detail)[0]!, '双侧差额 / 备注')).toBe('+80.00')
    expect(detail.textContent).toContain('×系数后：180.00 元')
    expect(detail.textContent).toContain('最终客户合计：180.00 元')
  })
})

describe('W4 未结算与未匹配行', () => {
  it('客户行无匹配供应商按供应商 0; 匹配不到客户行的供应商在执行表尾以「未匹配计价行」展示并计入供应商合计', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_UNMATCHED })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)

    const rows = customerRows(detail)
    expect(rows).toHaveLength(2)
    expect(subRows(detail)).toHaveLength(2)
    expect(detail.textContent).toContain('未匹配计价行')
    const unmatched = subRows(detail)[1]!
    expect(cellByTitle(detail, unmatched, '数据类型 / 单位 · 供应商')).toContain('数点科技')
    expect(cellByTitle(detail, unmatched, '供应商小计')).toBe('13.00')
    expect(cellByTitle(detail, unmatched, '双侧差额 / 备注')).toContain('未匹配')
    expect(detail.textContent).toContain('供应商合计：20.00 元')
    expect(detail.textContent).toContain('差额：+5.00 元')
  })
})

describe('W5 空态 (仅草稿/无申请)', () => {
  it('apply=null 仅渲染客户表并收起执行卡为单行「当月还没有结算申请」; 底栏不显供应商合计/差额', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_NULL })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    expect(tablesOf(detail)).toHaveLength(1)
    expect(heads(detail, 0)).toEqual([
      '客户环节 / 队列', '数据类型 / 单位 · 计价备注', '结算数量', '客户结算单价',
      '客户金额', '系数（%）', '奖惩金额', '客户小计', '备注', '',
    ])
    expect(subRows(detail)).toHaveLength(0)
    expect(customerRows(detail)).toHaveLength(1)
    expect(detail.textContent).toContain('当月还没有结算申请')
    expect(detail.textContent).toContain('客户合计：20.00 元')
    expect(detail.textContent).not.toContain('供应商合计')
    expect(detail.textContent).not.toContain('差额')
  })
})

describe('W6 保存与关闭', () => {
  it('保存提交 pricingKey 明细 → 关明细并刷新月份列表 (已录)', async () => {
    let saved = false
    serve({
      months: () => ({
        project: PROJECT.id, projectName: PROJECT.name,
        months: [{
          month: CUR, exists: saved, total: saved ? 20 : 0,
          updatedAt: saved ? '2026-12-22 10:00' : '', applyState: null,
        }],
      }),
      customer: VIEW_FULL,
    })
    postMock.mockImplementation(async (url: unknown) => {
      if (String(url) === '/settle/customer-save') {
        saved = true
        return { code: 'OK', message: 'ok', data: { ...VIEW_FULL, exists: true, total: 20 } }
      }
      return { code: 'OK', message: 'ok', data: null }
    })
    const host = mountParent()
    await openParent(host)
    const monthsCallsBefore = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    const detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')
    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '5')
    await setInput(inputOf(customerRows(detail)[0]!, '系数'), '90')
    await setInput(inputOf(customerRows(detail)[0]!, '奖惩金额'), '5')
    await setInput(inputOf(customerRows(detail)[0]!, '备注'), '核对')
    await clickButton(detail, '调整期间')
    await setPeriodDates(detail, `${CUR}-01`, `${CUR}-28`)
    await clickButton(detail, '保存')

    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toEqual({
      project: PROJECT.id,
      month: CUR,
      startOn: `${CUR}-01`,
      endOn: `${CUR}-28`,
      lines: [
        { pricingKey: KEY1, ar: 3, qty: 5, coef: 90, bonus: 5, remark: '核对' },
      ],
    })
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(parentRoot(host.el)).toBeTruthy()
    const monthsCallsAfter = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    expect(monthsCallsAfter).toBe(monthsCallsBefore + 1)
    expect(parentRoot(host.el).textContent).toContain('20.00')
    expect(parentRoot(host.el).textContent).not.toContain('未录')
    expect(toasts.some((t) => t.msg === '客户结算已保存')).toBe(true)
  })

  it('取消/返回直接关明细且不刷新月份列表 (无改动)', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const monthsCalls = (): number => getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    const before = monthsCalls()

    let detail = await openDetail(host)
    await clickButton(detail, '返回月份列表')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthsCalls()).toBe(before)

    detail = await openDetail(host)
    await clickButton(detail, '取消')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthsCalls()).toBe(before)
    expect(postMock).not.toHaveBeenCalled()
  })
})

describe('W7 未保存保护', () => {
  it('脏改后点取消直接弃改关闭; 点返回仍弹确认框, 继续编辑保留输入, 放弃改动才关闭且不刷新列表', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const monthsCalls = (): number => getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    const before = monthsCalls()

    let detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')
    await clickButton(detail, '取消')
    expect(host.el.textContent).not.toContain('放弃未保存的修改？')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthsCalls()).toBe(before)

    detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')
    await clickButton(detail, '返回月份列表')
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await clickButton(host.el, '继续编辑')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(true)
    expect(inputOf(customerRows(detailRoot(host.el))[0]!, 'AR').value).toBe('3')

    await clickButton(detailRoot(host.el), '返回月份列表')
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await clickButton(host.el, '放弃改动')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthsCalls()).toBe(before)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('脏改后按 Esc 同样拦截未保存修改; 继续编辑保留输入', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')

    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await tick()
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await clickButton(host.el, '继续编辑')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(true)
    expect(inputOf(customerRows(detailRoot(host.el))[0]!, 'AR').value).toBe('3')

    // 确认框已打开时再按 Esc 不重复触发、不改写确认模式 (「返回月份列表」的放弃改动不被换成放弃并关闭)
    await clickButton(detailRoot(host.el), '返回月份列表')
    expect(host.el.textContent).toContain('放弃改动')
    window.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }))
    await tick()
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    expect(host.el.textContent).not.toContain('放弃并关闭')
    await clickButton(host.el, '继续编辑')
  })

  it('明细标题只显示唯一归属月, 无切月联动控件与新增结算期; 存量多笔由新测试覆盖主动选择', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    expect(detail.textContent).toContain(`客户结算 · ${CUR}`)
    expect(detail.querySelector('input[type="month"]')).toBeNull()
    expect([...detail.querySelectorAll('button')].some((b) => (b.textContent ?? '').trim() === '新增结算期')).toBe(false)
  })

  it('脏改后点 SettleWideModal × / 遮罩同款判脏; 继续编辑保留, 放弃并关闭才关明细且保留外层列表', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const monthsCalls = (): number => getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    const before = monthsCalls()
    const detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '3')

    detail.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!.click()
    await tick()
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    expect(host.el.textContent).toContain('继续编辑')
    await clickButton(detailRoot(host.el), '继续编辑')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(true)
    expect(inputOf(customerRows(detailRoot(host.el))[0]!, 'AR').value).toBe('3')

    const backdrop = detailRoot(host.el).querySelector<HTMLElement>(':scope > div.absolute.inset-0')
    if (!backdrop) throw new Error('找不到明细抽屉遮罩')
    backdrop.click()
    await tick()
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await clickButton(detailRoot(host.el), '放弃并关闭')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(parentRoot(host.el)).toBeTruthy()
    expect(monthsCalls()).toBe(before)
    expect(postMock).not.toHaveBeenCalled()
  })
})

describe('W8 保存前校验', () => {
  it('负 AR/负数量点保存显红字原句且不发 POST', async () => {
    serve({ months: MONTHS_VIEW, customer: VIEW_FULL })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '-5')
    await clickButton(detail, '保存')
    expect(detail.textContent).toContain('AR 不能为负数')
    expect(postMock).not.toHaveBeenCalled()

    await setInput(inputOf(customerRows(detail)[0]!, 'AR'), '2')
    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '-3')
    await clickButton(detail, '保存')
    expect(detail.textContent).toContain('数量不能为负数')
    expect(postMock).not.toHaveBeenCalled()
  })

})

function periodLineOf(id: string, over: Partial<SettleCustomerLine> = {}): SettleCustomerPeriodLine {
  const l = line1(over)
  return {
    id, customerPricingId: l.customerPricingId, pricingKey: l.pricingKey,
    customerStageId: l.customerStageId, customerStageName: l.customerStageName, stage: l.stage,
    type: l.type, unit: l.unit, queue: l.queue, pricingRemark: l.pricingRemark,
    ar: l.ar, qty: l.qty, amount: l.amount, coef: l.coef, bonus: l.bonus,
    finalAmount: l.finalAmount, remark: l.remark, calc: l.calc,
  }
}

function periodOf(lines: SettleCustomerPeriodLine[], amount: number): SettleCustomerPeriod {
  return {
    id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-28`, amount,
    lineCount: lines.length, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: [] }, lines, version: 1, createdAt: '', updatedAt: '',
  }
}

describe('W9 同一计价项多行结算', () => {
  it('已存同项两行分别回显, 改一行不覆盖另一行, 保存带各自行 id 与独立数值', async () => {
    const period = periodOf([
      periodLineOf('L1', { ar: 10, qty: 300, amount: 3000, finalAmount: 3000, remark: '第一批' }),
      periodLineOf('L2', { ar: 12, qty: 500, amount: 6000, finalAmount: 6000, remark: '第二批' }),
    ], 9000)
    const view: SettleCustomerView = {
      ...VIEW_FULL, exists: true, total: 9000,
      lines: [line1({ ar: 10, qty: 800, amount: 9000, coef: null, finalAmount: 9000 })],
      periods: [period],
    }
    serve({ months: MONTHS_VIEW, customer: view })
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    expect(customerRows(detail)).toHaveLength(2)
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')
    expect(inputOf(customerRows(detail)[1]!, 'AR').value).toBe('12')
    expect(detail.textContent).toContain('最终客户合计：9,000.00 元')

    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '350')
    expect(inputOf(customerRows(detail)[1]!, '数量').value).toBe('500')
    expect(inputOf(customerRows(detail)[1]!, 'AR').value).toBe('12')
    expect(detail.textContent).toContain('最终客户合计：9,500.00 元')

    await setDetailInput(detail, '更正原因', '第一批补录数量')
    await clickButton(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '第一批补录数量' })
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(2)
    expect(lines[0]).toMatchObject({ id: 'L1', pricingKey: KEY1, ar: 10, qty: 350, remark: '第一批' })
    expect(lines[1]).toMatchObject({ id: 'L2', pricingKey: KEY1, ar: 12, qty: 500, remark: '第二批' })
  })

  it('同项加一行: 原行保价, 新行独立填写, 合计按两行分别计算, 不修改项目计价配置', async () => {
    const period = periodOf([
      periodLineOf('L1', { ar: 10, qty: 300, amount: 3000, finalAmount: 3000, remark: '第一批' }),
    ], 3000)
    const view: SettleCustomerView = {
      ...VIEW_FULL, exists: true, total: 3000,
      lines: [line1({ ar: 10, qty: 300, amount: 3000, finalAmount: 3000 })],
      periods: [period],
    }
    serve({ months: MONTHS_VIEW, customer: view })
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    await clickButton(customerRows(detail)[0]!, '同项加一行')
    expect(customerRows(detail)).toHaveLength(2)
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')
    expect(inputOf(customerRows(detail)[1]!, '数量').value).toBe('0')

    await setInput(inputOf(customerRows(detail)[1]!, 'AR'), '12')
    await setInput(inputOf(customerRows(detail)[1]!, '数量'), '500')
    await setInput(inputOf(customerRows(detail)[1]!, '备注'), '第二批')
    expect(inputOf(customerRows(detail)[0]!, '数量').value).toBe('300')
    expect(inputOf(customerRows(detail)[0]!, 'AR').value).toBe('10')
    expect(detail.textContent).toContain('最终客户合计：9,000.00 元')

    await setDetailInput(detail, '更正原因', '补录第二批')
    await clickButton(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines).toHaveLength(2)
    expect(lines[0]).toMatchObject({ id: 'L1', pricingKey: KEY1, ar: 10, qty: 300 })
    expect(lines[1]).toMatchObject({ pricingKey: KEY1, ar: 12, qty: 500, remark: '第二批' })
    expect(lines[1]!.id).toBeUndefined()
    expect(postMock.mock.calls.every((c) => !String(c[0]).includes('/project/'))).toBe(true)
  })

  it('旧单行记录回显带行 id 并可直接更正', async () => {
    const period = periodOf([
      periodLineOf('L9', { ar: 2, qty: 10, amount: 20, finalAmount: 20, remark: '' }),
    ], 20)
    const view: SettleCustomerView = {
      ...VIEW_FULL, exists: true, total: 20,
      lines: [line1()],
      periods: [period],
    }
    serve({ months: MONTHS_VIEW, customer: view })
    postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
    const host = mountParent()
    await openParent(host)
    const detail = await openDetail(host)
    expect(customerRows(detail)).toHaveLength(1)
    await setInput(inputOf(customerRows(detail)[0]!, '数量'), '12')
    await setDetailInput(detail, '更正原因', '数量更正')
    await clickButton(detail, '保存')
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    const lines = body.lines as Array<Record<string, unknown>>
    expect(lines[0]).toMatchObject({ id: 'L9', pricingKey: KEY1, ar: 2, qty: 12 })
  })
})

describe('ConfirmBox zIndex', () => {
  it('缺省 z-[var(--z-toast)], 传 zIndex 覆盖根节点 (确认框不被上层抽屉盖住)', async () => {
    const def = mountConfirm()
    await tick()
    expect(def.el.firstElementChild?.className).toContain('z-[var(--z-toast)]')
    expect(def.el.firstElementChild?.className).not.toContain('z-[80]')

    const custom = mountConfirm({ zIndex: 'z-[80]' })
    await tick()
    expect(custom.el.firstElementChild?.className).toContain('z-[80]')
    expect(custom.el.firstElementChild?.className).not.toContain('z-[var(--z-toast)]')
  })
})
