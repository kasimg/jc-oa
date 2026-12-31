// @vitest-environment jsdom
// 客户结算入口与嵌套抽屉流程 (§3.1 W1/W2/W6/W7): 项目列表行「客户结算」按商务负责人/admin 显隐 +
// click.stop 不跳详情; 点开月份列表抽屉拉 /settleCustomerMonths; 未录行可点叠开明细 z-[60] 拉 /settleCustomer;
// 保存成功关明细刷列表; 脏改取消弹确认; 加载失败原句 + 重试。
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

import { createApp, nextTick } from 'vue'
import type { App } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'
import { createPinia } from 'pinia'
import ProjectsPage from '@/views/projects/index.vue'
import { get, post } from '@/api/http'
import { PROJ_TABS, PROJ_TAB_ROWS } from '@/data/projectTabs'
import { BOOT_ERRORS } from '@/data/helpers'
import { currentMonth, pricingKeyOf } from '@/biz/settleCustomer'
import { clearToasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const SESSION_KEY = 'oa-copy.session'

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

function login(s: Record<string, unknown>): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify(s))
}

function projRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, pm: '沈枭雄', state: '执行中', customer: 'C101', customerShort: '甲客户',
    started: '2026-01-01', deadline: '', accuracy: '', insiders: 0, createdAt: '2026-01-01',
    parties: [], pricing: [], stages: [], tags: [], logs: [], ...extra,
  }
}

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

function okRows(rows: unknown): { code: string, message: string, data: { rows: unknown } } {
  return { code: 'OK', message: 'ok', data: { rows } }
}

async function mountProjects(): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/projects', name: 'projects', component: ProjectsPage },
      { path: '/project/:id', name: 'project-detail', component: { template: '<div />' } },
    ],
  })
  await router.push('/projects')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(ProjectsPage as never)
  app.use(createPinia())
  app.use(router)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

