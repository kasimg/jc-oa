// @vitest-environment jsdom
// 门户流程节点收口守卫测试 (计划档 §3.1 U10/G1 · G1–G3):
// G1 两轨 DOM 守卫: 投影回包夹具与 mock 内部行分别挂载门户结算页/申请详情/结算单详情/我的资料页,
//    DOM 不得出现内部态词/节点词/内部人名账号/成本科目/付款备注类块;
// G2 回包夹具形状: 供应商投影 apply/bill 回包夹具含供应商白名单字段与词, 无敏感键与内部词;
// G3 手册与词面单源: guide.html 与门户视图无内部链词, biz/settlePortal 为词面单源且导出齐全、输出钉住。
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => { vi.stubEnv('VITE_API_DOMAINS', 'mock') })
vi.mock('@/data/approval', async (importOriginal) => {
  const mod = await importOriginal<Record<string, unknown>>()
  return { ...mod, loadApprovalUsers: vi.fn(async () => {}) }
})

import type { App } from 'vue'
import { createApp, nextTick } from 'vue'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import { flushPromises } from './helpers/flushPromises'
import PortalSettle from '../portal/src/views/settle/index.vue'
import PortalProfile from '../portal/src/views/profile/index.vue'
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import SettleBillDetailModal from '@/components/SettleBillDetailModal.vue'
import * as settlePortal from '@/biz/settlePortal'
import { SETTLE_APPLIES, SETTLE_BILLS } from '@/data/settles'
import type { SettleApply, SettleBill } from '@/data/settles'
import { SUPPLIERS, type ChangeReq } from '@/data/suppliers'
import { saveSession } from '../portal/src/session'

const readWeb = (p: string): string => readFileSync(resolve(import.meta.dirname, '..', p), 'utf8')

const SID = 'S-0002'
const SESSION = { user: 's0002', name: '测试供应商', sid: SID }
const APPLY_BACKUP = SETTLE_APPLIES.map((a) => ({ ...a }))
const BILL_BACKUP = SETTLE_BILLS.map((b) => ({ ...b }))
let profileRestore: (() => void) | null = null

beforeEach(() => { saveSession(SESSION) })
afterEach(() => {
  SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...APPLY_BACKUP.map((a) => ({ ...a })))
  SETTLE_BILLS.splice(0, SETTLE_BILLS.length, ...BILL_BACKUP.map((b) => ({ ...b })))
  profileRestore?.()
  profileRestore = null
  document.body.innerHTML = ''
})

/** 内部态词/内部节点词/成本科目/内部链词/付款备注类块 */
const FORBIDDEN_DOM = [
  '草稿', '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商上传确认', '待供应商确认',
  '待商务确认', '商务确认', 'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回',
  '成本计入', '生产成本', '外协采购', '成本科目',
  '当前节点', '后续', '全链审批', '上一节点', '全链路重走', '商务负责人',
  '付款备注', '网银打款备注', '支出归集', '付款备注留痕',
]
const INTERNAL_PEOPLE = ['沈枭雄', 'shen', '白慧娟', 'bai', '周敏', 'zhoumin', '林川', 'linchuan', '王建国', 'wangjianguo']

function assertClean(el: HTMLElement, where: string): void {
  const text = el.textContent ?? ''
  for (const w of FORBIDDEN_DOM) expect(text.includes(w), `${where} 不得出现「${w}」`).toBe(false)
  for (const p of INTERNAL_PEOPLE) expect(text.includes(p), `${where} 不得出现内部人名/账号「${p}」`).toBe(false)
}

// ── G2 夹具: 供应商投影回包 (供应商白名单字段与词; 无敏感键; 无内部词/内部人名账号) ──
const SENSITIVE_BILL_KEYS = ['payNote', 'payNoteLogs', 'costAt', 'costNode', 'flowMatched', 'genAcct']

