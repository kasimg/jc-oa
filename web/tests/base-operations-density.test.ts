// @vitest-environment jsdom
// 工单 10 TDD 行为测试：基地管理 / 基地详情 / 基地任务详情 / 基地日报 / 基地经营
// 覆盖：useSubTabs、useDetailRail、useDetailHeader、useFilterRail、useTopbarActions 接线，
// 以及从项目或基地两条路径进入基地任务详情时正确返回各自来源、权限隔离与无重复横签。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [] } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
}))

import { createPinia, setActivePinia } from 'pinia'
import { createApp, defineComponent, h, nextTick, type App as VueApp } from 'vue'
import { provideDetailHeader, provideDetailRail } from '@/components/detailRailBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideSubTabs } from '@/components/subTabsBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { vOaTip } from '@/components/oaTip'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'
import { BASE_ROWS, BASE_TASK_ROWS, BASE_TASK_STATES } from '@/data/base'
import { OPERATING_BASES, OPERATING_ROSTER } from '@/data/baseOperating'
import { SELF_BASE_TASKS } from '@/data/baseDaily'
import { flushPromises } from './helpers/flushPromises'

const routeState = {
  name: 'base',
  path: '/bases',
  fullPath: '/bases',
  params: {} as Record<string, string>,
  query: {} as Record<string, string>,
}
const pushMock = vi.fn()
const replaceMock = vi.fn()

vi.mock('vue-router', async () => {
  const actual = await vi.importActual<typeof import('vue-router')>('vue-router')
  return {
    ...actual,
    useRoute: () => routeState,
    useRouter: () => ({ push: pushMock, replace: replaceMock, back: vi.fn() }),
    RouterLink: defineComponent({
      props: { to: { type: [String, Object], default: '' } },
      setup(_, { slots }) {
        return () => h('a', slots.default?.())
      },
    }),
  }
})

vi.mock('@/data/base', async () => {
  const actual = await vi.importActual<typeof import('@/data/base')>('@/data/base')
  return {
    ...actual,
    loadBases: vi.fn(async () => true),
    loadBaseTasks: vi.fn(async () => true),
    fetchBaseTaskDetail: vi.fn(async (id: string) => ({
      task: {
        id,
        projectCode: 'P001',
        projectName: '测试项目',
        baseId: 'B1',
        baseName: '华东基地',
        title: '标注任务 A',
        leaderEmpId: 'E1',
        leaderName: '张三',
        comboText: '图文标注',
        estQty: '1000',
        floorQty: '50',
        remark: '备注信息',
        status: actual.BASE_TASK_STATES.running,
        statusText: '进行中',
        memberCount: 2,
        settledMonths: 1,
        createdAt: '2026-01-01',
      },
      members: [],
      dailies: [],
      settles: [],
      settleLogs: [],
    })),
  }
})

vi.mock('@/data/baseOperating', async () => {
  const actual = await vi.importActual<typeof import('@/data/baseOperating')>('@/data/baseOperating')
  return {
    ...actual,
    loadOperatingBases: vi.fn(async () => true),
    loadOperatingRoster: vi.fn(async () => true),
  }
})

vi.mock('@/data/baseDaily', async () => {
  const actual = await vi.importActual<typeof import('@/data/baseDaily')>('@/data/baseDaily')
  return {
    ...actual,
    loadSelfBaseTasks: vi.fn(async () => true),
  }
})

vi.mock('@/data/org', async () => {
  const actual = await vi.importActual<typeof import('@/data/org')>('@/data/org')
  return {
    ...actual,
    ensureOrgBoot: vi.fn(async () => true),
    deptPathText: () => '华东分公司',
  }
})

vi.mock('@/data/attendance', async () => {
  const actual = await vi.importActual<typeof import('@/data/attendance')>('@/data/attendance')
  return {
    ...actual,
    ensureAttendanceBoot: vi.fn(async () => true),
  }
})

const apps: VueApp[] = []
const hosts: HTMLElement[] = []

const SESSION_KEY = 'oa-copy.session'

