// @vitest-environment jsdom
// 月度双侧对账与执行明细展示 (ticket 12): 同客户计价行多行汇总且执行成本只计一次;
// 多批不同价与系数/奖惩展开可查; 默认折叠执行明细; 待结算单列; 未匹配执行金额计入应付不强行分摊;
// 存量同月多笔试算仅替换当前一笔; 审批快捷入口与可见权限保留。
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
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import type {
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerPeriod,
  SettleCustomerSupplierLine,
  SettleCustomerView,
} from '@/data/settleCustomer'
import type { SettleApply } from '@/data/settles'
import type { Project } from '@/data/projects'
import { useAuthStore } from '@/stores/auth'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()
const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }
const NO_POINTS = { user: 'li', name: '李四', role: '项目经理', can: [] as string[] }

const PROJECT = {
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project

const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })
const KEYX = pricingKeyOf({ customerStageId: '', type: '外呼', unit: '条', queue: '', pricingRemark: '' })
const CYCLE = {
  projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly' as const, label: '自然月结',
  startDay: null, endDay: null,
}

function line(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    pricingKey: KEY1, customerPricingId: 'CP-1', customerStageId: '1', customerStageName: '数据采集+标注',
    stage: '标注', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
    ar: 10, qty: 300, amount: 3000, coef: 100, bonus: 0, finalAmount: 3000, remark: '', ...over,
  }
}

function supLine(over: Partial<SettleCustomerSupplierLine> = {}): SettleCustomerSupplierLine {
  return {
    pricingKey: KEY1, customerPricingId: 'CP-1', detailId: 'd1', customerStageId: '1', stage: '标注',
    sup: 'S-001', supplierName: '甲供应商', applyCode: 'SA-2612-101', type: '内容审核', unit: '条',
    queue: 'Q-01', pricingRemark: '', qty: 300, price: 10, coef: 80, bonus: 100, amount: 2500, ...over,
  }
}

function applyOf(rows: SettleApply[], state = '待商务审批'): NonNullable<SettleCustomerView['apply']> {
  return { key: 'BT-2612-001', state, supplierCount: new Set(rows.map((r) => r.sup)).size, rows }
}

function applyRow(state = '待商务审批'): SettleApply {
  return {
    id: 'SA-2612-101', at: `${CUR}-10 10:00`, pm: '沈枭雄', sup: 'S-001', supplierName: '甲供应商',
    proj: PROJECT.id, month: CUR, payMonth: CUR, payer: '镇江嘉创', way: '月末全付', state, ver: 1,
    note: '', steps: [], lines: [], attachments: [],
  } as unknown as SettleApply
}

function period(id: string, lines: SettleCustomerLine[], amount: number, start: string, end: string):
  SettleCustomerPeriod {
  return {
    id, attributionMonth: CUR, startOn: `${CUR}-${start}`, endOn: `${CUR}-${end}`, mode: 'detail',
    amount, lineCount: lines.length, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
    lines, version: 1, createdAt: `${CUR}-01 09:00`, updatedAt: `${CUR}-01 09:00`,
  }
}

function viewOf(over: Partial<SettleCustomerView> = {}): SettleCustomerView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, entered: true,
    total: 0, lines: [], apply: null, supplierTotal: 0, supplierLines: [], pendingTotal: 0,
    periods: [], customerCycle: CYCLE, needsVerify: false, pricingOptions: [], ...over,
  }
}

function monthsOf(over: Partial<SettleCustomerMonthsView> = {}): SettleCustomerMonthsView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, customerTotal: 9000, supplierPayable: 6500,
    pendingTotal: 800, diff: 2500, customerCycle: CYCLE,
    months: [{
      month: CUR, exists: true, entered: true, total: 9000, updatedAt: `${CUR}-01 10:00`,
      applyState: '待商务审批', periodCount: 1, needsVerify: false,
      startOn: `${CUR}-01`, endOn: `${CUR}-28`, supplierPayable: 6500, pendingTotal: 800, diff: 2500,
    }],
    ...over,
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

function serve(view: SettleCustomerView, months: SettleCustomerMonthsView): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return okRows(months)
    if (u.startsWith('/settleCustomer?')) return okRows(view)
    return okRows([])
  })
  postMock.mockImplementation(async () => ({ code: 'OK', message: 'ok', data: view }))
}

async function mountDrawer(account: Record<string, unknown> = ADMIN): Promise<Host> {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(account as never)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project: PROJECT, open: state.open, 'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.use(pinia)
  app.mount(el)
  const host = { el, app, state }
  hosts.push(host)
  state.open = true
  await tick()
  return host
}

function rootOf(el: HTMLElement, z: string): HTMLElement {
  const hit = [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains(z))
  if (!hit) throw new Error(`找不到浮层 ${z}`)
  return hit
}

