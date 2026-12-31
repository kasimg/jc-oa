// @vitest-environment jsdom
// 客户结算明细抽屉·审批快捷入口 (客户对账改版 §3.1 W9–W12 / 交接表 A1–A7):
// A1/A2 摘要条唯一「审批结算申请」钮显隐 (批一致 && applyRowActs 非空) + 徽标常显;
// A3 通过: 叠开同款 SettleDetailModal (z-[70]) → 同款 ConfirmBox → 关层只回填 apply/supplier, 保留客户输入;
// A4 驳回 / 财务驳回: 同款意见必填 Drawer (z-[80]) 与原句校验; 成功后关层原位刷新;
// A5 撤回同款确认后 withdrawApply; 已回退「修改重提」打开 ProjSettleInitModal (z-[80]) 保存后原位刷新;
// A6 无动作不显钮 + 50/60/70/80 层叠可点不被盖; A7 zIndex 缺省 z-50 / 透传生效。
import { afterAll, afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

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
import SettleDetailModal from '@/components/SettleDetailModal.vue'
import ProjSettleInitModal from '@/components/ProjSettleInitModal.vue'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import { applyBatchKey } from '@/biz/settleBatch'
import { PROJECTS, type Project } from '@/data/projects'
import { PROJECTS_SEED } from '@/data/projects.seed'
import { SETTLE_APPLIES, type SettleApply } from '@/data/settles'
import type {
  SettleCustomerApply,
  SettleCustomerLine,
  SettleCustomerMonthsView,
  SettleCustomerSupplierLine,
  SettleCustomerView,
} from '@/data/settleCustomer'
import { useAuthStore } from '@/stores/auth'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)

const CUR = currentMonth()

const PROJECT = {
  id: 'PRJ-A', name: 'A项目', pm: '沈枭雄', state: '执行中', customer: 'C1', customerShort: '客户',
  started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
  parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'],
} as unknown as Project
const D101_SEED = PROJECTS_SEED.find((p) => p.id === 'PRJ-D101') as Project

const ADMIN = { user: 'admin', name: '管理员', role: '管理员', menus: ['*'], can: [] as string[] }
const PM_APPLY = { user: 'shen', name: '沈枭雄', role: '项目经理', can: ['settle.apply'] }
const NO_POINTS = { user: 'li', name: '李四', role: '项目经理', can: [] as string[] }

const KEY1 = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })

function line1(over: Partial<SettleCustomerLine> = {}): SettleCustomerLine {
  return {
    pricingKey: KEY1, customerStageId: '1', customerStageName: '数据采集+标注', stage: '标注',
    type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
    ar: 2, qty: 10, amount: 20, remark: '', ...over,
  }
}

function supLine(over: Partial<SettleCustomerSupplierLine> = {}): SettleCustomerSupplierLine {
  return {
    pricingKey: KEY1, customerStageId: '1', stage: '标注', sup: 'S001', supplierName: '成都云标数据服务有限公司',
    applyCode: 'SA-2612-001', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '',
    qty: 10, price: 1, amount: 7, ...over,
  }
}

function makeApply(over: Partial<SettleApply> = {}): SettleApply {
  return {
    id: 'SA-2612-001', at: '2026-12-10 10:00', pm: '沈枭雄', sup: 'S001',
    supplierName: '成都云标数据服务有限公司', proj: PROJECT.id, month: CUR, payMonth: CUR,
    payer: '镇江嘉创', way: '月末全付', state: '待商务审批', ver: 1, note: '', steps: [],
    lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 10, price: 1, amount: 10, coef: 100, bonus: 0, note: '' }],
    attachments: [],
    ...over,
  } as SettleApply
}

