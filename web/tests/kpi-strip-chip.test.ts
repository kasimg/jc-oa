// @vitest-environment jsdom
// KpiStrip 两布局档 (2026-11-16 四轮定案 18/19): chip 档 = 细框小卡流排 (OaStatChip 退役后的唯一指标件),
// 图标强制 —— 未传 icon 时渲染兜底 Activity 章, 不出现无图标格。
// 页面模板统一 刀0 补同签本地筛选: active 命中 item.key 的格点亮 bg-accent-soft, 点击 emit localPick
// (单选互斥、再点取消), 与 jump/pick 通道独立。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h } from 'vue'
import type { App } from 'vue'
import KpiStrip from '@/components/KpiStrip.vue'
import type { KpiStripItem } from '@/components/KpiStrip.vue'

const apps: App[] = []
const ITEMS: KpiStripItem[] = [
  { label: '应出勤', value: 22, unit: '天' },
  { label: '旷工', value: 1, unit: '天', tone: 'down' },
]

function mount(layout: 'strip' | 'chip', props: Record<string, unknown> = {}): HTMLElement {
  const app = createApp({ render: () => h(KpiStrip, { items: ITEMS, layout, ...props }) })
  app.directive('oa-tip', () => undefined)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  apps.push(app)
  return el
}

afterEach(() => {
  apps.splice(0).forEach((a) => a.unmount())
  document.body.innerHTML = ''
})

describe('KpiStrip 布局档 + 图标强制', () => {
  it('chip 档: 每格独立小卡, 未传 icon 也渲染兜底图标章', () => {
    const el = mount('chip')
    const chips = el.querySelectorAll('.kpi-chip')
    expect(chips.length).toBe(2)
    for (const chip of chips) expect(chip.querySelector('svg')).toBeTruthy()
  })

  it('strip 档 (缺省): 一条带, 不吃 chip 的格级类', () => {
    const el = mount('strip')
    expect(el.querySelector('.kpi-chips')).toBeNull()
    expect(el.querySelectorAll('svg').length).toBe(2)
  })
})

describe('KpiStrip 同签本地筛选 (active + localPick)', () => {
  const KEYED: KpiStripItem[] = [
    { label: '面试中', value: 18, key: 'interview' },
    { label: '已入职', value: 6, key: 'onboard' },
  ]

  it('active 命中 key 的格带点亮类, 其他格不带', () => {
    for (const layout of ['strip', 'chip'] as const) {
      const el = mount(layout, { items: KEYED, active: 'interview' })
      // 格 = 两条布局档的共同单位: chip 档每格 .kpi-chip, strip 档 = 条带根的直接子格
      const cells = layout === 'chip'
        ? [...el.querySelectorAll('.kpi-chip')]
        : [...(el.firstElementChild?.children ?? [])]
      expect(cells.length).toBe(2)
      expect(cells[0]?.classList.contains('bg-accent-soft')).toBe(true)
      expect(cells[1]?.classList.contains('bg-accent-soft')).toBe(false)
      apps.splice(0).forEach((a) => a.unmount())
      document.body.innerHTML = ''
    }
  })

  it('点带 key 的格 emit localPick(key); 已选中再点 emit localPick("") (取消)', () => {
    const picked: string[] = []
    const el = mount('chip', {
      items: KEYED,
      active: '',
      onLocalPick: (k: string) => { picked.push(k) },
    })
    const chip = el.querySelector('.kpi-chip')
    chip?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(picked).toEqual(['interview'])

    // 页面把 active 折转成该 key 后, 再点同格 = 取消
    apps.splice(0).forEach((a) => a.unmount())
    document.body.innerHTML = ''
    const el2 = mount('chip', {
      items: KEYED,
      active: 'interview',
      onLocalPick: (k: string) => { picked.push(k) },
    })
    el2.querySelector('.kpi-chip')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    expect(picked).toEqual(['interview', ''])
  })
})
