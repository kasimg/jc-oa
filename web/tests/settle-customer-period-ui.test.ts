// @vitest-environment jsdom
// 客户结算明细抽屉·结算期交互 (ticket 03/04/05): 空月可新建 (含税总额);
// 已录月份不提供新增、更正须原因并带 recordId/version; 归属月占用冲突 (STL-0063)
// 与过期版本冲突 (STL-0071) 原句上屏且不关闭抽屉; 存量同月多笔列出原记录供逐笔更正;
// 多期差额按整月合计对比; 项目级周期设置、连续月份预览与保存回显。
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
import type { SettleCustomerLine, SettleCustomerPeriod, SettleCustomerView } from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()
const PROJECT = {
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project
const KEY = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })
const LINE: SettleCustomerLine = {
  pricingKey: KEY, customerStageId: '1', customerStageName: '数据采集+标注', stage: '标注',
  type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '', ar: 2, qty: 10, amount: 20, remark: '',
}
const PERIOD: SettleCustomerPeriod = {
  id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 20, lineCount: 1,
  legacy: false, needsVerify: false, pendingVerify: [],
  snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
  lines: [LINE], version: 1, createdAt: `${CUR}-01 09:00`, updatedAt: `${CUR}-01 09:00`,
}
const VIEW: SettleCustomerView = {
  project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, entered: true, total: 20,
  lines: [LINE], apply: null, supplierTotal: 0, supplierLines: [],
  periods: [PERIOD], customerCycle: { projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结', startDay: null, endDay: null }, needsVerify: false,
}
const VIEW_EMPTY: SettleCustomerView = {
  ...VIEW, exists: false, entered: false, total: 0,
  lines: [{ ...LINE, qty: 0, amount: 0, remark: '' }], periods: [],
}
const MONTHS = { project: PROJECT.id, projectName: PROJECT.name, months: [{ month: CUR, exists: true, total: 20, updatedAt: '', applyState: null }] }

interface Host { el: HTMLDivElement, app: App, state: { open: boolean } }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function serve(view: SettleCustomerView, months = MONTHS): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return { code: 'OK', message: 'ok', data: { rows: months } }
    if (u.startsWith('/settleCustomer?')) return { code: 'OK', message: 'ok', data: { rows: view } }
    return { code: 'OK', message: 'ok', data: { rows: [] } }
  })
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: view })
}

async function openDetail(): Promise<{ host: Host, detail: HTMLElement }> {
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
  const row = [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(CUR))
  if (!row) throw new Error('月份行未渲染')
  row.click()
  await tick()
  const detail = [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains('z-[60]'))
  if (!detail) throw new Error('明细抽屉未打开')
  return { host, detail }
}

function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = [...scope.querySelectorAll<HTMLButtonElement>('button')].find((b) => (b.textContent ?? '').trim() === text)
  if (!hit) throw new Error(`找不到按钮「${text}」`)
  return hit
}

function hasButton(scope: HTMLElement, text: string): boolean {
  return [...scope.querySelectorAll<HTMLButtonElement>('button')]
    .some((b) => (b.textContent ?? '').trim() === text)
}

async function click(scope: HTMLElement, text: string): Promise<void> {
  buttonIn(scope, text).click()
  await tick()
}

async function setInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`找不到输入框「${label}」`)
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
}


async function pickCycle(scope: HTMLElement, word: string): Promise<void> {
  const box = scope.querySelector<HTMLElement>('[aria-label="结算周期"]')
  if (!box) throw new Error('找不到结算周期下拉')
  box.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await tick()
  const pop = document.getElementById(box.getAttribute('aria-controls') ?? '') ?? document.body
  const opt = [...pop.querySelectorAll<HTMLElement>('.oa-opt')]
    .find((o) => (o.textContent ?? '').trim() === word)
  if (!opt) throw new Error(`找不到周期选项「${word}」`)
  opt.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
  await tick()
}

function dateFieldValue(scope: HTMLElement, label: string): string | null {
  const el = scope.querySelector<HTMLElement>(`[role="combobox"][aria-label="${label}"]`)
  if (!el) return null
  const valSpan = el.querySelector('.text-ink')
  return valSpan ? (valSpan.textContent?.trim() ?? '') : ''
}

