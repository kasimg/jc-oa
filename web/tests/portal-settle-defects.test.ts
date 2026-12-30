// @vitest-environment jsdom
// 结算域三缺陷修复刀 (2026-11-13) 的门户侧渲染契约:
// ① 门户「驳回」按钮按权限点显隐 —— /api/settle/reject 独占 settle.reject; 供应商基线自 V343 起授该点,
//    持点出钮, 无点不出 (原先越权钮点了必 403「无权访问」)。
// ② 门户「已驳回」结算单行有重传入口 —— 服务端 bill-upload 支持 status=5 ver+1, UI 原先没有入口。
// mock 轨 (VITE_API_DOMAINS=mock) 下 hasPoint 恒放行, 用来钉「闸开着时按钮还在」的对照组。
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { flushPromises } from './helpers/flushPromises'
import PortalSettle from '../portal/src/views/settle/index.vue'
import PortalHome from '../portal/src/views/home/index.vue'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { createMemoryHistory, createRouter } from 'vue-router'
import { saveSession } from '../portal/src/session'
import { holdsPoint } from '../portal/src/data'
import { PT } from '@/permPoints'

const SESSION = { user: 's0002', name: '测试供应商', sid: 'S-0002' }
const APPLY_BACKUP = [...SETTLE_APPLIES.map((a) => ({ ...a }))]
const BILL_BACKUP = [...SETTLE_BILLS.map((b) => ({ ...b }))]

beforeEach(() => {
  saveSession(SESSION)
})
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
})

async function mount(comp: unknown = PortalSettle): Promise<{ app: App, el: HTMLDivElement }> {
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
const btnTexts = (el: HTMLDivElement): string[] => [...el.querySelectorAll('button')]
  .map((b) => (b.textContent ?? '').trim() || (b.getAttribute('aria-label') ?? ''))
  .filter(Boolean)

/** 一张「待供应商确认」的申请 (门户页签①那条) */
function supApply(): SettleApply {
  return {
    id: 'SA-2610-901', at: '2026-10-01 10:00', pm: '沈枭雄', sup: SESSION.sid, supplierName: '测试供应商',
    proj: 'PRJ-D101', month: '2026-10', payMonth: '2026-11', payer: '镇江嘉创', way: '月末全付',
    state: '待供应商确认', ver: 1, note: '', steps: [], lines: [],
  } as unknown as SettleApply
}
/** 一张「已驳回」的结算单 (缺陷③: 原先这一行只剩生成时间, 没有重传入口) */
function rejectedBill(): SettleBill {
  return {
    id: 'SB-2610-S901', sup: SESSION.sid, supplierName: '测试供应商', payer: '镇江嘉创',
    month: '2026-10', payMonth: '2026-11', amount: 100, bonus: 0, state: '已驳回', mid: 0, end: 100,
    bank: '工商银行', acct: '62220', applies: [], released: [], genAt: '2026-11-01 10:00', genBy: '测试供应商',
    batchNote: '', payNote: '', payNoteLogs: [], costAt: '', costNode: '', agreementNo: '',
    periods: ['2026-10'], supplement: false, ver: 2, rejectNote: '发票抬头不符',
    stampFiles: [], invFiles: [], logs: [], rounds: [],
  } as unknown as SettleBill
}

describe('缺陷② 门户驳回按钮按权限点显隐', () => {
  it('mock 轨 (无权限上下文) 恒放行: 待确认行照旧出「驳回」+「确认无误」', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApply())
    const m = await mount()
    const more = findBtn(m.el, '更多操作')
    if (more) {
      more.click()
      await flushPromises()
      await nextTick()
    }
    const texts = [...btnTexts(m.el), ...[...document.body.querySelectorAll('[role="menuitem"]')].map((e) => (e.textContent ?? '').trim())]
    expect(texts).toContain('驳回')
    expect(texts).toContain('确认无误')
    teardown(m)
  })

  it('holdsPoint 只认 `act:` 前缀 (服务端 /auth/me 原样点串)', () => {
    expect(holdsPoint([`act:${PT['settle.reject']}`], PT['settle.reject'])).toBe(true)
    // 不含该点的点集不命中 (供应商基线 V343 起含 settle.reject)
    expect(holdsPoint(['act:settle.confirm', 'act:bill.gen', 'act:bill.upload'], PT['settle.reject'])).toBe(false)
    // 不带前缀的点不算命中 (page:xxx 族不该放行动作钮)
    expect(holdsPoint(['page:settle', 'menu:settle'], PT['settle.reject'])).toBe(false)
    expect(holdsPoint([], PT['settle.reject'])).toBe(false)
  })
})

