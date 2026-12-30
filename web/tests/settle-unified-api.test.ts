// @vitest-environment jsdom
// 统一口径 API 轨 (ticket 06): 项目概览与收支看板改吃 GET /api/reconcileLedger (项目月度对账台账单源);
// 台账行直出应收/应付/待结算/其他应付/项目应付/差额/结余, 未结算(null) 与零元("0.00") 语义与台账一致;
// 不再发 /settleMonths, 也不回落本地申请台账现算.
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

/** 台账端点默认回空 rows; 其它端点回 rows=null (保持现值) */
const { respond } = vi.hoisted(() => {
  const ok = (rows: unknown) => ({ code: 'OK', message: 'ok', data: { rows } })
  const impl = (url: unknown) => (String(url).includes('/reconcileLedger') ? ok([]) : ok(null))
  return { respond: impl }
})

vi.mock('@/api/http', () => ({
  get: vi.fn().mockImplementation(async (url: unknown) => respond(url)),
  post: vi.fn(),
}))

import { KeepAlive, createApp, defineComponent, h, nextTick, ref as vueRef, type App } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { createPinia } from 'pinia'
import ProjOverviewTab from '@/views/project/ProjOverviewTab.vue'
import { get } from '@/api/http'
import type { Project } from '@/data/projects'
import { emptySel, finStats } from '@/data/boards'
import { PROJECTS } from '@/data/projects'
import { SETTLE_APPLIES } from '@/data/settleStore'
import {
  SETTLE_UNIFIED_ROWS, ensureSettleUnifiedBoot, projectUnifiedMonths, projectUnifiedStats,
  resetSettleUnifiedBoot,
} from '@/data/settleUnified'
import type { ReconcileRow } from '@/data/reconcile'
import type { SettleApply, SettleLine } from '@/data/settles'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'
const LEDGER_URL = '/reconcileLedger'
const P = 'PRJ-ACC'
const NAME = '验收例项目'
const NOV = '2026-11'
const DEC = '2026-12'

function apply(id: string, state: string, amount: number, month = NOV): SettleApply {
  const line: SettleLine = { type: '语音转写', unit: '分钟', stage: '标注', qty: 1, price: amount, amount, bonus: 0, note: '' }
  return {
    id, at: '', pm: '', sup: 'S001', supplierName: '成都云标', proj: P, month, payMonth: month,
    payer: '', way: '', state, ver: 1, note: '', steps: [], attachments: [], lines: [line],
  } as unknown as SettleApply
}

/** 后端 ReconcileLedgerRowView 最小形状 (金额为十进制字符串; 缺键/隐藏=null) */
function ledgerRaw(month: string, over: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    month, proj: P, projectName: NAME,
    customerSettled: false, customerSettlementState: '未结算',
    projectReceivable: null, supplierPayable: '0.00', pendingTotal: '0.00',
    otherPayable: '0.00', projectPayable: '0.00', dualDiff: null, projectBalance: null,
    ...over,
  }
}

const NOV_RAW = ledgerRaw(NOV, {
  customerSettled: true, customerSettlementState: '已结算',
  projectReceivable: '1300.00', supplierPayable: '430.00', pendingTotal: '70.00',
  otherPayable: '20.00', projectPayable: '450.00', dualDiff: '870.00', projectBalance: '850.00',
})
const NOT_ENTERED = { receivable: null, customerEntered: false, pendingTotal: 0, otherPayable: 0, internalBaseCost: 0, dualDiff: null, balance: null }

let seeded: SettleApply[] = []

beforeEach(() => {
  getMock.mockReset()
  getMock.mockImplementation(async (url: unknown) => respond(url))
  resetSettleUnifiedBoot()
  SETTLE_UNIFIED_ROWS.splice(0)
  seeded = [
    apply('SA-1', '已结算', 150), apply('SA-2', '已结算', 230), apply('SA-3', '已结算', 50),
    apply('SA-4', '待商务审批', 70), apply('SA-5', '草稿', 30), apply('SA-6', '已回退', 40),
  ]
  SETTLE_APPLIES.push(...seeded)
})