function applyOfRows(rows: SettleApply[], over: Partial<SettleCustomerApply> = {}): SettleCustomerApply {
  const state = rows.length && rows.every((r) => r.state === rows[0]?.state) ? (rows[0]?.state ?? '') : ''
  return {
    key: rows[0] ? applyBatchKey(rows[0]) : '',
    state,
    supplierCount: new Set(rows.map((r) => r.sup)).size,
    rows,
    ...over,
  }
}

function makeView(opts: {
  project?: Project
  apply?: SettleCustomerApply | null
  lines?: SettleCustomerLine[]
  supplierTotal?: number
  supplierLines?: SettleCustomerSupplierLine[]
} = {}): SettleCustomerView {
  const project = opts.project ?? PROJECT
  const apply = opts.apply === undefined ? applyOfRows([makeApply({ proj: project.id })]) : opts.apply
  const supplierLines = opts.supplierLines ?? (apply ? [supLine()] : [])
  return {
    project: project.id,
    projectName: project.name,
    month: CUR,
    exists: true,
    total: 20,
    lines: opts.lines ?? [line1()],
    apply,
    supplierTotal: opts.supplierTotal ?? (apply ? 7 : 0),
    supplierLines,
  }
}

function monthsOf(project: Project = PROJECT): SettleCustomerMonthsView {
  return {
    project: project.id,
    projectName: project.name,
    months: [{ month: CUR, exists: false, total: 0, updatedAt: '', applyState: null }],
  }
}

function okRows(rows: unknown): { code: string, message: string, data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

interface PostCall { url: string, body: Record<string, unknown> }
let postCalls: PostCall[] = []
let getView: () => SettleCustomerView = () => makeView()
let getMonths: () => SettleCustomerMonthsView = () => monthsOf()
let postResponder: (url: string, body: Record<string, unknown>) => unknown = () => null

function installHttp(): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/settleCustomerMonths')) return okRows(getMonths())
    if (u.startsWith('/settleCustomer?')) return okRows(getView())
    return okRows([])
  })
  postMock.mockImplementation(async (url: unknown, body: unknown) => {
    const u = String(url)
    const b = (body ?? {}) as Record<string, unknown>
    postCalls.push({ url: u, body: b })
    const data = postResponder(u, b)
    return { code: 'OK', message: 'ok', data: data ?? null }
  })
}

interface Host { el: HTMLDivElement, app: App, state: { open: boolean } }
const mounted: Array<{ el: HTMLDivElement, app: App }> = []
const hosts: Host[] = []

const SEED_BACKUP = SETTLE_APPLIES.map((a) => ({ ...a }))
afterAll(() => { SETTLE_APPLIES.splice(0, SETTLE_APPLIES.length, ...SEED_BACKUP) })

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  postCalls = []
  postResponder = () => null
  getView = () => makeView()
  getMonths = () => monthsOf()
  installHttp()
  clearToasts()
  localStorage.removeItem('oa-copy.session')
})

const seededProjects: Project[] = []
function ensureProject(project: Project): Project {
  const hit = PROJECTS.find((p) => p.id === project.id)
  if (hit) return hit
  const copy = structuredClone(project)
  PROJECTS.push(copy)
  seededProjects.push(copy)
  return copy
}

afterEach(() => {
  for (const p of seededProjects.splice(0)) {
    const i = PROJECTS.indexOf(p)
    if (i >= 0) PROJECTS.splice(i, 1)
  }
  for (const h of hosts.splice(0)) {
    h.app.unmount()
    h.el.remove()
  }
  for (const m of mounted.splice(0)) {
    m.app.unmount()
    m.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.removeItem('oa-copy.session')
  clearToasts()
})

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
  await flushPromises()
  await nextTick()
}

function mountParent(project: Project = PROJECT, account: Record<string, unknown> = ADMIN): Host {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().adopt(account as never)
  const state = reactive({ open: false })
  const app = createApp({
    render: () => h(SettleCustomerDrawer, {
      project,
      open: state.open,
      'onUpdate:open': (v: boolean) => { state.open = v },
    }),
  })
  app.use(pinia)
  app.mount(el)
  const host = { el, app, state }
  hosts.push(host)
  return host
}

