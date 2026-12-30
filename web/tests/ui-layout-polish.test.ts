// @vitest-environment jsdom
// UI 优化验收测试（全宽内容区 / 冗余标题去重与动作并入页签行 / 中心子页面包屑三级 / 侧边栏折叠与持久化）
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick, ref, type App as VueApp } from 'vue'
import { createMemoryHistory, createRouter } from 'vue-router'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import MainLayout from '@/layouts/MainLayout.vue'
import PageHeader from '@/components/PageHeader.vue'
import PageTabs from '@/components/PageTabs.vue'
import CenterTabs from '@/components/CenterTabs.vue'
import {
  PORTAL_RAIL_COLLAPSED_KEY,
  RAIL_COLLAPSED_KEY,
  readRailCollapsed,
  writeRailCollapsed,
} from '@/layouts/railCollapse'
import { router as appRouter } from '@/router'

const WEB_ROOT = join(process.cwd())
const read = (rel: string): string => readFileSync(join(WEB_ROOT, rel), 'utf8')

let mounted: { app: VueApp; host: HTMLElement } | null = null

function mountComp(comp: unknown, opts?: { props?: Record<string, unknown>; plugins?: unknown[] }): HTMLElement {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(comp as Parameters<typeof createApp>[0], opts?.props)
  app.directive('oa-tip', {})
  if (!opts?.plugins?.length) {
    app.component('RouterLink', defineComponent({
      props: { to: { type: String, default: '' } },
      setup(props, { slots, attrs }) {
        return () => h('a', { ...attrs, href: props.to }, slots.default?.())
      },
    }))
  }
  for (const p of opts?.plugins ?? []) app.use(p as Parameters<VueApp['use']>[0])
  app.mount(host)
  mounted = { app, host }
  return host
}

afterEach(() => {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
})

describe('侧边栏折叠持久化 (railCollapse)', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('默认展开（false），写入后按主站/门户各自独立键持久化', () => {
    expect(readRailCollapsed()).toBe(false)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(false)

    writeRailCollapsed(true)
    expect(readRailCollapsed()).toBe(true)
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(false)

    writeRailCollapsed(true, PORTAL_RAIL_COLLAPSED_KEY)
    expect(readRailCollapsed(PORTAL_RAIL_COLLAPSED_KEY)).toBe(true)
    expect(localStorage.getItem(PORTAL_RAIL_COLLAPSED_KEY)).toBe('1')

    writeRailCollapsed(false)
    expect(readRailCollapsed()).toBe(false)
  })
})

describe('MainLayout 侧边栏折叠交互与面包屑无分组兜底', () => {
  beforeEach(() => {
    localStorage.clear()
  })

  it('点击顶栏最左侧折叠按钮可切换双栏折叠态并写入 localStorage；无 meta.group 路由不渲染前导 /', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/lab', name: 'lab', component: { template: '<div>lab</div>' }, meta: { title: '组件工作台' } },
      ],
    })
    await r.push('/lab')
    await r.isReady()

    const host = mountComp(MainLayout, { plugins: [createPinia(), r] })
    await nextTick()

    const primary = host.querySelector('[data-test="primary-rail"]') as HTMLElement
    const btn = host.querySelector('[data-test="rail-collapse-btn"]') as HTMLButtonElement
    expect(primary).not.toBeNull()
    expect(btn).not.toBeNull()
    expect(host.querySelector('[data-test="secondary-rail"]')).toBeNull()
    expect(btn.getAttribute('aria-expanded')).toBe('true')

    // /lab 无 meta.group：面包屑直接显示「组件工作台」，无前导 /
    const crumb = host.querySelector('header .text-ink-3')?.textContent?.trim()
    expect(crumb).toBe('组件工作台')

    btn.click()
    await nextTick()
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(btn.getAttribute('aria-expanded')).toBe('false')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('1')

    btn.click()
    await nextTick()
    expect(host.querySelector('[data-test="primary-rail"]')).not.toBeNull()
    expect(btn.getAttribute('aria-expanded')).toBe('true')
    expect(localStorage.getItem(RAIL_COLLAPSED_KEY)).toBe('0')
  })

  it('MainLayout 与 PortalLayout 全宽展示（无 max-w-[1520px] 限宽）', () => {
    const main = read('src/layouts/MainLayout.vue')
    const portal = read('portal/src/PortalLayout.vue')
    expect(main).not.toContain('max-w-[1520px]')
    expect(portal).not.toContain('max-w-[1520px]')
    expect(main).toContain('class="w-full"')
    expect(portal).toContain('class="w-full"')
  })
})

