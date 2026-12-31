// @vitest-environment jsdom
// 工单 19 TDD 行为测试：员工中心与审批中心
// 覆盖：
// 1) 无普通菜单权限的员工仍可进入 /mine 员工中心并看到 5 个二级竖栏目的地与对应顶栏动作；
// 2) 审批中心区分功能栏目（useSubTabs: 审批单据 / 流程设计 / 审批记录）与同表数据视角
//    （useFilterRail scopes: 待我审批 / 我发起的 / 已处理），切换视角保留各视角筛选并释放非单据签筛选栏；
// 3) MyTodoPanel / MyRequestsPanel 接入 useFilterRail 并在提供筛选栏上下文时隐藏表内重复搜索条。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('@/api/http', () => ({
  get: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: { rows: [], total: 0 } }),
  post: vi.fn().mockResolvedValue({ code: 'OK', message: 'ok', data: {} }),
}))

import { createPinia, setActivePinia } from 'pinia'
import { createApp, defineComponent, h, nextTick, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { provideFilterRail } from '@/components/filterRailBridge'
import { provideSubTabs } from '@/components/subTabsBridge'
import { provideTopbarActions } from '@/components/topbarActionsBridge'
import { vOaTip } from '@/components/oaTip'
import MineView from '@/views/mine/index.vue'
import ApprovalView from '@/views/approval/index.vue'
import MyTodoPanel from '@/components/MyTodoPanel.vue'
import MyRequestsPanel from '@/components/MyRequestsPanel.vue'
import { PT } from '@/permPoints'
import { flushPromises } from './helpers/flushPromises'

const SESSION_KEY = 'oa-copy.session'
const apps: VueApp[] = []
const hosts: HTMLElement[] = []

function writeSession(menus: string[], can: string[]) {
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
  menus: string[] = [],
  can: string[] = [],
) {
  writeSession(menus, can)
  const pinia = createPinia()
  setActivePinia(pinia)
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/mine', name: 'mine', component: MineView },
      { path: '/approval', name: 'approval', component: ApprovalView },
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
      return () => h(Comp as never)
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

describe('工单 19 · 员工中心与审批中心密度改造', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  afterEach(() => {
    while (apps.length) apps.pop()?.unmount()
    while (hosts.length) hosts.pop()?.remove()
  })

  it('无普通菜单权限的员工可进入员工中心，并经二级竖栏与顶栏动作切换各自助功能', async () => {
    const { host, ctx } = await mountWithBridges(MineView, '/mine?tab=attendance', [], [])

    const titles = ctx.subTabs!.items.value.map((i) => i.title)
    expect(titles.length).toBe(5)
    expect(host.querySelector('.page-tabs')).toBeNull()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toContain('刷新')

    // 切到审批签后，顶栏切换为「发起审批」
    const approvalTab = ctx.subTabs!.items.value.find((i) => i.title === '审批')
    expect(approvalTab).toBeTruthy()
    approvalTab?.onSelect?.()
    await flushPromises()
    await nextTick()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toContain('发起审批')

    // 切到资产签后，顶栏切换为「领用」「租借」
    const assetTab = ctx.subTabs!.items.value.find((i) => i.title === '我的资产')
    assetTab?.onSelect?.()
    await flushPromises()
    await nextTick()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toEqual(
      expect.arrayContaining(['领用', '租借']),
    )

    // 切到密钥签后，顶栏切换为「新建密钥」
    const aiKeyTab = ctx.subTabs!.items.value.find((i) => i.title === '接入密钥')
    aiKeyTab?.onSelect?.()
    await flushPromises()
    await nextTick()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toContain('新建密钥')
  })

  it('审批中心将功能栏目放入二级竖栏、将待我审批/我发起的/已处理作为筛选栏视角', async () => {
    const { host, ctx } = await mountWithBridges(
      ApprovalView,
      '/approval',
      ['approval'],
      [PT['approval.form.backfill']],
    )

    expect(ctx.subTabs!.items.value.map((i) => i.title)).toEqual(['审批单据', '流程设计', '审批记录'])
    expect(host.querySelector('.page-tabs')).toBeNull()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toEqual(
      expect.arrayContaining(['发起审批']),
    )

    // 默认在「审批单据」→ 筛选栏上半区展示 3 个数据视角
    expect(ctx.filterRail!.config.value).not.toBeNull()
    expect(ctx.filterRail!.config.value?.scopes?.map((s) => s.label)).toEqual([
      '待我审批',
      '我发起的',
      '已处理',
    ])
    expect(ctx.filterRail!.config.value?.activeScope).toBe('todo')

    // 切换视角到「我发起的」，更新关键词后切回「待我审批」再切回，各自筛选保持独立
    ctx.filterRail!.config.value?.onSelectScope?.('mine')
    await nextTick()
    expect(ctx.filterRail!.config.value?.activeScope).toBe('mine')
    ctx.filterRail!.config.value?.onUpdateSearch?.('请假')
    await nextTick()
    ctx.filterRail!.config.value?.onSelectScope?.('todo')
    await nextTick()
    expect(ctx.filterRail!.config.value?.search).toBe('')
    ctx.filterRail!.config.value?.onSelectScope?.('mine')
    await nextTick()
    expect(ctx.filterRail!.config.value?.search).toBe('请假')

    // 管理员在「我发起的」视角保留「我发起的 / 全部人员」范围切换按钮
    const scopeButtons = [...host.querySelectorAll<HTMLButtonElement>('[aria-label="审批范围"] button')]
    expect(scopeButtons.map((b) => b.textContent?.trim())).toEqual(['我发起的', '全部人员'])

    // 切到「审批记录」后由 FlowRecPanel 接管筛选栏（全部记录 / 只看我经手的）并更新顶栏动作
    const flowRecTab = ctx.subTabs!.items.value.find((i) => i.title === '审批记录')
    flowRecTab?.onSelect?.()
    await flushPromises()
    await nextTick()
    expect(ctx.filterRail!.config.value?.scopes?.map((s) => s.label)).toEqual([
      '全部记录',
      '只看我经手的',
    ])
    expect(ctx.filterRail!.config.value?.activeScope).toBe('all')
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
    expect(host.querySelector('.list-pane-top')).toBeNull()
    expect(ctx.topbar!.actions.value.map((i) => i.label)).toContain('导出')

    // 切到「流程设计」后由 ApprovalTemplateList 接管筛选栏（全部模板 / 启用中 / 已停用）
    const designTab = ctx.subTabs!.items.value.find((i) => i.title === '流程设计')
    designTab?.onSelect?.()
    await flushPromises()
    await nextTick()
    expect(ctx.filterRail!.config.value?.scopes?.map((s) => s.label)).toEqual([
      '全部模板',
      '启用中',
      '已停用',
    ])
    expect(ctx.filterRail!.config.value?.activeScope).toBe('all')
    expect(ctx.filterRail!.config.value?.searchEnabled).toBe(true)
  })

  it('MyTodoPanel 与 MyRequestsPanel 接入 useFilterRail 且隐藏表内重复搜索条', async () => {
    const todo = await mountWithBridges(MyTodoPanel, '/mine?tab=approval&sub=todo', [], [])
    expect(todo.ctx.filterRail!.config.value).not.toBeNull()
    expect(todo.ctx.filterRail!.config.value?.searchPlaceholder).toContain('事由')
    expect(todo.host.querySelector('.list-pane-top')).toBeNull()
    todo.app.unmount()

    const mine = await mountWithBridges(MyRequestsPanel, '/mine?tab=approval&sub=mine', [], [])
    expect(mine.ctx.filterRail!.config.value).not.toBeNull()
    expect(mine.ctx.filterRail!.config.value?.searchPlaceholder).toContain('事由')
    expect(mine.host.querySelector('.list-pane-top')).toBeNull()
  })
})
