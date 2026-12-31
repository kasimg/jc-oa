// @vitest-environment jsdom
// 工单 20 个人业务与协作密度改造行为测试:
// 验证 workreport / messages / task / demand (列表+详情) / base-fill 接入
// useTopbarActions / useFilterRail / useSubTabs / useDetailHeader / useDetailRail 与 ListPane hide-top-bar。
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
import { get, post } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import { provideTopbarActions, type TopbarActionsContext } from '@/components/topbarActionsBridge'
import { provideFilterRail, type FilterRailContext } from '@/components/filterRailBridge'
import { provideSubTabs, type SubTabsContext } from '@/components/subTabsBridge'
import {
  provideDetailHeader,
  provideDetailRail,
} from '@/components/detailRailBridge'
import WorkReportView from '@/views/workreport/index.vue'
import MessagesView from '@/views/messages/index.vue'
import TaskView from '@/views/task/index.vue'
import DemandView from '@/views/demand/index.vue'
import DemandDetailView from '@/views/demand/DemandDetail.vue'
import BaseFillView from '@/views/base-fill/index.vue'
import { MSGS } from '@/data/messages'
import { PT } from '@/permPoints'
import { flushPromises } from './helpers/flushPromises'

const getMock = vi.mocked(get)
const postMock = vi.mocked(post)
const ok = <T,>(data: T): { code: string, message: string, data: T } => ({ code: 'OK', message: 'ok', data })

interface MountedHost {
  app: App
  el: HTMLDivElement
  topbar: TopbarActionsContext
  filterRail: FilterRailContext
  subTabs: SubTabsContext
  detailRail: ReturnType<typeof provideDetailRail>
  detailHeader: ReturnType<typeof provideDetailHeader>
  teardown: () => void
}