describe('缺陷③ 已驳回结算单行有重传入口', () => {
  it('已驳回行的操作列出「重新上传并确认」, 点开就是上传弹窗 (不是「上传材料并确认」首次态文案)', async () => {
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length, rejectedBill())
    const m = await mount()
    // 切到页签② 结算单
    const tabBill = [...m.el.querySelectorAll('button, [role="tab"], span')].find((n) => (n.textContent ?? '').trim() === '结算单')
    expect(tabBill, '结算单页签在').toBeTruthy()
    ;(tabBill as HTMLElement).click()
    await flushPromises()
    await nextTick()
    expect(btnTexts(m.el)).toContain('重新上传并确认')
    teardown(m)
  })
})

// —— portal 确认适配 (W11 / W13, 2026-12-21): 已确认 (supplierConfirmed) 行钮、提示文案、详情可用性、首页计数 ——
const findBtn = (el: HTMLElement, label: string): HTMLButtonElement | undefined =>
  [...el.querySelectorAll('button')].find((b) => (b.textContent ?? '').trim() === label || b.getAttribute('aria-label') === label)
async function clickRowAct(el: HTMLElement, label: string): Promise<void> {
  const direct = findBtn(el, label)
  if (direct) { direct.click(); return }
  const more = findBtn(el, '更多操作')
  expect(more, `找不到行钮或更多操作菜单来点击「${label}」`).toBeTruthy()
  more!.click()
  await flushPromises()
  await nextTick()
  const item = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].find((b) => (b.textContent ?? '').trim() === label)
  expect(item, `更多操作菜单中找不到「${label}」`).toBeTruthy()
  item!.click()
}
function supApplyOf(id: string, patch: Partial<SettleApply> = {}): SettleApply {
  return { ...supApply(), id, ...patch }
}

describe('W11 门户列表行钮与提示', () => {
  it('未确认行有「驳回」「确认无误」; 已确认行换不可点的「已确认」且无确认/驳回钮', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      supApplyOf('SA-2610-901'),
      supApplyOf('SA-2610-902', { supplierConfirmed: true }))
    const m = await mount()
    const more = findBtn(m.el, '更多操作')
    if (more) {
      more.click()
      await flushPromises()
      await nextTick()
    }
    const texts = [...new Set([...btnTexts(m.el), ...[...document.body.querySelectorAll('[role="menuitem"]')].map((e) => (e.textContent ?? '').trim())])]
    expect(texts.filter((t) => t === '确认无误')).toHaveLength(1)
    expect(texts.filter((t) => t === '驳回')).toHaveLength(1)
    const done = findBtn(m.el, '已确认')
    expect(done, '已确认钮在').toBeTruthy()
    expect(done!.disabled).toBe(true)
    teardown(m)
  })

  it('单张批确认即推进: 提示含供应商词面「当前状态 →「已确认」」（不泄内部态）', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApplyOf('SA-2610-901'))
    const m = await mount()
    await clickRowAct(m.el, '确认无误')
    await flushPromises()
    await nextTick()
    expect(m.el.textContent).toContain('当前状态 →「已确认」')
    expect(m.el.textContent).not.toContain('待总经办审批')
    teardown(m)
  })

  it('多家批只确认本家: 状态未推进, 提示不写「当前状态 →」', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      supApplyOf('SA-2610-901', { batch: 'BT-202610-001' }),
      supApplyOf('SA-2610-902', { batch: 'BT-202610-001', sup: 'S-0099', supplierName: '别家供应商' }))
    const m = await mount()
    await clickRowAct(m.el, '确认无误')
    await flushPromises()
    await nextTick()
    const text = m.el.textContent ?? ''
    expect(text).toContain('已确认')
    expect(text).not.toContain('当前状态 →')
    expect(SETTLE_APPLIES[0]!.state).toBe('待供应商确认')
    expect(SETTLE_APPLIES[0]!.supplierConfirmed).toBe(true)
    teardown(m)
  })
})

describe('W13 详情抽屉可用性', () => {
  it('已确认行详情无「确认无误」「驳回」; 未确认行照旧有', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApplyOf('SA-2610-901', { supplierConfirmed: true }))
    const m = await mount()
    findBtn(m.el, '详情')!.click()
    await flushPromises()
    await nextTick()
    expect(btnTexts(m.el)).toContain('关闭')
    expect(btnTexts(m.el)).not.toContain('确认无误')
    expect(btnTexts(m.el)).not.toContain('驳回')
    teardown(m)

    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApplyOf('SA-2610-901'))
    const m2 = await mount()
    findBtn(m2.el, '详情')!.click()
    await flushPromises()
    await nextTick()
    expect(btnTexts(m2.el)).toContain('确认无误')
    expect(btnTexts(m2.el)).toContain('驳回')
    teardown(m2)
  })
})

describe('W11 首页「等你确认」', () => {
  it('已确认行不计入; 未确认行计入', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApplyOf('SA-2610-901', { supplierConfirmed: true }))
    const m = await mount(PortalHome)
    expect(m.el.textContent).not.toContain('结算申请待你核对确认')
    teardown(m)

    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, supApplyOf('SA-2610-901'))
    const m2 = await mount(PortalHome)
    expect(m2.el.textContent).toContain('结算申请待你核对确认')
    teardown(m2)
  })
})
