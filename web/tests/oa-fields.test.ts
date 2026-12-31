// @vitest-environment jsdom
// Oa 自绘时间控件族测试 (ADR 0028 工单 02):
//   ① utils/format 的 datetime-local 互转单源: 线上形 ↔「T」形, 秒可缺可留, 认不出回空;
//   ② OaDateField / OaDateTimeField / OaTimeField 彻底移除原生 date/month/datetime-local/time 外观,
//      空值展示语义化中文 placeholder, Teleport 到 body 视口定位与自动上翻, 清空按钮与 focus() 暴露;
//   ③ OaRangeField 单框整合 (开始日期 至 结束日期) + 双月连选日历 + 快捷预设 + 防倒挂 + 200px 窄栏单月紧凑模式。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h, nextTick, ref } from 'vue'
import type { App, Component, VNode } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaRangeField from '@/components/OaRangeField.vue'
import OaTimeField from '@/components/OaTimeField.vue'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'

type Mounted = { el: HTMLElement, model: { value: string }, exposeRef: { value: { focus?: () => void } | null } }
type RangeKind = 'date' | 'datetime' | 'time' | 'month'

const apps: App[] = []

function mountRoot(render: () => VNode): HTMLElement {
  const app = createApp({ render })
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  apps.push(app)
  return el
}

function mountField(comp: Component, initial: string, attrs: Record<string, unknown> = {}): Mounted {
  const model = ref(initial)
  const exposeRef = ref<{ focus?: () => void } | null>(null)
  const el = mountRoot(() => h(comp, {
    ...attrs,
    ref: exposeRef,
    modelValue: model.value,
    'onUpdate:modelValue': (v: string) => { model.value = v },
  }))
  return { el, model, exposeRef }
}

function mountRange(
  kind: RangeKind,
  start: string,
  end: string,
  extra: Record<string, unknown> = {},
): { el: HTMLElement, start: { value: string }, end: { value: string } } {
  const s = ref(start)
  const e = ref(end)
  const el = mountRoot(() => h(OaRangeField, {
    ...extra,
    kind,
    start: s.value,
    end: e.value,
    'onUpdate:start': (v: string) => { s.value = v },
    'onUpdate:end': (v: string) => { e.value = v },
  }))
  return { el, start: s, end: e }
}

function trigger(el: HTMLElement): HTMLElement {
  const t = el.querySelector<HTMLElement>('[role="combobox"]')
  if (!t) throw new Error('未找到自绘日期触发框')
  return t
}

function clickButton(root: ParentNode, label: string): void {
  const btn = [...root.querySelectorAll<HTMLButtonElement>('button')]
    .find((b) => b.textContent?.trim() === label)
  if (!btn) throw new Error(`未找到按钮「${label}」`)
  btn.click()
}

afterEach(() => {
  apps.splice(0).forEach((a) => a.unmount())
  document.body.innerHTML = ''
})

describe('format: datetime-local 互转单源', () => {
  it('线上形 → T 形: 秒缺则缺、有则留; 两端空白容忍', () => {
    expect(dateTimeLocalOf('2026-11-05 18:00')).toBe('2026-11-05T18:00')
    expect(dateTimeLocalOf('2026-11-05 18:00:30')).toBe('2026-11-05T18:00:30')
    expect(dateTimeLocalOf(' 2026-11-05 18:00 ')).toBe('2026-11-05T18:00')
    expect(dateTimeLocalOf('2026-11-05T18:00')).toBe('2026-11-05T18:00')
  })

  it('T 形 → 线上形: 秒缺省补 00, 有则留', () => {
    expect(dateTimeTextOf('2026-11-05T18:00')).toBe('2026-11-05 18:00:00')
    expect(dateTimeTextOf('2026-11-05T18:00:30')).toBe('2026-11-05 18:00:30')
    expect(dateTimeTextOf('2026-11-05 18:00')).toBe('2026-11-05 18:00:00')
  })

  it('认不出一律回空: 空串 / 纯日期 / 后端兜底文案 / 垃圾', () => {
    for (const bad of ['', '2026-11-05', '未设置', '—', 'abc', '2026/11/05 18:00']) {
      expect(dateTimeLocalOf(bad)).toBe('')
      expect(dateTimeTextOf(bad)).toBe('')
    }
  })

  it('往返幂等: 线上形走一趟不变; T 形走一趟归一到带秒线上形', () => {
    expect(dateTimeTextOf(dateTimeLocalOf('2026-11-05 18:00:00'))).toBe('2026-11-05 18:00:00')
    expect(dateTimeTextOf(dateTimeLocalOf('2026-11-05 18:00'))).toBe('2026-11-05 18:00:00')
  })
})