async function mountInShell(
  comp: Component,
  route: { name: string, path: string, fullPath?: string, params?: Record<string, string>, query?: Record<string, string> },
  account: { menus: string[], can?: string[], name?: string, role?: string },
): Promise<MountedHost> {
  routeState.name = route.name
  routeState.path = route.path
  routeState.fullPath = route.fullPath ?? route.path
  routeState.params = route.params ?? {}
  routeState.query = route.query ?? {}

  localStorage.setItem('oa-copy.session', JSON.stringify({
    user: 'tester',
    name: account.name ?? '测试员',
    role: account.role ?? '员工',
    menus: account.menus,
    can: account.can ?? [],
  }))

  let topbar!: TopbarActionsContext
  let filterRail!: FilterRailContext
  let subTabs!: SubTabsContext
  let detailRail!: ReturnType<typeof provideDetailRail>
  let detailHeader!: ReturnType<typeof provideDetailHeader>

  const Shell = defineComponent({
    setup() {
      topbar = provideTopbarActions()
      filterRail = provideFilterRail()
      subTabs = provideSubTabs()
      detailRail = provideDetailRail()
      detailHeader = provideDetailHeader()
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
      name: account.name ?? '测试员',
      role: account.role ?? '员工',
      dept: '研发部',
      menus: account.menus,
      can: account.can ?? [],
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
    topbar,
    filterRail,
    subTabs,
    detailRail,
    detailHeader,
    teardown: () => {
      app.unmount()
      el.remove()
      document.body.innerHTML = ''
    },
  }
}

beforeEach(() => {
  getMock.mockReset()
  postMock.mockReset()
  pushMock.mockReset()
  replaceMock.mockReset()
  localStorage.clear()
  MSGS.splice(0)
})

describe('工单 20 个人业务与协作 - 密度底座接入', () => {
  it('workreport: 子页签移入 filterRail scopes（不再注册 subTabs），接入 useTopbarActions / useFilterRail 并隐藏重复 ListPane 顶栏', async () => {
    getMock.mockImplementation((url: string) => {
      if (url.includes('tab=today')) {
        return Promise.resolve(ok({
          periodRange: '2026-12-22 ~ 2026-12-28',
          present: false,
          access: { canViewAll: false, canViewDept: true, canManageWhitelist: false, deptAll: false, deptIds: ['10'] },
        }))
      }
      return Promise.resolve(ok({ rows: [], total: 0, hiddenColumns: [] }))
    })

    const m = await mountInShell(
      WorkReportView,
      { name: 'workreport', path: '/reports' },
      { menus: ['workreport'] },
    )
    try {
      expect(m.subTabs.items.value).toEqual([])
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['mine', 'received', 'dept'])
      expect(m.filterRail.config.value?.activeScope).toBe('mine')
      expect(m.topbar.actions.value.some((a) => a.label === '填报')).toBe(true)
      expect(m.topbar.actions.value.some((a) => a.label === '白名单管理')).toBe(false)
      expect(m.filterRail.config.value).not.toBeNull()
      expect(m.filterRail.config.value?.searchEnabled).toBe(true)
      expect(m.el.querySelector('[data-test="list-pane-top"]')).toBeNull()
      expect(m.el.querySelector('.list-pane-search')).toBeNull()
      expect(m.el.querySelector('[data-test="report-compose-open"]')).toBeNull()
    } finally {
      m.teardown()
    }
  })

  it('messages: 接入 useTopbarActions / useFilterRail，受限账号不可见发布公告且保留 msg-row 锚点', async () => {
    MSGS.push({
      id: 'm1',
      type: '系统',
      title: '测试消息标题',
      body: '测试消息正文',
      at: '刚刚',
      createdAt: '2026-12-29 10:00',
      read: false,
      link: '/tasks',
      to: [],
    })
    getMock.mockResolvedValue(ok({ rows: [] }))

    const m = await mountInShell(
      MessagesView,
      { name: 'messages', path: '/messages' },
      { menus: ['messages'], can: [] },
    )
    try {
      expect(m.topbar.actions.value.some((a) => a.label === '全部已读')).toBe(true)
      expect(m.topbar.actions.value.some((a) => a.label === '发布公告')).toBe(false)
      expect(m.filterRail.config.value).not.toBeNull()
      expect(m.filterRail.config.value?.cols?.map((c) => c.key)).toContain('kind')
      expect(m.el.querySelector('[data-test="msg-row"]')).not.toBeNull()

      // 筛选侧栏搜索与列表双向同步
      m.filterRail.config.value?.onUpdateSearch?.('不存在的关键字')
      await nextTick()
      expect(m.el.querySelector('[data-test="msg-row"]')).toBeNull()

      m.filterRail.config.value?.onClearAll?.()
      await nextTick()
      expect(m.el.querySelector('[data-test="msg-row"]')).not.toBeNull()
    } finally {
      m.teardown()
    }
  })

  it('task: 子页签移入 filterRail scopes（不再注册 subTabs），无 task.manage 隐藏全部任务并保留 taskfocus', async () => {
    getMock.mockResolvedValue(ok({
      rows: [{
        id: 't1', title: '核对报表', description: '', priority: 1, priorityText: '普通',
        initiatorId: '1', initiatorName: '甲', assigneeId: '2', assigneeName: '乙', assigneeDept: '财务部',
        dueAt: '2026-12-30 18:00', status: 1, statusText: '进行中', completedAt: '', completeNote: '',
        retractedAt: '', retractReason: '', createdAt: '2026-12-29 09:00',
        overdue: false, dueSoon: false, self: false, batchNo: '', batchTotal: 1, batchDone: 0, reminders: [],
      }],
      hiddenColumns: [],
      counts: { pending: 1, dueSoon: 0, overdue: 0 },
    }))

    const m = await mountInShell(
      TaskView,
      { name: 'task', path: '/tasks' },
      { menus: ['task'], can: [] },
    )
    try {
      expect(m.subTabs.items.value).toEqual([])
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['recv', 'init'])
      expect(m.filterRail.config.value?.activeScope).toBe('recv')
      expect(m.topbar.actions.value.some((a) => a.label === '刷新')).toBe(true)
      expect(m.topbar.actions.value.some((a) => a.label === '发起任务')).toBe(true)
      expect(m.filterRail.config.value).not.toBeNull()
      expect(m.el.querySelector('[data-taskfocus="t1"]')).not.toBeNull()
    } finally {
      m.teardown()
    }
  })

  it('demand 列表: 前 3 列表签进 filterRail scopes，subTabs 仅保留需求列表与需求统计，切同表视角保留筛选，stats 切换为统计看板筛选', async () => {
    getMock.mockResolvedValue(ok({
      rows: [{
        id: 'd1', code: 'REQ-1', title: '导出需求', category: '报表', priority: 2, priorityText: '高',
        status: 1, statusText: '待受理', submitterName: '张三', handlerName: '李四',
        dueDate: '2026-12-31', overdueVerify: false, proxy: false, submittedAt: '2026-12-29 10:00',
      }],
      total: 1,
      hiddenColumns: [],
    }))

    const m = await mountInShell(
      DemandView,
      { name: 'demand', path: '/demand' },
      { menus: ['demand'], can: [PT['demand.use']] },
    )
    try {
      expect(m.subTabs.items.value.map((t) => t.name)).toEqual(['list', 'stats'])
      expect(m.subTabs.items.value.map((t) => t.title)).toEqual(['需求列表', '需求统计'])
      expect(m.filterRail.config.value?.scopes?.map((s) => s.key)).toEqual(['mine', 'assigned'])
      expect(m.topbar.actions.value.some((a) => a.label === '提交需求')).toBe(true)
      expect(m.topbar.actions.value.some((a) => a.label === '代录')).toBe(false)
      expect(m.filterRail.config.value).not.toBeNull()

      // 注入关键词与列筛选后通过 filterRail.onSelectScope 切换到同表视角 assigned，应保留有效条件
      m.filterRail.config.value?.onUpdateSearch?.('导出')
      m.filterRail.config.value?.onUpdateColFilters?.({ status: { values: ['待受理'] } })
      await flushPromises()
      await nextTick()

      m.filterRail.config.value?.onSelectScope?.('assigned')
      await flushPromises()
      await nextTick()
      expect(m.filterRail.config.value?.activeScope).toBe('assigned')
      expect(m.filterRail.config.value?.search).toBe('导出')
      expect(m.filterRail.config.value?.colFilters?.status).toEqual({ values: ['待受理'] })

      // 切到统计视角，由 DemandStatsPanel 注册月份共享筛选（不再展示列表视角与列筛选）
      const statsTab = m.subTabs.items.value.find((t) => t.name === 'stats')
      expect(statsTab).toBeDefined()
      statsTab?.onSelect?.()
      await flushPromises()
      await nextTick()
      expect(m.filterRail.config.value?.scopes).toBeUndefined()
      expect(m.filterRail.config.value?.sharedLabel).toBe('筛选条件')
      expect(m.filterRail.config.value?.sharedFilters?.map((f) => f.key)).toEqual(['month'])
    } finally {
      m.teardown()
    }
  })

  it('DemandDetail: 接入 useDetailHeader / useDetailRail / useTopbarActions 并保留返回列表链路', async () => {
    getMock.mockResolvedValue(ok({
      rows: [{
        id: 'd1', code: 'REQ-001', title: '优化导出性能', category: '报表', priority: 2, priorityText: '高',
        status: 1, statusText: '待受理', submitterName: '测试员', handlerName: '李四',
        dueDate: '2026-12-31', overdueVerify: false, proxy: false, submittedAt: '2026-12-29 10:00',
        acceptedAt: '', finishedAt: '', verifiedAt: '', closedAt: '', workloadText: '',
        description: '详情描述', handleNote: '', acceptNote: '', closeReason: '',
        attachments: [], logs: [], comments: [],
        ratingSpeed: null, ratingProfessional: null, ratingCommunication: null, ratingOverall: null, ratingAvg: null,
      }],
    }))

    const m = await mountInShell(
      DemandDetailView,
      { name: 'demand-detail', path: '/demand/d1', params: { id: 'd1' } },
      { menus: ['demand'], can: [PT['demand.use']] },
    )
    try {
      expect(m.detailHeader.meta.value?.title).toBe('优化导出性能')
      expect(m.detailHeader.meta.value?.backTo).toBe('/demand')
      expect(m.detailRail.config.value?.items.length).toBeGreaterThanOrEqual(2)
      expect(m.topbar.actions.value.some((a) => a.label === '刷新')).toBe(true)
    } finally {
      m.teardown()
    }
  })

  it('base-fill: 接入 useTopbarActions / useFilterRail 并保留日期范围选择器与填报总览数据', async () => {
    getMock.mockResolvedValue(ok({ rows: [], hiddenColumns: {} }))

    const m = await mountInShell(
      BaseFillView,
      { name: 'base-fill-overview', path: '/base-fill' },
      { menus: ['base'], can: [PT['basetask.member']] },
    )
    try {
      expect(m.topbar.actions.value.some((a) => a.label === '刷新')).toBe(true)
      expect(m.filterRail.config.value).not.toBeNull()
      expect(m.filterRail.config.value?.searchEnabled).toBe(true)
      expect(m.el.querySelector('.iw-fill')).not.toBeNull()
    } finally {
      m.teardown()
    }
  })
})