function overlayAt(el: HTMLElement, z: string): HTMLElement | null {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].find((x) => x.classList.contains(z)) ?? null
}

function mustOverlay(el: HTMLElement, z: string): HTMLElement {
  const hit = overlayAt(el, z)
  if (!hit) {
    throw new Error(`找不到 ${z} 浮层; 现有: ${[...el.querySelectorAll<HTMLElement>('.fixed.inset-0')].map((x) => x.className).join(' | ')}`)
  }
  return hit
}

function parentRoot(el: HTMLElement): HTMLElement {
  const hit = overlayAt(el, 'z-[var(--z-modal)]')
  if (!hit) throw new Error('找不到月份列表抽屉 z-[var(--z-modal)]')
  return hit
}

function tableRows(root: HTMLElement): HTMLTableRowElement[] {
  return [...root.querySelectorAll<HTMLTableRowElement>('tbody tr')]
}

async function openDetail(host: Host): Promise<HTMLElement> {
  host.state.open = true
  await tick()
  const row = tableRows(parentRoot(host.el))[0]
  if (!row) throw new Error('月份列表里没有可点月份行')
  row.click()
  await tick()
  return mustOverlay(host.el, 'z-[60]')
}

function buttonsIn(scope: HTMLElement): HTMLButtonElement[] {
  return [...scope.querySelectorAll<HTMLButtonElement>('button')]
}

function buttonIn(scope: HTMLElement, text: string): HTMLButtonElement {
  const hit = buttonsIn(scope).find((b) => (b.textContent ?? '').trim() === text)
  if (!hit) {
    throw new Error(`找不到按钮「${text}」; 实有: ${buttonsIn(scope).map((b) => (b.textContent ?? '').trim()).filter(Boolean).join(' / ')}`)
  }
  return hit
}

async function clickIn(scope: HTMLElement, text: string): Promise<void> {
  buttonIn(scope, text).click()
  await tick()
}

function approvalButtons(detail: HTMLElement): HTMLButtonElement[] {
  return buttonsIn(detail).filter((b) => (b.textContent ?? '').trim() === '审批结算申请')
}

function inputByLabel(scope: HTMLElement, label: string): HTMLInputElement {
  const input = scope.querySelector<HTMLInputElement>(`input[aria-label="${label}"]`)
  if (!input) throw new Error(`找不到输入框「${label}」`)
  return input
}

async function setValue(el: HTMLInputElement | HTMLTextAreaElement, value: string): Promise<void> {
  el.value = value
  el.dispatchEvent(new Event('input'))
  await tick()
}

function approvalRoot(host: Host): HTMLElement {
  return mustOverlay(host.el, 'z-[70]')
}

function confirmRoot(host: Host): HTMLElement {
  return mustOverlay(host.el, 'z-[80]')
}

