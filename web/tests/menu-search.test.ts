// @vitest-environment jsdom
// 全局功能搜索 (⌘K 命令面板) 的行为测试:
//   ① 权限过滤 —— 搜不到当前会话无权看的菜单 (数据源吃壳子过滤后的 groups, 与侧栏同口径);
//   ② 匹配 —— 标题子串 + 组名命中整组; HIDDEN_PAGES (客户合同/银行流水) 从不出现;
//   ③ 键盘 —— ↑↓ 移动、Enter 跳转、Esc 关闭; ⌘K/Ctrl+K 开合;
//   ④ 空态与分组标题。
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, type App as VueApp, nextTick } from 'vue'
import { createMemoryHistory, createRouter, type Router } from 'vue-router'

// mock 轨: menus undefined 时 menuVisible 放行 (真轨下 undefined = 不放行)
vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

import MenuSearch from '@/components/MenuSearch.vue'
import { flushPromises } from './helpers/flushPromises'
import { filterMenuGroups } from '@/menus'

/** 真库链实测: role 11「项目助理」(pa) —— 只有 projects 等少数键, 连工作台都没授权 */
const PA = ['projects', 'project', 'task', 'workreport', 'attendance']

let mounted: { app: VueApp; host: HTMLElement } | null = null

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

/** 只测组件行为: 路由给一条真实表项, 跳转断言读 router.currentRoute */
function makeRouter(): Router {
  return createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'dashboard', component: { template: '<div />' } },
      { path: '/:rest(.*)', name: 'any', component: { template: '<div />' } },
    ],
  })
}

async function mountSearch(menus: string[] | undefined): Promise<{ host: HTMLElement; router: Router }> {
  const router = makeRouter()
  await router.push('/')
  await router.isReady()
  const app = createApp(MenuSearch, { groups: filterMenuGroups(menus) })
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  app.mount(host)
  mounted = { app, host }
  await nextTick()
  return { host, router }
}

const q = (host: HTMLElement, name: string): HTMLElement | null =>
  host.querySelector<HTMLElement>(`[data-test="${name}"]`)

/** 面板里当前渲染的全部结果标题 */
function titles(host: HTMLElement): string[] {
  return [...host.querySelectorAll<HTMLElement>('[data-test="search-row"]')].map((el) => el.textContent?.trim() ?? '')
}

/** 输入关键字 (v-model 走 input 事件) */
async function type(host: HTMLElement, text: string): Promise<void> {
  const input = host.querySelector<HTMLInputElement>('[data-test="search-input"]')
  expect(input, '输入框不在面板里').not.toBeNull()
  if (!input) return
  input.value = text
  input.dispatchEvent(new Event('input'))
  await nextTick()
}

async function openPanel(host: HTMLElement): Promise<void> {
  q(host, 'search-trigger')?.click()
  await nextTick()
}

/** 面板打开时键盘事件挂在 document 上 (面板可能逃出 host 的 DOM 子树) */
async function press(key: string, opts: KeyboardEventInit = {}): Promise<void> {
  document.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, ...opts }))
  await nextTick()
}

beforeEach(() => {
  teardown()
  vi.restoreAllMocks()
})

describe('全局功能搜索', () => {
  it('鼠标点胶囊唤起面板, 空查询铺开全部可见菜单 (按组)', async () => {
    const { host } = await mountSearch(undefined)
    expect(q(host, 'search-input'), '没点之前面板不该在').toBeNull()

    await openPanel(host)
    expect(q(host, 'search-input')).not.toBeNull()
    // mock 轨 (menus undefined) 全放行: 42 项可见菜单全铺 (2026-12-29 任务量填报 +1)
    expect(titles(host).length).toBe(42)
    expect(host.textContent).toContain('主业务')
    expect(host.textContent).toContain('客户管理')
  })

  it('⌘K / Ctrl+K 开合面板', async () => {
    const { host } = await mountSearch(undefined)
    await press('k', { metaKey: true })
    expect(q(host, 'search-input')).not.toBeNull()

    await press('k', { ctrlKey: true })
    expect(q(host, 'search-input')).toBeNull()
  })

  it('权限过滤: 项目助理搜不到无权的客户管理, 也搜不到隐藏页 (客户合同/银行流水)', async () => {
    const { host } = await mountSearch(PA)
    await openPanel(host)

    await type(host, '客户')
    expect(titles(host)).toEqual([])

    await type(host, '合同')
    expect(titles(host), 'HIDDEN_PAGES 不进搜索').toEqual([])

    await type(host, '项目')
    expect(titles(host).some((t) => t.includes('项目管理'))).toBe(true)
  })

  it('标题子串匹配, 组名命中保留整组', async () => {
    const { host } = await mountSearch(undefined)
    await openPanel(host)

    await type(host, '考勤')
    expect(titles(host)).toEqual(['考勤'])

    // 组名「财务」命中 → 该组 14 项全留 (对账异常中心 2026-12-25 追加; 项目月度对账台账/业务时间线 2026-12-24 追加; 薪酬管理 2026-11-14 搬入)
    await type(host, '财务')
    expect(titles(host)).toContain('收款管理 AR')
    expect(titles(host)).toContain('财务看板')
    expect(titles(host)).toContain('会计科目')
  })

  it('无匹配给空态文案, 清空关键字回全量', async () => {
    const { host } = await mountSearch(undefined)
    await openPanel(host)

    await type(host, 'zzz')
    expect(titles(host)).toEqual([])
    expect(q(host, 'search-empty')?.textContent).toContain('没有匹配')

    await type(host, '')
    expect(titles(host).length).toBe(42)
    expect(q(host, 'search-empty')).toBeNull()
  })

  it('↑↓ 移动选中, Enter 跳到选中项并关面板', async () => {
    const { host, router } = await mountSearch(undefined)
    await openPanel(host)
    await type(host, '考勤')

    await press('ArrowDown')
    expect(q(host, 'search-row')?.dataset.active).toBe('1')
    await press('ArrowUp')
    expect(q(host, 'search-row')?.dataset.active).toBe('1')

    await press('Enter')
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/attendance')
    expect(q(host, 'search-input'), '跳转后面板收起').toBeNull()
  })

  it('Enter 在当前路线需要 q 输入法组合中时不跳转 (e.isComposing)', async () => {
    const { host, router } = await mountSearch(undefined)
    await openPanel(host)
    await type(host, '考勤')

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: true, bubbles: true }))
    await nextTick()
    expect(router.currentRoute.value.path).toBe('/')
    expect(q(host, 'search-input')).not.toBeNull()
  })

  it('Esc 关闭面板; 鼠标点结果行同样跳转', async () => {
    const { host, router } = await mountSearch(undefined)
    await openPanel(host)
    await press('Escape')
    expect(q(host, 'search-input')).toBeNull()

    await openPanel(host)
    await type(host, '考勤')
    q(host, 'search-row')?.click()
    await flushPromises()
    expect(router.currentRoute.value.path).toBe('/attendance')
    expect(q(host, 'search-input')).toBeNull()
  })

  it('面板开着时关闭钮能关 (遮罩不挂点击, 关闭只走 Esc/×)', async () => {
    const { host } = await mountSearch(undefined)
    await openPanel(host)
    q(host, 'search-close')?.click()
    await nextTick()
    expect(q(host, 'search-input')).toBeNull()
  })
})
