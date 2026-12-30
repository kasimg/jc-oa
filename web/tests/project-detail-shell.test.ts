// @vitest-environment jsdom
// 工单 07 验收测试：通用详情页第二竖栏/单行详情顶栏桥接、项目详情 9 栏目定义、日报筛选栏联动与弹窗返回状态保持
import { createPinia, setActivePinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { KeepAlive, computed, createApp, defineComponent, h, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MainLayout from '@/layouts/MainLayout.vue'
import DualRailNav from '@/components/DualRailNav.vue'
import {
  provideDetailHeader,
  provideDetailRail,
  useDetailHeader,
  useDetailRail,
} from '@/components/detailRailBridge'
import { provideFilterRail } from '@/components/filterRailBridge'
import { buildProjectDetailSubTabs } from '@/views/project/projectDetailTabs'
import ProjDailyTab from '@/components/ProjDailyTab.vue'
import { useAuthStore, type Account } from '@/stores/auth'
import type { Project } from '@/data/projects'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function mountComp(comp: unknown, opts?: { props?: Record<string, unknown>; plugins?: unknown[] }): HTMLElement {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(comp as Parameters<typeof createApp>[0], opts?.props)
  app.directive('oa-tip', {})
  for (const p of opts?.plugins ?? []) app.use(p as Parameters<VueApp['use']>[0])
  app.mount(host)
  mounted = { app, host }
  return host
}

function makeAccount(overrides?: Partial<Account>): Account {
  return {
    user: 'admin',
    name: '管理员',
    role: '管理员',
    menus: ['*'],
    can: ['*'],
    ...overrides,
  }
}

beforeEach(() => {
  localStorage.clear()
  setActivePinia(createPinia())
})

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
})

describe('通用详情页第二竖栏与单行详情顶栏桥接 (detailRailBridge)', () => {
  it('详情页注入第二竖栏 9 栏目与单行顶栏标题/状态/返回，切页卸载自动清空', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt(makeAccount())

    const selectedTab = ref('overview')
    const DetailStub = defineComponent({
      name: 'DetailStub',
      setup() {
        useDetailHeader(computed(() => ({
          title: '华东语音标注三期',
          backTo: '/projects',
          badges: [
            { label: '执行中', tone: 'up' },
            { label: '删除审核中', tone: 'warn' },
          ],
        })))
        useDetailRail(computed(() => ({
          items: buildProjectDetailSubTabs(3, 2),
          activeKey: selectedTab.value,
          onSelect: (k: string) => { selectedTab.value = k },
        })))
        return () => h('div', { 'data-test': 'detail-body' }, `active=${selectedTab.value}`)
      },
    })

    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/projects', name: 'projects', component: { template: '<div data-test="list-body">list</div>' }, meta: { title: '项目管理', group: '主业务' } },
        {
          path: '/project/P1',
          name: 'project-detail',
          component: DetailStub,
          meta: { title: '项目详情', group: '主业务', crumb: '项目管理', crumbTo: '/projects', menu: 'projects' },
        },
      ],
    })
    await r.push('/project/P1')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [pinia, r] })
    await nextTick()
    await nextTick()

    // 第一竖栏定位到「项目」
    const primaryRail = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const activePrimary = primaryRail.querySelector('[aria-current="page"]')
    expect(activePrimary?.getAttribute('aria-label')).toBe('项目管理')

    // 第二竖栏渲染项目 9 个栏目
    const secondaryRail = host.querySelector('[data-test="secondary-rail"]') as HTMLElement
    expect(secondaryRail).not.toBeNull()
    const railButtons = [...secondaryRail.querySelectorAll('[data-test="subtab-action-btn"]')]
    expect(railButtons.length).toBe(9)
    expect(railButtons[0].getAttribute('aria-current')).toBe('page')

    // 点击第二竖栏「日报」切换栏目
    const dailyBtn = railButtons.find((el) => el.getAttribute('aria-label')?.startsWith('日报')) as HTMLButtonElement
    expect(dailyBtn).not.toBeNull()
    dailyBtn.click()
    await nextTick()
    expect(selectedTab.value).toBe('daily')
    expect(host.querySelector('[data-test="detail-body"]')?.textContent).toBe('active=daily')
    expect(dailyBtn.getAttribute('aria-current')).toBe('page')

    // 单行顶栏显示实体标题、状态徽标与独立返回
    const crumb = host.querySelector('[data-test="topbar-breadcrumb"]') as HTMLElement
    expect(crumb.textContent).toContain('华东语音标注三期')
    const badges = [...host.querySelectorAll('[data-test="topbar-status-badge"]')].map((el) => el.textContent?.trim())
    expect(badges).toEqual(['执行中', '删除审核中'])

    // 点击独立返回按钮回到 /projects，且不再保留删除审核中徽标
    const backBtn = host.querySelector('[data-test="topbar-back-btn"]') as HTMLButtonElement
    expect(backBtn).not.toBeNull()
    backBtn.click()
    await vi.waitFor(() => {
      expect(r.currentRoute.value.path).toBe('/projects')
    })
    await nextTick()
    expect(host.querySelectorAll('[data-test="topbar-status-badge"]').length).toBe(0)
  })

  it('KeepAlive 失活与激活时自动撤除并恢复详情第二竖栏与顶栏元信息', async () => {
    const showDetail = ref(true)
    const Detail = defineComponent({
      name: 'DetailKeepAlive',
      setup() {
        useDetailHeader(() => ({ title: '项目A', badges: [{ label: '执行中', tone: 'up' }] }))
        useDetailRail(() => ({
          items: buildProjectDetailSubTabs(0, 0),
          activeKey: 'overview',
          onSelect: () => undefined,
        }))
        return () => h('div', 'detail')
      },
    })
    const Other = defineComponent({
      name: 'OtherKeepAlive',
      setup: () => () => h('div', 'other'),
    })

    const host = mountComp(defineComponent({
      setup() {
        const railCtx = provideDetailRail()
        const headerCtx = provideDetailHeader()
        return () => h('div', [
          h('div', { 'data-test': 'meta-title' }, headerCtx.meta.value?.title ?? ''),
          h(DualRailNav, {
            menuGroups: [],
            activeMenuKey: '',
            activeRouteName: railCtx.config.value?.activeKey ?? '',
            subTabs: railCtx.config.value?.items ?? [],
            secondaryCollapsed: false,
            unreadCount: 0,
            supBadge: 0,
          }),
          h(KeepAlive, null, {
            default: () => (showDetail.value ? h(Detail, { key: 'd' }) : h(Other, { key: 'o' })),
          }),
        ])
      },
    }))
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('项目A')
    expect(host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()

    showDetail.value = false
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('')
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()

    showDetail.value = true
    await nextTick()
    expect(host.querySelector('[data-test="meta-title"]')?.textContent).toBe('项目A')
    expect(host.querySelector('[data-test="secondary-rail"]')).not.toBeNull()
  })
})

