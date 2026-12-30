// @vitest-environment jsdom
// 门户「我的资料」供应商形态口径 (计划档 C / U9 / U10):
// P1 承接与结算 → 申请/结算单状态列与色点走 biz/settlePortal 的供应商词面与色档;
// P2 信息变更与资料页 → 待我方确认 / 节点「供应商发起 → 我方确认」/ 审批人显我方、不出内部账号 / 文案我方确认 / 日志 who=我方 / 不拉候选;
// P3 supplier 形态 DOM 无内部词 (待商务确认 / 商务确认 / 内部人名账号);
// P4 admin 形态挂资料页与变更页原样 (审批钮与内部词面不动)。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia } from 'pinia'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

vi.mock('@/data/approval', async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  return { ...mod, loadApprovalUsers: vi.fn(async () => {}) }
})

import { router } from '@/router'
import SupplierView from '@/views/supplier/index.vue'
import SupplierChangeDrawer from '@/components/SupplierChangeDrawer.vue'
import { loadApprovalUsers } from '@/data/approval'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import { SUPPLIERS, type ChangeReq, type Supplier } from '@/data/suppliers'
import { APPLY_STATES, BILL_KEYS } from '@/biz/state-texts.gen'

const VIEW = 'src/views/supplier/index.vue'
const src = (p: string): string => readFileSync(join(process.cwd(), p), 'utf8').replace(/\r\n/g, '\n')

let mounted: { app: VueApp, host: HTMLElement } | null = null
const restores: Array<() => void> = []

function unmount(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

async function mountApp(comp: unknown, props: Record<string, unknown>, pinia = true): Promise<HTMLElement> {
  unmount()
  const app = createApp(comp as never, props)
  if (pinia) app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  app.mount(host)
  mounted = { app, host }
  await nextTick()
  await nextTick()
  return host
}

const mountView = (supId: string, mode: 'admin' | 'supplier'): Promise<HTMLElement> => mountApp(SupplierView, { id: supId, mode })

async function clickTab(host: HTMLElement, name: string): Promise<void> {
  const btn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(name))
  expect(btn, `页签「${name}」没找到`).toBeTruthy()
  btn!.dispatchEvent(new Event('click', { bubbles: true }))
  await nextTick()
  await nextTick()
}

const flat = (host: HTMLElement): string => host.textContent?.replace(/\s+/g, ' ') ?? ''
const cells = (tr: HTMLTableRowElement): string[] =>
  [...tr.cells].map((c) => c.textContent?.replace(/\s+/g, ' ').trim() ?? '')

function bodyRows(host: HTMLElement, firstTh: string): HTMLTableRowElement[] {
  const table = [...host.querySelectorAll('table')]
    .find((t) => t.querySelectorAll('thead th')[0]?.textContent?.trim() === firstTh)
  expect(table, `找不到首列为「${firstTh}」的表`).toBeTruthy()
  return [...table!.querySelectorAll<HTMLTableRowElement>('tbody tr')].filter((tr) => !tr.querySelector('td[colspan]'))
}

function rowWhere(host: HTMLElement, firstTh: string, col: number, text: string): HTMLTableRowElement {
  const tr = bodyRows(host, firstTh).find((r) => cells(r)[col]?.includes(text))
  expect(tr, `「${firstTh}」表里没有第 ${col} 列含「${text}」的行`).toBeTruthy()
  return tr!
}

function sup(id: string): Supplier {
  const s = SUPPLIERS.find((x) => x.id === id)
  if (!s) throw new Error(`种子缺供应商 ${id}`)
  return s
}

/** 给该供应商挂一张合成变更单, 用例结束还原 */
function addReq(s: Supplier, q: ChangeReq): void {
  s.changeReqs.push(q)
  restores.push(() => {
    const i = s.changeReqs.indexOf(q)
    if (i >= 0) s.changeReqs.splice(i, 1)
  })
}

/** 改一行状态 (申请/结算单), 用例结束还原 */
function setState<T extends { state: string }>(row: T, state: string): void {
  const old = row.state
  row.state = state
  restores.push(() => { row.state = old })
}

