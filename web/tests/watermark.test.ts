// @vitest-environment jsdom
// 全局水印钉测 (feature/web-watermark 拷问定稿): 内容进位图但解码可断言、层盖过 z-[60] 且
// pointer-events none、防删改守护回劲、VITE_WATERMARK=off 开关、卸载撤防、秒钟推进背景换新
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, h, nextTick } from 'vue'
import type { App } from 'vue'
import Watermark from '@/components/Watermark.vue'
import { flushPromises } from './helpers/flushPromises'

function mountWm(props: { name?: string, account?: string } = {}): { app: App, el: HTMLDivElement } {
  const app = createApp({ render: () => h(Watermark, props) })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  return { app, el }
}

function teardown(m: { app: App, el: HTMLDivElement }): void {
  m.app.unmount()
  m.el.remove()
}

function layerOf(m: { el: HTMLDivElement }): HTMLDivElement {
  return m.el.firstElementChild as HTMLDivElement
}

/** 内容进位图后, 文案断言只能沿背景图 data-URL 解码这条路 */
function svgOf(m: { el: HTMLDivElement }): string {
  return decodeURIComponent(layerOf(m).style.backgroundImage)
}

const flush = (): Promise<void> => flushPromises()

describe('Watermark.vue 内容与层样式', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
    vi.useRealTimers()
  })

  it('背景图含姓名/账号/到秒时间 (拷问共识内容一行)', async () => {
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    const svg = svgOf(m)
    expect(svg).toContain('张三')
    expect(svg).toContain('admin')
    expect(svg).toMatch(/\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}/)
    teardown(m)
  })

  it('姓名/账号里的 XML 特殊字符不炸 SVG (用户数据转义成数字实体)', async () => {
    const m = mountWm({ name: '张三<>&"', account: 'a&b' })
    await nextTick()
    const svg = svgOf(m)
    expect(svg).toContain('张三&#60;&#62;&#38;&#34;')
    expect(svg).toContain('a&#38;b')
    teardown(m)
  })

  it('层样式: fixed 全屏 + z-index 70 盖过 z-[60] 最高档 + pointer-events none 不挡操作', async () => {
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    const layer = layerOf(m)
    expect(layer.style.position).toBe('fixed')
    expect(layer.style.zIndex).toBe('70')
    expect(layer.style.pointerEvents).toBe('none')
    expect(layer.style.backgroundRepeat).toBe('repeat')
    teardown(m)
  })

  it('VITE_WATERMARK=off 不渲染 (拷问 Q5 开关, 缺省开)', async () => {
    vi.stubEnv('VITE_WATERMARK', 'off')
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    // Vue 会留模板注释与 <!--v-if--> 占位, 断言「没有元素」而非「innerHTML 为空」
    expect(m.el.querySelector('[aria-hidden]')).toBeNull()
    teardown(m)

    vi.unstubAllEnvs()
    const on = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    expect(layerOf(on).style.zIndex).toBe('70')
    teardown(on)
  })
})

describe('Watermark.vue 防删改守护 (el-watermark 精华)', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
    vi.useRealTimers()
  })

  it('整层被删自动回挂原父', async () => {
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    const layer = layerOf(m)
    layer.remove()
    await flush()
    expect(m.el.contains(layer)).toBe(true)
    teardown(m)
  })

  it('样式被改自动整串写回', async () => {
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    layerOf(m).style.backgroundImage = 'none'
    await flush()
    expect(svgOf(m)).toContain('<svg')
    teardown(m)
  })

  it('卸载撤防: 卸载引发的移除不当「被删」回挂 (守护不留孤儿)', async () => {
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    const layer = layerOf(m)
    teardown(m)
    await flush()
    expect(m.el.contains(layer)).toBe(false)
  })
})

describe('Watermark.vue 实时钟 (拷问 Q1a)', () => {
  afterEach(() => {
    vi.unstubAllEnvs()
    vi.useRealTimers()
  })

  it('秒钟推进背景随之换新 (每秒一次, 时间到秒)', async () => {
    vi.useFakeTimers()
    const m = mountWm({ name: '张三', account: 'admin' })
    await nextTick()
    const before = svgOf(m)
    vi.setSystemTime(new Date(Date.now() + 6000))
    vi.advanceTimersByTime(1000)
    expect(svgOf(m)).not.toBe(before)
    teardown(m)
  })
})