describe('A1/A2 按钮显隐与摘要条常显', () => {
  it('批内一致且有可做动作 → 唯一「审批结算申请」钮; 申请单号/状态/供应商家数常显, 无行级去审批', async () => {
    getView = () => makeView()
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    const btns = approvalButtons(detail)
    expect(btns).toHaveLength(1)
    expect(detail.textContent).toContain('申请单号 SA-2612-001')
    expect(detail.textContent).toContain('待商务审批')
    expect(detail.textContent).toContain('供应商 1 家')
    expect(detail.textContent).not.toContain('去审批')
  })

  it('批内状态不一致 → 不显审批钮, 摘要条仍显单号与供应商家数', async () => {
    const b1 = makeApply({ id: 'SA-2612-101', batch: 'BT-202612-001', state: '待商务审批' })
    const b2 = makeApply({
      id: 'SA-2612-102', batch: 'BT-202612-001', state: '待总经办审批', sup: 'S002',
      supplierName: '西安数联标注科技有限公司',
    })
    const apply = applyOfRows([b1, b2])
    expect(apply.state).toBe('')
    getView = () => makeView({ apply, supplierLines: [supLine(), supLine({ sup: 'S002', applyCode: 'SA-2612-102', amount: 5 })] })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(approvalButtons(detail)).toHaveLength(0)
    expect(detail.textContent).toContain('申请单号 BT-202612-001')
    expect(detail.textContent).toContain('供应商 2 家')
  })

  it('无动作: 已结算且无 settle.reject / 已回退且无 settle.apply → 不显钮, 状态徽标仍显示', async () => {
    const cases: Array<{ state: string, account: Record<string, unknown> }> = [
      { state: '已结算', account: PM_APPLY },
      { state: '已回退', account: NO_POINTS },
    ]
    for (const c of cases) {
      getView = () => makeView({ apply: applyOfRows([makeApply({ state: c.state })]) })
      const host = mountParent(PROJECT, c.account)
      const detail = await openDetail(host)
      expect(approvalButtons(detail)).toHaveLength(0)
      expect(detail.textContent).toContain(c.state)
      expect(detail.textContent).toContain('申请单号 SA-2612-001')
    }
  })

  it('apply=null → 不显钮, 摘要条显示「当月还没有结算申请」', async () => {
    getView = () => makeView({ apply: null })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(approvalButtons(detail)).toHaveLength(0)
    expect(detail.textContent).toContain('当月还没有结算申请')
  })
})

describe('A3 通过: 叠开审批宽弹窗, 非终态内联直过(可带意见), 财务终审留 ConfirmBox', () => {
  it('点「审批结算申请」叠开 SettleDetailModal z-[70]; 商务通过带内联意见直调 /settle/pass 且客户草稿保留', async () => {
    getView = () => makeView()
    let refreshed = false
    postResponder = (url) => {
      if (url !== '/settle/pass') return null
      const updated = makeApply({ state: '待供应商确认', steps: [{ node: '商务审批', ok: true, who: '管理员', role: '商务', at: '', note: '核对无误' }] })
      refreshed = true
      getView = () => makeView({
        apply: applyOfRows([updated]),
        supplierTotal: 15,
        supplierLines: [supLine({ amount: 15 })],
        lines: [line1({ ar: 9, qty: 10, amount: 90, remark: '服务端值不应覆盖客户输入' })],
      })
      return updated
    }

    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    await setValue(inputByLabel(detail, 'AR'), '3')
    await setValue(inputByLabel(detail, '备注'), '客户未保存备注')
    expect(detail.textContent).toContain('客户合计：30.00 元')

    await clickIn(detail, '审批结算申请')
    const modal = approvalRoot(host)
    expect(modal.textContent).toContain('SA-2612-001')
    expect(modal.textContent).toContain('展开完整轨迹')
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()

    const opinion = modal.querySelector<HTMLInputElement>('input[type="text"]')!
    await setValue(opinion, '核对无误')
    await clickIn(modal, '商务通过')

    expect(refreshed).toBe(true)
    expect(postCalls.some((c) => c.url === '/settle/pass' && c.body.id === 'SA-2612-001' && c.body.note === '核对无误')).toBe(true)
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()

    const after = mustOverlay(host.el, 'z-[60]')
    expect(after.textContent).toContain('待供应商确认')
    expect(after.textContent).not.toContain('待商务审批')
    expect(after.textContent).toContain('供应商合计：15.00 元')
    expect(inputByLabel(after, 'AR').value).toBe('3')
    expect(inputByLabel(after, '数量').value).toBe('10')
    expect(inputByLabel(after, '备注').value).toBe('客户未保存备注')
    expect(after.textContent).toContain('客户合计：30.00 元')
  })
})

