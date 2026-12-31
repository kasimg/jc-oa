// @vitest-environment jsdom
// 主数据列表行级删除 (计划档 2026-12-21 §3.1 #1–#11): 三张列表操作列垃圾桶行钮 ——
// 权限显隐 / 前置状态与审核中置灰+悬停文案 / 审核中徽标 / 开弹窗 / 提交打对应 delete-apply 并重拉 /
// 项目行钮不冒泡 / 供应商「重发口令」与项目「客户结算」保留。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn(),
  post: vi.fn(),
  patch: vi.fn(),
  upload: vi.fn(),
  fetchBlob: vi.fn(),
  http: vi.fn(),
  setUnauthorizedHandler: vi.fn(),
  ApiError: class ApiError extends Error {},
}))

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import CustomersPage from '@/views/customers/index.vue'
import SuppliersPage from '@/views/suppliers/index.vue'
import ProjectsPage from '@/views/projects/index.vue'
import { get, post } from '@/api/http'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'
import { BOOT_ERRORS } from '@/data/helpers'
import { PROJ_TABS, PROJ_TAB_ROWS } from '@/data/projectTabs'
import { ensureCustomersBoot, resetCustomersBoot } from '@/data/customers'
import { ensureSuppliersBoot } from '@/data/suppliers'
import { resetSuppliersBoot } from '@/data/supStore'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const SESSION_KEY = 'oa-copy.session'
const DEL_LABEL = '申请删除'

/** 后端行包台账 (按 URL 分发; 提交后改它 = 后端已落 deletePending 的重读结果) */
let server: Record<string, Record<string, unknown>[]> = {}

function serve(map: Record<string, Record<string, unknown>[]>): void {
  server = map
}

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '商务专员', can }))
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

/** 客户行 (GET /customers 契约形状) */
function custRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return { id, code: `K-${id}`, name, short: '', industry: '数据标注', status: '启用', ...extra }
}

/** 供应商行 (GET /suppliers 契约形状; createdAt 有值 = 建过号) */
function supRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, type: '企业', cat: '数据标注', people: 12, status: '启用', createdAt: '2026-01-01',
    taxRate: '6%', contacts: [], tags: [], changeReqs: [], ...extra,
  }
}

/** 项目行 (GET /projectTabs?tab= 契约形状) */
function projRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, pm: '白慧娟', state: '执行中', customer: 'C101', customerShort: '甲客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    parties: [], pricing: [], stages: [], tags: [], logs: [], bizOwners: ['白慧娟'], ...extra,
  }
}

async function mount(page: unknown, path: string, routes: { path: string, name: string, component: unknown }[]): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path, name: `${path}-list`, component: page as never },
      ...routes.map((r) => ({ ...r, component: { template: '<div />' } })),
    ],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(page as never)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

/** 客户列表挂载 (ADR 0027 分签拉数: 授予 customer.tab.all 并桩 /customerTabs?tab=all) */
async function mountCustomers(rows: Record<string, unknown>[], can: string[]): Promise<Host> {
  login([...can, 'customer.tab.all'])
  serve({ '/customers': rows, '/customerTabs?tab=all': rows })
  resetCustomersBoot()
  await ensureCustomersBoot()
  return mount(CustomersPage, '/customers', [{ path: '/customer/:id', name: 'customer-detail', component: null }])
}

/** 供应商列表挂载 (页面 setup 时抄一份 SUPPLIERS 进 list, 先换水再挂) */
async function mountSuppliers(rows: Record<string, unknown>[], can: string[]): Promise<Host> {
  login(can)
  serve({ '/suppliers': rows })
  resetSuppliersBoot()
  await ensureSuppliersBoot()
  return mount(SuppliersPage, '/suppliers', [{ path: '/supplier/:id', name: 'supplier-detail', component: null }])
}

/** 项目列表挂载 (挂载即拉默认签) */
async function mountProjects(rows: Record<string, unknown>[], can: string[]): Promise<Host> {
  login(can)
  serve({ '/projectTabs?tab=pm': rows })
  return mount(ProjectsPage, '/projects', [{ path: '/project/:id', name: 'project-detail', component: null }])
}