const PROJECTED_APPLY_FIXTURE = {
  id: 'SA-2612-G001', at: '2026-12-22 10:00', pm: '发起人甲', sup: SID, supplierName: '测试供应商',
  proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
  state: '已确认', ver: 1, note: '', batch: '',
  steps: [{ node: '供应商确认', ok: true, who: '张云', acct: '', role: '供应商', at: '2026-12-22 10:10', note: '' }],
  lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.9, amount: 90, coef: 100, bonus: 0, note: '' }],
  attachments: [],
  supplierConfirmed: true,
}
const PROJECTED_BILL_FIXTURE = {
  id: 'SB-2612-G001', sup: SID, supplierName: '测试供应商', payer: '镇江嘉创',
  month: '2026-12', payMonth: '2027-01', amount: 100, bonus: 0, state: '待上传材料',
  mid: 50, end: 50, bank: '工商银行', acct: '62220', applies: ['SA-2612-G001'], released: [],
  genAt: '2026-12-22 10:20', genBy: '', batchNote: '', agreementNo: 'HT-2026-001',
  periods: ['2026-12'], supplement: false, ver: 1, rejectNote: '',
  rounds: [],
  stampFiles: [], invFiles: [],
  logs: [
    { at: '2026-12-22 10:20', act: '已发起', who: '我方', acct: '', detail: '金额 100 元' },
    { at: '2026-12-22 10:25', act: '我方已受理', who: '我方', acct: '', detail: '盖章件 2 份' },
  ],
  paidAmount: 0,
  unpaidAmount: 100,
  payments: [{ date: '2026-12-22', amount: 100, note: '', who: '我方', at: '2026-12-22 10:30' }],
}

// ── G1 mock 轨: 种子内部态行 (步骤/留痕/付款备注/成本科目/内部人名账号齐全) ──
const MOCK_APPLY_ROW = {
  id: 'SA-2612-G002', at: '2026-12-21 10:00', pm: '发起人甲', sup: SID, supplierName: '测试供应商',
  proj: 'PRJ-D101', month: '2026-12', payMonth: '2027-01', payer: '镇江嘉创', way: '月末全付',
  state: '待供应商确认', ver: 1, note: '', batch: 'BT-202612-001',
  supplierConfirmed: false,
  steps: [
    { node: 'PM 提交', ok: true, who: '沈枭雄', acct: 'shen', role: '项目经理', at: '2026-12-21 09:00', note: '已提交' },
    { node: '商务审批', ok: true, who: '白慧娟', acct: 'bai', role: '商务', at: '2026-12-21 09:20', note: '待商务审批' },
    { node: '供应商确认', ok: true, who: '张云', acct: 'zhangyun', role: '供应商', at: '2026-12-21 10:00', note: '' },
    { node: '财务审批', ok: true, who: '周敏', acct: 'zhoumin', role: '财务', at: '2026-12-21 10:10', note: '财务确认；成本计入「生产成本 / 外协采购」' },
  ],
  attachments: [],
  lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 100, price: 0.9, amount: 90, coef: 100, bonus: 0, note: '' }],
}
const MOCK_BILL_ROW = {
  id: 'SB-2612-G002', sup: SID, supplierName: '测试供应商', payer: '镇江嘉创',
  month: '2026-12', payMonth: '2027-01', amount: 100, bonus: 0, state: '待财务审批',
  mid: 50, end: 50, bank: '工商银行', acct: '62220', applies: [], released: [],
  genAt: '2026-12-22 10:20', genBy: '周敏', batchNote: '月中月末各半',
  payNote: '内部打款备注-仅内部可见',
  payNoteLogs: [{ at: '2026-12-22 10:30', who: '周敏', from: '—', to: '内部打款备注-仅内部可见' }],
  costAt: '2026-12-22', costNode: 'E2-4', agreementNo: 'HT-2026-001',
  periods: ['2026-12'], supplement: false, ver: 1,
  rejectNote: '附件模糊，待财务确认；请补发票',
  rounds: [{ ver: 1, at: '2026-12-22 10:25', by: '周敏', result: '已驳回', note: '附件模糊', stampFiles: [], invFiles: [] }],
  stampFiles: [], invFiles: [],
  logs: [
    { at: '2026-12-22 10:21', act: '财务审批通过', who: '周敏', acct: 'zhoumin', detail: '财务审批 已通过；成本计入「生产成本 / 外协采购」；盖章件 2 份' },
    { at: '2026-12-22 10:22', act: '财务确认', who: '周敏', acct: 'zhoumin', detail: '材料齐全，待财务确认；盖章件 1 份' },
  ],
  flowMatched: 12345, genAcct: 'zhoumin', paidAmount: 50, unpaidAmount: 50,
  payments: [{ date: '2026-12-22', amount: 50, note: '财务内部备注-仅内部可见', who: '周敏', at: '2026-12-22 10:40' }],
}

