// @vitest-environment jsdom
// 历史结算更正与归属月调整 (ticket 07): 结算说明/创建人/创建时间/更正历史展示;
// 仅改结算说明免原因; 更正缺原因拦提交; 独立「调整归属月」成功只发迁月接口;
// 迁月缺原因/目标月已录 (STL-0063)/过期版本 (STL-0071) 原句提示且不关闭抽屉、不改原记录.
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
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import type { SettleCustomerLine, SettleCustomerPeriod, SettleCustomerView } from '@/data/settleCustomer'
import type { Project } from '@/data/projects'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const CUR = currentMonth()
const PREV = (() => {
  const [y, m] = CUR.split('-').map(Number) as [number, number]
  return m === 1 ? `${y - 1}-12` : `${y}-${String(m - 1).padStart(2, '0')}`
})()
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
  id: 'p1', attributionMonth: CUR, startOn: `${CUR}-01`, endOn: `${CUR}-10`, mode: 'detail',
  amount: 20, lineCount: 1, legacy: false, needsVerify: false, pendingVerify: [],
  snapshot: { tags: [], owners: ['白慧娟'], owner: '白慧娟', projectName: PROJECT.name },
  lines: [{ ...LINE, id: 'L1' }], version: 1, createdAt: `${CUR}-01 09:00`, updatedAt: `${CUR}-01 09:00`,
  remark: '首期说明', createdByName: '白慧娟',
  history: [
    {
      id: 'h1', action: 'CREATE', actionText: '新建', version: 1, actorName: '白慧娟',
      operatedAt: `${CUR}-01 09:00`, occurredOn: `${CUR}-10`, reason: '新建客户结算期',
      changes: [{ field: 'amount', label: '金额', before: '0.00', after: '20.00' }],
    },
    {
      id: 'h2', action: 'CORRECT', actionText: '更正', version: 2, actorName: '张三',
      operatedAt: `${CUR}-02 10:30`, occurredOn: `${CUR}-10`, reason: '客户复核改金额',
      changes: [
        { field: 'amount', label: '金额', before: '20.00', after: '30.00' },
        { field: 'attribution_month', label: '归属月', before: PREV, after: CUR },
      ],
    },
  ],
}
const VIEW: SettleCustomerView = {
  project: PROJECT.id, projectName: PROJECT.name, month: CUR, exists: true, entered: true, total: 20,
  lines: [LINE], apply: null, supplierTotal: 0, supplierLines: [], periods: [PERIOD],
  customerCycle: {
    projectId: PROJECT.id, projectName: PROJECT.name, type: 'monthly', label: '自然月结',
    startDay: null, endDay: null,
  },
  needsVerify: false,
}
const MONTHS = { project: PROJECT.id, projectName: PROJECT.name, months: [{ month: CUR, exists: true, total: 20, updatedAt: '', applyState: null }] }

interface Host { el: HTMLDivElement, app: App, state: { open: boolean } }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function serve(view: SettleCustomerView): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return { code: 'OK', message: 'ok', data: { rows: MONTHS } }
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

async function setInput(scope: HTMLElement, label: string, value: string): Promise<void> {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`找不到输入框「${label}」`)
  input.value = value
  input.dispatchEvent(new Event('input'))
  await tick()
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

async function click(scope: HTMLElement, text: string): Promise<void> {
  buttonIn(scope, text).click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  serve(VIEW)
})
afterEach(() => {
  for (const h of hosts.splice(0)) { h.app.unmount(); h.el.remove() }
  document.body.innerHTML = ''
})

describe('历史结算更正与归属月调整交互 (ticket 07)', () => {
  it('展示创建人/创建时间/结算说明与更正历史; 仅改结算说明免原因提交 remark', async () => {
    const { detail } = await openDetail()
    expect(detail.textContent).toContain('创建人：白慧娟')
    expect(detail.textContent).toContain(`创建时间：${CUR}-01 09:00`)
    const remark = detail.querySelector<HTMLInputElement>('input[aria-label="结算说明"]')
    expect(remark?.value).toBe('首期说明')
    expect(detail.textContent).toContain('更正记录 2 条')
    const expandHdr = [...detail.querySelectorAll<HTMLElement>('[role="button"]')]
      .find((el) => (el.textContent ?? '').includes('记录与更正信息'))
    if (!expandHdr) throw new Error('找不到记录与更正信息折叠头')
    expandHdr.click()
    await tick()
    expect(detail.textContent).toContain('更正历史')
    expect(detail.textContent).toContain('客户复核改金额')
    expect(detail.textContent).toContain('张三')
    expect(detail.textContent).toContain(`${CUR}-02 10:30`)
    expect(detail.textContent).toContain('金额：20.00 → 30.00')
    expect(detail.textContent).toContain(`归属月：${PREV} → ${CUR}`)

    await setInput(detail, '结算说明', '补充说明')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '', remark: '补充说明' })
    expect(detail.textContent).not.toContain('必须填写原因')
  })

  it('更正金额缺原因被拦不提交, 补原因后带 recordId/version 提交', async () => {
    const { detail } = await openDetail()
    await setInput(detail, 'AR', '3')
    await click(detail, '保存')
    expect(postMock).not.toHaveBeenCalled()
    expect(detail.textContent).toContain('更正金额、日期或归属月必须填写原因')
    await setInput(detail, '更正原因', '单价录错')
    await click(detail, '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(body).toMatchObject({ recordId: 'p1', version: 1, reason: '单价录错' })
  })

  it('调整归属月成功: 只发迁月接口并刷新列表关闭明细, 不改写原期间', async () => {
    const { host, detail } = await openDetail()
    await click(detail, '调整归属月')
    await pickMonthField(detail, '目标归属月', PREV)
    await setInput(detail, '迁月原因', '误录月份')
    await click(detail, '确认迁月')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-move-month')
    expect(body).toEqual({ project: PROJECT.id, recordId: 'p1', month: PREV, reason: '误录月份', version: 1 })
    expect(host.el.querySelector('.z-\\[60\\]')).toBeNull()
    const monthCalls = getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    expect(monthCalls).toBeGreaterThanOrEqual(2)
  })

  it('迁月缺原因不提交; 目标月已录 (STL-0063) 与过期版本 (STL-0071) 显示原句且保留原记录', async () => {
    const { detail } = await openDetail()
    await click(detail, '调整归属月')
    await pickMonthField(detail, '目标归属月', PREV)
    await click(detail, '确认迁月')
    expect(postMock).not.toHaveBeenCalled()
    expect(detail.textContent).toContain('更正金额、日期或归属月必须填写原因')

    const conflictMsg = `该项目该归属月已有客户结算记录（记录 #p9，归属月 ${PREV}），请更正原记录`
    postMock.mockResolvedValue({ code: 'STL-0063', message: conflictMsg, data: null })
    await setInput(detail, '迁月原因', '误录月份')
    await click(detail, '确认迁月')
    expect(postMock).toHaveBeenCalledTimes(1)
    expect(detail.textContent).toContain(conflictMsg)
    expect(detail.isConnected).toBe(true)
    expect(detail.querySelector<HTMLInputElement>('input[aria-label="结算说明"]')?.value).toBe('首期说明')
    expect(detail.textContent).toContain(`创建时间：${CUR}-01 09:00`)

    postMock.mockResolvedValue({ code: 'STL-0071', message: '客户结算记录已被修改，请刷新后重试', data: null })
    await click(detail, '确认迁月')
    expect(postMock).toHaveBeenCalledTimes(2)
    expect(detail.textContent).toContain('客户结算记录已被修改，请刷新后重试')
    expect(detail.isConnected).toBe(true)
  })
})