describe('项目详情 9 栏目定义 (projectDetailTabs)', () => {
  it('返回 9 个栏目，短名称 ≤ 4 字，且日报与结算申请带动态计数', () => {
    const tabs = buildProjectDetailSubTabs(5, 3)
    expect(tabs.map((t) => t.name)).toEqual([
      'overview', 'daily', 'pricing', 'parties', 'basetasks', 'baseInternalSettle', 'settle', 'members', 'logs',
    ])
    for (const t of tabs) {
      expect(t.shortLabel.length).toBeGreaterThan(0)
      expect(t.shortLabel.length).toBeLessThanOrEqual(4)
    }
    expect(tabs.find((t) => t.name === 'daily')?.title).toBe('日报 · 5 天')
    expect(tabs.find((t) => t.name === 'settle')?.title).toBe('结算申请 · 3')

    const zeroTabs = buildProjectDetailSubTabs(0, 0)
    expect(zeroTabs.find((t) => t.name === 'daily')?.title).toBe('日报')
    expect(zeroTabs.find((t) => t.name === 'settle')?.title).toBe('结算申请')
  })
})

describe('日报页签接入左侧筛选栏与弹窗返回状态保持 (ProjDailyTab)', () => {
  it('向 filterRailBridge 注册关键词与列筛选；打开居中明细弹窗再关闭后保留原筛选', async () => {
    const pinia = createPinia()
    setActivePinia(pinia)
    useAuthStore().adopt(makeAccount())

    const project = {
      id: 'P1',
      name: '测试项目',
      daily: [
        { date: '2026-12-28', sup: '__ALL__', by: '测试人', quality: 95, remark: '', items: [{ type: '语音标注', unit: '小时', qty: 100 }], heads: { 标注: 10 } },
        { date: '2026-12-27', sup: '__ALL__', by: '测试人', quality: 90, remark: '', items: [{ type: '语音标注', unit: '小时', qty: 50 }], heads: { 标注: 5 } },
      ],
      parties: [{ sup: 'S1', est: 100 }],
      pricing: [{ stage: '标注', type: '语音标注', unit: '小时', price: 10 }],
    } as unknown as Project

    const filterCtxHolder: { ctx: ReturnType<typeof provideFilterRail> | null } = { ctx: null }
    const host = mountComp(defineComponent({
      setup() {
        filterCtxHolder.ctx = provideFilterRail()
        return () => h(ProjDailyTab, { project })
      },
    }), { plugins: [pinia] })
    await nextTick()

    expect(filterCtxHolder.ctx?.config.value).not.toBeNull()
    expect(filterCtxHolder.ctx?.config.value?.cols?.map((c) => c.key)).toEqual(['date', 'qty', 'rate', 'people'])

    // 通过左侧筛选栏桥接设置关键词，表格仅剩匹配行
    filterCtxHolder.ctx?.config.value?.onUpdateSearch?.('2026-12-28')
    await nextTick()
    expect(host.textContent).toContain('2026-12-28')
    expect(host.textContent).not.toContain('2026-12-27')

    // 点日期打开居中明细弹窗，关闭后筛选词与结果仍保持
    const dateBtn = [...host.querySelectorAll('button')].find((b) => b.textContent?.trim() === '2026-12-28') as HTMLButtonElement
    dateBtn.click()
    await nextTick()
    expect(document.body.textContent).toContain('日报明细 · 2026-12-28')

    const closeBtn = [...document.body.querySelectorAll('button')].find((b) => b.textContent?.trim() === '关闭') as HTMLButtonElement
    closeBtn.click()
    await nextTick()
    expect(filterCtxHolder.ctx?.config.value?.search).toBe('2026-12-28')
    expect(host.textContent).toContain('2026-12-28')
    expect(host.textContent).not.toContain('2026-12-27')
  })
})