const asApply = (x: Record<string, unknown>): SettleApply => x as unknown as SettleApply
const asBill = (x: Record<string, unknown>): SettleBill => x as unknown as SettleBill

interface Mounted { app: App, el: HTMLDivElement }

async function mountApp(comp: unknown, props: Record<string, unknown> = {}, path = '/'): Promise<Mounted> {
  const app = createApp(comp as never, props)
  app.use(createPinia())
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{ path: '/:pathMatch(.*)*', component: { template: '<div/>' } }],
  })
  app.use(router)
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { app, el }
}
function teardown(m: Mounted): void {
  m.app.unmount()
  m.el.remove()
}

const flat = (el: HTMLElement): string => (el.textContent ?? '').replace(/\s+/g, ' ')
async function clickTab(el: HTMLElement, name: string): Promise<void> {
  const tab = [...el.querySelectorAll('button,[role="tab"]')].find((n) => (n.textContent ?? '').trim().startsWith(name))
  expect(tab, `找不到页签「${name}」`).toBeTruthy()
  ;(tab as HTMLElement).click()
  await flushPromises()
  await nextTick()
}

function rowWhere(el: HTMLElement, firstTh: string, col: number, text: string): HTMLTableRowElement {
  const table = [...el.querySelectorAll('table')]
    .find((t) => t.querySelectorAll('thead th')[0]?.textContent?.trim() === firstTh)
  expect(table, `找不到首列为「${firstTh}」的表`).toBeTruthy()
  const tr = [...table!.querySelectorAll<HTMLTableRowElement>('tbody tr')]
    .find((r) => (r.cells[col]?.textContent ?? '').includes(text))
  expect(tr, `「${firstTh}」表里找不到第 ${col} 列含「${text}」的行`).toBeTruthy()
  return tr!
}