function tablesOf(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr')]
}

function subRowsOf(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr.oa-subrow')]
}

function cellOf(scope: HTMLElement, row: HTMLTableRowElement, title: string): string {
  const tbl = row.closest('table') ?? scope
  const ths = [...tbl.querySelectorAll('thead th')].map((th) => (th.textContent ?? '').trim())
  const idx = ths.indexOf(title)
  if (idx < 0) throw new Error(`表头无「${title}」: ${ths.join(' / ')}`)
  return (row.querySelectorAll('td')[idx]?.textContent ?? '').trim()
}

function buttonOf(scope: HTMLElement, text: string): HTMLButtonElement {
  const all = [...scope.querySelectorAll<HTMLElement>('button, [role="button"]')]
  const hit = all.find((b) => (b.textContent ?? '').trim() === text)
    ?? all.find((b) => b.tagName === 'BUTTON' && (b.textContent ?? '').includes(text))
    ?? all.find((b) => (b.textContent ?? '').includes(text))
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${all
      .map((b) => (b.textContent ?? '').trim()).filter(Boolean).join(' / ')}`)
  }
  return hit as HTMLButtonElement
}

async function openMonth(host: Host): Promise<HTMLElement> {
  const parent = rootOf(host.el, 'z-[var(--z-modal)]')
  const row = tablesOf(parent)[0]
  if (!row) throw new Error('月份列表无行')
  row.click()
  await tick()
  return rootOf(host.el, 'z-[60]')
}

async function setInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`找不到输入框「${label}」`)
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  localStorage.removeItem('oa-copy.session')
})
afterEach(() => {
  for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
  document.body.innerHTML = ''
})

describe('月度双侧对账与执行明细展示', () => {
  it('多批不同价 + 同计价行两行汇总: 执行成本只计一次; 默认折叠, 展开可查供应商/来源/数量/单价/系数/奖惩/金额; 待结算单列', async () => {
    const p1 = period('p1', [
      line({ id: 'l1', qty: 300, ar: 10, amount: 3000, finalAmount: 3000 }),
      line({ id: 'l2', qty: 500, ar: 12, amount: 6000, finalAmount: 6000 }),
    ], 9000, '01', '28')
    const view = viewOf({
      total: 9000,
      lines: [line({ qty: 800, amount: 9000, finalAmount: 9000, supplierTotal: 6500, diff: 2500 })],
      periods: [p1],
      apply: applyOf([applyRow()]),
      supplierTotal: 6500,
      pendingTotal: 800,
      supplierLines: [
        supLine(),
        supLine({
          sup: 'S-002', supplierName: '乙供应商', applyCode: 'SA-2612-102', qty: 500, price: 8,
          coef: 100, bonus: 0, amount: 4000,
        }),
      ],
    })
    serve(view, monthsOf())
    const host = await mountDrawer()
    const parent = rootOf(host.el, 'z-[var(--z-modal)]')
    expect(parent.textContent).toContain('累计客户结算：9,000.00 元')
    expect(parent.textContent).toContain('供应商应付：6,500.00 元')
    expect(parent.textContent).toContain('待结算（审批中）：800.00 元')
    expect(parent.textContent).toContain('双侧结算差额：+2,500.00 元')
    const monthRow = tablesOf(parent)[0]!
    expect(cellOf(parent, monthRow, '客户结算')).toBe('9,000.00')
    expect(cellOf(parent, monthRow, '供应商应付')).toContain('6,500.00')
    expect(cellOf(parent, monthRow, '供应商应付')).toContain('待结算 800.00')
    expect(cellOf(parent, monthRow, '双侧差额')).toBe('+2,500.00')

    const detail = await openMonth(host)
    expect(detail.textContent).toContain('最终客户合计：9,000.00 元')
    expect(detail.textContent).toContain('供应商合计：6,500.00 元')
    expect(detail.textContent).toContain('待结算（审批中）：800.00 元')
    expect(detail.textContent).toContain('差额：+2,500.00 元')
    expect(tablesOf(detail).filter((r) => r.classList.contains('oa-customer-row'))).toHaveLength(2)
    // 工单 03: 客/执分表后有申请月执行对照表默认展开, 同计价行两行只挂一次执行成本 (不是 4 条)
    const subs = subRowsOf(detail)
    expect(subs).toHaveLength(2)
    expect(cellOf(detail, subs[0]!, '数据类型 / 单位 · 供应商')).toContain('甲供应商')
    expect(cellOf(detail, subs[0]!, '数据类型 / 单位 · 供应商')).toContain('SA-2612-101')
    expect(cellOf(detail, subs[0]!, '执行数量')).toBe('300')
    expect(cellOf(detail, subs[0]!, '执行结算单价')).toBe('10')
    expect(cellOf(detail, subs[0]!, '系数（%）')).toBe('80')
    expect(cellOf(detail, subs[0]!, '奖惩金额')).toBe('100.00')
    expect(cellOf(detail, subs[0]!, '供应商小计')).toBe('2,500.00')
    expect(cellOf(detail, subs[1]!, '数据类型 / 单位 · 供应商')).toContain('乙供应商')
    expect(cellOf(detail, subs[1]!, '数据类型 / 单位 · 供应商')).toContain('SA-2612-102')
    expect(cellOf(detail, subs[1]!, '执行数量')).toBe('500')
    expect(cellOf(detail, subs[1]!, '执行结算单价')).toBe('8')
    expect(cellOf(detail, subs[1]!, '系数（%）')).toBe('100')
    expect(cellOf(detail, subs[1]!, '奖惩金额')).toBe('0.00')
    expect(cellOf(detail, subs[1]!, '供应商小计')).toBe('4,000.00')

    buttonOf(detail, '收起明细').click()
    await tick()
    expect(subRowsOf(detail)).toHaveLength(0)

    buttonOf(detail, '展开明细').click()
    await tick()
    expect(subRowsOf(detail)).toHaveLength(2)
  })

  it('同计价行两行 9,000 vs 6,500 (+800 在途): 执行成本只挂首行一次, 差额按归集金额, 试算仅替换当前记录', async () => {
    const p1 = period('p1', [
      line({ id: 'l1', qty: 300, ar: 10, amount: 3000, finalAmount: 3000 }),
      line({ id: 'l2', qty: 500, ar: 12, amount: 6000, finalAmount: 6000 }),
    ], 9000, '01', '28')
    const view = viewOf({
      total: 9000,
      lines: [line({ qty: 800, amount: 9000, finalAmount: 9000, supplierTotal: 6500, diff: 2500 })],
      periods: [p1],
      apply: applyOf([applyRow()]),
      supplierTotal: 6500,
      pendingTotal: 800,
      supplierLines: [
        supLine(),
        supLine({
          sup: 'S-002', supplierName: '乙供应商', applyCode: 'SA-2612-102', qty: 500, price: 8,
          coef: 100, bonus: 0, amount: 4000,
        }),
      ],
    })
    serve(view, monthsOf())
    const host = await mountDrawer()
    const detail = await openMonth(host)
    const rows = tablesOf(detail).filter((r) => r.classList.contains('oa-customer-row'))
    expect(rows).toHaveLength(2)
    const subs = subRowsOf(detail)
    expect(subs).toHaveLength(2)
    expect(cellOf(detail, subs[0]!, '双侧差额 / 备注')).toBe('+2,500.00')
    expect(cellOf(detail, subs[1]!, '双侧差额 / 备注')).toBe('同项合并计')
    expect(detail.textContent).toContain('差额：+2,500.00 元')
    expect(detail.textContent).toContain('待结算（审批中）：800.00 元')

    await setInput(detail, '数量', '350')
    const editedSubs = subRowsOf(detail)
    expect(cellOf(detail, editedSubs[0]!, '双侧差额 / 备注')).toBe('+3,000.00')
    expect(cellOf(detail, editedSubs[1]!, '双侧差额 / 备注')).toBe('同项合并计')
    expect(detail.textContent).toContain('差额：+3,000.00 元')
  })

  it('未匹配执行金额仍计入当月应付, 不强行分摊到客户明细; 执行表内未匹配行独立标示', async () => {
    const p1 = period('p1', [line({ id: 'l1', qty: 100, ar: 10, amount: 1000, finalAmount: 1000 })],
      1000, '01', '28')
    const view = viewOf({
      total: 1000,
      lines: [line({ qty: 100, amount: 1000, finalAmount: 1000, supplierTotal: 200, diff: 800 })],
      periods: [p1],
      apply: applyOf([applyRow()]),
      supplierTotal: 500,
      supplierLines: [
        supLine({ applyCode: 'SA-2612-101', qty: 20, price: 10, coef: 100, bonus: 0, amount: 200 }),
        supLine({
          pricingKey: KEYX, customerPricingId: undefined, detailId: undefined, customerStageId: '',
          stage: '外呼', sup: 'S-003', supplierName: '丙供应商', applyCode: 'SA-2612-103',
          type: '外呼', unit: '条', queue: '', pricingRemark: '', qty: 50, price: 6,
          coef: 100, bonus: 0, amount: 300,
        }),
      ],
    })
    serve(view, monthsOf({
      customerTotal: 1000, supplierPayable: 500, pendingTotal: 0, diff: 500,
      months: [{
        month: CUR, exists: true, entered: true, total: 1000, updatedAt: `${CUR}-01 10:00`,
        applyState: '待商务审批', periodCount: 1, needsVerify: false,
        startOn: `${CUR}-01`, endOn: `${CUR}-28`, supplierPayable: 500, pendingTotal: 0, diff: 500,
      }],
    }))
    const host = await mountDrawer()
    const detail = await openMonth(host)
    expect(detail.textContent).toContain('供应商合计：500.00 元')
    expect(detail.textContent).toContain('差额：+500.00 元')

    const subs = subRowsOf(detail)
    expect(subs).toHaveLength(2)
    expect(cellOf(detail, subs[0]!, '供应商小计')).toBe('200.00')
    expect(cellOf(detail, subs[0]!, '双侧差额 / 备注')).toBe('+800.00')
    expect(detail.textContent).toContain('未匹配计价行')
    expect(cellOf(detail, subs[1]!, '数据类型 / 单位 · 供应商')).toContain('丙供应商')
    expect(cellOf(detail, subs[1]!, '数据类型 / 单位 · 供应商')).toContain('SA-2612-103')
    expect(cellOf(detail, subs[1]!, '供应商小计')).toBe('300.00')
    expect(cellOf(detail, subs[1]!, '双侧差额 / 备注')).toContain('未匹配')
  })

  it('存量同月多笔试算仅替换当前一笔: 选中原记录修改后才影响差额', async () => {
    const p1 = period('p1', [line({ id: 'l1', qty: 5, ar: 2, amount: 10, finalAmount: 10 })],
      10, '01', '10')
    const p2 = period('p2', [line({ id: 'l2', qty: 10, ar: 2, amount: 20, finalAmount: 20 })],
      20, '11', '20')
    const view = viewOf({
      total: 30,
      lines: [line({ qty: 15, ar: 2, amount: 30, finalAmount: 30, supplierTotal: 25, diff: 5 })],
      periods: [p1, p2],
      apply: applyOf([applyRow()]),
      supplierTotal: 25,
      supplierLines: [supLine({ applyCode: 'SA-2612-101', qty: 25, price: 1, coef: 100, bonus: 0, amount: 25 })],
    })
    serve(view, monthsOf({
      customerTotal: 30, supplierPayable: 25, pendingTotal: 0, diff: 5,
      months: [{
        month: CUR, exists: true, entered: true, total: 30, updatedAt: `${CUR}-02 10:00`,
        applyState: '待商务审批', periodCount: 2, needsVerify: false,
        startOn: `${CUR}-01`, endOn: `${CUR}-20`, supplierPayable: 25, pendingTotal: 0, diff: 5,
      }],
    }))
    const host = await mountDrawer()
    const detail = await openMonth(host)
    expect(detail.querySelector<HTMLInputElement>('input[aria-label="AR"]')).toBeNull()
    expect(detail.textContent).toContain('差额：+5.00 元')

    const p2Btn = [...detail.querySelectorAll<HTMLButtonElement>('button')]
      .find((b) => (b.textContent ?? '').includes('#p2'))
    if (!p2Btn) throw new Error('找不到原记录 #p2')
    p2Btn.click()
    await tick()
    await setInput(detail, 'AR', '3')
    // 只替换当前编辑的第 2 笔 (20→30): 整月客户合计 10+30=40, 差额 40-25=+15
    expect(detail.textContent).toContain('差额：+15.00 元')
    expect(detail.textContent).not.toContain('差额：+20.00 元')
  })

  it('权限: 有权限时保留审批快捷入口; 无权限不显示审批钮', async () => {
    const view = viewOf({
      total: 20,
      lines: [line({ qty: 2, ar: 10, amount: 20, finalAmount: 20, supplierTotal: 7, diff: 13 })],
      periods: [period('p1', [line({ id: 'l1', qty: 2, ar: 10, amount: 20, finalAmount: 20 })], 20, '01', '28')],
      apply: applyOf([applyRow()]),
      supplierTotal: 7,
      supplierLines: [supLine({ qty: 2, price: 1, coef: 100, bonus: 0, amount: 7 })],
    })
    serve(view, monthsOf())
    const adminHost = await mountDrawer(ADMIN)
    const adminDetail = await openMonth(adminHost)
    expect(buttonOf(adminDetail, '审批结算申请')).toBeTruthy()
    expect(subRowsOf(adminDetail)).toHaveLength(1)
    buttonOf(adminDetail, '收起明细').click()
    await tick()
    expect(subRowsOf(adminDetail)).toHaveLength(0)
    expect(buttonOf(adminDetail, '审批结算申请')).toBeTruthy()

    for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
    document.body.innerHTML = ''
    const deniedHost = await mountDrawer(NO_POINTS)
    const deniedDetail = await openMonth(deniedHost)
    expect([...deniedDetail.querySelectorAll('button')]
      .some((b) => (b.textContent ?? '').trim() === '审批结算申请')).toBe(false)
  })
})
