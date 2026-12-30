// @vitest-environment jsdom
// 供应商门户与主站/App 共用同一组十进制算例 (ADR 0005 / 票 01):
// 门户结算申请列表金额走共享 applyTotal (finalAmount 优先 / 系数取分+奖惩), P02 0.50、P04 4.81 一致。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import PortalSettle from '../portal/src/views/settle/index.vue'
import { SETTLE_APPLIES } from '@/data/settles'
import type { SettleApply, SettleLine } from '@/data/settles'
import { flushPromises } from './helpers/flushPromises'
import { saveSession } from '../portal/src/session'

const SID = 'S-P01'
const BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a, lines: [...a.lines] }))]

function line(over: Partial<SettleLine>): SettleLine {
  return { type: '标注', unit: '条', stage: '', qty: 0, price: '', amount: 0, bonus: 0, note: '', ...over }
}

function apply(id: string, lines: SettleLine[]): SettleApply {
  return {
    id, at: '2026-12-20 10:00', pm: '测试发起人', sup: SID, supplierName: '口径供应商', proj: 'PRJ-P',
    month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付', state: '已结算',
    ver: 1, note: '', steps: [], lines, attachments: [],
  } as never
}

beforeEach(() => {
  saveSession({ user: 'sp01', name: '口径供应商', sid: SID })
})
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...BACKUP.map((a) => ({ ...a, lines: [...a.lines] })))
  document.body.innerHTML = ''
})

async function mount(): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(PortalSettle as never)
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  await nextTick()
  return { app, el }
}

describe('门户结算金额与主站/App 十进制算例一致', () => {
  it('P02 行入账 0.50、P04 行入账 4.81 在门户列表按同一口径展示', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      apply('SA-P02', [line({ qty: 1, price: 1.005, amount: 1.005, coef: 50, bonus: 0, finalAmount: 0.5 })]),
      apply('SA-P04', [line({ qty: 1, price: 1, amount: 10.01, coef: 50, bonus: -0.2, amountEdited: true, finalAmount: 4.81 })]),
    )
    const m = await mount()
    expect(m.el.textContent).toContain('0.50')
    expect(m.el.textContent).toContain('4.81')
    expect(m.el.textContent).toContain('5.31')
    m.app.unmount()
    m.el.remove()
  })
})
