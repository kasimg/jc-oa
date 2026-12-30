// @vitest-environment jsdom
// 供应商列表行级停用/启用 (计划档 2026-12-21 §3.1 #1–#8): 操作列 lock/unlock 行钮 ——
// 权限显隐 / 待供应商完善不出钮 / 删除审核中置灰+悬浮文案 / 确认框文案单源 /
// 提交打 /supplier/toggle 并刷新列表 / 取消不落库 / 失败留在框内。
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
import SuppliersPage from '@/views/suppliers/index.vue'
import { get, post } from '@/api/http'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'
import { BOOT_ERRORS } from '@/data/helpers'
import { ensureSuppliersBoot } from '@/data/suppliers'
import { resetSuppliersBoot } from '@/data/supStore'
import { clearToasts, toasts } from '@/stores/toast'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const SESSION_KEY = 'oa-copy.session'

/** 后端行包台账 (GET /suppliers 的 rows) */
let rows: Record<string, unknown>[] = []

function login(can: string[]): void {
  localStorage.setItem(SESSION_KEY, JSON.stringify({ user: 'bai', name: '白慧娟', role: '商务专员', can }))
}

/** 供应商行 (GET /suppliers 契约形状; createdAt 有值 = 建过号) */
function supRow(id: string, name: string, extra: Record<string, unknown> = {}): Record<string, unknown> {
  return {
    id, name, type: '企业', cat: '数据标注', people: 12, status: '启用', createdAt: '2026-01-01',
    taxRate: '6%', contacts: [], tags: [], changeReqs: [], ...extra,
  }
}

interface Host { el: HTMLDivElement, app: App, router: Router }
const hosts: Host[] = []

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

/** 供应商列表挂载 (页面 setup 时抄一份 SUPPLIERS 进 list, 先换水再挂) */
async function mountSuppliers(canRows: Record<string, unknown>[], can: string[]): Promise<Host> {
  login(can)
  rows = canRows
  resetSuppliersBoot()
  await ensureSuppliersBoot()
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/suppliers', name: 'suppliers-list', component: SuppliersPage as never },
      { path: '/supplier/:id', name: 'supplier-detail', component: { template: '<div />' } },
    ],
  })
  await router.push('/suppliers')
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp(SuppliersPage as never)
  app.use(createPinia())
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)
  await tick()
  const host = { el, app, router }
  hosts.push(host)
  return host
}

function rowOf(host: Host, text: string): HTMLTableRowElement {
  const tr = [...host.el.querySelectorAll<HTMLTableRowElement>('tbody tr')].find((r) => (r.textContent ?? '').includes(text))
  if (!tr) throw new Error(`找不到行「${text}」`)
  return tr
}

/** 行内停用/启用钮 (OaTable actions 钮, aria-label = 动作词面) */
function statusBtn(row: Element, label: '停用' | '启用'): HTMLButtonElement | null {
  return row.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)
}

/** 确认框壳 (ConfirmBox role=alertdialog) */
function dlg(host: Host): HTMLElement | null {
  return host.el.querySelector<HTMLElement>('[role="alertdialog"]')
}