describe('A4 驳回与财务驳回: 内联校验 + 已结算后驳回保留二次确认', () => {
  it('驳回: 意见为空在底栏内联拦住; 填写后直走 /settle/reject 并保留客户输入', async () => {
    getView = () => makeView()
    postResponder = (url) => {
      if (url !== '/settle/reject') return null
      const updated = makeApply({ state: '已回退', ver: 2, note: '数量与客户口径不一致' })
      getView = () => makeView({
        apply: applyOfRows([updated]),
        supplierTotal: 8,
        supplierLines: [supLine({ amount: 8 })],
        lines: [line1({ ar: 9, qty: 10, amount: 90, remark: '服务端值' })],
      })
      return updated
    }

    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    await setValue(inputByLabel(detail, 'AR'), '4')
    await setValue(inputByLabel(detail, '备注'), '驳回后保留')
    await clickIn(detail, '审批结算申请')
    const modal = approvalRoot(host)

    await clickIn(modal, '驳回')
    expect(modal.textContent).toContain('请填写驳回原因（必填）')
    expect(postCalls.some((c) => c.url === '/settle/reject')).toBe(false)

    const opinion = modal.querySelector<HTMLInputElement>('input[type="text"]')!
    await setValue(opinion, '数量与客户口径不一致')
    await clickIn(modal, '驳回')

    expect(postCalls.some((c) => c.url === '/settle/reject' && c.body.id === 'SA-2612-001' && c.body.note === '数量与客户口径不一致')).toBe(true)
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    const after = mustOverlay(host.el, 'z-[60]')
    expect(after.textContent).toContain('已回退')
    expect(after.textContent).toContain('供应商合计：8.00 元')
    expect(inputByLabel(after, 'AR').value).toBe('4')
    expect(inputByLabel(after, '备注').value).toBe('驳回后保留')
    expect(after.textContent).toContain('客户合计：40.00 元')
  })

  it('财务驳回: 已结算后输入原因点「财务驳回」仍弹 z-[80] 确认层, 提交后原位刷新', async () => {
    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '已结算' })]) })
    postResponder = (url) => {
      if (url !== '/settle/reject') return null
      const updated = makeApply({ state: '已回退', ver: 2, note: '金额需复核' })
      getView = () => makeView({ apply: applyOfRows([updated]), supplierTotal: 7, supplierLines: [supLine()] })
      return updated
    }

    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    await clickIn(detail, '审批结算申请')
    const modal = approvalRoot(host)
    const opinion = modal.querySelector<HTMLInputElement>('input[type="text"]')!
    await setValue(opinion, '金额需复核')
    await clickIn(modal, '财务驳回')
    const rejectBox = confirmRoot(host)
    expect(rejectBox.textContent).toContain('财务驳回（已结算后）')
    await clickIn(rejectBox, '驳回')

    expect(postCalls.some((c) => c.url === '/settle/reject' && c.body.note === '金额需复核')).toBe(true)
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(mustOverlay(host.el, 'z-[60]').textContent).toContain('已回退')
  })
})

