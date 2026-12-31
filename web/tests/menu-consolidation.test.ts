// @vitest-environment jsdom
// 工单 06 菜单整合进筛选域「数据视角」集成测试：
// 1) 工作汇报：主侧边栏收敛为单一入口，原 4 签进 filterRail.scopes 且受权限点过滤，支持 ?sub= / ?tab= 深链
// 2) 任务中心：主侧边栏收敛为单一入口，原全部签进 filterRail.scopes，切换视角同步数据与列定义，支持 ?tab= / ?sub= 深链
// 3) 需求管理：主侧边栏仅保留「需求列表」与「需求统计」，前 3 列表签进 filterRail.scopes，支持 ?tab= / ?sub= 深链
import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', ''))
vi.mock('@/api/http', () => ({ get: vi.fn(), post: vi.fn() }))

const routeState = vi.hoisted(() => ({
  name: 'workreport',
  path: '/reports',
  fullPath: '/reports',
  params: {} as Record<string, string | string[]>,
  query: {} as Record<string, string | null | undefined>,
}))
const pushMock = vi.hoisted(() => vi.fn())
const replaceMock = vi.hoisted(() => vi.fn())

vi.mock('vue-router', async (importOriginal) => {
  const actual = await importOriginal<typeof import('vue-router')>()
  return {
    ...actual,
    useRoute: () => routeState,
    useRouter: () => ({ push: pushMock, replace: replaceMock }),
    RouterLink: { props: ['to'], template: '<a :href="typeof to === \'string\' ? to : \'\'"><slot /></a>' },
  }
})

import { createApp, defineComponent, h, KeepAlive, nextTick, type App, type Component } from 'vue'
import { createPinia } from 'pinia'
import { get } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { provideFilterRail, type FilterRailContext } from '@/components/filterRailBridge'
import { provideSubTabs, type SubTabsContext } from '@/components/subTabsBridge'
import WorkReportView from '@/views/workreport/index.vue'
import TaskView from '@/views/task/index.vue'
import DemandView from '@/views/demand/index.vue'
import { PT } from '@/permPoints'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

interface ShellHost {
  app: App
  el: HTMLDivElement
  filterRail: FilterRailContext
  subTabs: SubTabsContext
  teardown: () => void
}

async function mountInShell(
  comp: Component,
  route: { name: string, path: string, query?: Record<string, string> },
  can: string[] = [],
): Promise<ShellHost> {
  routeState.name = route.name
  routeState.path = route.path
  routeState.fullPath = route.path
  routeState.query = route.query ?? {}

  let filterRail!: FilterRailContext
  let subTabs!: SubTabsContext

  const Shell = defineComponent({
    setup() {
      provideTopbarActions()
      filterRail = provideFilterRail()
      subTabs = provideSubTabs()
      return () => h(KeepAlive, null, { default: () => h(comp) })
    },
  })

  const pinia = createPinia()
  const app = createApp(Shell)
  app.use(pinia)
  const auth = useAuthStore()
  auth.$patch({
    account: {
      user: 'tester',
      name: '测试员',
      role: '管理员',
      dept: '研发部',
      menus: ['workreport', 'task', 'demand'],
      can,
    } as never,
  })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  await flushPromises()
  await nextTick()

  return {
    app,
    el,
    filterRail,
    subTabs,
    teardown: () => {
      app.unmount()
      el.remove()
      document.body.innerHTML = ''
    },
  }
}

beforeEach(() => {
  getMock.mockReset()
  pushMock.mockReset()
  replaceMock.mockReset()
  localStorage.clear()
})

