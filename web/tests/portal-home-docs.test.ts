// @vitest-environment jsdom
// 门户首页 / 消息页 / 使用手册 / 结算对账底稿 供应商词面收口 (计划档 B6 · H1–H3):
// H1 首页待办判据走 settlePortal (内部态与供应商投影态两轨同出口), 可发起文案用「已结算」
// H2 消息触发节点卡 4 条供应商词; 手册与底稿无内部审批链/内部状态词, 资料变更用 待我方确认/我方确认
// H3 首页/消息/手册/底稿文本不出现内部态词/内部节点词/待商务确认/商务确认
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { flushPromises } from './helpers/flushPromises'
import PortalHome from '../portal/src/views/home/index.vue'
import PortalMessages from '../portal/src/views/messages/index.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { saveSession } from '../portal/src/session'

const read = (p: string): string => readFileSync(resolve(import.meta.dirname, '..', p), 'utf8')

const SESSION = { user: 's0002', name: '测试供应商', sid: 'S-0002' }
const APPLY_BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a }))]
const BILL_BACKUP = [...SETTLE_BILLS.map((b) => ({ ...b }))]

beforeEach(() => {
  saveSession(SESSION)
})
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  document.body.innerHTML = ''
})

async function mount(comp: unknown): Promise<{ app: App, el: HTMLDivElement }> {
  const app = createApp(comp as never)
  app.use(createRouter({ history: createMemoryHistory(), routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }] }))
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}
function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
  document.body.innerHTML = ''
}

function applyOf(id: string, patch: Partial<SettleApply> = {}): SettleApply {
  return {
    id, at: '2026-12-01 10:00', pm: '沈枭雄', sup: SESSION.sid, supplierName: '测试供应商',
    proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
    state: '待供应商确认', ver: 1, note: '', steps: [], lines: [], supplierConfirmed: false,
    ...patch,
  } as unknown as SettleApply
}
function billOf(id: string, patch: Partial<SettleBill> = {}): SettleBill {
  return {
    id, sup: SESSION.sid, supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-12', payMonth: '2027-01', amount: 100, bonus: 0, state: '待供应商上传确认',
    mid: 0, end: 100, bank: '工商银行', acct: '62220', applies: [], released: [],
    genAt: '2026-12-02 10:00', genBy: '测试供应商', batchNote: '', payNote: '', payNoteLogs: [],
    costAt: '', costNode: '', agreementNo: '', periods: ['2026-12'], supplement: false, ver: 1,
    rejectNote: '', stampFiles: [], invFiles: [], logs: [], rounds: [],
    ...patch,
  } as unknown as SettleBill
}
const KPI_VALUE = (el: HTMLElement, label: string): string => {
  const card = [...el.querySelectorAll('div.card')].find((d) => (d.textContent ?? '').includes(label))
  return (card?.querySelector('.num')?.textContent ?? '').trim()
}

describe('H1 首页待办判据与文案', () => {
  it('待确认计数: 内部「待供应商确认」与投影「待确认」都计入, 本家已确认不计', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyOf('SA-2612-901'),
      applyOf('SA-2612-902', { state: '待确认' }),
      applyOf('SA-2612-903', { supplierConfirmed: true }))
    const m = await mount(PortalHome)
    expect(KPI_VALUE(m.el, '等你确认')).toBe('2')
    expect(m.el.textContent ?? '').toContain('2026-12 结算申请待你核对确认')
    teardown(m)
  })

  it('可发起文案: N 张申请已结算 (不再写已审批通过)', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyOf('SA-2612-911', { state: '已结算', month: '2026-11', payMonth: '2026-12' }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length)
    const m = await mount(PortalHome)
    const text = m.el.textContent ?? ''
    expect(text).toContain('1 张申请已结算')
    expect(text).not.toContain('审批通过')
    teardown(m)
  })

  it('待上传判据: 内部「待供应商上传确认」与投影「待上传材料」都列入待办', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length)
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      billOf('SB-2612-S901', { state: '待供应商上传确认' }),
      billOf('SB-2612-S902', { state: '待上传材料' }))
    const m = await mount(PortalHome)
    const text = m.el.textContent ?? ''
    expect(text).toContain('结算单 SB-2612-S901 待你上传盖章件与发票')
    expect(text).toContain('结算单 SB-2612-S902 待你上传盖章件与发票')
    teardown(m)
  })
})

const FORBIDDEN = [
  '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商确认', '待供应商上传确认',
  'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '待商务确认', '商务确认',
]
const hasForbidden = (text: string): string[] => FORBIDDEN.filter((w) => text.includes(w))

describe('H2 消息节点卡与手册/底稿词面', () => {
  it('消息页自动触发节点卡 4 条供应商词, 无内部词', async () => {
    const m = await mount(PortalMessages)
    const text = m.el.textContent ?? ''
    for (const node of ['结算申请待你确认', '结算申请已结算', '结算单待上传材料', '付款结果通知']) {
      expect(text, node).toContain(node)
    }
    expect(hasForbidden(text)).toEqual([])
    teardown(m)
  })

  it('guide.html 用供应商词面且资料变更写 待我方确认/我方确认', () => {
    const html = read('portal/guide.html')
    expect(hasForbidden(html)).toEqual([])
    expect(html).toContain('待我方确认')
    expect(html).toContain('我方确认')
    for (const word of ['待确认', '已确认', '已结算', '待上传材料', '材料已提交', '支付成功', '支付失败']) {
      expect(html, word).toContain(word)
    }
  })
})

describe('H3 首页/消息/指南文本禁内部词', () => {
  it('三份文件源码与首页挂载文本均无禁词', async () => {
    for (const p of [
      'portal/src/views/home/index.vue',
      'portal/src/views/messages/index.vue',
      'portal/guide.html',
    ]) {
      expect(hasForbidden(read(p)), p).toEqual([])
    }
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      applyOf('SA-2612-921'),
      applyOf('SA-2612-922', { state: '待确认' }))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, billOf('SB-2612-S921'))
    const m = await mount(PortalHome)
    expect(hasForbidden(m.el.textContent ?? '')).toEqual([])
    teardown(m)
  })
})