function rowOf(host: Host, text: string): HTMLTableRowElement {
  const tr = [...host.el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到行「${text}」`)
  return tr
}

/** 行内垃圾桶钮 (aria-label = 动作词面; OaTable 行钮与项目自绘钮同形) */
function delBtnOf(row: Element): HTMLButtonElement | null {
  return row.querySelector<HTMLButtonElement>(`button[aria-label="${DEL_LABEL}"]`)
}

/** 超过默认 2 钮上限时，打开行内「更多」菜单查找溢出菜单项 */
async function openMoreDel(row: Element): Promise<HTMLButtonElement | null> {
  const moreBtn = row.querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')
  if (!moreBtn) return null
  moreBtn.click()
  await tick()
  return [...row.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
    .find((b) => b.textContent?.trim() === DEL_LABEL) ?? null
}

/** 悬停文案 (v-oa-tip 指令 80ms 出浮层) */
function tipOf(el: HTMLElement): string {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
  el.dispatchEvent(new MouseEvent('mouseenter'))
  vi.advanceTimersByTime(OA_TIP_DELAY + 1)
  const text = document.querySelector('.oa-tip')?.textContent ?? ''
  el.dispatchEvent(new MouseEvent('mouseleave'))
  vi.useRealTimers()
  return text
}

const modalOpen = (host: Host): boolean => [...host.el.querySelectorAll('button')]
  .some((b) => b.textContent?.trim() === '提交申请')

const getsOf = (url: string): number => getMock.mock.calls.filter((c) => String(c[0]) === url).length

/** 弹窗内填原因并提交 (走 submitWithToast → 域提交函数) */
async function submitModal(host: Host, reason: string): Promise<void> {
  const ta = host.el.querySelector<HTMLTextAreaElement>('textarea')
  if (!ta) throw new Error('删除弹窗未打开')
  ta.value = reason
  ta.dispatchEvent(new Event('input', { bubbles: true }))
  await tick()
  const btn = [...host.el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.trim() === '提交申请')
  if (!btn) throw new Error('找不到「提交申请」钮')
  btn.click()
  await tick()
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockImplementation(async (url: unknown) => ({
    code: 'OK', message: 'ok', data: { rows: server[String(url)] ?? [] },
  }))
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: {} })
  server = {}
  for (const t of PROJ_TABS) {
    PROJ_TAB_ROWS[t.key].splice(0)
    delete BOOT_ERRORS[`projects:${t.key}`]
  }
  delete BOOT_ERRORS.projects
  delete BOOT_ERRORS.customers
  delete BOOT_ERRORS.suppliers
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

// ──── 客户列表 (#1 #2 #3 #10 #11) ────
describe('客户列表行级删除', () => {
  it('#1 持 customer.delete + 行状态启用: 出红色垃圾桶钮, 置灰且悬停「客户须先停用才能申请删除」', async () => {
    const host = await mountCustomers([custRow('C1', '甲客户', { status: '启用' })], ['customer.delete'])
    const btn = delBtnOf(rowOf(host, '甲客户'))
    expect(btn).not.toBeNull()
    expect(btn!.className).toContain('danger')
    expect(btn!.disabled).toBe(true)
    expect(tipOf(btn!)).toBe('客户须先停用才能申请删除')
  })

  it('#2 行状态停用: 钮可点, 显示「申请删除」文案且无重复悬停提示, 点开弹窗, 提交打 customer delete-apply 成功后重拉客户列表', async () => {
    const host = await mountCustomers([custRow('C1', '甲客户', { status: '停用' })], ['customer.delete'])
    const btn = delBtnOf(rowOf(host, '甲客户'))!
    expect(btn.disabled).toBe(false)
    expect(btn.textContent?.trim()).toBe('申请删除')
    expect(tipOf(btn)).toBe('')

    btn.click()
    await tick()
    expect(host.el.textContent).toContain('申请删除客户')
    expect(modalOpen(host)).toBe(true)

    const before = getsOf('/customerTabs?tab=all')
    await submitModal(host, '客户合并')
    expect(postMock).toHaveBeenCalledWith('/customer/delete-apply', { id: 'C1', reason: '客户合并' })
    expect(getsOf('/customerTabs?tab=all')).toBeGreaterThan(before)
  })

  it('#3 行 deletePending: 状态列旁出「删除审核中」徽标 + 钮保留但置灰 + 悬停「删除审核中」+ 点击不弹窗 (#11)', async () => {
    const host = await mountCustomers([custRow('C1', '甲客户', { status: '停用', deletePending: true })], ['customer.delete'])
    const row = rowOf(host, '甲客户')
    expect(row.textContent).toContain('删除审核中')
    expect(row.querySelector('.badge.warn.plain')?.textContent).toBe('删除审核中')

    const btn = delBtnOf(row)!
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('删除审核中')
    btn.click()
    await tick()
    expect(modalOpen(host)).toBe(false)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('#10 无 customer.delete: 行内不出现垃圾桶钮', async () => {
    const host = await mountCustomers([custRow('C1', '甲客户', { status: '停用' })], [])
    expect(delBtnOf(rowOf(host, '甲客户'))).toBeNull()
  })
})

// ──── 供应商列表 (#4 #5 #6 #10 #11) ────
describe('供应商列表行级删除', () => {
  it('#4 持 supplier.delete + 行状态启用: 默认2钮下「申请删除」进更多菜单且置灰悬停「供应商须先停用才能申请删除」, 「重发口令」钮照旧', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '启用' })], ['supplier.delete', 'supplier.edit'])
    const row = rowOf(host, '甲供应商')
    const btn = (await openMoreDel(row))!
    expect(btn).not.toBeNull()
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('供应商须先停用才能申请删除')
    // 重发口令显示判据与行为不变 (建过号 + supplier.edit)
    const resend = row.querySelector<HTMLButtonElement>('button[aria-label="重发口令"]')
    expect(resend).not.toBeNull()
    resend!.click()
    await tick()
    expect(host.el.textContent).toContain('重发')
  })

  it('#5 行状态停用: 更多菜单中「申请删除」可点且无重复悬停提示, 提交打 supplier delete-apply 并重拉供应商列表 + 重抄本页 list', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '停用' })], ['supplier.delete', 'supplier.edit'])
    const btn = (await openMoreDel(rowOf(host, '甲供应商')))!
    expect(btn).not.toBeNull()
    expect(btn.disabled).toBe(false)
    expect(tipOf(btn)).toBe('')

    btn.click()
    await tick()
    expect(host.el.textContent).toContain('申请删除供应商')

    const before = getsOf('/suppliers')
    server['/suppliers'] = [supRow('S1', '甲供应商', { status: '停用', deletePending: true })]
    await submitModal(host, '长期未合作')
    expect(postMock).toHaveBeenCalledWith('/supplier/delete-apply', { id: 'S1', reason: '长期未合作' })
    await tick()
    expect(getsOf('/suppliers')).toBeGreaterThan(before)
    // 重抄 list 的证据: 重读回来的 deletePending 立刻上屏
    expect(rowOf(host, '甲供应商').textContent).toContain('删除审核中')
  })

  it('#6 行 deletePending: 状态列旁出徽标 + 更多菜单中钮置灰悬停「删除审核中」+ 点击不弹窗 (#11)', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '停用', deletePending: true })], ['supplier.delete', 'supplier.edit'])
    const row = rowOf(host, '甲供应商')
    expect(row.querySelector('.badge.warn.plain')?.textContent).toBe('删除审核中')
    const btn = (await openMoreDel(row))!
    expect(btn).not.toBeNull()
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('删除审核中')
    btn.click()
    await tick()
    expect(modalOpen(host)).toBe(false)
    expect(postMock).not.toHaveBeenCalled()
  })

  it('#10 无 supplier.delete: 行内不出现垃圾桶钮, 重发口令照旧', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '停用' })], ['supplier.edit'])
    const row = rowOf(host, '甲供应商')
    expect(delBtnOf(row)).toBeNull()
    expect(await openMoreDel(row)).toBeNull()
    expect(row.querySelector('button[aria-label="重发口令"]')).not.toBeNull()
  })
})

// ──── 项目列表 (#7 #8 #9 #10 #11) ────
describe('项目列表行级删除', () => {
  it('#7 持 project.delete + 行状态执行中: ops 格出钮置灰悬停「项目须先终止才能申请删除」, 「客户结算」与整行跳详情照旧', async () => {
    const host = await mountProjects([projRow('P1', '甲项目', { state: '执行中' })], ['project.tab.pm', 'project.delete'])
    const row = rowOf(host, '甲项目')
    const btn = delBtnOf(row)!
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('项目须先终止才能申请删除')
    const settleBtn = [...row.querySelectorAll('button')].find((b) => b.textContent?.trim() === '客户结算')
    expect(settleBtn).toBeTruthy()
    // 两钮同排不换行 (客户结算 + 申请删除行钮): 共用一层 flex nowrap 包裹, 否则格宽不足会堆成两行
    const wrap = btn.parentElement
    expect(wrap).toBe(settleBtn!.parentElement)
    expect(wrap!.className).toContain('flex')
    expect(wrap!.className).toContain('whitespace-nowrap')

    row.querySelector('td')!.click()
    await tick()
    expect(host.router.currentRoute.value.path).toBe('/project/P1')
  })

  it('#8 行状态已终止: 钮可点且显示「申请删除」文案无重复悬停提示, 点击不触发整行跳详情并开弹窗, 提交打 project delete-apply 后刷新当前签', async () => {
    const host = await mountProjects([projRow('P1', '甲项目', { state: '已终止' })], ['project.tab.pm', 'project.delete'])
    const btn = delBtnOf(rowOf(host, '甲项目'))!
    expect(btn.disabled).toBe(false)
    expect(btn.textContent?.trim()).toBe('申请删除')
    expect(tipOf(btn)).toBe('')

    btn.click()
    await tick()
    expect(host.router.currentRoute.value.path).toBe('/projects')
    expect(host.el.textContent).toContain('申请删除项目')

    const before = getsOf('/projectTabs?tab=pm')
    server['/projectTabs?tab=pm'] = [projRow('P1', '甲项目', { state: '已终止', deletePending: true })]
    await submitModal(host, '项目作废')
    expect(postMock).toHaveBeenCalledWith('/project/delete-apply', { id: 'P1', reason: '项目作废' })
    await tick()
    expect(getsOf('/projectTabs?tab=pm')).toBeGreaterThan(before)
    expect(rowOf(host, '甲项目').textContent).toContain('删除审核中')
  })

  it('#9 行 deletePending: 状态列旁出徽标 + ops 钮置灰悬停「删除审核中」+ 点击不弹窗 (#11)', async () => {
    const host = await mountProjects([projRow('P1', '甲项目', { state: '已终止', deletePending: true })], ['project.tab.pm', 'project.delete'])
    const row = rowOf(host, '甲项目')
    expect(row.querySelector('.badge.warn.plain')?.textContent).toBe('删除审核中')
    const btn = delBtnOf(row)!
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('删除审核中')
    btn.click()
    await tick()
    expect(modalOpen(host)).toBe(false)
    expect(postMock).not.toHaveBeenCalled()
    expect(host.router.currentRoute.value.path).toBe('/projects')
  })

  it('#10 无 project.delete: ops 格不出现垃圾桶钮, 「客户结算」照旧', async () => {
    const host = await mountProjects([projRow('P1', '甲项目', { state: '已终止' })], ['project.tab.pm'])
    const row = rowOf(host, '甲项目')
    expect(delBtnOf(row)).toBeNull()
    expect([...row.querySelectorAll('button')].some((b) => b.textContent?.trim() === '客户结算')).toBe(true)
  })
})
