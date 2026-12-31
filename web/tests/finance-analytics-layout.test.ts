// @vitest-environment jsdom
// 工单 13：财务看板与经营分析（finboard / cost / reconcile / reconcileexceptions / operating）
// 顶栏动作注入、左侧筛选栏归位、无表格看板不强加列筛选、表头漏斗双向同步行为测试
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [], items: [], summary: null } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
  del: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
}))

import { createPinia } from 'pinia'
import { createApp, defineComponent, h, nextTick, type App as VueApp, type Component } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import FilterRail from '@/components/FilterRail.vue'
import { provideFilterRail } from '@/components/filterRailBridge'
import TopbarActionsBar from '@/components/TopbarActionsBar.vue'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import FinboardPage from '@/views/finboard/index.vue'
import CostPage from '@/views/cost/index.vue'
import ReconcilePage from '@/views/reconcile/index.vue'
import ReconcileExceptionsPage from '@/views/reconcileexceptions/index.vue'
import OperatingPage from '@/views/operating/index.vue'
import { get } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { vOaTip } from '@/components/oaTip'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const SESSION_KEY = 'oa-copy.session'

async function tick(): Promise<void> {
  await flushPromises()
  await nextTick()
}

const apps: Array<{ app: VueApp; el: HTMLElement }> = []

async function mountInShell(comp: Component, path: string, can: string[] = ['*']): Promise<HTMLElement> {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'fin',
    name: '财务测试',
    role: '财务',
    menus: ['finboard', 'cost', 'reconcile', 'reconcileexceptions', 'operating'],
    can,
  }))
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/finboard', name: 'finboard', component: FinboardPage },
      { path: '/cost', name: 'cost', component: CostPage },
      { path: '/reconcile', name: 'reconcile', component: ReconcilePage },
      { path: '/reconcileexceptions', name: 'reconcileexceptions', component: ReconcileExceptionsPage },
      { path: '/operating', name: 'operating', component: OperatingPage },
      { path: '/timeline', name: 'timeline', component: { template: '<div>timeline</div>' } },
      { path: '/ar', name: 'ar', component: { template: '<div>ar</div>' } },
    ],
  })
  await router.push(path)
  await router.isReady()

  const pinia = createPinia()
  const el = document.createElement('div')
  document.body.appendChild(el)

  const Wrapper = defineComponent({
    setup() {
      const topCtx = provideTopbarActions()
      const railCtx = provideFilterRail()
      return () => h('div', { 'data-test': 'shell' }, [
        railCtx.config.value ? h(FilterRail, { config: railCtx.config.value }) : null,
        h('header', { 'data-test': 'mock-topbar' }, [
          topCtx.actions.value.length ? h(TopbarActionsBar, { actions: topCtx.actions.value }) : null,
        ]),
        h('main', [h(comp)]),
      ])
    },
  })

  const app = createApp(Wrapper)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(el)

  const auth = useAuthStore()
  auth.account = {
    user: 'fin',
    name: '财务测试',
    role: '财务',
    menus: ['finboard', 'cost', 'reconcile', 'reconcileexceptions', 'operating'],
    can,
  }

  apps.push({ app, el })
  await tick()
  return el
}

beforeEach(() => {
  localStorage.clear()
  getMock.mockReset()
  getMock.mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [], items: [], summary: null } } as never)
})

afterEach(() => {
  for (const a of apps.splice(0)) {
    a.app.unmount()
    a.el.remove()
  }
  document.body.innerHTML = ''
  localStorage.clear()
})