describe('G1 两轨 DOM 守卫: 投影夹具与 mock 内部行均不泄内部信息', () => {
  it('门户结算页 (申请+结算单两页签): DOM 无内部词/内部人名账号', async () => {
    SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length,
      asApply(PROJECTED_APPLY_FIXTURE), asApply(MOCK_APPLY_ROW))
    SETTLE_BILLS.splice(0, SETTLE_BILLS.length,
      asBill(PROJECTED_BILL_FIXTURE), asBill(MOCK_BILL_ROW))
    const m = await mountApp(PortalSettle, {}, '/portal/settle')
    const applyText = flat(m.el)
    expect(applyText).toContain('共 2 条')
    expect(applyText).toContain('发起人甲')
    assertClean(m.el, '门户结算页/申请页签')
    await clickTab(m.el, '结算单')
    const billText = flat(m.el)
    expect(billText).toContain('待上传材料')
    expect(billText).toContain('已发起')
    assertClean(m.el, '门户结算页/结算单页签')
    teardown(m)
  })

  it('申请详情两轨: 投影行与 mock 内部行只显单节点「供应商确认」', async () => {
    for (const [track, row] of [['投影', PROJECTED_APPLY_FIXTURE], ['mock', MOCK_APPLY_ROW]] as const) {
      const m = await mountApp(SettleDetailModal, { apply: asApply(row), portal: true })
      const text = flat(m.el)
      expect(text, track).toContain('供应商确认')
      expect(text, track).toContain(settlePortal.applyPortalStatus(asApply(row)))
      assertClean(m.el, `申请详情/${track}`)
      teardown(m)
    }
  })

  it('结算单详情两轨: 投影行与 mock 内部行无数值字段与成本科目泄漏', async () => {
    for (const [track, row] of [['投影', PROJECTED_BILL_FIXTURE], ['mock', MOCK_BILL_ROW]] as const) {
      const m = await mountApp(SettleBillDetailModal, { bill: asBill(row), portal: true })
      const text = flat(m.el)
      expect(text, track).toContain('结算进度')
      expect(text, track).toContain(settlePortal.billPortalStatus(String(row.state)))
      assertClean(m.el, `结算单详情/${track}`)
      if (track === 'mock') {
        expect(text).not.toContain('内部打款备注-仅内部可见')
        expect(text).not.toContain('财务内部备注-仅内部可见')
        expect(text).not.toContain('财务审批通过')
      }
      teardown(m)
    }
  })

  it('我的资料页 (门户 profile): 投影行与 mock 内部行均无内部词/人名账号', async () => {
    saveSession({ user: 's001', name: '张云', sid: 'S001' })
    const s = SUPPLIERS.find((x) => x.id === 'S001')!
    const base = [...s.changeReqs]
    profileRestore = () => { s.changeReqs.splice(0, s.changeReqs.length, ...base) }
    const reqs: ChangeReq[] = [
      {
        id: 'SRG-MOCK', at: '2026-12-22 10:00:00', by: '张云', state: '待商务确认', fields: [],
        reviewedBy: '林川', reviewedByAcct: 'linchuan', reviewedAt: '2026-12-22 11:00:00',
      },
      {
        id: 'SRG-PROJ', at: '2026-12-21 10:00:00', by: '张云', state: '已生效', fields: [],
        reviewedBy: '我方', reviewedByAcct: '', reviewedAt: '2026-12-21 11:00:00',
      },
    ]
    s.changeReqs.push(...reqs)
    const m = await mountApp(PortalProfile, {}, '/portal/profile')
    for (const tab of ['概览', '材料有效期', '信息变更', '承接与结算', '变更日志']) {
      await clickTab(m.el, tab)
      assertClean(m.el, `我的资料页/${tab}`)
      if (tab === '信息变更') {
        expect(flat(m.el)).toContain('待我方确认')
        expect(flat(m.el)).toContain('SRG-MOCK')
        expect(flat(m.el)).toContain('SRG-PROJ')
      }
    }
    await clickTab(m.el, '信息变更')
    const tr = rowWhere(m.el, '单号', 0, 'SRG-MOCK')
    const open = tr.querySelector<HTMLButtonElement>('td:last-child button')
    expect(open, '变更行详情入口钮缺').toBeTruthy()
    open!.dispatchEvent(new Event('click', { bubbles: true }))
    await flushPromises()
    await nextTick()
    const drawer = m.el.querySelector('.fixed.inset-0')
    expect(drawer, '变更详情抽屉未打开').toBeTruthy()
    expect(flat(drawer as HTMLElement)).toContain('待我方确认')
    assertClean(m.el, '我的资料页/变更详情抽屉')
    teardown(m)
  })
})