describe('A5 撤回与修改重提', () => {
  it('发起人撤回: 同款确认框后 withdrawApply, 关层只回填 apply/supplier 并保留客户输入', async () => {
    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '待商务审批', pm: '沈枭雄' })]) })
    postResponder = (url) => {
      if (url !== '/settle/withdraw') return null
      const updated = makeApply({ state: '草稿', pm: '沈枭雄' })
      getView = () => makeView({
        apply: null,
        lines: [line1({ ar: 9, qty: 10, amount: 90, remark: '服务端值' })],
      })
      return updated
    }

    const host = mountParent(PROJECT, PM_APPLY)
    const detail = await openDetail(host)
    await setValue(inputByLabel(detail, '备注'), '撤回后仍在')
    await clickIn(detail, '审批结算申请')
    const modal = approvalRoot(host)
    expect(buttonsIn(modal).map((b) => (b.textContent ?? '').trim())).toContain('撤回')
    expect(buttonsIn(modal).map((b) => (b.textContent ?? '').trim())).not.toContain('商务通过')

    await clickIn(modal, '撤回')
    const confirm = confirmRoot(host)
    expect(confirm.textContent).toContain('撤回结算申请')
    await clickIn(confirm, '撤回')

    expect(postCalls.some((c) => c.url === '/settle/withdraw' && c.body.id === 'SA-2612-001')).toBe(true)
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    const after = mustOverlay(host.el, 'z-[60]')
    expect(after.textContent).toContain('当月还没有结算申请')
    expect(inputByLabel(after, '备注').value).toBe('撤回后仍在')
  })

  it('已回退修改重提: 打开 ProjSettleInitModal z-[80], 重新提交后原位刷新并保留客户输入', async () => {
    const project = ensureProject({ ...D101_SEED, bizOwners: ['林川'] })
    const returned = makeApply({
      id: 'SA-2612-001', proj: project.id, month: CUR, payMonth: CUR, pm: '沈枭雄', sup: 'S001',
      state: '已回退', ver: 2, note: '合格率未达标，请重核数量',
      lines: [{ type: '内容审核', unit: '条', stage: '标注', qty: 10, price: 0.9, amount: 9, coef: 100, bonus: 0, note: '' }],
    })
    getView = () => makeView({
      project,
      apply: applyOfRows([returned]),
      supplierTotal: 9,
      supplierLines: [supLine({ amount: 9 })],
    })
    getMonths = () => monthsOf(project)
    postResponder = (url) => {
      if (url !== '/settle/resubmit') return null
      const updated = makeApply({ ...returned, state: '待商务审批', ver: 3 })
      getView = () => makeView({
        project,
        apply: applyOfRows([updated]),
        supplierTotal: 9,
        supplierLines: [supLine({ amount: 9 })],
        lines: [line1({ ar: 9, qty: 10, amount: 90, remark: '服务端值' })],
      })
      return updated
    }

    const host = mountParent(project, PM_APPLY)
    const detail = await openDetail(host)
    await setValue(inputByLabel(detail, 'AR'), '3')
    await setValue(inputByLabel(detail, '备注'), '重提保留')
    await clickIn(detail, '审批结算申请')
    const modal = approvalRoot(host)
    await clickIn(modal, '修改重提')

    const initModal = confirmRoot(host)
    expect(initModal.textContent).toContain('修改并重新提交')
    expect(initModal.textContent).toContain('重新提交')
    await clickIn(initModal, '重新提交')

    expect(postCalls.some((c) => c.url === '/settle/resubmit' && c.body.id === 'SA-2612-001')).toBe(true)
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    const after = mustOverlay(host.el, 'z-[60]')
    expect(after.textContent).toContain('待商务审批')
    expect(inputByLabel(after, 'AR').value).toBe('3')
    expect(inputByLabel(after, '备注').value).toBe('重提保留')
    expect(after.textContent).toContain('客户合计：30.00 元')
  })
})

describe('A6 无动作与 50/60/70/80 层叠', () => {
  it('层叠顺序 50/60/70/80 同时在场且各层按钮可点不被盖 (财务终审保留 z-[80])', async () => {
    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '待财务审批' })]) })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()

    await clickIn(detail, '审批结算申请')
    expect(approvalRoot(host).classList.contains('z-[70]')).toBe(true)
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()

    await clickIn(approvalRoot(host), '财务通过')
    const confirm = confirmRoot(host)
    expect(confirm.classList.contains('z-[80]')).toBe(true)
    expect(confirm.classList.contains('z-[var(--z-modal)]')).toBe(false)
    await clickIn(confirm, '取消')
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(overlayAt(host.el, 'z-[70]')).toBeTruthy()

    const closeBtn = approvalRoot(host).querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!
    closeBtn.click()
    await tick()
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[60]')).toBeTruthy()
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()
  })
})

