// @vitest-environment jsdom
// 10 客户结算调价提示: 曾调价标记 (预填现价仍可见) / 首次报价不标记 / 历史面板三价与缺失旧价「未知」/
// 同项多批次查看历史保留各自输入且改一行不影响其他行或项目报价; 越权拒绝由后端集成测试覆盖.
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
import SettleCustomerDetailDrawer from '@/components/SettleCustomerDetailDrawer.vue'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import type {
  SettleCustomerLine,
  SettleCustomerPeriod,
  SettleCustomerPeriodLine,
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

const KEY_A = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })
const KEY_B = pricingKeyOf({ customerStageId: '2', type: '违规归类', unit: '条', queue: '', pricingRemark: '' })

function lineA(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    customerPricingId: '101', pricingKey: KEY_A, customerStageId: '1', customerStageName: '数据采集+标注',
    stage: '标注', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
    ar: 15, qty: 0, amount: 0, coef: 100, bonus: 0, finalAmount: 0, remark: '', ...over,
  }
}

function lineB(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    customerPricingId: '202', pricingKey: KEY_B, customerStageId: '2', customerStageName: '质量检查',
    stage: '质检', type: '违规归类', unit: '条', queue: '', pricingRemark: '',
    ar: 8, qty: 0, amount: 0, coef: 100, bonus: 0, finalAmount: 0, remark: '', ...over,
  }
}

function periodLineOf(l: SettleCustomerLine, id: string): SettleCustomerPeriodLine {
  return {
    id, customerPricingId: l.customerPricingId, pricingKey: l.pricingKey,
    customerStageId: l.customerStageId, customerStageName: l.customerStageName, stage: l.stage,
    type: l.type, unit: l.unit, queue: l.queue, pricingRemark: l.pricingRemark, ar: l.ar,
    qty: l.qty, amount: l.amount, coef: l.coef, bonus: l.bonus, finalAmount: l.finalAmount,
    remark: l.remark,
  }
}