function dlgBtn(host: Host, text: string): HTMLButtonElement | undefined {
  return [...(dlg(host)?.querySelectorAll<HTMLButtonElement>('button') ?? [])]
    .find((b) => b.textContent?.trim() === text)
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

/** 切换成功的后端回读行: /supplier/toggle 的响应 data */
function toggleResp(status: string): void {
  postMock.mockImplementation(async (url: unknown, body: unknown) => {
    if (String(url) === '/supplier/toggle') {
      const b = body as { id: string }
      return { code: 'OK', message: 'ok', data: supRow(b.id, '甲供应商', { status }) }
    }
    return { code: 'OK', message: 'ok', data: {} }
  })
}

beforeEach(() => {
  getMock.mockReset()
  getMock.mockImplementation(async () => ({ code: 'OK', message: 'ok', data: { rows } }))
  postMock.mockReset()
  postMock.mockResolvedValue({ code: 'OK', message: 'ok', data: {} })
  rows = []
  delete BOOT_ERRORS.suppliers
  clearToasts()
})

afterEach(() => {
  for (const h of hosts.splice(0)) h.app.unmount()
  document.body.innerHTML = ''
  localStorage.removeItem(SESSION_KEY)
  clearToasts()
})

describe('供应商列表行级停用/启用', () => {
  it('#1 持 supplier.edit + 行启用: 出「停用」钮, 确认框文案逐字, 确认打 /supplier/toggle 并刷新为停用 (#8 申请删除随之解禁)', async () => {
    toggleResp('停用')
    const host = await mountSuppliers([supRow('S1', '甲供应商')], ['supplier.edit', 'supplier.delete'])
    const before = rowOf(host, '甲供应商')
    const moreBefore = before.querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')
    moreBefore?.click()
    await tick()
    const delBefore = [...document.body.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')].find((b) => b.textContent?.trim() === '申请删除')
      ?? before.querySelector<HTMLButtonElement>('button[aria-label="申请删除"]')
    expect(delBefore?.disabled).toBe(true)

    const btn = statusBtn(before, '停用')
    expect(btn).not.toBeNull()
    btn!.click()
    await tick()

    expect(dlg(host)).not.toBeNull()
    expect(dlg(host)!.textContent).toContain('停用供应商「甲供应商」？')
    expect(dlg(host)!.textContent).toContain('停用后这家不再出现在新项目、结算的候选里；已有的项目、结算与历史记录不受影响。')
    expect(dlgBtn(host, '再想想')).toBeTruthy()

    dlgBtn(host, '停用')!.click()
    await tick()
    expect(postMock).toHaveBeenCalledWith('/supplier/toggle', { id: 'S1' })
    expect(toasts.some((t) => t.kind === 'ok' && t.msg === '已停用，不再进候选')).toBe(true)
    expect(dlg(host)).toBeNull()

    const after = rowOf(host, '甲供应商')
    expect(after.textContent).toContain('停用')
    expect(statusBtn(after, '停用')).toBeNull()
    expect(statusBtn(after, '启用')).not.toBeNull()
    // #8: 停用后「申请删除」的前置状态满足, 钮解禁 (可能收进「更多操作」菜单)
    const moreAfter = after.querySelector<HTMLButtonElement>('button[aria-label="更多操作"]')
    if (moreAfter) {
      moreAfter.click()
      await tick()
    }
    const delAfter = [...after.querySelectorAll<HTMLButtonElement>('[role="menuitem"]')]
      .find((b) => b.textContent?.trim() === '申请删除')
      ?? after.querySelector<HTMLButtonElement>('button[aria-label="申请删除"]')
    expect(delAfter?.disabled).toBe(false)
  })

  it('#2 行停用: 出「启用」钮, 确认后打 /supplier/toggle 并 toast「已启用，恢复进候选」', async () => {
    toggleResp('启用')
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '停用' })], ['supplier.edit'])
    const btn = statusBtn(rowOf(host, '甲供应商'), '启用')
    expect(btn).not.toBeNull()
    btn!.click()
    await tick()
    expect(dlg(host)!.textContent).toContain('启用供应商「甲供应商」？')
    expect(dlg(host)!.textContent).toContain('启用后这家会重新出现在候选里，可以被加进新项目并参与结算。')

    dlgBtn(host, '启用')!.click()
    await tick()
    expect(postMock).toHaveBeenCalledWith('/supplier/toggle', { id: 'S1' })
    expect(toasts.some((t) => t.kind === 'ok' && t.msg === '已启用，恢复进候选')).toBe(true)
    expect(statusBtn(rowOf(host, '甲供应商'), '停用')).not.toBeNull()
  })

  it('#3 行状态「待供应商完善」: 即使持 supplier.edit 也不出停用/启用钮', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '待供应商完善' })], ['supplier.edit'])
    const row = rowOf(host, '甲供应商')
    expect(statusBtn(row, '停用')).toBeNull()
    expect(statusBtn(row, '启用')).toBeNull()
  })

  it('#4 行 deletePending: 钮保留但置灰, 悬浮「删除审核中」, 点击不弹框不 POST (#11)', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商', { status: '停用', deletePending: true })], ['supplier.edit'])
    const row = rowOf(host, '甲供应商')
    expect(row.textContent).toContain('删除审核中')
    const btn = statusBtn(row, '启用')!
    expect(btn).not.toBeNull()
    expect(btn.disabled).toBe(true)
    expect(tipOf(btn)).toBe('删除审核中')
    btn.click()
    await tick()
    expect(dlg(host)).toBeNull()
    expect(postMock).not.toHaveBeenCalled()
  })

  it('#5 无 supplier.edit: 行内不出现停用/启用钮; 仅持 supplier.delete 时「申请删除」钮照旧', async () => {
    const noPerm = await mountSuppliers([supRow('S1', '甲供应商')], [])
    expect(statusBtn(rowOf(noPerm, '甲供应商'), '停用')).toBeNull()

    const delOnly = await mountSuppliers([supRow('S1', '甲供应商')], ['supplier.delete'])
    const row = rowOf(delOnly, '甲供应商')
    expect(statusBtn(row, '停用')).toBeNull()
    expect(statusBtn(row, '启用')).toBeNull()
    expect(row.querySelector('button[aria-label="申请删除"]')).not.toBeNull()
  })

  it('#6 确认框点「再想想」: 框关、不发 POST、行状态不变', async () => {
    const host = await mountSuppliers([supRow('S1', '甲供应商')], ['supplier.edit'])
    statusBtn(rowOf(host, '甲供应商'), '停用')!.click()
    await tick()
    expect(dlg(host)).not.toBeNull()
    dlgBtn(host, '再想想')!.click()
    await tick()
    expect(dlg(host)).toBeNull()
    expect(postMock).not.toHaveBeenCalled()
    expect(statusBtn(rowOf(host, '甲供应商'), '停用')).not.toBeNull()
  })

  it('#7 POST 失败: 确认框不关、err toast 显示后端原因、行状态不变', async () => {
    postMock.mockRejectedValue(new Error('供应商状态切换失败：并发冲突'))
    const host = await mountSuppliers([supRow('S1', '甲供应商')], ['supplier.edit'])
    statusBtn(rowOf(host, '甲供应商'), '停用')!.click()
    await tick()
    dlgBtn(host, '停用')!.click()
    await tick()
    expect(dlg(host)).not.toBeNull()
    expect(toasts.some((t) => t.kind === 'err' && t.msg === '供应商状态切换失败：并发冲突')).toBe(true)
    expect(statusBtn(rowOf(host, '甲供应商'), '停用')).not.toBeNull()
  })
})