function rowOf(el: HTMLElement, text: string): HTMLTableRowElement {
  const tr = [...el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到行「${text}」`)
  return tr
}

function buttonOf(el: HTMLElement, text: string): HTMLButtonElement {
  const b = [...el.querySelectorAll<HTMLButtonElement>('button')].find((x) => (x.textContent ?? '').trim() === text)
  if (!b) {
    throw new Error(`找不到按钮「${text}」; 实有: ${[...el.querySelectorAll('button')].map((x) => (x.textContent ?? '').trim()).join(' / ')}`)
  }
  return b
}

async function clickButton(scope: HTMLElement, text: string): Promise<void> {
  buttonOf(scope, text).click()
  await tick()
}

function roots(el: HTMLElement): HTMLElement[] {
  return [...el.querySelectorAll<HTMLElement>('.fixed.inset-0')]
}

function monthRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[var(--z-modal)]') && (x.textContent ?? '').includes('累计客户结算'))
  if (!hit) throw new Error(`月份列表抽屉未打开; 现有浮层: ${roots(el).map((x) => x.className).join(' | ')}`)
  return hit
}

function detailRoot(el: HTMLElement): HTMLElement {
  const hit = roots(el).find((x) => x.classList.contains('z-[60]'))
  if (!hit) throw new Error('明细抽屉未打开')
  return hit
}

const KEY = pricingKeyOf({ customerStageId: '1', type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '' })

const DETAIL = {
  project: 'PRJ-A',
  projectName: 'A项目',
  month: currentMonth(),
  exists: false,
  total: 0,
  lines: [{
    pricingKey: KEY, customerStageId: '1', customerStageName: '数据采集+标注', stage: '标注',
    type: '内容审核', unit: '条', queue: 'Q-01', pricingRemark: '', ar: '', qty: 0, amount: 0, remark: '',
  }],
  apply: null,
  supplierTotal: 0,
  supplierLines: [],
}

function monthsPayload(exists = false): Record<string, unknown> {
  return {
    project: 'PRJ-A',
    projectName: 'A项目',
    customerTotal: exists ? 20 : 0,
    supplierPayable: 0,
    diff: exists ? 20 : 0,
    customerCycle: { projectId: 'PRJ-A', projectName: 'A项目', type: 'monthly', label: '自然月结', startDay: null, endDay: null },
    months: [{
      month: currentMonth(), exists, entered: exists, total: exists ? 20 : 0,
      updatedAt: exists ? '2026-12-22 10:00' : '', applyState: null,
      periodCount: exists ? 1 : 0, needsVerify: false,
      startOn: exists ? `${currentMonth()}-01` : `${currentMonth()}-01`,
      endOn: exists ? `${currentMonth()}-10` : `${currentMonth()}-28`,
      supplierPayable: 0, diff: exists ? 20 : null,
    }],
  }
}

function serveFlow(opts: {
  rows: Record<string, unknown>[]
  months?: () => unknown
  detail?: () => unknown
  failMonths?: string
}): void {
  getMock.mockImplementation(async (url: unknown) => {
    const u = String(url)
    if (u.startsWith('/projectTabs')) return okRows(opts.rows)
    if (u.startsWith('/settleCustomerMonths')) {
      if (opts.failMonths) return { code: 'STL-0039', message: opts.failMonths, data: null }
      return okRows(opts.months ? opts.months() : monthsPayload())
    }
    if (u.startsWith('/settleCustomer?')) return okRows(opts.detail ? opts.detail() : DETAIL)
    return okRows([])
  })
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } })
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: null })
  clearToasts()
  for (const t of PROJ_TABS) {
    PROJ_TAB_ROWS[t.key].splice(0)
    delete BOOT_ERRORS[`projects:${t.key}`]
  }
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

describe('项目列表行级「客户结算」入口', () => {
  it('商务负责人行显示按钮, 非商务负责人行不显示; admin 所有行显示', async () => {
    const rows = [
      projRow('PRJ-A', 'A项目', { bizOwners: ['白慧娟'] }),
      projRow('PRJ-B', 'B项目', { bizOwners: ['李强'] }),
      projRow('PRJ-C', 'C项目', { bizOwners: [] }),
    ]
    login({ user: 'bai', name: '白慧娟', role: '商务专员', can: ['project.tab.all'] })
    serveFlow({ rows })
    const host = await mountProjects()
    expect([...rowOf(host.el, 'A项目').querySelectorAll('button')].filter((b) => b.textContent?.trim() === '客户结算')).toHaveLength(1)
    expect([...rowOf(host.el, 'B项目').querySelectorAll('button')].some((b) => b.textContent?.trim() === '客户结算')).toBe(false)
    expect([...rowOf(host.el, 'C项目').querySelectorAll('button')].some((b) => b.textContent?.trim() === '客户结算')).toBe(false)

    for (const h of hosts.splice(0)) h.app.unmount()
    document.body.innerHTML = ''
    login({ user: 'admin', name: '管理员', role: '管理员', menus: ['*'] })
    serveFlow({ rows })
    const admin = await mountProjects()
    for (const name of ['A项目', 'B项目', 'C项目']) {
      expect([...rowOf(admin.el, name).querySelectorAll('button')].some((b) => b.textContent?.trim() === '客户结算')).toBe(true)
    }
  })

  it('财务基线也显示「客户结算」入口 (真授权由后端按项目校验)', async () => {
    const rows = [projRow('PRJ-A', 'A项目', { bizOwners: [] })]
    login({ user: 'fin', name: '授权财务', role: '财务', base: 'finance', can: ['project.tab.all'] })
    serveFlow({ rows })
    const host = await mountProjects()
    expect([...rowOf(host.el, 'A项目').querySelectorAll('button')]
      .some((b) => b.textContent?.trim() === '客户结算')).toBe(true)
  })

  it('点「客户结算」不整行跳转, 开月份列表抽屉; 点未录月份叠开 z-[60] 明细并拉客户结算', async () => {
    const rows = [projRow('PRJ-A', 'A项目', { bizOwners: ['白慧娟'] })]
    login({ user: 'bai', name: '白慧娟', role: '商务专员', can: ['project.tab.all'] })
    serveFlow({ rows })
    const host = await mountProjects()
    const before = host.router.currentRoute.value.fullPath
    await clickButton(rowOf(host.el, 'A项目'), '客户结算')
    expect(host.router.currentRoute.value.fullPath).toBe(before)
    const root = monthRoot(host.el)
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain('/settleCustomerMonths?project=PRJ-A')
    expect([...root.querySelectorAll('thead th')].map((th) => th.textContent?.trim()))
      .toEqual(['归属月', '期间', '客户结算', '供应商应付', '双侧差额', '供应商申请', '操作'])
    expect(root.textContent).toContain('未录')
    expect(root.textContent).toContain('无申请')
    expect(getMock.mock.calls.map((c) => String(c[0])).some((u) => u.startsWith('/settleCustomer?'))).toBe(false)

    rowOf(root, currentMonth()).click()
    await tick()
    const detail = detailRoot(host.el)
    expect(detail.className).toContain('z-[60]')
    expect(getMock.mock.calls.map((c) => String(c[0]))).toContain(`/settleCustomer?project=PRJ-A&month=${currentMonth()}`)
    expect(detail.textContent).toContain(`客户结算 · ${currentMonth()}`)
    expect(detail.textContent).toContain('内容审核')
    expect(detail.textContent).toContain('当月还没有结算申请')
    expect(detail.querySelectorAll('tbody tr.oa-customer-row')).toHaveLength(1)
  })

  it('月份列表加载失败显原句错误 + 重试恢复', async () => {
    const rows = [projRow('PRJ-A', 'A项目', { bizOwners: ['白慧娟'] })]
    login({ user: 'bai', name: '白慧娟', role: '商务专员', can: ['project.tab.all'] })
    serveFlow({ rows, failMonths: '仅该项目商务负责人可查看或维护客户结算' })
    const host = await mountProjects()
    await clickButton(rowOf(host.el, 'A项目'), '客户结算')
    const root = monthRoot(host.el)
    expect(root.textContent).toContain('仅该项目商务负责人可查看或维护客户结算')
    expect([...root.querySelectorAll('button')].some((b) => b.textContent?.trim() === '重试')).toBe(true)

    serveFlow({ rows })
    await clickButton(monthRoot(host.el), '重试')
    expect(monthRoot(host.el).textContent).not.toContain('仅该项目商务负责人可查看或维护客户结算')
    expect(monthRoot(host.el).textContent).toContain('未录')
  })

  it('嵌套明细脏改返回弹确认、取消直接弃改关闭; 保存成功关明细刷新列表', async () => {
    const rows = [projRow('PRJ-A', 'A项目', { bizOwners: ['白慧娟'] })]
    login({ user: 'bai', name: '白慧娟', role: '商务专员', can: ['project.tab.all'] })
    let saved = false
    serveFlow({
      rows,
      months: () => monthsPayload(saved),
      detail: () => DETAIL,
    })
    postMock.mockImplementation(async (url: unknown) => {
      if (String(url) === '/settle/customer-save') {
        saved = true
        return { code: 'OK', message: 'ok', data: { ...DETAIL, exists: true, total: 20 } }
      }
      return { code: 'OK', message: 'ok', data: null }
    })
    const host = await mountProjects()
    await clickButton(rowOf(host.el, 'A项目'), '客户结算')
    const monthsCalls = (): number => getMock.mock.calls.filter((c) => String(c[0]).startsWith('/settleCustomerMonths')).length
    rowOf(monthRoot(host.el), currentMonth()).click()
    await tick()
    const detail = detailRoot(host.el)

    const arInput = detail.querySelector<HTMLInputElement>('input[aria-label="AR"]')
    if (!arInput) throw new Error('找不到 AR 输入框')
    arInput.value = '2'
    arInput.dispatchEvent(new Event('input'))
    await tick()
    const callsBeforeCancel = monthsCalls()
    await clickButton(detailRoot(host.el), '返回月份列表')
    expect(host.el.textContent).toContain('放弃未保存的修改？')
    await clickButton(host.el, '继续编辑')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(true)
    expect(detailRoot(host.el).querySelector<HTMLInputElement>('input[aria-label="AR"]')?.value).toBe('2')

    await clickButton(detailRoot(host.el), '取消')
    expect(host.el.textContent).not.toContain('放弃未保存的修改？')
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthsCalls()).toBe(callsBeforeCancel)
    expect(postMock).not.toHaveBeenCalled()

    rowOf(monthRoot(host.el), currentMonth()).click()
    await tick()
    const detail2 = detailRoot(host.el)
    const qty = detail2.querySelector<HTMLInputElement>('input[aria-label="数量"]')
    if (!qty) throw new Error('找不到数量输入框')
    qty.value = '10'
    qty.dispatchEvent(new Event('input'))
    await tick()
    expect(detail2.querySelector('[role="combobox"][aria-label="开始日期"]')).toBeNull()
    await clickButton(detailRoot(host.el), '保存')
    expect(postMock).toHaveBeenCalledTimes(1)
    const [url, body] = postMock.mock.calls[0] as [string, Record<string, unknown>]
    expect(url).toBe('/settle/customer-save')
    expect(body).toMatchObject({
      project: 'PRJ-A',
      month: currentMonth(),
      lines: [{ pricingKey: KEY, ar: null, qty: 10, coef: 100, bonus: 0, remark: '' }],
    })
    expect(roots(host.el).some((x) => x.classList.contains('z-[60]'))).toBe(false)
    expect(monthRoot(host.el).textContent).toContain('20.00')
    expect(monthRoot(host.el).textContent).not.toContain('未录')
  })
})
