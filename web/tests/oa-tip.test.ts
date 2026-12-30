// 图标统一刀 刀A (2026-11-14) · v-oa-tip 轻量悬浮提示 (§8.6: 自定义 tooltip ≤80ms 渐进替原生 title)
// 钉指令对使用者承诺的行为 (I2 测行为): ① mouseenter 后 80ms 出浮层文本 (此前不显), mouseleave 即藏;
// ② 空文案不显 (与原生 title 空值行为一致); ③ focusin 同显 focusout 同藏 (键盘可达, 原生 title 同款);
// ④ OaTable 三处接入 (表头 thTip / 单元格 tip / 行钮 title) 且原生 :title 全面退位。
// @vitest-environment jsdom
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { createApp, defineComponent, h, ref, withDirectives } from 'vue'
import type { Component } from 'vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import { OA_TIP_DELAY, vOaTip } from '@/components/oaTip'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))

/** 挂一个带 v-oa-tip 的钮 (withDirectives 须在 render 函数内调用, 免模板编译) */
function mountTip(text: string | undefined): { btn: HTMLElement; unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const app = createApp(defineComponent(() => () => withDirectives(h('button', { type: 'button' }, '钮'), [[vOaTip, text]])))
  app.mount(host)
  return { btn: host.querySelector('button')!, unmount: () => app.unmount() }
}

const tipEl = (): HTMLElement | null => document.querySelector('.oa-tip')
const enter = (el: HTMLElement): void => { el.dispatchEvent(new MouseEvent('mouseenter')) }
const leave = (el: HTMLElement): void => { el.dispatchEvent(new MouseEvent('mouseleave')) }
const focusIn = (el: HTMLElement): void => { el.dispatchEvent(new FocusEvent('focusin', { bubbles: true })) }
const focusOut = (el: HTMLElement): void => { el.dispatchEvent(new FocusEvent('focusout', { bubbles: true })) }

/** fake 定时器只 fake timeout 族, 不动 microtask (nextTick 走原生) */
function fakeTimers(): void {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] })
}

describe('v-oa-tip 指令 (≤80ms 延时, 原生 title 替代)', () => {
  afterEach(() => {
    vi.useRealTimers()
    document.body.innerHTML = ''
  })

  it('mouseenter 后延时到点才显浮层文本, mouseleave 即藏', () => {
    fakeTimers()
    const { btn, unmount } = mountTip('说明文案')
    enter(btn)
    expect(tipEl()).toBeNull() // 未到延时不出
    vi.advanceTimersByTime(OA_TIP_DELAY - 1)
    expect(tipEl()).toBeNull()
    vi.advanceTimersByTime(1)
    const tip = tipEl()
    expect(tip?.textContent).toBe('说明文案')
    expect(tip?.getAttribute('role')).toBe('tooltip')
    leave(btn)
    expect(tipEl()).toBeNull()
    unmount()
  })

  it('mouseleave 早于延时到点则不显 (快速划过不打扰)', () => {
    fakeTimers()
    const { btn, unmount } = mountTip('说明文案')
    enter(btn)
    vi.advanceTimersByTime(OA_TIP_DELAY - 1)
    leave(btn)
    vi.advanceTimersByTime(50)
    expect(tipEl()).toBeNull()
    unmount()
  })

  it('空文案不显 (与原生 title 空值行为一致)', () => {
    fakeTimers()
    const { btn, unmount } = mountTip(undefined)
    enter(btn)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()).toBeNull()
    unmount()
  })

  it('focusin 同显 focusout 同藏 (键盘可达)', () => {
    fakeTimers()
    const { btn, unmount } = mountTip('键盘说明')
    focusIn(btn)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()?.textContent).toBe('键盘说明')
    focusOut(btn)
    expect(tipEl()).toBeNull()
    unmount()
  })
})

interface Row { id: number; name: string }

/** OaTable 挂载壳 (oa-table.test.ts 同款 jsdom 模式, 补全局指令注册) */
function mountTable(cols: OaCol<Row>[]): { host: HTMLElement; unmount: () => void } {
  const host = document.createElement('div')
  document.body.appendChild(host)
  const rows: Row[] = [{ id: 1, name: '张三' }]
  const page = ref(1)
  const pageSize = ref(20)
  const acts: [Row, string][] = []
  const Shell = defineComponent(() => () => h(OaTable as Component, {
    cols,
    rows,
    rowKey: (r: Row) => r.id,
    page: page.value,
    pageSize: pageSize.value,
    'onUpdate:page': (v: number) => { page.value = v },
    'onUpdate:pageSize': (v: number) => { pageSize.value = v },
    onAct: (row: Row, k: string) => { acts.push([row, k]) },
  }))
  const app = createApp(Shell)
  app.directive('oaTip', vOaTip)
  app.mount(host)
  return { host, unmount: () => app.unmount() }
}

describe('OaTable 三处接入 (表头 / 单元格 / 行钮, 原生 title 退位)', () => {
  afterEach(() => {
    vi.useRealTimers()
    document.body.innerHTML = ''
  })

  const ACTS = (): OaRowAct[] => [
    { k: 'edit', t: '编辑', icon: 'pencil', title: '编辑该行资料' },
    { k: 'del', t: '删除', icon: 'trash', danger: true },
  ]
  const COLS = (): OaCol<Row>[] => [
    { key: 'name', title: '员工', thTip: '按入职序排列', tip: (r) => `工号 A${r.id}` },
    { key: 'op', title: '操作', type: 'actions', acts: ACTS },
  ]

  it('表头 thTip / 单元格 tip / 行钮 title 各自出浮层; 行钮无自定义 title 时不出重复文案浮层', () => {
    fakeTimers()
    const m = mountTable(COLS())
    const th = m.host.querySelector<HTMLTableCellElement>('thead th')!
    const td = m.host.querySelector<HTMLTableCellElement>('tbody td')!
    const btns = [...m.host.querySelectorAll<HTMLButtonElement>('tbody button')]

    enter(th)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()?.textContent).toBe('按入职序排列')
    leave(th)
    enter(td)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()?.textContent).toBe('工号 A1')
    leave(td)
    enter(btns[0]!)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()?.textContent).toBe('编辑该行资料')
    leave(btns[0]!)
    enter(btns[1]!)
    vi.advanceTimersByTime(OA_TIP_DELAY)
    expect(tipEl()).toBeNull() // 工单 01: 文字行钮无补充 title 时不重复出浮层
    leave(btns[1]!)
    m.unmount()
  })

  it('原生 :title 属性在 OaTable 渲染产物中不再出现 (防双显回潮)', () => {
    const m = mountTable(COLS())
    expect(m.host.querySelector('[title]')).toBeNull()
    m.unmount()
  })
})

describe('钉源 (防回潮: 接入点与浮层样式单源)', () => {
  const src = (rel: string): string => readFileSync(fileURLToPath(new URL(rel, import.meta.url)), 'utf8')

  it('OaTable.vue 挂 v-oa-tip 三处且不再写 :title= 绑定', () => {
    const vue = src('../src/components/OaTable.vue')
    expect(vue.match(/v-oa-tip=/g)).toHaveLength(3)
    expect(vue.includes(':title=')).toBe(false)
  })

  it('浮层样式 .oa-tip 走 toast-info 实底令牌 (E4 浮层禁 *-soft)', () => {
    const css = src('../src/assets/main.css')
    expect(css.includes('.oa-tip')).toBe(true)
    const block = css.slice(css.indexOf('.oa-tip'))
    expect(block.slice(0, 400)).toContain('toast-info')
  })
})