describe('G2 回包夹具形状: 供应商投影白名单字段与词, 无敏感键/内部词', () => {
  const INTERNAL_WORDS = [
    '草稿', '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商上传确认', '待供应商确认',
    'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回',
    '成本计入', '生产成本', '外协采购',
  ]

  it('apply 投影回包: 白名单字段/供应商五态/单节点/空附件/空 batch, 无内部词与人名账号', () => {
    const keys = Object.keys(PROJECTED_APPLY_FIXTURE)
    for (const k of [
      'id', 'at', 'pm', 'sup', 'supplierName', 'proj', 'month', 'payMonth', 'payer', 'way',
      'state', 'ver', 'note', 'steps', 'lines', 'batch', 'attachments', 'supplierConfirmed',
    ]) expect(keys, `缺白名单键 ${k}`).toContain(k)
    expect(settlePortal.PORTAL_APPLY_STATES).toContain(PROJECTED_APPLY_FIXTURE.state)
    expect(PROJECTED_APPLY_FIXTURE.pm).toBe('发起人甲')
    expect(PROJECTED_APPLY_FIXTURE.batch).toBe('')
    expect(PROJECTED_APPLY_FIXTURE.attachments).toEqual([])
    expect(PROJECTED_APPLY_FIXTURE.supplierConfirmed).toBe(true)
    expect(PROJECTED_APPLY_FIXTURE.lines.length).toBeGreaterThan(0)
    expect(PROJECTED_APPLY_FIXTURE.steps.map((x) => x.node)).toEqual(['供应商确认'])
    for (const st of PROJECTED_APPLY_FIXTURE.steps) expect(st.acct).toBe('')
    const json = JSON.stringify(PROJECTED_APPLY_FIXTURE)
    for (const w of INTERNAL_WORDS) expect(json.includes(w), `命中内部词「${w}」`).toBe(false)
    for (const p of INTERNAL_PEOPLE) expect(json.includes(p), `命中内部人名账号「${p}」`).toBe(false)
  })

  it('bill 投影回包: 白名单字段/供应商九态/留痕我方/清空敏感键, 无内部词与人名账号', () => {
    const keys = Object.keys(PROJECTED_BILL_FIXTURE)
    for (const k of [
      'id', 'sup', 'supplierName', 'payer', 'month', 'payMonth', 'amount', 'bonus', 'state',
      'mid', 'end', 'bank', 'acct', 'applies', 'released', 'genAt', 'genBy', 'batchNote',
      'agreementNo', 'periods', 'supplement', 'ver', 'rejectNote', 'rounds', 'stampFiles',
      'invFiles', 'logs', 'paidAmount', 'unpaidAmount', 'payments',
    ]) expect(keys, `缺白名单键 ${k}`).toContain(k)
    for (const k of SENSITIVE_BILL_KEYS) expect(k in PROJECTED_BILL_FIXTURE, `敏感键 ${k} 不得在回包夹具`).toBe(false)
    expect(settlePortal.PORTAL_BILL_STATES).toContain(PROJECTED_BILL_FIXTURE.state)
    expect(PROJECTED_BILL_FIXTURE.applies).toEqual(['SA-2612-G001'])
    expect(PROJECTED_BILL_FIXTURE.amount).toBe(100)
    expect(PROJECTED_BILL_FIXTURE.payments[0]).toMatchObject({ who: '我方', note: '' })
    for (const l of PROJECTED_BILL_FIXTURE.logs) {
      expect(l.acct).toBe('')
      expect(l.who).toBe('我方')
      expect(settlePortal.billPortalStatus(PROJECTED_BILL_FIXTURE.state)).toBe('待上传材料')
    }
    const json = JSON.stringify(PROJECTED_BILL_FIXTURE)
    for (const w of INTERNAL_WORDS) expect(json.includes(w), `命中内部词「${w}」`).toBe(false)
    for (const p of INTERNAL_PEOPLE) expect(json.includes(p), `命中内部人名账号「${p}」`).toBe(false)
  })
})

