// @vitest-environment jsdom
// 提醒标记组件 + 防手写守卫 (2026-11-09): 红点/数字气泡全站只此一种写法, 手写样式回潮即红。
import { readFileSync, readdirSync, statSync } from 'node:fs'
import { join, relative } from 'node:path'
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h, type App } from 'vue'
import NotifyBadge from '@/components/NotifyBadge.vue'

let app: App | null = null
let host: HTMLElement | null = null

function render(props: Record<string, unknown> = {}, slot?: () => string): Element {
  host = document.createElement('div')
  document.body.appendChild(host)
  app = createApp({ render: () => h(NotifyBadge, props, slot ? { default: slot } : undefined) })
  app.mount(host)
  const el = host.firstElementChild
  if (!el) throw new Error('标记未渲染')
  return el
}

afterEach(() => {
  app?.unmount()
  app = null
  host?.remove()
  host = null
})

describe('NotifyBadge', () => {
  it('不传数字就是一个没有文字的红点', () => {
    const el = render()
    expect(el.textContent).toBe('')
    expect(el.className).toContain('bg-down')
  })

  it('传数字显示数字气泡', () => {
    expect(render({ count: 3 }).textContent).toBe('3')
  })

  it('默认槽可换气泡文字', () => {
    expect(render({}, () => '变更 2').textContent).toBe('变更 2')
  })

  it('调用方的定位样式和属性落在标记本身', () => {
    const el = render({ class: 'ml-auto', 'data-test': 'dot', title: '提示' })
    expect(el.className).toContain('ml-auto')
    expect(el.getAttribute('data-test')).toBe('dot')
    expect(el.getAttribute('title')).toBe('提示')
  })
})

/** 手写红点/气泡判据: 同一段 class 里 rounded-full 配实底 bg-down (bg-down-soft / bg-down/5 是淡底标签, 不算) */
const HAND_ROLLED = /\brounded-full\b[^"'`]*\bbg-down(?![\w/-])|\bbg-down(?![\w/-])[^"'`]*\brounded-full\b/

// vitest root = web/, 相对 cwd 读 (jsdom 环境 import.meta.url 非 file 协议)
const SRC = join(process.cwd(), 'src')
const EXEMPT = join(SRC, 'components/NotifyBadge.vue')

function vueFiles(dir: string): string[] {
  return readdirSync(dir).flatMap((name) => {
    const full = join(dir, name)
    if (statSync(full).isDirectory()) return vueFiles(full)
    return full.endsWith('.vue') ? [full] : []
  })
}

describe('红点与数字气泡禁手写', () => {
  it('判据咬合: 实底红色圆形算手写, 淡底标签不算', () => {
    expect(HAND_ROLLED.test('class="h-[7px] w-[7px] shrink-0 rounded-full bg-down"')).toBe(true)
    expect(HAND_ROLLED.test('class="bg-down h-[15px] rounded-full px-[4px]"')).toBe(true)
    expect(HAND_ROLLED.test('class="rounded-full bg-down-soft px-2"')).toBe(false)
    expect(HAND_ROLLED.test('class="rounded-full border border-down/40 bg-down/5"')).toBe(false)
    expect(HAND_ROLLED.test('class="rounded-full bg-accent"')).toBe(false)
  })

  it('src 下除 NotifyBadge 外没有手写红点或数字气泡', () => {
    const hits = vueFiles(SRC)
      .filter((file) => file !== EXEMPT)
      .flatMap((file) => readFileSync(file, 'utf8').split('\n')
        .filter((line) => HAND_ROLLED.test(line))
        .map((line) => `${relative(SRC, file)}: ${line.trim()}`))
    expect(hits).toEqual([])
  })
})
