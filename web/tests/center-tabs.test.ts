// @vitest-environment jsdom
// CenterTabs 契约 (页面模板统一 刀0): 中心壳 TabCenter 退役后的共享签条 —— 签清单单源
// router/centers.ts 的 CENTER_TABS, 激活态吃 route.name, 点击 push 目标子页名。
// 仓内无 @vue/test-utils, createApp 直挂宿主壳 (照 tests/my-self-views.test.ts 手法);
// vue-router 桩取 tests/base-fill-overview.test.ts 的 hoisted state 形态 (可改用例切换当前路由)。
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

const state = vi.hoisted(() => ({ name: 'org', pushed: [] as { name: string }[] }))
vi.mock('vue-router', () => ({
  useRoute: () => ({ name: state.name, params: {}, fullPath: `/x/${state.name}` }),
  useRouter: () => ({ push: (to: { name: string }) => { state.pushed.push(to) } }),
}))

import { createApp, h } from 'vue'
import type { App } from 'vue'
import CenterTabs from '@/components/CenterTabs.vue'
import { CENTER_TABS } from '@/router/centers'

const apps: App[] = []

function mount(center: keyof typeof CENTER_TABS): HTMLElement {
  const app = createApp({ render: () => h(CenterTabs, { center }) })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  apps.push(app)
  return el
}

/** 签行 = Tabs 分段控件外槽里的一排按钮 (照 workreport-view.test 的 tabTexts 口径) */
function tabButtons(el: HTMLElement): HTMLButtonElement[] {
  return [...el.querySelectorAll<HTMLButtonElement>('.inline-flex.bg-panel-2 button')]
}

beforeEach(() => {
  state.pushed.splice(0)
})

afterEach(() => {
  apps.splice(0).forEach((a) => a.unmount())
  document.body.innerHTML = ''
})

describe('CenterTabs: 中心子页共享签条', () => {
  it('org 中心渲染 6 个签, 文案与顺序照 centers.ts', () => {
    state.name = 'org'
    const el = mount('org')
    expect(tabButtons(el).map((b) => b.textContent?.trim())).toEqual(
      CENTER_TABS.org?.map((t) => t.label),
    )
    expect(tabButtons(el).length).toBe(6)
  })

  it('当前路由签为激活态 (白底浮起), 其余为非激活', () => {
    state.name = 'orgpositions'
    const el = mount('org')
    const btns = tabButtons(el)
    const activeIdx = CENTER_TABS.org?.findIndex((t) => t.name === 'orgpositions') ?? -1
    expect(activeIdx).toBeGreaterThan(-1)
    expect(btns[activeIdx]?.classList.contains('bg-bg')).toBe(true)
    for (const [i, b] of btns.entries()) {
      if (i !== activeIdx) expect(b.classList.contains('bg-bg')).toBe(false)
    }
  })

  it('点另一签 push 其路由名; 点当前签不 push', () => {
    state.name = 'org'
    const el = mount('org')
    tabButtons(el)[2]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(state.pushed).toEqual([{ name: 'orgworkplace' }])
    tabButtons(el)[0]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(state.pushed).toEqual([{ name: 'orgworkplace' }])
  })
})
