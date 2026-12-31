// @vitest-environment jsdom
// 工单 09 TDD 集成测试：批次 A（员工中心 / 我的资产 / 接入密钥 / 基地任务面板）
// 验证在 MainLayout 提供筛选栏/二级竖栏上下文时：
// 1) 内容区零残留旧页签条（Tabs / PageTabs）与重复搜索框；
// 2) 搜索、数据视角与共享条件全部收口至左侧 FilterRail 且联动真实生效。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const { getMock, postMock } = vi.hoisted(() => ({
  getMock: vi.fn(),
  postMock: vi.fn(),
}))

vi.mock('@/api/http', () => ({
  get: getMock,
  post: postMock,
}))

import { createPinia, setActivePinia } from 'pinia'
import { createApp, defineComponent, h, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideSubTabs } from '@/components/subTabsBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { vOaTip } from '@/components/oaTip'
import MineView from '@/views/mine/index.vue'
import MyAssetPanel from '@/components/MyAssetPanel.vue'
import MyAiKeyPanel from '@/components/MyAiKeyPanel.vue'
import BaseDailiesPanel from '@/views/base-task/BaseDailiesPanel.vue'
import BaseMembersPanel from '@/views/base-task/BaseMembersPanel.vue'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'
const apps: VueApp[] = []
const hosts: HTMLElement[] = []

const ok = <T,>(data: T) => ({ code: 'OK', message: 'ok', data })

function writeSession(menus: string[] = [], can: string[] = []) {
  localStorage.setItem(SESSION_KEY, JSON.stringify({
    user: 'emp1',
    name: '普通员工',
    role: '员工',
    menus,
    can,
  }))
}

async function mountWithBridges(
  Comp: unknown,
  path: string,
  props: Record<string, unknown> = {},
) {
  writeSession()
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/mine', name: 'mine', component: MineView },
      { path: '/base-task/:id', name: 'base-task', component: { render: () => null } },
    ],
  })
  await router.push(path)
  await router.isReady()

  const ctx = {
    subTabs: null as ReturnType<typeof provideSubTabs> | null,
    filterRail: null as ReturnType<typeof provideFilterRail> | null,
    topbar: null as ReturnType<typeof provideTopbarActions> | null,
  }
  const Wrapper = defineComponent({
    setup() {
      ctx.subTabs = provideSubTabs()
      ctx.filterRail = provideFilterRail()
      ctx.topbar = provideTopbarActions()
      return () => h(Comp as never, props)
    },
  })
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(Wrapper)
  app.use(pinia)
  app.use(router)
  app.directive('oa-tip', vOaTip)
  app.mount(host)
  apps.push(app)
  hosts.push(host)
  await flushPromises()
  await nextTick()
  return { host, app, router, ctx }
}

