// 增强件契约守卫 (样式统一 刀1) — 纯 composable 逻辑用单测, 组件行为用挂载式断言。
// 仓内无 @vue/test-utils, 挂载走 createApp 直挂宿主壳 (同 tests/oa-select.test.ts 手法)。
// @vitest-environment jsdom
import { createApp, h, nextTick, shallowRef } from 'vue'
import { describe, expect, it } from 'vitest'
import { usePaneJump } from '@/composables/usePaneJump'
import { useChartInteract } from '@/composables/useChartInteract'
import type { ChartHit } from '@/composables/useChartInteract'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'

/** 最小挂载壳: 返回容器 + 卸载 (照 tests/oa-select.test.ts) */
function mount(comp: unknown, props: Record<string, unknown> = {}): { el: HTMLElement, unmount: () => void } {
  const el = document.createElement('div')
  document.body.appendChild(el)
  const app = createApp({ render: () => h(comp as never, props) })
  app.mount(el)
  return { el, unmount: () => { app.unmount(); el.remove() } }
}

describe('usePaneJump: 跳签 + 再点取消', () => {
  it('跳签写入筛选补丁; 在目标签原样再点 = 清回空且不换签', () => {
    const pane = shallowRef('board')
    const filters = { status: '' as string | string[] }
    const { jump } = usePaneJump({ pane, filters })

    jump({ pane: 'list', patch: { status: 'lag' } })
    expect(pane.value).toBe('list')
    expect(filters.status).toBe('lag')

    // 再点同一卡 = 取消 (清筛选, 签不动)
    jump({ pane: 'list', patch: { status: 'lag' } })
    expect(pane.value).toBe('list')
    expect(filters.status).toBe('')
  })

  it('人不在目标签时点同值卡 = 换签而非取消 (避免「跳过去却已清空」)', () => {
    const pane = shallowRef('board')
    const filters = { cust: [] as string[] }
    const { jump } = usePaneJump({ pane, filters })

    jump({ pane: 'list', patch: { cust: ['星野'] } })
    pane.value = 'board'
    jump({ pane: 'list', patch: { cust: ['星野'] } })
    expect(pane.value).toBe('list')
    expect(filters.cust).toEqual(['星野'])
  })

  it('多选键清回空数组, 单选键清回空串 (形状不串)', () => {
    const pane = shallowRef('a')
    const filters = { s: 'x' as string | string[], m: ['p'] as string | string[] }
    const { jump } = usePaneJump({ pane, filters })
    jump({ pane: 'b', patch: { s: 'x', m: ['p'] } })
    jump({ pane: 'b', patch: { s: 'x', m: ['p'] } })
    expect(filters.s).toBe('')
    expect(filters.m).toEqual([])
  })

  it('无 patch 只换签, 不动筛选', () => {
    const pane = shallowRef('a')
    const filters = { s: 'keep' as string }
    const { jump } = usePaneJump({ pane, filters })
    jump({ pane: 'b' })
    expect(pane.value).toBe('b')
    expect(filters.s).toBe('keep')
  })
})

describe('useChartInteract: 悬浮文案 + 点击下钻', () => {
  it('有 jump 才可点; 悬浮文案尾缀 ↗ 查看, 无 jump 保持原文', () => {
    const hits: ChartHit[] = []
    const { tip, click, cls } = useChartInteract((_, hit) => hits.push(hit))
    const withJump: ChartHit = { key: 'lag', text: '滞后 4 个', jump: { pane: 'list', patch: { status: 'lag' } } }
    const noJump: ChartHit = { key: 'x', text: '本月里程碑 9 个' }

    expect(tip(withJump)).toBe('滞后 4 个 ↗ 查看')
    expect(tip(noJump)).toBe('本月里程碑 9 个')
    expect(cls(withJump)).toBe('cursor-pointer')
    expect(cls(noJump)).toBe('')

    click(withJump)
    click(noJump)
    expect(hits).toHaveLength(1) // 无 jump 的点击不下钻
    expect(hits[0]?.key).toBe('lag')
  })
})