function periodOf(id: string, lines: SettleCustomerPeriodLine[], amount: number): SettleCustomerPeriod {
  return {
    id, attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-10`, mode: 'detail',
    amount, lineCount: lines.length, legacy: false, needsVerify: false, pendingVerify: [],
    snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
    lines, version: 1, createdAt: '', updatedAt: '',
  }
}

function changeRow(over: Record<string, unknown>): Record<string, unknown> {
  return {
    side: 'customer', entryKind: 'price_change', priceField: 'ar_price', missing: [],
    operatorName: '白慧娟', effectiveAt: '2026-12-10 09:00', changeReason: '首次上调',
    customerPricingId: '101', ...over,
  }
}

/** 101 连续两次调价 10→12→15; 202 从未调价 (只有首次报价快照, 不返回 price_change) */
const HISTORY_101 = [
  changeRow({ id: '3', priceBefore: '12', priceAfter: '15', effectiveAt: '2026-12-20 09:00', changeReason: '二次上调' }),
  changeRow({ id: '2', priceBefore: '10', priceAfter: '12', effectiveAt: '2026-12-10 09:00', changeReason: '首次上调' }),
]

interface Host { el: HTMLDivElement, app: App }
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

async function mountDrawer(view: SettleCustomerView, historyRows: unknown[]): Promise<HTMLElement> {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/pricingHistory')) return okRows(historyRows)
    if (u.startsWith('/settleCustomer?')) return okRows(view)
    return okRows([])
  })
  const el = document.createElement('div')
  document.body.appendChild(el)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDetailDrawer, {
      project: PROJECT, month: CUR, open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.mount(el)
  hosts.push({ el, app })
  state.open = true
  await tick()
  return el
}

function baseView(lines: SettleCustomerLine[], over: Partial<SettleCustomerView> = {}): SettleCustomerView {
  return {
    project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: false, entered: false,
    total: 0, lines, apply: null, supplierTotal: 0, supplierLines: [], periods: [],
    customerCycle: {
      projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结',
      startDay: null, endDay: null,
    },
    ...over,
  }
}

function hintButtons(scope: ParentNode): HTMLButtonElement[] {
  return [...scope.querySelectorAll<HTMLButtonElement>('button')]
    .filter((b) => (b.textContent ?? '').trim() === '曾调价')
}

function historyPanel(el: HTMLElement): HTMLElement | undefined {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
    .find((x) => x.classList.contains('z-[70]') && (x.textContent ?? '').includes('调价历史'))
}

function panelText(panel: HTMLElement): string {
  return (panel.textContent ?? '').replace(/\s+/g, '')
}

async function closeHistory(el: HTMLElement): Promise<void> {
  const panel = historyPanel(el)
  if (!panel) throw new Error('调价历史面板未打开')
  panel.querySelector<HTMLButtonElement>('button[aria-label="关闭"]')?.click()
  await tick()
}

function arInputs(el: HTMLElement): HTMLInputElement[] {
  return [...el.querySelectorAll<HTMLInputElement>('input[aria-label="AR"]')]
}

async function setAr(input: HTMLInputElement, value: string): Promise<void> {
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  clearHosts()
})

afterEach(() => {
  clearHosts()
  document.body.innerHTML = ''
})

function clearHosts(): void {
  for (const h of hosts.splice(0)) h.app.unmount()
}

describe('10 客户结算调价提示', () => {
  it('预填价等于当前承接单价仍显示曾调价; 首次报价不显示; 点开区分原报价/当前承接单价/实际结算单价与各次调整', async () => {
    const view = baseView([lineA({ ar: 15 }), lineB({ ar: 8 })])
    const el = await mountDrawer(view, HISTORY_101)
    const historyCall = getMock.mock.calls.map((c) => String(c[0])).find((u) => u.startsWith('/pricingHistory'))
    expect(historyCall).toBeTruthy()
    expect(historyCall).toContain('project=PRJ-A')
    expect(historyCall).toContain('side=customer')
    expect(historyCall).toContain('entryKind=price_change')

    const buttons = hintButtons(el)
    expect(buttons).toHaveLength(1)
    const rowA = [...el.querySelectorAll('tbody tr')].find((r) => (r.textContent ?? '').includes('内容审核'))
    const rowB = [...el.querySelectorAll('tbody tr')].find((r) => (r.textContent ?? '').includes('违规归类'))
    expect(rowA?.textContent).toContain('曾调价')
    expect(rowB?.textContent).not.toContain('曾调价')

    buttons[0]!.click()
    await tick()
    const panel = historyPanel(el)
    expect(panel).toBeTruthy()
    const text = panelText(panel!)
    expect(text).toContain('原报价：10')
    expect(text).toContain('当前承接单价：15')
    expect(text).toContain('实际客户结算单价：15')
    expect(text).toContain('原价：10→新价：12')
    expect(text).toContain('原价：12→新价：15')
    expect(text).toContain('经办人：白慧娟')
    expect(text).toContain('时间：2026-12-1009:00')
    expect(text).toContain('时间：2026-12-2009:00')
    expect(text).toContain('原因：首次上调')
    expect(text).toContain('原因：二次上调')

    // 关闭历史后选择旧价补录: 输入保留, 实际结算单价跟随当前行输入而不改当前承接单价
    await closeHistory(el)
    expect(arInputs(el).map((i) => i.value)).toEqual(['15', '8'])
    await setAr(arInputs(el)[0]!, '10')
    hintButtons(el)[0]!.click()
    await tick()
    const text2 = panelText(historyPanel(el)!)
    expect(text2).toContain('原报价：10')
    expect(text2).toContain('当前承接单价：15')
    expect(text2).toContain('实际客户结算单价：10')
    await closeHistory(el)
    expect(arInputs(el).map((i) => i.value)).toEqual(['10', '8'])
    expect(postMock).not.toHaveBeenCalled()
  })

  it('非数字调价记录标识按时间顺序稳定展示', async () => {
    const view = baseView([lineA({ ar: 15 })])
    const history = [
      changeRow({ id: 'mock-ph-10', priceBefore: '12', priceAfter: '15', effectiveAt: '2026-12-20 09:00', changeReason: '二次上调' }),
      changeRow({ id: 'mock-ph-2', priceBefore: '10', priceAfter: '12', effectiveAt: '2026-12-10 09:00', changeReason: '首次上调' }),
    ]
    const el = await mountDrawer(view, history)
    expect(hintButtons(el)).toHaveLength(1)
    hintButtons(el)[0]!.click()
    await tick()
    const text = panelText(historyPanel(el)!)
    expect(text).toContain('原报价：10')
    expect(text).toContain('当前承接单价：15')
    expect(text.indexOf('原价：10→新价：12')).toBeGreaterThan(-1)
    expect(text.indexOf('原价：10→新价：12')).toBeLessThan(text.indexOf('原价：12→新价：15'))
  })

  it('混合数字与非数字记录标识按时间升序、同时间按标识字符串兜底', async () => {
    const view = baseView([lineA({ ar: 5 })])
    const history = [
      changeRow({ id: '2', priceBefore: '4', priceAfter: '5', effectiveAt: '2026-12-20 09:00', changeReason: '第四次' }),
      changeRow({ id: '10', priceBefore: '1', priceAfter: '2', effectiveAt: '2026-12-01 09:00', changeReason: '第一次' }),
      changeRow({ id: 'mock-ph-5', priceBefore: '3', priceAfter: '4', effectiveAt: '2026-12-10 09:00', changeReason: '第三次' }),
      changeRow({ id: 'mock-ph-1', priceBefore: '2', priceAfter: '3', effectiveAt: '2026-12-10 09:00', changeReason: '第二次' }),
    ]
    const el = await mountDrawer(view, history)
    expect(hintButtons(el)).toHaveLength(1)
    hintButtons(el)[0]!.click()
    await tick()
    const text = panelText(historyPanel(el)!)
    expect(text).toContain('原报价：1')
    expect(text).toContain('当前承接单价：5')
    const order = ['原价：1→新价：2', '原价：2→新价：3', '原价：3→新价：4', '原价：4→新价：5']
      .map((seg) => text.indexOf(seg))
    expect(order.every((i) => i >= 0)).toBe(true)
    expect([...order].sort((a, b) => a - b)).toEqual(order)
  })

  it('缺失旧价显示未知, 不用当前承接单价补写', async () => {
    const view = baseView([lineA({ customerPricingId: '303', ar: 15 })])
    const history = [changeRow({
      id: '1', customerPricingId: '303', priceBefore: '', priceAfter: '15', missing: ['ar_price'],
      operatorName: '张三', effectiveAt: '2026-12-01 08:00', changeReason: '历史导入',
    })]
    const el = await mountDrawer(view, history)
    expect(hintButtons(el)).toHaveLength(1)
    hintButtons(el)[0]!.click()
    await tick()
    const text = panelText(historyPanel(el)!)
    expect(text).toContain('原报价：未知')
    expect(text).toContain('当前承接单价：15')
    expect(text).toContain('实际客户结算单价：15')
    expect(text).toContain('原价：未知→新价：15')
    expect(text).not.toContain('原报价：15')
  })

  it('同项多批次查看历史后各自输入保留, 修改一行不改其他行或项目报价', async () => {
    const first = lineA({ ar: 10, qty: 300, amount: 3000, finalAmount: 3000, remark: '第一批' })
    const second = lineA({ ar: 12, qty: 500, amount: 6000, finalAmount: 6000, remark: '第二批' })
    const period = periodOf('p1', [periodLineOf(first, 'L1'), periodLineOf(second, 'L2')], 9000)
    const view = baseView([lineA({ ar: 10, qty: 800, amount: 9000, finalAmount: 9000 })], {
      exists: true, entered: true, total: 9000, periods: [period],
    })
    const el = await mountDrawer(view, HISTORY_101)
    expect(hintButtons(el)).toHaveLength(2)
    expect(arInputs(el).map((i) => i.value)).toEqual(['10', '12'])

    hintButtons(el)[0]!.click()
    await tick()
    expect(panelText(historyPanel(el)!)).toContain('实际客户结算单价：10')
    await closeHistory(el)
    hintButtons(el)[1]!.click()
    await tick()
    expect(panelText(historyPanel(el)!)).toContain('实际客户结算单价：12')
    await closeHistory(el)
    expect(arInputs(el).map((i) => i.value)).toEqual(['10', '12'])

    await setAr(arInputs(el)[1]!, '11')
    expect(arInputs(el).map((i) => i.value)).toEqual(['10', '11'])
    hintButtons(el)[0]!.click()
    await tick()
    const text = panelText(historyPanel(el)!)
    expect(text).toContain('原报价：10')
    expect(text).toContain('当前承接单价：15')
    expect(text).toContain('实际客户结算单价：10')
    await closeHistory(el)
    expect(arInputs(el).map((i) => i.value)).toEqual(['10', '11'])
    expect(postMock).not.toHaveBeenCalled()
  })

  it('更正已存结算行时预填现价等于当前承接单价也显示曾调价并可查看历史', async () => {
    const saved = lineA({ ar: 15, qty: 100, amount: 1500, finalAmount: 1500 })
    const period = periodOf('p1', [periodLineOf(saved, 'L1')], 1500)
    const view = baseView([lineA({ ar: 15, qty: 100, amount: 1500, finalAmount: 1500 })], {
      exists: true, entered: true, total: 1500, periods: [period],
    })
    const el = await mountDrawer(view, HISTORY_101)
    expect(hintButtons(el)).toHaveLength(1)
    hintButtons(el)[0]!.click()
    await tick()
    const text = panelText(historyPanel(el)!)
    expect(text).toContain('原报价：10')
    expect(text).toContain('当前承接单价：15')
    expect(text).toContain('实际客户结算单价：15')
    expect(postMock).not.toHaveBeenCalled()
  })

  it('单价列纵向布局: 输入框占满整列宽度, 「曾调价」下置右对齐且横向不换行', async () => {
    const view = baseView([lineA({ ar: 15 })])
    const el = await mountDrawer(view, HISTORY_101)
    const priceHeader = [...el.querySelectorAll('thead th')]
      .find((th) => (th.textContent ?? '').trim() === '客户结算单价')
    expect(priceHeader?.className).toContain('w-[118px]')
    const input = arInputs(el)[0]
    expect(input?.className).toContain('w-full')
    expect(input?.parentElement?.className).toContain('flex-col')
    expect(input?.parentElement?.className).toContain('items-end')
    expect(hintButtons(el)[0]?.className).toContain('whitespace-nowrap')
  })
})