describe('OaDateField / OaDateTimeField / OaTimeField: 全自绘触发框与弹层', () => {
  it('DOM 中彻底无原生 date/month/datetime-local/time input，空值展示中文 placeholder', () => {
    for (const [kind, ph] of [
      ['date', '选择日期'],
      ['month', '选择月份'],
      ['datetime', '选择日期时间'],
      ['time', '选择时间'],
      ['year', '选择年份'],
    ] as const) {
      const m = mountField(OaDateField, '', { kind })
      expect(m.el.querySelector('input[type="date"],input[type="month"],input[type="datetime-local"],input[type="time"]')).toBeNull()
      expect(trigger(m.el).textContent?.trim()).toBe(ph)
    }
  })

  it('OaDateField(date): 点开 Teleport 到 body，点日期回写 yyyy-MM-dd 并支持清空', async () => {
    const m = mountField(OaDateField, '2026-11-05', { class: 'h-8' })
    const trig = trigger(m.el)
    expect(trig.classList.contains('inp')).toBe(true)
    expect(trig.classList.contains('h-8')).toBe(true)
    expect(trig.textContent).toContain('2026-11-05')

    trig.click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')
    expect(pop).toBeTruthy()
    expect(pop?.parentElement).toBe(document.body)

    const dayBtn = pop!.querySelector<HTMLButtonElement>('[data-date="2026-11-18"]')
    expect(dayBtn).toBeTruthy()
    dayBtn!.click()
    await nextTick()
    expect(m.model.value).toBe('2026-11-18')
    expect(document.body.querySelector('[data-testid="oa-date-popover"]')).toBeNull()

    // 点清空按钮回空
    m.el.querySelector<HTMLButtonElement>('button[aria-label="清空"]')!.click()
    await nextTick()
    expect(m.model.value).toBe('')
    expect(trig.textContent).toContain('选择日期')
  })

  it('OaDateField(month): 选择月份回写 yyyy-MM', async () => {
    const m = mountField(OaDateField, '2026-03', { kind: 'month' })
    trigger(m.el).click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')!
    pop.querySelector<HTMLButtonElement>('[data-month="2026-08"]')!.click()
    await nextTick()
    expect(m.model.value).toBe('2026-08')
  })

  it('OaDateTimeField: 展示无 T 的可读时间，认不出显空，选值确定回写带秒线上形', async () => {
    const a = mountField(OaDateTimeField, '2026-11-05 18:00:00')
    expect(a.el.querySelector('input[type="datetime-local"]')).toBeNull()
    expect(trigger(a.el).textContent).toContain('2026-11-05 18:00')
    expect(trigger(a.el).textContent).not.toContain('T')

    const b = mountField(OaDateTimeField, '未设置')
    expect(trigger(b.el).textContent).toContain('选择日期时间')

    trigger(a.el).click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')!
    pop.querySelector<HTMLButtonElement>('[data-date="2026-11-06"]')!.click()
    const hSel = pop.querySelector<HTMLSelectElement>('select[aria-label="小时"]')!
    const mSel = pop.querySelector<HTMLSelectElement>('select[aria-label="分钟"]')!
    hSel.value = '9'
    hSel.dispatchEvent(new Event('change'))
    mSel.value = '30'
    mSel.dispatchEvent(new Event('change'))
    await nextTick()
    clickButton(pop, '确定')
    await nextTick()
    expect(a.model.value).toBe('2026-11-06 09:30:00')
  })

  it('OaTimeField: 纯时分 HH:mm 弹层选值并回写', async () => {
    const m = mountField(OaTimeField, '09:00')
    expect(m.el.querySelector('input[type="time"]')).toBeNull()
    expect(trigger(m.el).textContent).toContain('09:00')
    trigger(m.el).click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')!
    pop.querySelector<HTMLButtonElement>('[data-hour="18"]')!.click()
    pop.querySelector<HTMLButtonElement>('[data-minute="30"]')!.click()
    await nextTick()
    clickButton(pop, '确定')
    await nextTick()
    expect(m.model.value).toBe('18:30')
  })

  it('视口底部空间不足时自动上翻 (up 类 + bottom 锚定)，且暴露 focus() 方法', async () => {
    Object.defineProperty(window, 'innerHeight', { configurable: true, value: 600 })
    const m = mountField(OaDateField, '')
    const trig = trigger(m.el)
    trig.getBoundingClientRect = () => ({
      top: 520,
      bottom: 554,
      left: 100,
      right: 280,
      width: 180,
      height: 34,
      x: 100,
      y: 520,
      toJSON: () => ({}),
    })

    // 暴露 focus()
    m.exposeRef.value?.focus?.()
    expect(document.activeElement).toBe(trig)

    trig.click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-date-popover"]')!
    expect(pop.classList.contains('up')).toBe(true)
    expect(pop.style.position).toBe('fixed')
    expect(pop.style.bottom).not.toBe('auto')
  })

  it('disabled 禁用态不可打开弹层', async () => {
    const m = mountField(OaDateField, '2026-11-05', { disabled: true })
    trigger(m.el).click()
    await nextTick()
    expect(document.body.querySelector('[data-testid="oa-date-popover"]')).toBeNull()
    expect(trigger(m.el).getAttribute('aria-disabled')).toBe('true')
  })
})