function writeSession(points: string[]) {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'admin',
    name: '管理员',
    role: '管理员',
    menus: ['base', 'base-operating', 'base-daily', 'projects'],
    can: points,
  }))
}

function mountWithBridges(Comp: unknown, points: string[] = [], props: Record<string, unknown> = {}) {
  writeSession(points)
  const pinia = createPinia()
  setActivePinia(pinia)
  const ctx = {
    subTabs: null as ReturnType<typeof provideSubTabs> | null,
    detailRail: null as ReturnType<typeof provideDetailRail> | null,
    detailHeader: null as ReturnType<typeof provideDetailHeader> | null,
    filterRail: null as ReturnType<typeof provideFilterRail> | null,
    topbar: null as ReturnType<typeof provideTopbarActions> | null,
  }
  const Wrapper = defineComponent({
    setup() {
      ctx.subTabs = provideSubTabs()
      ctx.detailRail = provideDetailRail()
      ctx.detailHeader = provideDetailHeader()
      ctx.filterRail = provideFilterRail()
      ctx.topbar = provideTopbarActions()
      return () => h(Comp as never, props)
    },
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(Wrapper)
  app.use(pinia)
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  apps.push(app)
  hosts.push(host)
  return { host, app, ctx, auth: useAuthStore() }
}

import BaseList from '@/views/base/index.vue'
import BaseDetail from '@/views/base/detail.vue'
import BaseTaskDetail from '@/views/base-task/index.vue'
import BaseOperating from '@/views/base-operating/index.vue'
import BaseDaily from '@/views/base-daily/index.vue'

describe('工单 10 · 基地管理与基地经营密度改造', () => {
  beforeEach(() => {
    pushMock.mockReset()
    replaceMock.mockReset()
    routeState.params = {}
    routeState.query = {}
    BASE_ROWS.splice(0, BASE_ROWS.length, {
      id: 'B1',
      baseName: '华东基地',
      code: 'HD-01',
      deptId: 'D1',
      status: 1,
      statusText: '启用',
      operatingEnabled: true,
      runningTasks: 2,
      remark: '主力基地',
    } as never)
    BASE_TASK_ROWS.splice(0, BASE_TASK_ROWS.length, {
      id: 'T1',
      projectCode: 'P001',
      projectName: '测试项目',
      baseId: 'B1',
      baseName: '华东基地',
      title: '标注任务 A',
      leaderName: '张三',
      comboText: '图文标注',
      floorQty: '50',
      memberCount: 2,
      settledMonths: 1,
      status: BASE_TASK_STATES.running,
      statusText: '进行中',
    } as never)
    OPERATING_BASES.splice(0, OPERATING_BASES.length, {
      id: 'B1',
      baseName: '华东基地',
      code: 'HD-01',
      deptId: 'D1',
      status: 1,
    } as never)
    OPERATING_ROSTER.splice(0, OPERATING_ROSTER.length)
    SELF_BASE_TASKS.splice(0, SELF_BASE_TASKS.length)
  })

  afterEach(() => {
    while (apps.length) apps.pop()?.unmount()
    while (hosts.length) hosts.pop()?.remove()
  })

  it('base/index.vue 接入二级竖栏、顶栏动作与筛选栏，并隐藏重复横向页签', async () => {
    const { host, ctx } = mountWithBridges(BaseList, [PT['base.edit'], PT['basetask.member']])
    await flushPromises()
    await nextTick()

    expect(ctx.subTabs!.items.value.map((i) => i.title)).toEqual(['基地列表', '任务列表'])
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toEqual(
      expect.arrayContaining(['填报总览', '刷新', '新建基地']),
    )
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchPlaceholder).toContain('基地')
    expect(host.querySelector('.page-tabs')).toBeNull()

    // 切换到任务列表后，由 BaseTaskListPanel 接管筛选栏，顶栏刷新切为面板刷新
    const taskTab = ctx.subTabs!.items.value.find((i) => i.title === '任务列表')
    taskTab?.onSelect?.()
    await nextTick()
    await flushPromises()
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchPlaceholder).toContain('任务')
  })

  it('base/detail.vue 接入详情顶栏、详情竖栏、顶栏动作，概览不占筛选栏而任务签接入筛选栏', async () => {
    routeState.name = 'base-detail'
    routeState.path = '/bases/B1'
    routeState.params = { id: 'B1' }
    const { ctx } = mountWithBridges(BaseDetail, [PT['base.edit'], PT['basetask.member']])
    await flushPromises()
    await nextTick()

    expect(ctx.detailHeader!.meta.value?.title).toBe('华东基地')
    expect(ctx.detailHeader!.meta.value?.backTo).toBe('/bases')
    expect(ctx.detailRail!.config.value?.items.map((i) => i.title)).toEqual(['概览', '任务'])
    expect(ctx.filterRail!.config.value).toBeNull()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toEqual(
      expect.arrayContaining(['填报总览', '维护基础信息', '刷新']),
    )

    // 切到任务签后激活筛选栏
    ctx.detailRail!.config.value?.onSelect('tasks')
    await nextTick()
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchPlaceholder).toContain('任务')
  })

  it('base-task/index.vue 接入详情顶栏/竖栏/顶栏动作，并按项目或基地来源返回对应路径', async () => {
    routeState.name = 'base-task-detail'
    routeState.path = '/base-task/T1'
    routeState.params = { id: 'T1' }
    routeState.query = { from: 'project', projectCode: 'P001' }

    const m1 = mountWithBridges(BaseTaskDetail, [PT['basetask.manage'], PT['basetask.member']])
    await flushPromises()
    await nextTick()
    await flushPromises()
    expect(m1.ctx.detailHeader!.meta.value?.backTo).toBe('/project/P001')
    expect(m1.ctx.detailRail!.config.value?.items.map((i) => i.title)).toEqual(['概览', '成员', '日报', '月度量结'])
    expect(m1.ctx.topbar!.actions.value.map((i) => i.label)).toContain('刷新')
    m1.app.unmount()

    // 基地来源返回 /bases/B1
    routeState.query = { from: 'base', baseId: 'B1' }
    const m2 = mountWithBridges(BaseTaskDetail, [PT['basetask.manage'], PT['basetask.member']])
    await flushPromises()
    await nextTick()
    expect(m2.ctx.detailHeader!.meta.value?.backTo).toBe('/bases/B1')
    m2.app.unmount()

    // 无来源回落 /bases
    routeState.query = {}
    const m3 = mountWithBridges(BaseTaskDetail, [PT['basetask.manage'], PT['basetask.member']])
    await flushPromises()
    await nextTick()
    expect(m3.ctx.detailHeader!.meta.value?.backTo).toBe('/bases')
  })

  it('base-operating/index.vue 接入二级竖栏与权限裁剪，花名册激活筛选栏、其他页签不占用筛选栏', async () => {
    routeState.name = 'base-operating'
    routeState.path = '/base-operating'
    const { ctx } = mountWithBridges(BaseOperating, [PT['baseoperating.view']])
    await flushPromises()
    await nextTick()

    // 仅 baseoperating.view 不应看到「基地薪酬」
    const titles = ctx.subTabs!.items.value.map((i) => i.title)
    expect(titles).toContain('基地花名册')
    expect(titles).toContain('经营台账')
    expect(titles).not.toContain('基地薪酬')
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toContain('刷新')
    expect(ctx.filterRail!.config.value).not.toBeNull()

    // 切到经营台账后，宿主筛选栏释放
    const ledgerTab = ctx.subTabs!.items.value.find((i) => i.title === '经营台账')
    ledgerTab?.onSelect?.()
    await nextTick()
    expect(ctx.filterRail!.config.value).toBeNull()
  })

  it('base-daily/index.vue 接入筛选栏与顶栏动作', async () => {
    routeState.name = 'base-daily'
    routeState.path = '/base-daily'
    const { ctx } = mountWithBridges(BaseDaily, [])
    await flushPromises()
    await nextTick()

    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchPlaceholder).toContain('任务')
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toEqual(
      expect.arrayContaining(['刷新', '保存日报']),
    )
  })
})