const dotOf = (tr: HTMLTableRowElement): string =>
  tr.querySelector('span[class*="rounded-full"]')?.className ?? ''

beforeEach(() => {
  vi.stubGlobal('localStorage', {
    getItem: () => JSON.stringify({ user: 'admin', name: '管理员' }),
    setItem: () => undefined,
    removeItem: () => undefined,
  })
})

afterEach(() => {
  vi.unstubAllGlobals()
  unmount()
  for (const fn of restores.splice(0)) fn()
  vi.mocked(loadApprovalUsers).mockClear()
})

describe('P1 承接与结算 · supplier 形态状态列与色点走 settlePortal', () => {
  it('申请状态列显供应商五词, 色档随供应商状态 (草稿/待商务审批→未开始灰)', async () => {
    const a = SETTLE_APPLIES.find((x) => x.sup === 'S001' && x.id === 'SA-2612-013')!
    setState(a, APPLY_STATES.biz)
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '承接与结算')
    const tr = rowWhere(host, '申请单号', 0, a.id)
    expect(cells(tr)[4]).toBe('未开始')
    expect(dotOf(tr)).toContain('bg-line')
    expect(flat(host)).not.toContain('待商务审批')
  })

  it('待供应商确认按本家已确认分两档: 未确认=待确认橙, 已确认=已确认绿', async () => {
    const a = SETTLE_APPLIES.find((x) => x.sup === 'S001' && x.id === 'SA-2612-013')!
    setState(a, APPLY_STATES.sup)
    const oldConf = a.supplierConfirmed
    restores.push(() => { a.supplierConfirmed = oldConf })
    a.supplierConfirmed = false
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '承接与结算')
    const tr = rowWhere(host, '申请单号', 0, a.id)
    expect(cells(tr)[4]).toBe('待确认')
    expect(dotOf(tr)).toContain('bg-warn')
    a.supplierConfirmed = true
    await nextTick()
    await nextTick()
    expect(cells(rowWhere(host, '申请单号', 0, a.id))[4]).toBe('已确认')
    expect(dotOf(rowWhere(host, '申请单号', 0, a.id))).toContain('bg-up')
  })

  it('已结算→已结算绿, 已回退→已回退红', async () => {
    const a = SETTLE_APPLIES.find((x) => x.sup === 'S001' && x.id === 'SA-2609-010')!
    setState(a, APPLY_STATES.done)
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '承接与结算')
    expect(cells(rowWhere(host, '申请单号', 0, a.id))[4]).toBe('已结算')
    expect(dotOf(rowWhere(host, '申请单号', 0, a.id))).toContain('bg-up')
    a.state = APPLY_STATES.returned
    await nextTick()
    await nextTick()
    expect(cells(rowWhere(host, '申请单号', 0, a.id))[4]).toBe('已回退')
    expect(dotOf(rowWhere(host, '申请单号', 0, a.id))).toContain('bg-down')
  })

  it('结算单九态词面与色档 (内部态两轨同出口)', async () => {
    const b = SETTLE_BILLS.find((x) => x.sup === 'S001' && x.id === 'SB-2608-S001')!
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '承接与结算')
    const want: [string, string, string][] = [
      [BILL_KEYS.fin, '已发起', 'bg-warn'],
      [BILL_KEYS.upload, '待上传材料', 'bg-warn'],
      [BILL_KEYS.confirm, '材料已提交', 'bg-warn'],
      [BILL_KEYS.pay, '待付款', 'bg-info'],
      [BILL_KEYS.paying, '支付中', 'bg-info'],
      [BILL_KEYS.paid, '支付成功', 'bg-up'],
      [BILL_KEYS.fail, '支付失败', 'bg-down'],
      [BILL_KEYS.rejected, '待重新上传', 'bg-down'],
      [BILL_KEYS.returned, '已退回', 'bg-down'],
    ]
    for (const [state, word, dot] of want) {
      b.state = state
      await nextTick()
      await nextTick()
      const tr = rowWhere(host, '结算单号', 0, b.id)
      expect(cells(tr)[6], state).toBe(word)
      expect(dotOf(tr), state).toContain(dot)
    }
    expect(flat(host)).not.toMatch(/待供应商上传确认|待财务确认|待财务审批|已驳回/)
  })
})

