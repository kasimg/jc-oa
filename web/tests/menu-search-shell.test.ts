// @vitest-environment jsdom
// 侧栏实时菜单搜索的壳子接线 (工单 05):
// - 撤掉顶栏原有「搜索 ⌘K」胶囊按钮 (data-test="search-trigger")
// - 单栏层级导航顶部常驻搜索框，吃壳子过滤后的可见 menuGroups (无权菜单与 HIDDEN_PAGES 不出现)
// - 同时匹配模块分组名、一级菜单全称、静态与活跃二级功能页签 (大小写不敏感)
// - 有词自动展开命中的分组与菜单，无匹配展空态，清空立即恢复原折叠态
// - ⌘K / Ctrl+K (尊重 e.isComposing) 自动展开 56px 侧栏并聚焦；Esc 清空并失焦
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createApp, nextTick, type App as VueApp } from 'vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import App from '@/App.vue'
import { router } from '@/router'
import { RAIL_COLLAPSED_KEY, RAIL_OPEN_KEY } from '@/layouts/railCollapse'
import { flushPromises } from './helpers/flushPromises'

let mounted: { app: VueApp; host: HTMLElement } | null = null

function teardown(): void {
  mounted?.app.unmount()
  mounted?.host.remove()
  mounted = null
}

/** 会话 menus 按真库链形状注入: 支持指定菜单权限列表与初始侧栏折叠态 */
async function mountShell(menus: string[] | undefined): Promise<HTMLElement> {
  localStorage.setItem('oa-copy.session', JSON.stringify({
    user: 'search_smoke',
    name: '搜索冒烟账号',
    role: '项目助理',
    menus,
  }))
  const app = createApp(App)
  app.directive('oa-tip', {})
  app.use(createPinia())
  app.use(router)
  const host = document.createElement('div')
  document.body.appendChild(host)
  await router.replace('/')
  await router.isReady()
  app.mount(host)
  mounted = { app, host }
  await flushPromises()
  return host
}

const q = (el: HTMLElement, name: string): HTMLElement | null =>
  el.querySelector<HTMLElement>(`[data-test="${name}"]`)

async function setInput(el: HTMLElement, text: string): Promise<HTMLInputElement> {
  const input = el.querySelector<HTMLInputElement>('[data-test="sidebar-search-input"]')
  expect(input, '侧栏搜索输入框不在').not.toBeNull()
  input!.value = text
  input!.dispatchEvent(new Event('input', { bubbles: true }))
  await nextTick()
  return input!
}

beforeEach(() => {
  teardown()
  localStorage.clear()
})

afterEach(() => {
  teardown()
  localStorage.clear()
  vi.restoreAllMocks()
})

describe('侧栏实时菜单搜索（取代顶栏 ⌘K 胶囊）', () => {
  it('顶栏旧搜索胶囊已移除；侧栏常驻搜索框仅检索授权可见菜单与二级页签', async () => {
    const el = await mountShell(['projects', 'task'])
    expect(q(el, 'search-trigger'), '顶栏旧搜索胶囊应已移除').toBeNull()

    const rail = q(el, 'primary-rail')!
    expect(rail).not.toBeNull()
    expect(q(rail, 'sidebar-search-input')).not.toBeNull()

    // 搜无权菜单与隐藏页：空态
    await setInput(el, '客户')
    expect(rail.querySelectorAll('[data-test="rail-menu-link"]').length).toBe(0)
    expect(q(rail, 'sidebar-search-empty')?.textContent).toContain('没有匹配')

    await setInput(el, '合同')
    expect(rail.querySelectorAll('[data-test="rail-menu-link"]').length).toBe(0)

    // 搜二级功能页签全称（如「进度看板」）：自动展开所属模块与一级菜单
    await setInput(el, '进度看板')
    const links = [...rail.querySelectorAll('[data-test="rail-menu-link"]')].map((a) => a.textContent?.trim())
    expect(links).toContain('项目管理')
    expect(rail.querySelector('[data-test="menu-subtabs"][data-menu-key="projects"]')?.textContent).toContain('进度看板')
    expect(q(rail, 'sidebar-search-empty')).toBeNull()
  })

  it('大小写不敏感匹配模块分组名/一级菜单，清空搜索词立即恢复原折叠态', async () => {
    localStorage.setItem(RAIL_OPEN_KEY, JSON.stringify({ 财务: false, 个人中心: false }))
    const el = await mountShell(['*'])
    const rail = q(el, 'primary-rail')!

    const finToggleBefore = [...rail.querySelectorAll<HTMLButtonElement>('[data-test="rail-group-toggle"]')]
      .find((b) => b.textContent?.includes('财务'))
    expect(finToggleBefore?.getAttribute('aria-expanded')).toBe('false')

    // 大小写不敏感匹配（收款管理 AR）
    await setInput(el, 'ar')
    const matchedMenus = [...rail.querySelectorAll('[data-test="rail-menu-link"]')].map((a) => a.textContent?.trim())
    expect(matchedMenus).toContain('收款管理 AR')

    // 清空搜索词后恢复原折叠态
    await setInput(el, '')
    const finToggleAfter = [...rail.querySelectorAll<HTMLButtonElement>('[data-test="rail-group-toggle"]')]
      .find((b) => b.textContent?.includes('财务'))
    expect(finToggleAfter?.getAttribute('aria-expanded')).toBe('false')
  })

  it('56px 收折态收敛为搜索图标钮；点击或 ⌘K/Ctrl+K 自动展开并聚焦；Esc 清空并失焦；尊重 isComposing', async () => {
    localStorage.setItem(RAIL_COLLAPSED_KEY, '1')
    const el = await mountShell(['*'])
    const rail = q(el, 'primary-rail')!

    expect(rail.className).toContain('w-[56px]')
    expect(q(rail, 'sidebar-search-input')).toBeNull()
    const triggerBtn = q(rail, 'sidebar-search-trigger')
    expect(triggerBtn).not.toBeNull()

    // 输入法组合态下的 ⌘K 不抢焦点
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', metaKey: true, isComposing: true, bubbles: true }))
    await nextTick()
    expect(rail.className).toContain('w-[56px]')

    // 正常 Ctrl+K 自动展开侧栏并聚焦搜索框
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'k', ctrlKey: true, bubbles: true }))
    await flushPromises()
    expect(rail.className).toContain('w-[204px]')
    const input = q(rail, 'sidebar-search-input') as HTMLInputElement
    expect(input).not.toBeNull()
    expect(document.activeElement).toBe(input)

    // 输入词后按 Esc 清空并失焦
    await setInput(el, '项目')
    expect(input.value).toBe('项目')
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await nextTick()
    expect(input.value).toBe('')
    expect(document.activeElement).not.toBe(input)

    // 再次收折后点搜索图标钮也能自动展开并聚焦
    const collapseBtn = q(el, 'rail-collapse-btn') as HTMLButtonElement
    collapseBtn.click()
    await nextTick()
    expect(rail.className).toContain('w-[56px]')

    q(rail, 'sidebar-search-trigger')!.click()
    await flushPromises()
    expect(rail.className).toContain('w-[204px]')
    expect(document.activeElement).toBe(q(rail, 'sidebar-search-input'))
  })
})