function nextMonthOf(ym: string): string {
  const [y, m] = ym.split('-').map(Number) as [number, number]
  return m === 12 ? `${y + 1}-01` : `${y}-${String(m + 1).padStart(2, '0')}`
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
  postMock.mockReset()
  clearToasts()
  serve(VIEW)
})
afterEach(() => {
  for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
  document.body.innerHTML = ''
})

describe('客户结算期抽屉交互 (每月一张)', () => {
  it('空月新建含税总额: 提交 mode=gross 且不带明细与 recordId', async () => {
    serve(VIEW_EMPTY, { ...MONTHS, months: [{ month: CUR, exists: false, total: 0, updatedAt: '', applyState: null }] })
    const { detail } = await openDetail()
    await pickMode(detail, '含税总额')
    expect(detail.querySelector<HTMLInputElement>('input[aria-label="含税总额"]')).toBeTruthy()
    await setInput(detail, '含税总额', '400000')
    const preview = cyclePeriodOf('monthly', null, null, CUR)!
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({
      project: PROJECT.id, month: CUR, mode: 'gross', grossTotal: '400000', lines: [],
      startOn: preview.startOn, endOn: preview.endOn,
    })
    expect(body).not.toHaveProperty('recordId')
    expect(body).not.toHaveProperty('confirmOverlap')
  })

  it('已录月份不提供新增; 更正改金额不填原因被拦; 填原因后带 recordId/version 提交', async () => {
    const { detail } = await openDetail()
    expect(hasButton(detail, '新增结算期')).toBe(false)
    await setInput(detail, 'AR', '3')
    await click(detail, '保存')
    expect(postMock).not.toHaveBeenCalled()
    expect(detail.textContent).toContain('更正金额、日期或归属月必须填写原因')
    await setInput(detail, '更正原因', '单价录错')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '单价录错', startOn: `${CUR}-01`, endOn: `${CUR}-10` })
  })

  it('归属月占用冲突 (STL-0063): 原句显示且不关闭抽屉, 不再走确认重提', async () => {
    serve(VIEW_EMPTY, { ...MONTHS, months: [{ month: CUR, exists: false, total: 0, updatedAt: '', applyState: null }] })
    postMock.mockResolvedValue({
      code: 'STL-0063', data: null,
      message: '该项目该归属月已有客户结算记录（记录 #p1，归属月 2026-12），请更正原记录',
    })
    const { detail } = await openDetail()
    await setInput(detail, '数量', '3')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    expect(detail.textContent).toContain('该项目该归属月已有客户结算记录（记录 #p1，归属月 2026-12），请更正原记录')
    expect(detail.isConnected).toBe(true)
    expect(detail.textContent).not.toContain('日期范围与已有结算期部分重叠')
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).not.toHaveProperty('confirmOverlap')
  })

  it('过期版本更正 (STL-0071): 显示原句且不关闭抽屉', async () => {
    serve(VIEW)
    postMock.mockResolvedValue({ code: 'STL-0071', message: '客户结算记录已被修改，请刷新后重试', data: null })
    const { detail } = await openDetail()
    await setInput(detail, 'AR', '3')
    await setInput(detail, '更正原因', '单价录错')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    expect(detail.textContent).toContain('客户结算记录已被修改，请刷新后重试')
    expect(detail.isConnected).toBe(true)
  })

  it('存量同月多笔: 列出原记录期间/金额/记录号与说明, 可主动选中第二笔按原记录更正', async () => {
    const p1: SettleCustomerPeriod = {
      ...PERIOD, id: 'p1', startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 10,
      lines: [{ ...LINE, qty: 5, amount: 10, finalAmount: 10 }],
      createdAt: `${CUR}-01 09:00`,
    }
    const p2: SettleCustomerPeriod = {
      ...PERIOD, id: 'p2', startOn: `${CUR}-11`, endOn: `${CUR}-20`, amount: 20,
      lines: [{ ...LINE, qty: 10, amount: 20, finalAmount: 20 }],
      createdAt: `${CUR}-02 10:00`, version: 3,
    }
    serve({ ...VIEW, total: 30, periods: [p1, p2] })
    const { detail } = await openDetail()
    expect(hasButton(detail, '新增结算期')).toBe(false)
    expect(detail.textContent).toContain('存量同月多笔')
    const periodButtons = [...detail.querySelectorAll<HTMLButtonElement>('button')]
      .filter((b) => (b.textContent ?? '').includes('#'))
    expect(periodButtons.map((b) => (b.textContent ?? '').trim()))
      .toEqual([expect.stringContaining('#p1'), expect.stringContaining('#p2')])
    expect(periodButtons[0]!.textContent).toContain('10.00')
    expect(periodButtons[1]!.textContent).toContain('20.00')
    periodButtons[1]!.click()
    await tick()
    await setInput(detail, 'AR', '3')
    await setInput(detail, '更正原因', '第二笔补录')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).toMatchObject({
      recordId: 'p2', version: 3, reason: '第二笔补录',
      startOn: `${CUR}-11`, endOn: `${CUR}-20`,
    })
  })

  it('多期场景: 抽屉差额以整月客户合计对比整月供应商合计, 不混用单期额', async () => {
    const p1: SettleCustomerPeriod = {
      ...PERIOD, id: 'p1', startOn: `${CUR}-01`, endOn: `${CUR}-10`, amount: 10,
      lines: [{ ...LINE, qty: 5, amount: 10, finalAmount: 10 }],
    }
    const p2: SettleCustomerPeriod = {
      ...PERIOD, id: 'p2', startOn: `${CUR}-11`, endOn: `${CUR}-20`, amount: 20,
      lines: [{ ...LINE, qty: 10, amount: 20, finalAmount: 20 }],
    }
    const monthLine: SettleCustomerLine = { ...LINE, qty: 15, amount: 30, finalAmount: 30 }
    serve({
      ...VIEW, total: 30, lines: [monthLine], periods: [p1, p2],
      apply: { key: 'BT-1', state: '待商务审批', supplierCount: 1, rows: [] },
      supplierTotal: 25,
      supplierLines: [{
        pricingKey: KEY, customerStageId: '1', stage: '标注', sup: 'S-001', supplierName: '成都云标',
        applyCode: 'SA-1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
        qty: 25, price: 1, amount: 25,
      }],
    })
    const { detail } = await openDetail()
    // 存量多笔不默认选中; 选中第二笔 (单期 20) 后整月客户合计仍 30, 差额 30-25=+5
    expect(detail.querySelector<HTMLInputElement>('input[aria-label="AR"]')).toBeNull()
    expect(detail.textContent).toContain('差额：+5.00 元')
    expect(detail.textContent).not.toContain('差额：-5.00 元')
    const p2Btn = [...detail.querySelectorAll('button')].find((b) => (b.textContent ?? '').includes('#p2'))
    if (!p2Btn) throw new Error('找不到原记录 #p2')
    p2Btn.click()
    await tick()
    await setInput(detail, 'AR', '3')
    // 末期变为 30, 整月合计 10+30=40, 差额 40-25=+15
    expect(detail.textContent).toContain('差额：+15.00 元')
  })

  it('项目周期设置集中在首页: 跨月默认21/20、连续月份预览、保存回显；手动指定不伪造日期', async () => {
    const cycleState = { current: VIEW.customerCycle! }
    const monthRows = () => ({
      ...MONTHS,
      customerCycle: cycleState.current,
      months: MONTHS.months.map((m) => {
        const preview = cyclePeriodOf(cycleState.current.type, cycleState.current.startDay, cycleState.current.endDay, m.month)
        return { ...m, startOn: preview?.startOn ?? '', endOn: preview?.endOn ?? '' }
      }),
    })
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.startsWith('/settleCustomerMonths')) return { code: 'OK', message: 'ok', data: { rows: monthRows() } }
      if (u.startsWith('/settleCustomer?')) return { code: 'OK', message: 'ok', data: { rows: { ...VIEW, customerCycle: cycleState.current } } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    postMock.mockReset()
    postMock.mockImplementation(async (url: unknown, body: unknown) => {
      const b = body as Record<string, unknown>
      if (url === '/settle/customer-cycle-save') {
        const type = String(b.type)
        const label = type === 'manual' ? '手动指定' : type === 'custom' ? '每月21日至次月20日' : '自然月结'
        cycleState.current = {
          projectId: PROJECT.id, projectName: PROJECT.name, type: type as 'monthly' | 'custom' | 'manual', label,
          startDay: type === 'custom' ? Number(b.startDay) : null,
          endDay: type === 'custom' ? Number(b.endDay) : null,
        }
        return { code: 'OK', message: 'ok', data: cycleState.current }
      }
      return { code: 'OK', message: 'ok', data: VIEW }
    })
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
    const root = [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains('z-[var(--z-modal)]'))!
    await click(root, '修改周期')
    await pickCycle(root, '跨月')
    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期起始日"]')?.value).toBe('21')
    expect(root.querySelector<HTMLInputElement>('input[aria-label="周期结束日"]')?.value).toBe('20')
    const next = nextMonthOf(CUR)
    const preview = cyclePeriodOf('custom', 21, 20, next)!
    expect(root.textContent).toContain(`${next}：${preview.startOn} ~ ${preview.endOn}`)
    await click(root, '保存周期')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-cycle-save')
    expect(body).toEqual({ project: PROJECT.id, type: 'custom', startDay: 21, endDay: 20 })
    expect(root.textContent).toContain('每月21日至次月20日')
    expect(toasts.some((t) => t.msg === '项目结算周期已保存')).toBe(true)

    await click(root, '修改周期')
    await pickCycle(root, '手动指定')
    expect(root.textContent).toContain('手动指定（不预填日期）')
    expect(root.querySelector('input[aria-label="周期起始日"]')).toBeNull()
    await click(root, '保存周期')
    expect(postMock).toHaveBeenCalledTimes(2)
    const [, manualBody] = postMock.mock.calls[1] as [string, Record<string, unknown>]
    expect(manualBody).toEqual({ project: PROJECT.id, type: 'manual', startDay: null, endDay: null })
    expect(root.textContent).toContain('手动指定')
    expect(postMock.mock.calls.some(([u]) => String(u).endsWith('/customer-save'))).toBe(false)
  })

  it('未录入月份按项目周期预填期间, 与连续月份预览同一规则; 手动指定不预填', async () => {
    const customCycle = {
      projectId: PROJECT.id, projectName: PROJECT.name, type: 'custom' as const,
      label: '每月21日至次月20日', startDay: 21, endDay: 20,
    }
    const emptyView: SettleCustomerView = {
      ...VIEW, exists: false, entered: false, total: 0, periods: [], lines: [LINE], customerCycle: customCycle,
    }
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.startsWith('/settleCustomerMonths')) return { code: 'OK', message: 'ok', data: { rows: MONTHS } }
      if (u.startsWith('/settleCustomer?')) return { code: 'OK', message: 'ok', data: { rows: emptyView } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    const { detail } = await openDetail()
    const period = cyclePeriodOf('custom', 21, 20, CUR)!
    expect(detail.textContent).toContain(`${period.startOn} ~ ${period.endOn}`)
    expect(detail.querySelector('[role="combobox"][aria-label="开始日期"]')).toBeNull()
    expect(detail.querySelector('[role="combobox"][aria-label="结束日期"]')).toBeNull()

    const manualView: SettleCustomerView = {
      ...emptyView,
      customerCycle: { ...customCycle, type: 'manual', label: '手动指定', startDay: null, endDay: null },
    }
    getMock.mockImplementation(async (url: unknown) => {
      const u = String(url)
      if (u.startsWith('/settleCustomerMonths')) return { code: 'OK', message: 'ok', data: { rows: MONTHS } }
      if (u.startsWith('/settleCustomer?')) return { code: 'OK', message: 'ok', data: { rows: manualView } }
      return { code: 'OK', message: 'ok', data: { rows: [] } }
    })
    const second = await openDetail()
    expect(dateFieldValue(second.detail, '开始日期')).toBe('')
    expect(dateFieldValue(second.detail, '结束日期')).toBe('')
  })
})