describe('A7 zIndex 缺省与透传', () => {
  it('SettleDetailModal 缺省 z-50, 传 zIndex=z-[70] 生效', async () => {
    const cases: Array<[string | undefined, string]> = [[undefined, 'z-50'], ['z-[70]', 'z-[70]']]
    for (const [z, want] of cases) {
      const el = document.createElement('div')
      document.body.appendChild(el)
      const pinia = createPinia()
      setActivePinia(pinia)
      useAuthStore().adopt(ADMIN as never)
      const props: Record<string, unknown> = { rows: [makeApply()] }
      if (z) props.zIndex = z
      const app = createApp({ render: () => h(SettleDetailModal as never, props) })
      app.use(pinia)
      app.mount(el)
      mounted.push({ el, app })
      await tick()
      const root = el.querySelector<HTMLElement>('.fixed.inset-0')
      expect(root?.classList.contains(want)).toBe(true)
      if (want !== 'z-50') expect(root?.classList.contains('z-50')).toBe(false)
    }
  })

  it('ProjSettleInitModal 缺省 z-[var(--z-modal)], 传 zIndex=z-[80] 生效', async () => {
    const cases: Array<[string | undefined, string]> = [[undefined, 'z-[var(--z-modal)]'], ['z-[80]', 'z-[80]']]
    for (const [z, want] of cases) {
      const el = document.createElement('div')
      document.body.appendChild(el)
      const props: Record<string, unknown> = { open: true, project: ensureProject(D101_SEED), supId: 'S001' }
      if (z) props.zIndex = z
      const app = createApp({ render: () => h(ProjSettleInitModal as never, props) })
      app.mount(el)
      mounted.push({ el, app })
      await tick()
      const root = el.querySelector<HTMLElement>('.fixed.inset-0')
      expect(root?.classList.contains(want)).toBe(true)
      if (want !== 'z-[var(--z-modal)]') expect(root?.classList.contains('z-[var(--z-modal)]')).toBe(false)
    }
  })
})

describe('A1 边界·越权: 无权限点 / 非发起人不显钮', () => {
  it('待商务审批: 无任何权限点 → 不显钮; 仅持 settle.apply 但非发起人 → 不显钮 (无通过点/无驳回点/不是我发起的)', async () => {
    const other = { user: 'wang', name: '王五', role: '项目经理', can: ['settle.apply'] }
    for (const account of [NO_POINTS, other]) {
      getView = () => makeView({ apply: applyOfRows([makeApply({ state: '待商务审批', pm: '沈枭雄' })]) })
      const host = mountParent(PROJECT, account)
      const detail = await openDetail(host)
      expect(approvalButtons(detail)).toHaveLength(0)
      expect(overlayAt(host.el, 'z-[70]')).toBeNull()
      expect(detail.textContent).toContain('待商务审批')
      expect(detail.textContent).toContain('申请单号 SA-2612-001')
    }
  })

  it('已结算持 settle.reject → 显钮; 已回退持 settle.apply → 显钮 (正向对照)', async () => {
    const rejectOnly = { user: 'fin', name: '财务甲', role: '财务', can: ['settle.reject'] }
    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '已结算' })]) })
    const h1 = mountParent(PROJECT, rejectOnly)
    expect(approvalButtons(await openDetail(h1))).toHaveLength(1)

    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '已回退', pm: '沈枭雄' })]) })
    const h2 = mountParent(PROJECT, PM_APPLY)
    expect(approvalButtons(await openDetail(h2))).toHaveLength(1)
  })
})