describe('OaRangeField: 单框整合 + 双月连选 + 快捷预设 + 防倒挂 + 窄栏紧凑模式', () => {
  it('空值单框展示「开始日期 至 结束日期」，无原生 date input', () => {
    const r = mountRange('date', '', '')
    expect(r.el.querySelector('input[type="date"]')).toBeNull()
    expect(trigger(r.el).textContent).toContain('开始日期')
    expect(trigger(r.el).textContent).toContain('至')
    expect(trigger(r.el).textContent).toContain('结束日期')
  })

  it('常规宽度点开为双月连选弹层 + 左侧快捷预设；先选晚日期再选早日期自动排序防倒挂', async () => {
    const r = mountRange('date', '2026-11-01', '2026-11-02')
    trigger(r.el).click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-range-popover"]')!
    expect(pop.dataset.mode).toBe('dual')
    // 双月并排：左侧 11 月，右侧 12 月
    expect(pop.textContent).toContain('2026年 11月')
    expect(pop.textContent).toContain('2026年 12月')
    expect(pop.textContent).toContain('本月')
    expect(pop.textContent).toContain('近7天')
    expect(pop.textContent).toContain('近30天')
    expect(pop.textContent).toContain('本季度')

    // 先选 2026-12-10，再选 2026-11-05 → 自动排序防倒挂
    pop.querySelector<HTMLButtonElement>('[data-date="2026-12-10"]')!.click()
    await nextTick()
    pop.querySelector<HTMLButtonElement>('[data-date="2026-11-05"]')!.click()
    await nextTick()
    expect(r.start.value).toBe('2026-11-05')
    expect(r.end.value).toBe('2026-12-10')
  })

  it('200px 窄左侧筛选栏场景自动折叠为紧凑单月连选模式', async () => {
    const host = document.createElement('div')
    host.dataset.testid = 'filter-rail'
    host.style.width = '200px'
    document.body.appendChild(host)
    const s = ref('')
    const e = ref('')
    const app = createApp({
      render: () => h(OaRangeField, {
        kind: 'date',
        start: s.value,
        end: e.value,
        'onUpdate:start': (v: string) => { s.value = v },
        'onUpdate:end': (v: string) => { e.value = v },
      }),
    })
    app.mount(host)
    apps.push(app)

    trigger(host).click()
    await nextTick()
    const pop = document.body.querySelector<HTMLElement>('[data-testid="oa-range-popover"]')!
    expect(pop.dataset.mode).toBe('compact')
    // 紧凑单月仅渲染 1 组星期表头
    expect(pop.querySelectorAll('[data-date="2026-12-15"]').length).toBeLessThanOrEqual(1)
  })

  it('外部直接传入起 > 止时保留原值并红字提示「起始不能晚于结束」', () => {
    const r = mountRange('date', '2026-11-10', '2026-11-01')
    expect(r.el.textContent).toContain('起始不能晚于结束')
    expect(r.el.querySelector('.text-down')).toBeTruthy()
    expect(r.start.value).toBe('2026-11-10')
    expect(r.end.value).toBe('2026-11-01')
  })
})