describe('P2 信息变更与资料页 · supplier 形态', () => {
  it('状态列/抽屉状态显「待我方确认」, 流程节点「供应商发起 → 我方确认」, 无审批钮', async () => {
    const s = sup('S001')
    addReq(s, { id: 'SRp1', at: '2026-12-20 10:00:00', by: '张云', state: '待商务确认', fields: [] })
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '信息变更')
    const tr = rowWhere(host, '单号', 0, 'SRp1')
    expect(cells(tr)[4]).toBe('待我方确认')
    expect(flat(host)).not.toContain('待商务确认')
    // 行尾入口 (图标方钮, 文案在 aria/悬浮提示): 供应商只读看详情
    const open = tr.querySelector('td:last-child button')
    expect(open, '行尾入口钮缺').toBeTruthy()
    open!.dispatchEvent(new Event('click', { bubbles: true }))
    await nextTick()
    await nextTick()
    const drawer = host.querySelector('.fixed.inset-0')!
    expect(drawer).toBeTruthy()
    const dtext = drawer.textContent?.replace(/\s+/g, ' ') ?? ''
    expect(dtext).toContain('待我方确认')
    expect(dtext).toContain('供应商发起')
    expect(dtext).toContain('我方确认')
    expect(dtext).not.toContain('商务确认')
    expect(drawer.querySelector('button.btn.primary')).toBeNull()
  })

  it('已办单: 审批人显我方、不出内部审批人姓名账号', async () => {
    const s = sup('S001')
    addReq(s, {
      id: 'SRp2', at: '2026-12-21 10:00:00', by: '张云', state: '已生效', fields: [],
      reviewedBy: '林川', reviewedByAcct: 'linchuan', reviewedAt: '2026-12-21 11:00:00',
    })
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '信息变更')
    const tr = rowWhere(host, '单号', 0, 'SRp2')
    const open = tr.querySelector('td:last-child button')!
    open.dispatchEvent(new Event('click', { bubbles: true }))
    await nextTick()
    await nextTick()
    const dtext = host.querySelector('.fixed.inset-0')!.textContent?.replace(/\s+/g, ' ') ?? ''
    expect(dtext).toContain('审批人我方')
    expect(dtext).not.toContain('林川')
    expect(dtext).not.toContain('linchuan')
    // 流程流转的操作人也是我方 (ApprovalFlow 里带 role · who)
    expect(dtext).toContain('我方确认')
    expect(dtext).not.toMatch(/林川|linchuan/)
  })

  it('横幅/抽屉按钮/布局/toast 文案改我方确认', async () => {
    const host = await mountView('S-0025', 'supplier')
    expect(flat(host)).toContain('完善并经我方确认之后才能参与项目与结算')
    addReq(sup('S-0025'), { id: 'SRp3', at: '2026-12-20 10:00:00', by: '张云', state: '待商务确认', fields: [] })
    await nextTick()
    await nextTick()
    expect(flat(host)).toContain('你提交的资料正在等待我方确认，确认后自动生效，不需要重复提交')
    // 抽屉提交钮 (首填形态)
    const dhost = await mountApp(SupplierChangeDrawer, { s: sup('S-0025'), forSupplier: true }, false)
    expect([...dhost.querySelectorAll('button')].some((b) => b.textContent?.includes('提交待我方确认'))).toBe(true)
    expect(src('src/components/SupplierChangeDrawer.vue')).toContain("toast('已提交，等待我方确认')")
    const layout = src('portal/src/PortalLayout.vue')
    expect(layout).toContain('由我方确认')
    expect(layout).not.toContain('对接商务确认')
  })

  it('变更日志操作人显我方', async () => {
    const s = sup('S001')
    expect(s.logs.some((l) => l.who)).toBe(true)
    const host = await mountView('S001', 'supplier')
    await clickTab(host, '变更日志')
    const rows = bodyRows(host, '字段')
    expect(rows.length).toBeGreaterThan(0)
    for (const r of rows) expect(cells(r)[4]).toBe('我方')
    expect(flat(host)).not.toContain('林川')
  })

  it('supplier 形态不拉 approval 候选, admin 形态仍拉', async () => {
    await mountView('S001', 'supplier')
    expect(loadApprovalUsers).not.toHaveBeenCalled()
    await mountView('S001', 'admin')
    expect(loadApprovalUsers).toHaveBeenCalled()
  })
})