describe('工单 09 · 批次 A 残留页签与搜索框清零收口', () => {
  beforeEach(() => {
    localStorage.clear()
    getMock.mockReset()
    postMock.mockReset()
    getMock.mockResolvedValue(ok({ rows: { total: 0, page: 1, size: 50, rows: [] } }))
  })

  afterEach(() => {
    while (apps.length) apps.pop()?.unmount()
    while (hosts.length) hosts.pop()?.remove()
    document.body.innerHTML = ''
  })

  it('员工中心审批签在主框架下不渲染内容区二级 Tabs，待我审批/我发起的收归 FilterRail 数据视角', async () => {
    const { host, router, ctx } = await mountWithBridges(MineView, '/mine?tab=approval&sub=todo')

    expect(host.querySelector('.page-tabs')).toBeNull()
    expect(host.querySelector('.tabs')).toBeNull()
    expect(host.querySelector('[role="tablist"]')).toBeNull()
    expect(ctx.filterRail!.config.value?.scopes?.map((s) => s.label)).toEqual(['待我审批', '我发起的'])
    expect(ctx.filterRail!.config.value?.activeScope).toBe('todo')

    ctx.filterRail!.config.value?.onSelectScope?.('mine')
    await flushPromises()
    await nextTick()
    expect(router.currentRoute.value.query).toEqual({ tab: 'approval', sub: 'mine' })
    expect(ctx.filterRail!.config.value?.activeScope).toBe('mine')
  })

  it('MyAssetPanel 接入 useFilterRail 后内容区无残留搜索框且经 FilterRail 关键词筛选生效', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url === '/asset/self') {
        return ok({
          rows: [
            { id: 'ZC-001', name: '笔记本电脑', cat: 'it', projectName: 'Alpha', status: 'in_use', logs: [] },
            { id: 'ZC-002', name: '人体工学椅', cat: 'office', projectName: 'Beta', status: 'in_use', logs: [] },
          ],
        })
      }
      return ok({ rows: [] })
    })

    const { host, ctx } = await mountWithBridges(MyAssetPanel, '/mine?tab=asset')
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
    expect(host.querySelector('input[type="search"], input[placeholder*="搜编号"]')).toBeNull()
    expect(host.textContent).toContain('笔记本电脑')
    expect(host.textContent).toContain('人体工学椅')

    ctx.filterRail!.config.value?.onUpdateSearch?.('笔记本')
    await flushPromises()
    await nextTick()
    expect(host.textContent).toContain('笔记本电脑')
    expect(host.textContent).not.toContain('人体工学椅')
  })

  it('MyAiKeyPanel 接入 useFilterRail 后内容区无残留搜索框且经 FilterRail 关键词筛选生效', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url === '/aiKeys') {
        return ok({
          keys: [
            { id: 'k1', name: '办公助手A', createdAt: '2026-12-01 10:00', expiresAt: '2027-12-01 10:00', lastUsedAt: '', revokedAt: '' },
            { id: 'k2', name: '报销机器人B', createdAt: '2026-12-02 10:00', expiresAt: '2027-12-02 10:00', lastUsedAt: '', revokedAt: '' },
          ],
        })
      }
      return ok({ rows: [] })
    })

    const { host, ctx } = await mountWithBridges(MyAiKeyPanel, '/mine?tab=aikey')
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
    expect(host.querySelector('input[type="search"], input[placeholder*="搜密钥"]')).toBeNull()
    expect(host.textContent).toContain('办公助手A')
    expect(host.textContent).toContain('报销机器人B')

    ctx.filterRail!.config.value?.onUpdateSearch?.('报销')
    await flushPromises()
    await nextTick()
    expect(host.textContent).not.toContain('办公助手A')
    expect(host.textContent).toContain('报销机器人B')
  })

  it('BaseMembersPanel 接入 useFilterRail 后内容区无残留搜索框且筛选生效', async () => {
    const detail = {
      task: { id: 't1', baseId: 'b1', comboText: '件', floorQty: '0', status: 1 },
      members: [
        { id: 'm1', empId: 'e1', empName: '张三', joinDate: '2026-12-01', quitDate: '', active: true },
        { id: 'm2', empId: 'e2', empName: '李四', joinDate: '2026-12-02', quitDate: '', active: true },
      ],
      settles: [],
      settleLogs: [],
    }
    const { host, ctx } = await mountWithBridges(BaseMembersPanel, '/base-task/t1', {
      taskId: 't1',
      detail,
      canMember: true,
      running: true,
    })

    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
    expect(host.querySelector('input[type="search"], input[placeholder*="搜成员"]')).toBeNull()
    expect(host.textContent).toContain('张三')
    expect(host.textContent).toContain('李四')

    ctx.filterRail!.config.value?.onUpdateSearch?.('李四')
    await flushPromises()
    await nextTick()
    expect(host.textContent).not.toContain('张三')
    expect(host.textContent).toContain('李四')
  })

  it('BaseDailiesPanel 接入 useFilterRail 后内容区无残留搜索框与月份外置框且关键词筛选生效', async () => {
    getMock.mockImplementation(async (url: string) => {
      if (url.startsWith('/base/task-dailies')) {
        return ok({
          rows: [
            { id: 'd1', empId: 'e1', empName: '王五', reportDate: '2026-12-10', qty: '12' },
            { id: 'd2', empId: 'e2', empName: '赵六', reportDate: '2026-12-11', qty: '8' },
          ],
        })
      }
      return ok({ rows: [] })
    })

    const detail = {
      task: { id: 't1', baseId: 'b1', comboText: '件', floorQty: '0', status: 1 },
      members: [],
      settles: [],
      settleLogs: [],
    }
    const { host, ctx } = await mountWithBridges(BaseDailiesPanel, '/base-task/t1', {
      taskId: 't1',
      detail,
      canMember: true,
      running: true,
    })

    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
    expect(ctx.filterRail!.config.value?.sharedFilters?.some((s) => s.key === 'ym')).toBe(true)
    expect(host.querySelector('input[type="search"], input[placeholder*="搜填报人"]')).toBeNull()
    expect(host.textContent).toContain('王五')
    expect(host.textContent).toContain('赵六')

    ctx.filterRail!.config.value?.onUpdateSearch?.('赵六')
    await flushPromises()
    await nextTick()
    expect(host.textContent).not.toContain('王五')
    expect(host.textContent).toContain('赵六')
  })
})