describe('G3 手册与词面单源: guide.html/门户视图无内部链词; settlePortal 导出齐全且输出钉住', () => {
  const MANUAL_FORBIDDEN = [
    '草稿', '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商上传确认', '待供应商确认',
    'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '待商务确认', '商务确认',
    '当前节点', '全链审批', '上一节点', '全链路重走',
  ]
  const PORTAL_SCAN_FILES = [
    'portal/guide.html',
    'portal/src/views/settle/index.vue',
    'portal/src/views/settle/BillGenModal.vue',
    'portal/src/views/home/index.vue',
    'portal/src/views/messages/index.vue',
    'portal/src/views/profile/index.vue',
  ]
  const SINGLE_SOURCE_CONSUMERS = [
    'portal/src/views/settle/index.vue',
    'portal/src/views/home/index.vue',
    'src/components/SettleDetailModal.vue',
    'src/components/SettleApplyBlock.vue',
    'src/components/SettleBillDetailModal.vue',
    'src/components/SupplierSettleTab.vue',
  ]

  it('guide.html 与门户视图源码无内部状态词/内部节点词/内部链词', () => {
    for (const p of PORTAL_SCAN_FILES) {
      const src = readWeb(p)
      for (const w of MANUAL_FORBIDDEN) {
        expect(src.includes(w), `${p} 不得出现「${w}」`).toBe(false)
      }
    }
    const guide = readWeb('portal/guide.html')
    expect(guide).toContain('待我方确认')
    expect(guide).toContain('我方确认')
    for (const w of ['待确认', '已确认', '已结算', '待上传材料', '材料已提交', '支付成功', '支付失败']) {
      expect(guide, `guide.html 应使用供应商词面「${w}」`).toContain(w)
    }
  })

  it('词面单源: 门户视图与共享组件统一从 @/biz/settlePortal 取词面', () => {
    for (const p of SINGLE_SOURCE_CONSUMERS) {
      expect(readWeb(p), `${p} 应引 @/biz/settlePortal`).toContain("@/biz/settlePortal")
    }
    const contract = [
      'PORTAL_APPLY_STATES', 'PORTAL_BILL_STATES',
      'applyPortalStatus', 'applyPortalTone', 'applyPortalConfirm', 'applyPortalFlow', 'applyPortalBillLine',
      'billPortalStatus', 'billPortalTone', 'billPortalHint', 'billPortalSteps', 'portalBillLog',
    ]
    const mod = settlePortal as unknown as Record<string, unknown>
    for (const name of contract) expect(name in mod, `settlePortal 缺导出 ${name}`).toBe(true)
    for (const name of contract.slice(2)) expect(typeof mod[name], `${name} 应为函数`).toBe('function')
    expect([...settlePortal.PORTAL_APPLY_STATES]).toEqual(['未开始', '待确认', '已确认', '已结算', '已回退'])
    expect([...settlePortal.PORTAL_BILL_STATES]).toEqual([
      '已发起', '待上传材料', '材料已提交', '待付款', '支付中', '支付成功', '支付失败', '待重新上传', '已退回',
    ])
  })

  it('映射函数输出钉住: 内部七/九态与内部动作喂入后全部落到供应商词面', () => {
    expect(settlePortal.applyPortalStatus({ state: '待商务审批', supplierConfirmed: false })).toBe('未开始')
    expect(settlePortal.applyPortalStatus({ state: '待供应商确认', supplierConfirmed: false })).toBe('待确认')
    expect(settlePortal.applyPortalStatus({ state: '待供应商确认', supplierConfirmed: true })).toBe('已确认')
    expect(settlePortal.applyPortalStatus({ state: '待财务审批', supplierConfirmed: false })).toBe('已确认')
    expect(settlePortal.applyPortalTone('已确认')).toBe('up')
    expect(settlePortal.applyPortalTone('待确认')).toBe('warn')

    const flow = settlePortal.applyPortalFlow({
      state: '待商务审批', supplierConfirmed: false, note: '',
      steps: [
        { node: '商务审批', ok: true, who: '白慧娟', acct: 'bai', role: '商务', at: 't0', note: '' },
        { node: '供应商确认', ok: true, who: '张云', acct: 'zhangyun', role: '供应商', at: 't1', note: '' },
      ],
    } as Pick<SettleApply, 'state' | 'supplierConfirmed' | 'steps' | 'note'>)
    expect(flow).toHaveLength(1)
    expect(flow[0]).toMatchObject({ n: '供应商确认', act: '未开始', st: 'wait', who: '张云', at: 't1' })

    expect(settlePortal.applyPortalBillLine({ id: 'SA-X' }, [])).toBe('待你发起结算单')
    expect(settlePortal.billPortalStatus('待财务审批')).toBe('已发起')
    expect(settlePortal.billPortalStatus('待供应商上传确认')).toBe('待上传材料')
    expect(settlePortal.billPortalStatus('已驳回')).toBe('待重新上传')
    expect(settlePortal.billPortalTone('支付成功')).toBe('up')
    expect(settlePortal.billPortalHint({ state: '已驳回', rejectNote: '附件模糊' })).toBe('我方已驳回：附件模糊')
    const steps = settlePortal.billPortalSteps('待上传材料')
    expect(steps.map((x) => x.n)).toEqual(['发起结算单', '上传盖章件与发票', '付款'])
    expect(steps.map((x) => x.st)).toEqual(['done', 'cur', 'wait'])

    const log = settlePortal.portalBillLog({
      at: '2026-12-22 10:00', act: '财务审批通过', who: '周敏',
      detail: '财务审批 已通过；成本计入「生产成本 / 外协采购」；盖章件 2 份',
    })
    expect(log).toMatchObject({ act: '我方已受理', who: '我方' })
    expect(log.detail).toContain('盖章件 2 份')

    // F4 全映射输出不得含内部态词/节点词/成本科目
    const F4_BANNED = [
      '待商务审批', '待总经办审批', '待财务审批', '待财务确认', '待供应商上传确认',
      'PM 提交', '商务审批', '总经办审批', '财务审批', '财务确认', '财务驳回', '成本计入',
    ]
    const applyInternal = ['草稿', '待商务审批', '待供应商确认', '待总经办审批', '待财务审批', '已结算', '已回退']
    const billInternal = ['待财务审批', '待供应商上传确认', '待财务确认', '待付款', '支付中', '支付成功', '支付失败', '已驳回', '已退回']
    const logInternal = ['生成结算单', '发起结算单申请', '上传材料并确认', '财务审批通过', '财务确认', '财务驳回', '财务审批退回', '撤回结算单']
    const outputs: string[] = [
      ...applyInternal.map((state) => settlePortal.applyPortalStatus({ state, supplierConfirmed: false })),
      ...applyInternal.map((state) => settlePortal.applyPortalStatus({ state, supplierConfirmed: true })),
      ...applyInternal.map((state) => settlePortal.applyPortalTone(state)),
      ...[false, true].flatMap((confirmed) => applyInternal.map((state) => JSON.stringify(
        settlePortal.applyPortalFlow({ state, supplierConfirmed: confirmed, steps: [], note: '' }),
      ))),
      ...billInternal.map((state) => settlePortal.billPortalStatus(state)),
      ...billInternal.map((state) => settlePortal.billPortalTone(state)),
      ...billInternal.map((state) => settlePortal.billPortalHint({ state, rejectNote: '财务审批；附件模糊' })),
      ...billInternal.map((state) => JSON.stringify(settlePortal.billPortalSteps(state))),
      ...logInternal.map((act) => JSON.stringify(settlePortal.portalBillLog({
        at: 't', act, who: '周敏', detail: '财务确认；成本计入生产成本；金额 100 元',
      }))),
    ]
    for (const out of outputs) {
      for (const w of F4_BANNED) expect(out.includes(w), `映射输出「${out}」命中内部词「${w}」`).toBe(false)
    }
  })
})