afterEach(() => {
  for (const a of seeded) {
    const i = SETTLE_APPLIES.findIndex((x) => x.id === a.id)
    if (i >= 0) SETTLE_APPLIES.splice(i, 1)
  }
  resetSettleUnifiedBoot()
  SETTLE_UNIFIED_ROWS.splice(0)
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

const urls = (): string[] => getMock.mock.calls.map((c) => String(c[0]))

describe('data/settleUnified · 对账台账单源', () => {
  it('无台账行时未结算/零元, 不回落本地申请台账现算', () => {
    expect(projectUnifiedStats(P, NOV)).toEqual({
      ...NOT_ENTERED, supplierPayable: 0, payable: 0,
    })
    expect(projectUnifiedMonths(P)).toEqual([])
  })

  it('ensureSettleUnifiedBoot 拉 /reconcileLedger; 按月/区间聚合与台账字段一致, 零元与未结算不混淆', async () => {
    const ZERO_RAW = ledgerRaw(DEC, {
      customerSettled: true, customerSettlementState: '已结算',
      projectReceivable: '0.00', supplierPayable: '0.00', pendingTotal: '0.00',
      otherPayable: '0.00', projectPayable: '0.00', dualDiff: '0.00', projectBalance: '0.00',
    })
    getMock.mockImplementation(async (url: unknown) => (String(url) === LEDGER_URL
      ? { code: 'OK', message: 'ok', data: { rows: [NOV_RAW, ZERO_RAW, ledgerRaw(DEC, { supplierPayable: '100.00', projectPayable: '100.00' })] } }
      : respond(url)))
    await ensureSettleUnifiedBoot()
    expect(urls()).toContain(LEDGER_URL)
    expect(urls().some((u) => u.includes('settleMonths'))).toBe(false)
    expect(projectUnifiedStats(P)).toEqual({
      receivable: 1300, customerEntered: true, supplierPayable: 530, pendingTotal: 70, otherPayable: 20,
      payable: 550, internalBaseCost: 0, dualDiff: 770, balance: 750,
    })
    expect(projectUnifiedStats(P, NOV)).toEqual({
      receivable: 1300, customerEntered: true, supplierPayable: 430, pendingTotal: 70, otherPayable: 20,
      payable: 450, internalBaseCost: 0, dualDiff: 870, balance: 850,
    })
    expect(projectUnifiedStats(P, '', NOV, NOV)).toEqual(projectUnifiedStats(P, NOV))
    // 12 月: 一行已结算零元 + 一行未结算应付 100 → 应收 0.00 真实零元, 差额/结余按 0 算
    expect(projectUnifiedStats(P, DEC)).toEqual({
      receivable: 0, customerEntered: true, supplierPayable: 100, pendingTotal: 0, otherPayable: 0,
      payable: 100, internalBaseCost: 0, dualDiff: -100, balance: -100,
    })
    expect(projectUnifiedMonths(P).map((m) => m.month)).toEqual([NOV, DEC])
    expect(projectUnifiedStats('PRJ-NONE', NOV)).toEqual({
      ...NOT_ENTERED, supplierPayable: 0, payable: 0,
    })
  })

  it('收支看板 finStats 吃对账台账单源: 区间内按月汇总', () => {
    const project = {
      id: P, name: NAME, pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '验收客户',
      started: '2026-10-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-10-01',
      parties: [], pricing: [], pricingRows: [], lines: [], stages: [], tags: [], logs: [],
    } as unknown as Project
    PROJECTS.push(project)
    SETTLE_UNIFIED_ROWS.splice(0, SETTLE_UNIFIED_ROWS.length,
      { ...(NOV_RAW as unknown as ReconcileRow), proj: P },
      ledgerRaw(DEC, { proj: P, supplierPayable: '100.00', projectPayable: '100.00' }) as unknown as ReconcileRow)
    try {
      expect(finStats('2026-10-01', '2026-11-30', { ...emptySel(), proj: [NAME] })).toMatchObject({
        projCount: 1, income: 1300, supplierPayable: 430, pendingTotal: 70, otherPayable: 20,
        payable: 450, dualDiff: 870, balance: 850, profit: 850,
      })
      expect(finStats('2026-10-01', '2026-12-31', { ...emptySel(), proj: [NAME] })).toMatchObject({
        income: 1300, supplierPayable: 530, pendingTotal: 70, otherPayable: 20,
        payable: 550, dualDiff: 770, balance: 750, profit: 750,
      })
    } finally {
      const i = PROJECTS.indexOf(project)
      if (i >= 0) PROJECTS.splice(i, 1)
    }
  })
})

describe('data/settleUnified · 加载错误登记', () => {
  it('/reconcileLedger 失败: 清空台账并登记 BOOT_ERRORS.settleUnified, 重试成功清除', async () => {
    const { BOOT_ERRORS } = await import('@/data/helpers')
    getMock.mockImplementationOnce(async () => { throw new Error('读取项目月度对账台账失败') })
    await expect(ensureSettleUnifiedBoot()).rejects.toThrow('读取项目月度对账台账失败')
    expect(BOOT_ERRORS.settleUnified).toContain('读取项目月度对账台账失败')
    expect(SETTLE_UNIFIED_ROWS).toHaveLength(0)
    getMock.mockImplementation(async (url: unknown) => (String(url) === LEDGER_URL
      ? { code: 'OK', message: 'ok', data: { rows: [NOV_RAW] } }
      : respond(url)))
    await ensureSettleUnifiedBoot()
    expect(BOOT_ERRORS.settleUnified).toBeUndefined()
    expect(SETTLE_UNIFIED_ROWS).toHaveLength(1)
  })
})

describe('项目概览 · 对账台账拉取与渲染', () => {
  const hosts: { app: App, el: HTMLElement }[] = []
  const project = { id: P, name: NAME, tags: [], daily: [], lines: [], pricing: [], pricingRows: [], parties: [] } as unknown as Project
  const overview = (): ReturnType<typeof h> => h(ProjOverviewTab, { project, baseKv: [], paidCount: 0, paidCash: 0 })

  /** 挂一个根组件 (带 pinia + 路由: 露面重拉要读当前路由) */
  async function install(can: string[], render: () => ReturnType<typeof h>): Promise<HTMLElement> {
    localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '项目经理', can }))
    const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: defineComponent({ render: () => null }) }] })
    const app = createApp({ render })
    app.use(createPinia())
    app.use(router)
    const el = document.createElement('div')
    document.body.appendChild(el)
    app.mount(el)
    hosts.push({ app, el })
    await flushPromises()
    await nextTick()
    return el
  }

  const mount = (can: string[]): Promise<HTMLElement> => install(can, overview)
  const ledgerHits = (): number => urls().filter((u) => u === LEDGER_URL).length

  afterEach(() => {
    for (const host of hosts.splice(0)) host.app.unmount()
    document.body.innerHTML = ''
  })

  it('无行时: 发 /reconcileLedger (不发 settleMonths), 执行侧零元, 客户侧显未结算', async () => {
    const el = await mount([])
    expect(urls()).toContain(LEDGER_URL)
    expect(urls().some((u) => u.includes('settleMonths'))).toBe(false)
    expect(el.textContent).toContain('项目应收未结算')
    expect(el.textContent).toContain('供应商应付0')
    expect(el.textContent).toContain('待结算金额0')
  })

  it('客户预估量按数量格式展示 (整数千分位, 不是金额两位小数)', async () => {
    const p = {
      ...project,
      pricingRows: [{ customerStageId: '1', type: '语音', unit: '条', est: 1500, people: 0, stages: [] }],
    } as unknown as Project
    const el = await install([], () => h(ProjOverviewTab, { project: p, baseKv: [], paidCount: 0, paidCash: 0 }))
    expect(el.textContent).toContain('客户预估量')
    expect(el.textContent).toContain('1,500')
    expect(el.textContent).not.toContain('1,500.00')
  })

  it('既有权角色: 台账行直出客户应收/应付/其他应付/项目应付/差额/结余', async () => {
    getMock.mockImplementation(async (url: unknown) => (String(url) === LEDGER_URL
      ? { code: 'OK', message: 'ok', data: { rows: [NOV_RAW] } }
      : respond(url)))
    const el = await mount(['settle.tab.record'])
    expect(ledgerHits()).toBe(1)
    expect(el.textContent).toContain('项目应收1,300')
    expect(el.textContent).toContain('供应商应付430')
    expect(el.textContent).toContain('待结算金额70')
    expect(el.textContent).toContain('其他应付20')
    expect(el.textContent).toContain('项目应付450')
    expect(el.textContent).toContain('双侧结算差额870')
    expect(el.textContent).toContain('项目结余850')
  })

  it('客户金额被字段权限隐藏 (projectReceivable 缺键): 显 — 而不是误报未结算', async () => {
    getMock.mockImplementation(async (url: unknown) => (String(url) === LEDGER_URL
      ? {
        code: 'OK', message: 'ok', data: {
          rows: [ledgerRaw(NOV, {
            customerSettled: true, customerSettlementState: '已结算',
            supplierPayable: '430.00', pendingTotal: '70.00', otherPayable: '20.00', projectPayable: '450.00',
          })],
        },
      }
      : respond(url)))
    const el = await mount([])
    expect(el.textContent).toContain('项目应收—')
    expect(el.textContent).not.toContain('项目应收未结算')
    expect(el.textContent).toContain('供应商应付430')
  })

  it('KeepAlive 露面重拉: 切走再切回再拉一次; 首挂 onMounted 与 onActivated 同飞不双发', async () => {
    const origScrollTo = window.scrollTo
    window.scrollTo = vi.fn()
    try {
      getMock.mockImplementation(async (url: unknown) => (String(url) === LEDGER_URL
        ? { code: 'OK', message: 'ok', data: { rows: [NOV_RAW] } }
        : respond(url)))
      const show = vueRef(true)
      await install(['settle.tab.record'], () => h(KeepAlive, null, { default: () => (show.value ? overview() : null) }))
      expect(ledgerHits()).toBe(1)
      show.value = false
      await nextTick()
      show.value = true
      await flushPromises()
      await nextTick()
      expect(ledgerHits()).toBe(2)
    } finally {
      window.scrollTo = origScrollTo
    }
  })
})