describe('工单 13：财务看板与经营分析布局归位', () => {
  it('finboard 与 cost 将导出动作注入顶栏，全局筛选迁入左侧 FilterRail 且正文无重复按钮与筛选条', async () => {
    const finEl = await mountInShell(FinboardPage, '/finboard')
    expect(finEl.querySelector('[data-test="mock-topbar"]')?.textContent).toContain('导出')
    const finRail = finEl.querySelector('[data-test="filter-rail"]')
    expect(finRail).not.toBeNull()
    expect(finRail?.querySelector('[data-shared-key="gran"]')).not.toBeNull()
    expect(finRail?.querySelector('[data-shared-key="period"]')).not.toBeNull()
    expect(finRail?.querySelector('[data-shared-key="basis"]')).not.toBeNull()
    expect(finEl.querySelector('main .oas')).toBeNull()
    expect(finEl.querySelector('main button')?.textContent?.trim()).not.toBe('导出')

    const costEl = await mountInShell(CostPage, '/cost')
    expect(costEl.querySelector('[data-test="mock-topbar"]')?.textContent).toContain('导出')
    const costRail = costEl.querySelector('[data-test="filter-rail"]')
    expect(costRail).not.toBeNull()
    expect(costRail?.querySelector('[data-shared-key="gran"]')).not.toBeNull()
    expect(costRail?.querySelector('[data-shared-key="period"]')).not.toBeNull()
    expect(costEl.querySelector('main .oas')).toBeNull()
  })

  it('reconcile 顶栏按权限显示导出；左侧筛选栏含对账看板/项目明细视角，看板无强制列筛选，明细隐藏旧顶部筛选行', async () => {
    const elNoExp = await mountInShell(ReconcilePage, '/reconcile', [])
    const topbarNoExp = elNoExp.querySelector('[data-test="mock-topbar"]') as HTMLElement
    topbarNoExp.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    expect(topbarNoExp.textContent).not.toContain('导出')
    expect(topbarNoExp.textContent).toContain('刷新')

    const scopes = [...elNoExp.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
    expect(scopes.map((b) => b.dataset.scopeKey)).toEqual(['board', 'ledger'])
    // 默认对账看板无强制列筛选
    expect(elNoExp.querySelectorAll('[data-test="filter-rail-col"]').length).toBe(0)

    // 切到项目明细 → 出现可筛选列，且正文无旧 ListPane 顶部搜索框
    scopes[1]!.click()
    await tick()
    expect(elNoExp.querySelectorAll('[data-test="filter-rail-col"]').length).toBeGreaterThan(0)
    expect(elNoExp.querySelector('main .card input[type="search"]')).toBeNull()

    const elWithExp = await mountInShell(ReconcilePage, '/reconcile', ['reconcile.export'])
    expect(elWithExp.querySelector('[data-test="mock-topbar"]')?.textContent).toContain('导出')
  })

  it('reconcileexceptions 刷新入顶栏、常规筛选入左侧栏，隐藏旧 ListPane 顶部搜索框并保留查询月上下文与仅看未关闭', async () => {
    const el = await mountInShell(ReconcileExceptionsPage, '/reconcileexceptions')
    expect(el.querySelector('[data-test="mock-topbar"]')?.textContent).toContain('刷新')
    expect(el.querySelector('[data-test="filter-rail-search"] input')).not.toBeNull()
    expect(el.querySelector('main .card input[type="search"]')).toBeNull()
    expect(el.querySelector('main input[placeholder="查询月 YYYY-MM"]')).not.toBeNull()
    expect(el.querySelector('main')?.textContent).toContain('仅看未关闭')
  })

  it('operating 顶栏按权限显示保存视图/导出，左侧筛选栏承载视角切换且不破坏无权限限制', async () => {
    const el = await mountInShell(OperatingPage, '/operating', ['operating.view', 'operating.export'])
    const topbar = el.querySelector('[data-test="mock-topbar"]') as HTMLElement
    topbar.querySelector<HTMLButtonElement>('[data-test="topbar-more-btn"]')?.click()
    await tick()
    expect(topbar.textContent).toContain('刷新')
    expect(topbar.textContent).toContain('导出')
    expect(topbar.textContent).toContain('保存视图')

    const scopes = [...el.querySelectorAll<HTMLButtonElement>('[data-test="filter-rail-scope"]')]
    expect(scopes.length).toBeGreaterThanOrEqual(4)
  })
})
