// @vitest-environment jsdom
// Oa 时间控件族 (2026-10-31, 全局统一的种子; 本刀只任务中心接入, 其余等迁移刀):
//   ① utils/format 的 datetime-local 互转单源: 线上形 ↔「T」形, 秒可缺可留, 认不出 (含后端兜底文案「未设置」) 回空;
//   ② OaDateTimeField 对外只认线上形「yyyy-MM-dd HH:mm:ss」, 控件里是「T」形, 调用方永远不见 T;
//   ③ OaDateField / OaTimeField 值形与后端同款直通; 四个组件根节点即原生 input, class/disabled 透传;
//   ④ OaRangeField 按 kind 选档, 起止各自 v-model。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h, nextTick, ref } from 'vue'
import type { App, Component, VNode } from 'vue'
import OaDateField from '@/components/OaDateField.vue'
import OaDateTimeField from '@/components/OaDateTimeField.vue'
import OaRangeField from '@/components/OaRangeField.vue'
import OaTimeField from '@/components/OaTimeField.vue'
import { dateTimeLocalOf, dateTimeTextOf } from '@/utils/format'

type Mounted = { el: HTMLElement, model: { value: string } }
type RangeKind = 'date' | 'datetime' | 'time'

const apps: App[] = []

/** 文件里唯一的根组件挂载点 (vue/one-component-per-file): 外面只传 render */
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
  const el = mountRoot(() => h(comp, {
    ...attrs,
    modelValue: model.value,
    'onUpdate:modelValue': (v: string) => { model.value = v },
  }))
  return { el, model }
}

function mountRange(kind: RangeKind, start: string, end: string): { el: HTMLElement, start: { value: string }, end: { value: string } } {
  const s = ref(start)
  const e = ref(end)
  const el = mountRoot(() => h(OaRangeField, {
    kind,
    start: s.value,
    end: e.value,
    'onUpdate:start': (v: string) => { s.value = v },
    'onUpdate:end': (v: string) => { e.value = v },
  }))
  return { el, start: s, end: e }
}

function input(el: HTMLElement, i = 0): HTMLInputElement {
  return el.querySelectorAll('input')[i] as HTMLInputElement
}

async function typeInto(inp: HTMLInputElement, value: string): Promise<void> {
  inp.value = value
  inp.dispatchEvent(new Event('input', { bubbles: true }))
  await nextTick()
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

describe('OaDateTimeField: 对外线上形, 控件里 T 形', () => {
  it('回填: 线上形进来, 控件 value 是 T 形; 认不出的文案显空', () => {
    const a = mountField(OaDateTimeField, '2026-11-05 18:00:00')
    expect(input(a.el).type).toBe('datetime-local')
    expect(input(a.el).value).toBe('2026-11-05T18:00')
    const b = mountField(OaDateTimeField, '未设置')
    expect(input(b.el).value).toBe('')
  })

  it('用户选值: 发出去的是线上形带秒; 清空发空串', async () => {
    const m = mountField(OaDateTimeField, '')
    await typeInto(input(m.el), '2026-11-06T09:30')
    expect(m.model.value).toBe('2026-11-06 09:30:00')
    await typeInto(input(m.el), '')
    expect(m.model.value).toBe('')
  })

  it('attrs 透传: class 与 inp 基线合并, disabled 落到原生 input', () => {
    const m = mountField(OaDateTimeField, '', { class: 'h-9 w-full', disabled: true })
    const inp = input(m.el)
    expect(inp.classList.contains('inp')).toBe(true)
    expect(inp.classList.contains('h-9')).toBe(true)
    expect(inp.disabled).toBe(true)
  })
})

describe('OaDateField / OaTimeField: 值形直通', () => {
  it('日期: yyyy-MM-dd 原样进出', async () => {
    const m = mountField(OaDateField, '2026-11-05', { class: 'h-8' })
    const inp = input(m.el)
    expect(inp.type).toBe('date')
    expect(inp.value).toBe('2026-11-05')
    expect(inp.classList.contains('inp')).toBe(true)
    expect(inp.classList.contains('h-8')).toBe(true)
    await typeInto(inp, '2026-12-01')
    expect(m.model.value).toBe('2026-12-01')
  })

  it('纯时分: HH:mm 原样进出', async () => {
    const m = mountField(OaTimeField, '09:00')
    const inp = input(m.el)
    expect(inp.type).toBe('time')
    expect(inp.value).toBe('09:00')
    await typeInto(inp, '18:30')
    expect(m.model.value).toBe('18:30')
  })
})

describe('OaRangeField: 起止两档 + 至', () => {
  it('kind 选档: date / time / datetime 各出对应原生类型, 中间一个「至」', () => {
    expect([...mountRange('date', '', '').el.querySelectorAll('input')].map((i) => i.type)).toEqual(['date', 'date'])
    expect([...mountRange('time', '', '').el.querySelectorAll('input')].map((i) => i.type)).toEqual(['time', 'time'])
    const dt = mountRange('datetime', '', '')
    expect([...dt.el.querySelectorAll('input')].map((i) => i.type)).toEqual(['datetime-local', 'datetime-local'])
    expect(dt.el.textContent).toContain('至')
  })

  it('起止各自 v-model: 改第二格只动 end; datetime 档对外仍是线上形', async () => {
    const r = mountRange('datetime', '2026-11-01 09:00:00', '')
    expect(input(r.el, 0).value).toBe('2026-11-01T09:00')
    await typeInto(input(r.el, 1), '2026-11-02T18:00')
    expect(r.start.value).toBe('2026-11-01 09:00:00')
    expect(r.end.value).toBe('2026-11-02 18:00:00')
  })

  it('起 > 止: 「至」转红 + 行下红字; 不吞值不拦输入 (四轮定案 23)', async () => {
    const r = mountRange('date', '2026-11-10', '2026-11-01')
    expect(r.el.textContent).toContain('起始不能晚于结束')
    expect(r.el.querySelector('.text-down')).toBeTruthy()
    // 只提示: 两值原样保留, 输入不被拦
    expect(r.start.value).toBe('2026-11-10')
    expect(r.end.value).toBe('2026-11-01')
    await typeInto(input(r.el, 1), '2026-11-20')
    expect(r.el.textContent).not.toContain('起始不能晚于结束')
  })
})