describe('P3 supplier 形态资料页无内部词', () => {
  it('资料页各签 DOM 无待商务确认 / 商务确认 / 内部人名账号', async () => {
    const s = sup('S001')
    addReq(s, {
      id: 'SRp4', at: '2026-12-22 10:00:00', by: '张云', state: '待商务确认', fields: [],
      reviewedBy: '林川', reviewedByAcct: 'linchuan', reviewedAt: '2026-12-22 11:00:00',
    })
    const host = await mountView('S001', 'supplier')
    const FORBIDDEN = ['待商务确认', '商务确认', '林川', 'linchuan']
    for (const tab of ['概览', '材料有效期', '信息变更', '承接与结算', '变更日志']) {
      await clickTab(host, tab)
      const text = flat(host)
      for (const w of FORBIDDEN) expect(text, `${tab} 签出现了「${w}」`).not.toContain(w)
    }
  })
})

describe('P4 admin 形态回归', () => {
  it('承接与结算仍显内部状态词与主站色点', async () => {
    const a = SETTLE_APPLIES.find((x) => x.sup === 'S001' && x.id === 'SA-2612-013')!
    setState(a, APPLY_STATES.biz)
    const host = await mountView('S001', 'admin')
    await clickTab(host, '承接与结算')
    expect(cells(rowWhere(host, '申请单号', 0, a.id))[4]).toBe('待商务审批')
    const b = SETTLE_BILLS.find((x) => x.sup === 'S001' && x.id === 'SB-2608-S001')!
    setState(b, BILL_KEYS.upload)
    await nextTick()
    await nextTick()
    expect(cells(rowWhere(host, '结算单号', 0, b.id))[6]).toBe('待供应商上传确认')
  })

  it('信息变更: 待商务确认词面原样、行尾出审批钮、抽屉显内部审批人姓名与账号', async () => {
    const s = sup('S001')
    addReq(s, {
      id: 'SRp5', at: '2026-12-22 10:00:00', by: '张云', state: '待商务确认', fields: [],
      reviewedBy: '林川', reviewedByAcct: 'linchuan', reviewedAt: '2026-12-22 11:00:00',
    })
    addReq(s, {
      id: 'SRp6', at: '2026-12-21 10:00:00', by: '张云', state: '已生效', fields: [],
      reviewedBy: '林川', reviewedByAcct: 'linchuan', reviewedAt: '2026-12-21 11:00:00',
    })
    const host = await mountView('S001', 'admin')
    await clickTab(host, '信息变更')
    const pending = rowWhere(host, '单号', 0, 'SRp5')
    expect(cells(pending)[4]).toBe('待商务确认')
    expect(pending.querySelector('td:last-child button'), 'admin 待确认行尾应出审批钮').toBeTruthy()
    // 已办单: 抽屉信息卡与流程流转都显内部审批人姓名+账号
    const done = rowWhere(host, '单号', 0, 'SRp6')
    done.querySelector('td:last-child button')!.dispatchEvent(new Event('click', { bubbles: true }))
    await nextTick()
    await nextTick()
    const dtext = host.querySelector('.fixed.inset-0')!.textContent?.replace(/\s+/g, ' ') ?? ''
    expect(dtext).toContain('商务确认')
    expect(dtext).toContain('林川')
    expect(dtext).toContain('linchuan')
  })
})

describe('C 单源钉 (源码扫描)', () => {
  it('资料页与承接结算吃 settlePortal 词面, 不另立第二套状态映射', () => {
    expect(src(VIEW)).toContain(':is-supplier="isSupplier"')
    const tab = src('src/components/SupplierSettleTab.vue')
    expect(tab).toContain('applyPortalStatus')
    expect(tab).toContain('applyPortalTone')
    expect(tab).toContain('billPortalStatus')
    expect(tab).toContain('billPortalTone')
    expect(src('src/components/SupplierChangeTab.vue')).toContain('我方确认')
  })
})
