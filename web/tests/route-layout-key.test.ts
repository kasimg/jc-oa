// @vitest-environment jsdom
// 中心容器页状态保留 (2026-12-18 列表筛选返回保留刀):
// ① layoutTabKey 键口径: 中心子页共用容器键（center:<容器 path>）, 平级列表按 name / 详情按 fullPath 不变;
// ② 真 router + 真 TabCenter + MainLayout 同形 Outer KeepAlive 壳: 项目列表进详情再返回、切中心签再切回,
//    筛选 ref 不丢且看板只挂一份; 露面钩子（useKeepAliveRefresh 同款 onActivated）照常触发。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { KeepAlive, createApp, defineComponent, h, nextTick, onActivated, ref } from 'vue'
import type { App, Component } from 'vue'
import { RouterView, createMemoryHistory, createRouter } from 'vue-router'
import type { Router } from 'vue-router'
import TabCenter from '@/views/center/TabCenter.vue'
import { layoutTabKey, routeTabKey } from '@/utils/route-key'
import { flushPromises } from './helpers/flushPromises'

interface Host { el: HTMLDivElement, app: App, router: Router }

let boardMounted = 0
beforeEach(() => {
  boardMounted = 0
  window.scrollTo = vi.fn()
})
afterEach(() => {
  document.body.innerHTML = ''
})

const ListStub = defineComponent({
  name: 'ProjectsListStub',
  setup() {
    const kw = ref('')
    const reload = ref(0)
    onActivated(() => { reload.value += 1 })
    return () => h('div', [
      h('input', {
        value: kw.value,
        onInput: (e: Event) => { kw.value = (e.target as HTMLInputElement).value },
      }),
      h('span', { class: 'reload-count' }, String(reload.value)),
    ])
  },
})
const BoardStub = defineComponent({
  name: 'BoardStub',
  setup() {
    boardMounted += 1
    return () => h('div', 'board')
  },
})
const DetailStub = defineComponent({
  name: 'DetailStub',
  setup() { return () => h('div', 'detail') },
})

/** MainLayout 同形壳: RouterView 槽 + KeepAlive + layoutTabKey */
const LayoutShell = defineComponent({
  name: 'LayoutShell',
  setup() {
    return () => h(RouterView, null, {
      default: ({ Component, route }: { Component: Component | null, route: { params: Record<string, unknown>, name: unknown, fullPath: string, matched: { path: string }[] } }) =>
        h(KeepAlive, null, { default: () => (Component ? h(Component, { key: layoutTabKey(route) }) : null) }),
    })
  },
})

async function mount(path: string): Promise<Host> {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [{
      path: '/',
      component: LayoutShell,
      children: [
        { path: '/projects', component: TabCenter, props: { tabs: [], center: 'projects' }, meta: { menu: 'projects' }, children: [
          { path: '', name: 'projects', component: ListStub, meta: { menu: 'projects' } },
          { path: 'progress', name: 'board', component: BoardStub, meta: { menu: 'projects' } },
        ] },
        { path: '/project/:id', name: 'project-detail', component: DetailStub },
      ],
    }],
  })
  await router.push(path)
  await router.isReady()
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(RouterView) })
  app.use(router)
  app.mount(el)
  await flushPromises()
  await nextTick()
  return { el, app, router }
}

async function go(host: Host, path: string): Promise<void> {
  await host.router.push(path)
  await flushPromises()
  await nextTick()
}

describe('layoutTabKey 键口径', () => {
  it('中心子页同键、跨中心异键; 平级列表/详情维持 routeTabKey 原义', () => {
    const matched = (paths: string[]): { path: string }[] => paths.map((path) => ({ path }))
    expect(layoutTabKey({ params: {}, name: 'projects', fullPath: '/projects', matched: matched(['/', '/projects', '']) })).toBe('center:/projects')
    expect(layoutTabKey({ params: {}, name: 'board', fullPath: '/projects/progress', matched: matched(['/', '/projects', 'progress']) })).toBe('center:/projects')
    expect(layoutTabKey({ params: {}, name: 'boardfin', fullPath: '/projects/finance', matched: matched(['/', '/projects', 'finance']) })).toBe('center:/projects')
    expect(layoutTabKey({ params: {}, name: 'org', fullPath: '/org', matched: matched(['/', '/org', '']) })).toBe('center:/org')
    expect(layoutTabKey({ params: {}, name: 'customers', fullPath: '/customers', matched: matched(['/', '/customers']) })).toBe('customers')
    expect(layoutTabKey({ params: { id: 'P1' }, name: 'project-detail', fullPath: '/project/P1', matched: matched(['/', '/project/:id']) })).toBe('/project/P1')
    // routeTabKey 原义不变（useKeepAliveRefresh 滚动格键仍按叶子区分）
    expect(routeTabKey({ params: {}, name: 'projects', fullPath: '/projects' })).toBe('projects')
    expect(routeTabKey({ params: { id: 'P1' }, name: 'project-detail', fullPath: '/project/P1' })).toBe('/project/P1')
  })
})

describe('中心容器子页状态保留', () => {
  it('项目列表填筛选 → 进详情 → 返回列表: 筛选值仍在, 露面钩子照常再触发', async () => {
    const host = await mount('/projects')
    const input = host.el.querySelector<HTMLInputElement>('input')!
    input.value = '客户X'
    input.dispatchEvent(new Event('input'))
    await nextTick()
    expect(host.el.querySelector('.reload-count')?.textContent).toBe('1')

    await go(host, '/project/PRJ-1')
    expect(host.el.textContent).toContain('detail')

    await go(host, '/projects')
    expect(host.el.querySelector<HTMLInputElement>('input')?.value).toBe('客户X')
    expect(host.el.querySelector('.reload-count')?.textContent).toBe('2')
    host.app.unmount()
  })

  it('项目列表切中心签「进度看板」再切回: 筛选值仍在, 看板只挂载一份', async () => {
    const host = await mount('/projects')
    const input = host.el.querySelector<HTMLInputElement>('input')!
    input.value = '客户Y'
    input.dispatchEvent(new Event('input'))
    await nextTick()

    await go(host, '/projects/progress')
    expect(host.el.textContent).toContain('board')
    expect(boardMounted).toBe(1)

    await go(host, '/projects')
    expect(host.el.querySelector<HTMLInputElement>('input')?.value).toBe('客户Y')

    await go(host, '/projects/progress')
    expect(boardMounted).toBe(1)
    host.app.unmount()
  })
})