describe('中心子页面包屑三级补齐', () => {
  it('子页名与中心名不同时补齐 crumb 与 crumbTo；相同时自动去重不填 crumb', () => {
    const board = appRouter.getRoutes().find((r) => r.name === 'board')
    expect(board?.meta.group).toBe('主业务')
    expect(board?.meta.crumb).toBe('项目管理')
    expect(board?.meta.crumbTo).toBe('/projects')

    const probation = appRouter.getRoutes().find((r) => r.name === 'personnelprobation')
    expect(probation?.meta.group).toBe('人力资源管理中心')
    expect(probation?.meta.crumb).toBe('员工管理')
    expect(probation?.meta.crumbTo).toBe('/personnel')

    const org = appRouter.getRoutes().find((r) => r.name === 'org')
    expect(org?.meta.group).toBe('人力资源管理中心')
    expect(org?.meta.crumb).toBeUndefined()
    expect(org?.meta.crumbTo).toBeUndefined()

    const projects = appRouter.getRoutes().find((r) => r.name === 'projects')
    expect(projects?.meta.crumb).toBeUndefined()
  })
})

describe('PageHeader 去重标题与页签行动作合并', () => {
  it('常规无页签且无动作页（如报销管理）不渲染 h1 且不占高度', () => {
    const host = mountComp(defineComponent({
      setup: () => () => h(PageHeader, { title: '报销管理' }),
    }))
    expect(host.querySelector('h1')).toBeNull()
    expect(host.textContent?.trim()).toBe('')
  })

  it('常规无页签有动作页不渲染 h1，仅渲染右对齐动作行', () => {
    const host = mountComp(defineComponent({
      setup: () => () => h(PageHeader, { title: '客户管理' }, {
        default: () => h('button', { class: 'btn primary' }, '新增客户'),
      }),
    }))
    expect(host.querySelector('h1')).toBeNull()
    expect(host.textContent).toContain('新增客户')
  })

  it('详情页（detail/back/subtitle/#title-side）保留完整 h1 标题区与原位动作', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: { template: '<div />' } },
        { path: '/projects', component: { template: '<div />' } },
      ],
    })
    await r.push('/')
    await r.isReady()

    const host = mountComp(defineComponent({
      setup: () => () => h(PageHeader, {
        title: '华东语音标注三期',
        detail: true,
        back: '/projects',
        subtitle: 'P2026-041',
      }, {
        'title-side': () => h('span', { class: 'badge up' }, '执行中'),
        default: () => h('button', { class: 'btn' }, '维护信息'),
      }),
    }), { plugins: [r] })
    expect(host.querySelector('h1')?.textContent?.trim()).toBe('华东语音标注三期')
    expect(host.textContent).toContain('P2026-041')
    expect(host.textContent).toContain('执行中')
    expect(host.textContent).toContain('维护信息')
  })

  it('hideTitle 模式（填报总览）去掉 h1，保留返回链与右侧动作', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [
        { path: '/', component: { template: '<div />' } },
        { path: '/bases', component: { template: '<div />' } },
      ],
    })
    await r.push('/')
    await r.isReady()

    const host = mountComp(defineComponent({
      setup: () => () => h(PageHeader, {
        title: '填报总览',
        back: '/bases',
        hideTitle: true,
      }, {
        default: () => h('button', { class: 'btn' }, '导出'),
      }),
    }), { plugins: [r] })
    expect(host.querySelector('h1')).toBeNull()
    expect(host.textContent).toContain('返回列表')
    expect(host.textContent).toContain('导出')
  })

  it('有 PageTabs 时将 #tab-actions 与默认槽按钮合并到页签行最右侧，并随签切换显隐', async () => {
    const active = ref<'record' | 'bill'>('bill')
    const host = mountComp(defineComponent({
      setup() {
        const tabs = [
          { key: 'record' as const, label: '结算记录' },
          { key: 'bill' as const, label: '结算单' },
        ]
        return () => h('div', { class: 'page-bounded' }, [
          h(PageHeader, { title: '结算管理' }, {
            'tab-actions': () => (active.value === 'bill' ? h('button', { class: 'btn', 'data-test': 'export-btn' }, '导出') : null),
            default: () => h('button', { class: 'btn primary', 'data-test': 'page-btn' }, '刷新'),
          }),
          h(PageTabs, {
            tabs,
            active: active.value,
            onSelect: (k: string) => { active.value = k === 'bill' ? 'bill' : 'record' },
          }, {
            default: () => h('div', { 'data-test': 'tab-body' }, '列表内容'),
          }),
        ])
      },
    }))
    await nextTick()
    expect(host.querySelector('h1')).toBeNull()
    const actionHost = host.querySelector('[data-test="tab-row-actions"]')
    expect(actionHost).not.toBeNull()
    expect(actionHost?.querySelector('[data-test="export-btn"]')).not.toBeNull()
    expect(actionHost?.querySelector('[data-test="page-btn"]')).not.toBeNull()

    active.value = 'record'
    await nextTick()
    expect(actionHost?.querySelector('[data-test="export-btn"]')).toBeNull()
    expect(actionHost?.querySelector('[data-test="page-btn"]')).not.toBeNull()
  })

  it('同时有 CenterTabs 和 PageTabs 时动作优先并入顶层 CenterTabs 行', async () => {
    const r = createRouter({
      history: createMemoryHistory(),
      routes: [{ path: '/projects', name: 'projects', component: { template: '<div />' } }],
    })
    await r.push('/projects')
    await r.isReady()

    const host = mountComp(defineComponent({
      setup: () => () => h('div', { class: 'page-bounded' }, [
        h(PageHeader, { title: '项目管理' }, {
          default: () => h('button', { class: 'btn primary', 'data-test': 'new-proj' }, '新建项目'),
        }),
        h(CenterTabs, { center: 'projects' }),
        h(PageTabs, {
          tabs: [{ key: 'mine', label: '我负责的' }],
          active: 'mine',
        }),
      ]),
    }), { plugins: [r] })
    await nextTick()
    await nextTick()
    const hosts = host.querySelectorAll('[data-test="tab-row-actions"]')
    expect(hosts.length).toBe(2)
    expect(hosts[0].querySelector('[data-test="new-proj"]')).not.toBeNull()
    expect(hosts[1].querySelector('[data-test="new-proj"]')).toBeNull()
  })
})

describe('供应商门户去重静态标题', () => {
  it('门户常规页去掉重复 h1，保留副文案与首页/详情页动态标题', () => {
    const msgs = read('portal/src/views/messages/index.vue')
    const projs = read('portal/src/views/projects/index.vue')
    const settle = read('portal/src/views/settle/index.vue')
    const home = read('portal/src/views/home/index.vue')
    const detail = read('portal/src/views/projects/detail.vue')

    expect(msgs).not.toContain('<h1')
    expect(msgs).toContain('站内消息一定会发')
    expect(projs).not.toContain('<h1')
    expect(projs).toContain('你参与的全部项目')
    expect(settle).not.toContain('<h1')
    expect(home).toContain('<h1')
    expect(detail).toContain('<h1')
  })
})
