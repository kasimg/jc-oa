// 弹层向上翻 (2026-11-13 审批体验修正刀): OaSelect 与 ActionMenu 展开时量下方视口空间,
// 装不下就翻到触发框上方; 空间够时仍向下 (纯增益)。jsdom 的 rect 恒 0 / 视口高度自带,
// 故这里自造贴底与居中两种场景 (仓内首个 rect 桩)。
// @vitest-environment jsdom
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, nextTick } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import ActionMenu from '@/components/ActionMenu.vue'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

/** 造「触发框底边在视口 bottom 处」的矩形 (jsdom 原生恒 0) */
function stubRect(bottom: number): void {
  Element.prototype.getBoundingClientRect = function rect(this: Element): DOMRect {
    return {
      x: 0, y: bottom - 32, top: bottom - 32, left: 0, bottom, right: 120,
      width: 120, height: 32, toJSON: () => ({}),
    } as DOMRect
  }
}

function mount(node: () => ReturnType<typeof h>): { host: HTMLElement; unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(defineComponent(() => node))
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

describe('弹层向上翻', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
    document.body.innerHTML = ''
  })

  it('OaSelect: 下方不足 248px 翻上 (壳加 .up), 空间够维持向下', async () => {
    vi.stubGlobal('innerHeight', 800)
    stubRect(780) // 下方仅 20px
    const a = mount(() => h(OaSelect, { options: ['甲', '乙'] }))
    a.host.querySelector<HTMLElement>('.oas')!.click()
    await nextTick()
    expect(a.host.querySelector('.oas')!.classList.contains('up')).toBe(true)
    a.unmount()

    stubRect(100) // 下方 700px
    const b = mount(() => h(OaSelect, { options: ['甲', '乙'] }))
    b.host.querySelector<HTMLElement>('.oas')!.click()
    await nextTick()
    expect(b.host.querySelector('.oas')!.classList.contains('up')).toBe(false)
    b.unmount()
  })

  it('ActionMenu: 下方装不下菜单翻上 (bottom-full), 空间够维持向下 (top-full)', async () => {
    vi.stubGlobal('innerHeight', 800)
    const items = [{ key: 'a', label: '甲' }, { key: 'b', label: '乙' }, { key: 'c', label: '丙' }]
    stubRect(780) // 菜单高 ≈ 102px > 20px
    const a = mount(() => h(ActionMenu, { items }))
    a.host.querySelector<HTMLButtonElement>('[aria-label="更多操作"]')!.click()
    await nextTick()
    const upMenu = a.host.querySelector('[role="menu"]')!
    expect(upMenu.className).toContain('bottom-full')
    expect(upMenu.className).not.toContain('top-full')
    a.unmount()

    stubRect(100)
    const b = mount(() => h(ActionMenu, { items }))
    b.host.querySelector<HTMLButtonElement>('[aria-label="更多操作"]')!.click()
    await nextTick()
    const downMenu = b.host.querySelector('[role="menu"]')!
    expect(downMenu.className).toContain('top-full')
    b.unmount()
  })
})