describe('OaDateField: 自绘五形态', () => {
  it('无原生 date/datetime-local/time/month input，空值显示中文 placeholder', () => {
    for (const [kind, ph] of [['date', '选择日期'], ['datetime', '选择日期时间'], ['time', '选择时间'], ['month', '选择月份'], ['year', '选择年份']] as const) {
      const { el, unmount } = mount(OaDateField, { kind })
      expect(el.querySelector('input[type="date"],input[type="datetime-local"],input[type="time"],input[type="month"]')).toBeNull()
      expect(el.querySelector('[role="combobox"]')?.textContent?.trim()).toBe(ph)
      unmount()
    }
  })

  it('缺省 kind = date (存量消费方零改动)', () => {
    const { el, unmount } = mount(OaDateField)
    expect(el.querySelector('[role="combobox"]')?.textContent?.trim()).toBe('选择日期')
    unmount()
  })

  it('kind=year → 回显字符串年份并支持弹层选值', async () => {
    const model = shallowRef('2026')
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(OaDateField, {
        kind: 'year',
        modelValue: model.value,
        'onUpdate:modelValue': (v: string) => { model.value = v },
      }),
    })
    app.mount(el)
    const trig = el.querySelector<HTMLElement>('[role="combobox"]')
    expect(trig?.textContent?.trim()).toBe('2026')
    trig?.click()
    await nextTick()
    document.body.querySelector<HTMLButtonElement>('[data-year="2028"]')?.click()
    await nextTick()
    expect(model.value).toBe('2028')
    app.unmount()
    el.remove()
  })

  it('datetime 值展示无 T，调用方只见 yyyy-MM-dd HH:mm:ss', async () => {
    const model = shallowRef('2026-11-15 14:30:00')
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(OaDateField, {
        kind: 'datetime',
        modelValue: model.value,
        'onUpdate:modelValue': (v: string) => { model.value = v },
      }),
    })
    app.mount(el)
    const trig = el.querySelector<HTMLElement>('[role="combobox"]')
    expect(trig?.textContent).toContain('2026-11-15 14:30')
    expect(trig?.textContent).not.toContain('T')
    app.unmount()
    el.remove()
  })

  it('disabled 透传到触发框 (aria-disabled 禁用置灰)', () => {
    const { el, unmount } = mount(OaDateField, { disabled: true })
    expect(el.querySelector('[role="combobox"]')?.getAttribute('aria-disabled')).toBe('true')
    unmount()
  })
})

describe('OaSelect: quickAdd 形态②', () => {
  it('没打字不出新增项; 打了字出现, 点它调 act 并把词面传进去', async () => {
    const calls: string[] = []
    const el = document.createElement('div')
    document.body.appendChild(el)
    const app = createApp({
      render: () => h(OaSelect, {
        options: [{ v: 'cash', t: '现金' }],
        quickAdd: { act: async (q: string) => { calls.push(q) } },
      }),
    })
    app.mount(el)

    const inp = el.querySelector('input')
    if (inp) {
      inp.value = '微信'
      inp.dispatchEvent(new Event('input'))
      inp.dispatchEvent(new Event('focus'))
    }
    await nextTick()
    const add = document.body.querySelector('.oa-add')
    expect(add?.textContent?.trim()).toBe('+ 新增「微信」')

    add?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true }))
    await nextTick()
    await nextTick()
    expect(calls).toEqual(['微信'])
    app.unmount()
    el.remove()
  })

  it('未配 quickAdd 时永不出新增项 (存量消费方零变化)', async () => {
    const { el, unmount } = mount(OaSelect, { options: [{ v: 'a', t: 'A' }] })
    const inp = el.querySelector('input')
    if (inp) {
      inp.value = 'zzz'
      inp.dispatchEvent(new Event('input'))
      inp.dispatchEvent(new Event('focus'))
    }
    await nextTick()
    expect(el.querySelector('.oa-add')).toBeNull()
    unmount()
  })
})