describe('工单 06 · 菜单整合进筛选域「数据视角」', () => {
  it('工作汇报: 全权限下 4 个视角全在 filterRail.scopes, 侧栏无 subTabs; 切换视角同步请求与 URL', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.includes('tab=today')) {
        return Promise.resolve(ok({
          periodRange: '2026-12-22 ~ 2026-12-28',
          present: false,
          access: { canViewAll: true, canViewDept: true, canManageWhitelist: true, deptAll: true, deptIds: [] },
        }))
      }
      return Promise.resolve(ok({ rows: [], total: 0, hiddenColumns: [] }))
    })

    const m = await mountInShell(WorkReportView, { name: 'workreport', path: '/reports' })
    try {
      expect(m.subTabs.items.value).toEqual([])
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['mine', 'received', 'dept', 'all'])
      expect(m.filterRail.config.value?.activeScope).toBe('mine')

      m.filterRail.config.value?.onSelectScope?.('all')
      await flushPromises()
      await nextTick()

      expect(m.filterRail.config.value?.activeScope).toBe('all')
      expect(getMock.mock.calls.some((c) => String(c[0]).startsWith('/work-report?tab=all'))).toBe(true)
      expect(replaceMock).toHaveBeenCalledWith(expect.objectContaining({
        query: expect.objectContaining({ sub: 'all' }),
      }))
    } finally {
      m.teardown()
    }
  })

  it('工作汇报: ?tab=received 旧深链正确落点到 received 视角', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.includes('tab=today')) {
        return Promise.resolve(ok({
          periodRange: '',
          present: false,
          access: { canViewAll: false, canViewDept: false, canManageWhitelist: false, deptAll: false, deptIds: [] },
        }))
      }
      return Promise.resolve(ok({ rows: [], total: 0, hiddenColumns: [] }))
    })

    const m = await mountInShell(WorkReportView, {
      name: 'workreport',
      path: '/reports',
      query: { tab: 'received' },
    })
    try {
      expect(m.subTabs.items.value).toEqual([])
      expect(m.filterRail.config.value?.activeScope).toBe('received')
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['mine', 'received'])
      expect(getMock.mock.calls.some((c) => String(c[0]).includes('tab=received'))).toBe(true)
    } finally {
      m.teardown()
    }
  })

  it('任务中心: 有 task.manage 时 3 个视角全在 scopes, 切换视角同步请求与「发起人/目标人」列定义', async () => {
    getMock.mockResolvedValue(ok({ rows: [], hiddenColumns: [], counts: { pending: 0, dueSoon: 0, overdue: 0 } }))

    const m = await mountInShell(TaskView, { name: 'task', path: '/tasks' }, [PT['task.manage']])
    try {
      expect(m.subTabs.items.value).toEqual([])
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['recv', 'init', 'all'])
      expect(m.filterRail.config.value?.activeScope).toBe('recv')
      expect(m.filterRail.config.value?.cols?.find((c) => c.key === 'who')?.title).toBe('发起人')

      m.filterRail.config.value?.onSelectScope?.('init')
      await flushPromises()
      await nextTick()

      expect(m.filterRail.config.value?.activeScope).toBe('init')
      expect(m.filterRail.config.value?.cols?.find((c) => c.key === 'who')?.title).toBe('目标人')
      expect(getMock.mock.calls.some((c) => String(c[0]).includes('/tasks?tab=init'))).toBe(true)
    } finally {
      m.teardown()
    }
  })

  it('任务中心: ?tab=all 深链有权限落 all、无权限回落 recv', async () => {
    getMock.mockResolvedValue(ok({ rows: [], hiddenColumns: [], counts: { pending: 0, dueSoon: 0, overdue: 0 } }))

    const mAllowed = await mountInShell(
      TaskView,
      { name: 'task', path: '/tasks', query: { tab: 'all' } },
      [PT['task.manage']],
    )
    try {
      expect(mAllowed.filterRail.config.value?.activeScope).toBe('all')
      expect(getMock.mock.calls.some((c) => String(c[0]).includes('/tasks?tab=all'))).toBe(true)
    } finally {
      mAllowed.teardown()
    }

    getMock.mockClear()
    const mDenied = await mountInShell(
      TaskView,
      { name: 'task', path: '/tasks', query: { sub: 'all' } },
      [],
    )
    try {
      expect(mDenied.filterRail.config.value?.activeScope).toBe('recv')
      expect(getMock.mock.calls.some((c) => String(c[0]).includes('/tasks?tab=all'))).toBe(false)
    } finally {
      mDenied.teardown()
    }
  })

  it('需求管理: 有 demand.manage 时 3 列表签进 scopes, subTabs 仅含「需求列表」与「需求统计」', async () => {
    getMock.mockResolvedValue(ok({ rows: [], total: 0, hiddenColumns: [] }))

    const m = await mountInShell(
      DemandView,
      { name: 'demand', path: '/demand' },
      [PT['demand.use'], PT['demand.manage']],
    )
    try {
      expect(m.subTabs.items.value.map((t) => ({ name: t.name, title: t.title }))).toEqual([
        { name: 'list', title: '需求列表' },
        { name: 'stats', title: '需求统计' },
      ])
      expect(m.subTabs.items.value.find((t) => t.name === 'list')?.active).toBe(true)
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['mine', 'assigned', 'all'])

      m.filterRail.config.value?.onSelectScope?.('all')
      await flushPromises()
      await nextTick()
      expect(m.filterRail.config.value?.activeScope).toBe('all')
      expect(getMock.mock.calls.some((c) => String(c[0]).includes('tab=all'))).toBe(true)

      // 切到需求统计（ADR 0028 看板筛选进左侧栏）再切回需求列表，应回到上次列表视角 all
      m.subTabs.items.value.find((t) => t.name === 'stats')?.onSelect?.()
      await flushPromises()
      await nextTick()
      expect(m.subTabs.items.value.find((t) => t.name === 'stats')?.active).toBe(true)
      expect(m.filterRail.config.value?.scopes).toBeUndefined()
      expect(m.filterRail.config.value?.sharedLabel).toBe('筛选条件')
      expect(m.filterRail.config.value?.sharedFilters?.map((f) => f.key)).toEqual(['month', 'handler'])

      m.subTabs.items.value.find((t) => t.name === 'list')?.onSelect?.()
      await flushPromises()
      await nextTick()
      expect(m.filterRail.config.value?.activeScope).toBe('all')
    } finally {
      m.teardown()
    }
  })

  it('需求管理: ?tab=stats 与 ?sub=assigned 旧深链正确落点', async () => {
    getMock.mockResolvedValue(ok({ rows: [], total: 0, hiddenColumns: [] }))

    const mStats = await mountInShell(
      DemandView,
      { name: 'demand', path: '/demand', query: { tab: 'stats' } },
      [PT['demand.use']],
    )
    try {
      expect(mStats.subTabs.items.value.find((t) => t.name === 'stats')?.active).toBe(true)
      expect(mStats.filterRail.config.value?.scopes).toBeUndefined()
      expect(mStats.filterRail.config.value?.sharedLabel).toBe('筛选条件')
      expect(mStats.filterRail.config.value?.sharedFilters?.map((f) => f.key)).toEqual(['month'])
    } finally {
      mStats.teardown()
    }

    const mAssigned = await mountInShell(
      DemandView,
      { name: 'demand', path: '/demand', query: { sub: 'assigned' } },
      [PT['demand.use']],
    )
    try {
      expect(mAssigned.subTabs.items.value.find((t) => t.name === 'list')?.active).toBe(true)
      expect(mAssigned.filterRail.config.value?.activeScope).toBe('assigned')
    } finally {
      mAssigned.teardown()
    }
  })
})