describe('A6 边界·无动作时层叠不越级', () => {
  it('批内不一致(无动作) → 无「审批结算申请」钮, 也点不出 z-[70] 叠层', async () => {
    const b1 = makeApply({ id: 'SA-2612-101', batch: 'BT-202612-001', state: '待商务审批' })
    const b2 = makeApply({
      id: 'SA-2612-102', batch: 'BT-202612-001', state: '待供应商确认', sup: 'S002',
      supplierName: '西安数联标注科技有限公司',
    })
    getView = () => makeView({ apply: applyOfRows([b1, b2]) })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(approvalButtons(detail)).toHaveLength(0)
    expect(overlayAt(host.el, 'z-[70]')).toBeNull()
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    // 明细抽屉仍可点可关, 层叠不越级
    await clickIn(detail, '返回月份列表')
    expect(overlayAt(host.el, 'z-[60]')).toBeNull()
    expect(overlayAt(host.el, 'z-[var(--z-modal)]')).toBeTruthy()
  })
})

describe('A3 边界·审批写失败不关层', () => {
  it('财务终审通过接口报错 → 保持 z-[70]/z-[80] 原位显错, 客户未保存输入不丢', async () => {
    getView = () => makeView({ apply: applyOfRows([makeApply({ state: '待财务审批' })]) })
    postMock.mockImplementation(async (url: unknown, body: unknown) => {
      const u = String(url)
      postCalls.push({ url: u, body: (body ?? {}) as Record<string, unknown> })
      if (u === '/settle/pass') throw new Error('服务端繁忙')
      return { code: 'OK', message: 'ok', data: null }
    })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    await setValue(inputByLabel(detail, 'AR'), '5')
    await setValue(inputByLabel(detail, '备注'), '失败后仍在')
    await clickIn(detail, '审批结算申请')
    await clickIn(approvalRoot(host), '财务通过')
    await clickIn(confirmRoot(host), '通过')

    expect(postCalls.some((c) => c.url === '/settle/pass')).toBe(true)
    expect(overlayAt(host.el, 'z-[70]')).toBeTruthy()
    const confirm = confirmRoot(host)
    expect(confirm.textContent).toContain('服务端繁忙')

    await clickIn(confirm, '取消')
    expect(overlayAt(host.el, 'z-[80]')).toBeNull()
    expect(overlayAt(host.el, 'z-[70]')).toBeTruthy()
    approvalRoot(host).querySelector<HTMLButtonElement>('button[aria-label="关闭"]')!.click()
    await tick()
    const after = mustOverlay(host.el, 'z-[60]')
    expect(inputByLabel(after, 'AR').value).toBe('5')
    expect(inputByLabel(after, '备注').value).toBe('失败后仍在')
    expect(after.textContent).toContain('客户合计：50.00 元')
  })
})

describe('W4/W6 审批后刷新月份列表', () => {
  const monthsCalls = (): number =>
    getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length

  it('W4 审批动作成功 → 通知父层重拉月份列表', async () => {
    getView = () => makeView()
    postResponder = (url) => {
      if (url !== '/settle/pass') return null
      const updated = makeApply({ state: '待供应商确认' })
      getView = () => makeView({ apply: applyOfRows([updated]), supplierTotal: 7, supplierLines: [supLine()] })
      return updated
    }
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(monthsCalls()).toBe(1)
    await clickIn(detail, '审批结算申请')
    await clickIn(approvalRoot(host), '商务通过')
    expect(monthsCalls()).toBe(2)
  })

  it('W6 审批接口报错 → 不重拉月份列表', async () => {
    getView = () => makeView()
    postMock.mockImplementation(async (url: unknown, body: unknown) => {
      const u = String(url)
      postCalls.push({ url: u, body: (body ?? {}) as Record<string, unknown> })
      if (u === '/settle/pass') throw new Error('服务端繁忙')
      return { code: 'OK', message: 'ok', data: null }
    })
    const host = mountParent(PROJECT, ADMIN)
    const detail = await openDetail(host)
    expect(monthsCalls()).toBe(1)
    await clickIn(detail, '审批结算申请')
    await clickIn(approvalRoot(host), '商务通过')
    expect(monthsCalls()).toBe(1)
  })
})
