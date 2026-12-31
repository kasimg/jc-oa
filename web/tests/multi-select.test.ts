// @vitest-environment jsdom
// MultiSelect 交互契约（0924-01 · diff-R11 §1.3）：一个输入框内多选 ——
// 打字只筛不造、选完不关面板可连选、chip 点 × 移除、Backspace 删末位、方向键+回车键盘可选、
// 失焦晚一拍关闭、disabled 态显「未指定」。行为参照 SRC/web/src/components/MultiSelect.vue。
// 2026-11-06: 点框体开合切换 + 失焦计时可撤 (连点闪退)、框内清空钮、单行档 (singleLine) 收「…」。
// 不用 fake timers：sinon 会连 queueMicrotask 一起伪造，打断 Vue 的 nextTick。
import { afterEach, describe, expect, it } from 'vitest'
import { createApp, h, nextTick, ref } from 'vue'
import type { App } from 'vue'
import MultiSelect from '@/components/MultiSelect.vue'
import { vOaTip } from '@/components/oaTip'

type PickerProps = {
  options?: (string | { v: string, t: string, disabled?: boolean, name?: string, detail?: string })[]
  placeholder?: string
  disabled?: boolean
  emptyText?: string
  singleLine?: boolean
  class?: string
}

const mountedApps: App[] = []
afterEach(() => {
  while (mountedApps.length) mountedApps.pop()!.unmount()
  document.body.innerHTML = ''
})

function mountPicker(props: PickerProps = {}): { el: HTMLElement, picked: { value: string[] }, app: App } {
  const picked = ref<string[]>([])
  const app = createApp({
    render: () => h(MultiSelect, {
      ...props,
      modelValue: picked.value,
      'onUpdate:modelValue': (v: string[]) => { picked.value = v },
    }),
  })
  app.directive('oaTip', vOaTip) // main.ts 全局注册, 测试装配同款 (悬停看全量走指令)
  const el = document.createElement('div')
  document.body.appendChild(el)
  app.mount(el)
  mountedApps.push(app)
  return { el, picked, app }
}

const names = ['周敏', '林川', '陈锐']
const chips = (el: HTMLElement): string[] =>
  [...el.querySelectorAll('.ppk-chip')].map((c) => c.textContent?.replace(/\s/g, '') ?? '')
const more = (el: HTMLElement): string => el.querySelector('.ppk-more')?.textContent?.trim() ?? ''
const optTexts = (_el: HTMLElement): string[] => {
  void _el
  return [...document.body.querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '')
}
const emptyText = (_el: HTMLElement): string => {
  void _el
  return document.body.querySelector('.oa-empty')?.textContent?.trim() ?? ''
}

/** 点框体：等价于原站 focusBox() —— 面板开着时才谈得上筛与选 */
async function openPanel(el: HTMLElement): Promise<void> {
  el.querySelector('.ppk')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
}
async function type(el: HTMLElement, text: string): Promise<void> {
  const inp = el.querySelector('.ppk-inp') as HTMLInputElement
  inp.value = text
  inp.dispatchEvent(new Event('input')) // v-model + @input：开面板、高亮回第一条
  await nextTick()
}
async function key(el: HTMLElement, k: string): Promise<void> {
  const inp = el.querySelector('.ppk-inp') as HTMLInputElement
  inp.dispatchEvent(new KeyboardEvent('keydown', { key: k, cancelable: true }))
  await nextTick()
}
async function clickOpt(_el: HTMLElement, i: number): Promise<void> {
  document.body.querySelectorAll('.oa-opt')[i]?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
  await nextTick()
  await nextTick() // add() 里 nextTick 后再 focus
}
/** 面板顶部工具栏 (批量全选与清空), 索引 0 = 全选/取消全选, 1 = 清空 */
const barCount = (_el: HTMLElement): string => {
  void _el
  return document.body.querySelector('.oa-pop-bar .oa-bar-count')?.textContent?.trim() ?? ''
}
const barBtn = (_el: HTMLElement, i: number): HTMLButtonElement | null =>
  document.body.querySelectorAll<HTMLButtonElement>('.oa-pop-bar button')[i] ?? null
async function clickBar(el: HTMLElement, i: number): Promise<void> {
  const b = barBtn(el, i)
  b?.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
  b?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
  await nextTick()
}
/** 组词期: compositionstart 后输入框已是拼音串, 但 v-model 组词期不落 q */
async function compose(el: HTMLElement, pinyin: string): Promise<HTMLInputElement> {
  const inp = el.querySelector('.ppk-inp') as HTMLInputElement
  inp.dispatchEvent(new CompositionEvent('compositionstart'))
  inp.value = pinyin
  inp.dispatchEvent(new Event('input'))
  await nextTick()
  return inp
}
/** 模拟真实布局 (jsdom 无排版): clientWidth 返回当前可用宽, 元素矩形宽按文本长度估算;
 *  测试只断言用户可见结果 (可见标签/余数), 不关心组件用何种测宽实现 */
function fakeLayout(initialWidth: number): { setWidth: (w: number) => Promise<void>; restore: () => void } {
  const proto = HTMLElement.prototype
  const origRect = proto.getBoundingClientRect
  const hadRect = Object.prototype.hasOwnProperty.call(proto, 'getBoundingClientRect')
  const desc = Object.getOwnPropertyDescriptor(proto, 'clientWidth')
  let width = initialWidth
  Object.defineProperty(proto, 'clientWidth', {
    configurable: true,
    get() { return width },
  })
  proto.getBoundingClientRect = function (): DOMRect {
    const own = (this as HTMLElement).getAttribute?.('data-m') ?? ''
    const childData = [...(this as HTMLElement).querySelectorAll?.('[data-m]') ?? []]
      .map((x) => x.getAttribute('data-m') ?? '').join('')
    const text = (own || (this as HTMLElement).textContent || childData).replace(/\s+/g, '')
    const w = text.startsWith('+') ? 24 : text.length * 12 + 16
    return { width: w, height: 20, top: 0, left: 0, right: w, bottom: 20, x: 0, y: 0, toJSON: () => ({}) } as DOMRect
  }
  return {
    async setWidth(w: number) {
      width = w
      window.dispatchEvent(new Event('resize'))
      await nextTick()
      await nextTick()
    },
    restore() {
      if (desc) Object.defineProperty(proto, 'clientWidth', desc)
      else Reflect.deleteProperty(proto, 'clientWidth')
      if (hadRect) proto.getBoundingClientRect = origRect
      else Reflect.deleteProperty(proto, 'getBoundingClientRect')
    },
  }
}

describe('MultiSelect', () => {
  it('面板默认关着，点框体才开', async () => {
    const { el } = mountPicker({ options: names })
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    await openPanel(el)
    expect(optTexts(el)).toEqual(names)
    el.remove()
  })

  it('选中不关面板，可连选；已选项留在候选原位（列表式勾选）', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await clickOpt(el, 0)
    expect(picked.value).toEqual(['周敏'])
    expect(document.body.querySelector('.oa-pop')).toBeTruthy() // 面板还开着
    expect(optTexts(el)).toEqual(names) // 已选不移走
    expect(document.body.querySelectorAll('.oa-opt')[0]?.getAttribute('aria-selected')).toBe('true')
    expect(document.body.querySelectorAll('.oa-opt')[0]?.querySelector('.oa-box')).toBeTruthy()
    await clickOpt(el, 1)
    expect(picked.value).toEqual(['周敏', '林川'])
    el.remove()
  })

  it('再点已选项 = 取消勾选，方框与 aria-selected 回落', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await clickOpt(el, 0)
    await clickOpt(el, 0)
    expect(picked.value).toEqual([])
    expect(document.body.querySelectorAll('.oa-opt')[0]?.getAttribute('aria-selected')).toBe('false')
    el.remove()
  })

  it('筛选不排除已选项，勾选后面板不关、筛选词不清空', async () => {
    const { el, picked } = mountPicker({ options: names })
    picked.value = ['周敏']
    await nextTick()
    await openPanel(el)
    await type(el, '林')
    expect(optTexts(el)).toEqual(['林川']) // 筛选命中项照常可勾
    await clickOpt(el, 0)
    expect(picked.value).toEqual(['周敏', '林川'])
    expect((el.querySelector('.ppk-inp') as HTMLInputElement).value).toBe('林')
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    el.remove()
  })

  it('手打的名字不会变成一个人：筛不到就没得选', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await type(el, '不存在的人')
    expect(optTexts(el)).toEqual([])
    expect(emptyText(el)).toBe('无匹配项')
    await key(el, 'Enter')
    expect(picked.value).toEqual([])
    el.remove()
  })

  it('打字模糊筛选走 selectSearch 口径（大小写与分隔符不敏感）', async () => {
    const { el } = mountPicker({ options: [{ v: 'zhoumin', t: '周敏（商务）' }, { v: 'linchuan', t: '林川（项目负责人）' }] })
    await openPanel(el)
    await type(el, 'zhoumin')
    expect(optTexts(el)).toEqual(['周敏（商务）'])
    el.remove()
  })

  it('chip 排在框内、显示名取 options 的 t（非人员保留原名），点 × 移除', async () => {
    const { el, picked } = mountPicker({ options: [{ v: 'zhoumin', t: '周敏（商务）' }, '林川'] })
    await openPanel(el)
    await clickOpt(el, 0)
    await clickOpt(el, 1)
    // 宽度足够 (jsdom 无布局约束) 时全部显示, 不留 +N; 非人员不删括号里的业务名
    expect(chips(el)).toEqual(['周敏（商务）×', '林川×'])
    expect(more(el)).toBe('')
    el.querySelector('.x-tag')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(picked.value).toEqual(['林川'])
    expect(chips(el)).toEqual(['林川×'])
    expect(more(el)).toBe('')
    el.remove()
  })

  it('壳宽缺省 160px: 无显式宽度类挂 ppk-w; w-* 显式宽度类让位', () => {
    const d = mountPicker({ options: names })
    expect(d.el.querySelector('.ppk')?.classList.contains('ppk-w')).toBe(true)
    d.el.remove()
    const w = mountPicker({ options: names, class: 'w-full' })
    expect(w.el.querySelector('.ppk')?.classList.contains('ppk-w')).toBe(false)
    expect(w.el.querySelector('.ppk')?.classList.contains('w-full')).toBe(true)
    w.el.remove()
  })

  it('输入框里有字时 Backspace 不删人，空着才删末位', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await clickOpt(el, 0)
    await clickOpt(el, 1)
    await type(el, '陈')
    await key(el, 'Backspace')
    expect(picked.value).toEqual(['周敏', '林川'])
    await type(el, '')
    await key(el, 'Backspace')
    expect(picked.value).toEqual(['周敏'])
    el.remove()
  })

  it('方向键 + 回车切换勾选，Escape 关面板', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await key(el, 'ArrowDown')
    expect(document.body.querySelectorAll('.oa-opt')[1]?.classList.contains('cur')).toBe(true)
    await key(el, 'Enter')
    expect(picked.value).toEqual(['林川'])
    await key(el, 'Enter') // 同一高亮再回车 = 取消
    expect(picked.value).toEqual([])
    await key(el, 'Escape')
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    el.remove()
  })

  it('没有候选时说清楚为什么空；已选全也照常列候选', async () => {
    const a = mountPicker({ options: [], emptyText: '没有持有「商务审批」功能点的启用账号' })
    await openPanel(a.el)
    expect(emptyText(a.el)).toBe('没有持有「商务审批」功能点的启用账号')
    a.app.unmount()
    a.el.remove()

    const b = mountPicker({ options: ['周敏'] })
    b.picked.value = ['周敏']
    await nextTick()
    await openPanel(b.el)
    expect(optTexts(b.el)).toEqual(['周敏'])
    expect(document.body.querySelector('.oa-empty')).toBeFalsy()
    b.app.unmount()
    b.el.remove()
  })

  it('失焦晚一拍才关面板：mousedown 那一下要点得中', async () => {
    const { el } = mountPicker({ options: names })
    const inp = el.querySelector('.ppk-inp') as HTMLInputElement
    inp.dispatchEvent(new FocusEvent('focus'))
    await nextTick()
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    inp.dispatchEvent(new FocusEvent('blur'))
    await nextTick()
    expect(document.body.querySelector('.oa-pop')).toBeTruthy() // 120ms 内不关
    // 组件 onBlur 里是真 120ms 定时器 (关早了点候选的 mousedown 那一下点不中), flushPromises
    // 的宏任务排空等不到它, 这里保留最小真实等待
    await new Promise((r) => setTimeout(r, 160))
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    el.remove()
  })

  it('disabled：不出输入框与面板、移除钮消失、空值显「未指定」', async () => {
    const { el, picked } = mountPicker({ options: names, disabled: true })
    expect(el.querySelector('.ppk-inp')).toBeFalsy()
    await openPanel(el)
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    expect(el.querySelector('.ppk-none')?.textContent?.trim()).toBe('未指定')
    picked.value = ['周敏']
    await nextTick()
    expect(el.querySelector('.x-tag')).toBeFalsy()
    expect(chips(el)).toEqual(['周敏'])
    el.remove()
  })

  it('点框体开合切换；失焦关闭计时 120ms 内焦点回来作废（连点闪退根因）', async () => {
    const { el } = mountPicker({ options: names })
    await openPanel(el)
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    await openPanel(el)
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    await openPanel(el)
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    const inp = el.querySelector('.ppk-inp') as HTMLInputElement
    inp.dispatchEvent(new FocusEvent('blur'))
    inp.dispatchEvent(new FocusEvent('focus'))
    await new Promise((r) => setTimeout(r, 160))
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    el.remove()
  })

  it('框上按下不抢焦点（chip/清空钮/空白），打字框本身放行', async () => {
    const { el, picked } = mountPicker({ options: names })
    picked.value = ['周敏']
    await nextTick()
    const down = (sel: string): boolean => {
      const e = new MouseEvent('mousedown', { bubbles: true, cancelable: true })
      el.querySelector(sel)?.dispatchEvent(e)
      return e.defaultPrevented
    }
    expect(down('.ppk-chip')).toBe(true)
    expect(down('.ppk-clr')).toBe(true)
    expect(down('.ppk')).toBe(true)
    expect(down('.ppk-inp')).toBe(false)
    el.remove()
  })

  it('清空钮：只清本框已选、不开面板；没选或禁用时不出', async () => {
    const { el, picked } = mountPicker({ options: names })
    expect(el.querySelector('.ppk-clr')).toBeFalsy()
    picked.value = ['周敏', '林川']
    await nextTick()
    el.querySelector('.ppk-clr')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(picked.value).toEqual([])
    expect(el.querySelector('.ppk-clr')).toBeFalsy()
    expect(document.body.querySelector('.oa-pop')).toBeFalsy()
    el.remove()

    const d = mountPicker({ options: names, disabled: true })
    d.picked.value = ['周敏']
    await nextTick()
    expect(d.el.querySelector('.ppk-clr')).toBeFalsy()
    d.el.remove()
  })

  it('默认单行：宽度足够时显示全部已选、不留 +N；悬停姓名只显本人详情而非整串；:single-line="false" 默认多行全显', async () => {
    const s = mountPicker({ options: [
      { v: '周敏', t: '周敏 #1', name: '周敏', detail: '周敏 · 商务部 · 账号 #1' },
      { v: '林川', t: '林川 #2', name: '林川', detail: '林川 · 技术部 · 账号 #2' },
      { v: '陈锐', t: '陈锐 #3', name: '陈锐', detail: '陈锐 · 行政部 · 账号 #3' },
    ] })
    s.picked.value = ['周敏', '林川', '陈锐']
    await nextTick()
    expect(chips(s.el)).toEqual(['周敏×', '林川×', '陈锐×'])
    expect(more(s.el)).toBe('')
    // 悬停姓名只看本人详情, 不拼成整串
    const firstName = s.el.querySelector('.ppk-name')
    expect(firstName?.hasAttribute('title')).toBe(false)
    firstName?.dispatchEvent(new MouseEvent('mouseenter'))
    await new Promise((r) => setTimeout(r, 140)) // OA_TIP_DELAY=80ms 真实等待
    expect(document.querySelector('.oa-tip')?.textContent).toBe('周敏 · 商务部 · 账号 #1')
    firstName?.dispatchEvent(new MouseEvent('mouseleave'))
    expect(document.querySelector('.oa-tip')).toBeFalsy()
    s.el.remove()

    const m = mountPicker({ options: names, singleLine: false })
    m.picked.value = ['周敏', '林川', '陈锐']
    await nextTick()
    expect(chips(m.el)).toEqual(['周敏×', '林川×', '陈锐×'])
    expect(more(m.el)).toBe('')
    m.el.remove()
  })
})

describe('MultiSelect 多选显示方式 (2026-12-31 统一刀)', () => {
  it('两个框同屏独立切换：切换保留已选/顺序/搜索词/勾选态与面板, 收起再展开沿用, 重建回默认', async () => {
    const a = mountPicker({ options: names })
    const b = mountPicker({ options: names })
    try {
      a.picked.value = ['周敏', '林川']
      b.picked.value = ['陈锐']
      await nextTick()
      await openPanel(a.el)
      await type(a.el, '林')
      expect(optTexts(a.el)).toEqual(['林川'])
      const modes = (): HTMLButtonElement[] =>
        [...document.body.querySelectorAll<HTMLButtonElement>('.oa-pop-mode button')]
      expect(modes().map((x) => x.textContent?.trim())).toEqual(['单行显示', '多行显示'])
      expect(modes()[0]?.getAttribute('aria-checked')).toBe('true')
      // 切到多行: 面板不关, 搜索词/已选/顺序/筛选命中不动
      modes()[1]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await nextTick()
      expect(document.body.querySelector('.oa-pop')).toBeTruthy()
      expect((a.el.querySelector('.ppk-inp') as HTMLInputElement).value).toBe('林')
      expect(optTexts(a.el)).toEqual(['林川'])
      expect(a.picked.value).toEqual(['周敏', '林川'])
      expect(modes()[1]?.getAttribute('aria-checked')).toBe('true')
      expect(chips(a.el)).toEqual(['周敏×', '林川×'])
      // 收起 a 再打开 b：另一个框仍保持自己的默认单行
      await openPanel(a.el)
      await openPanel(b.el)
      expect(modes()[0]?.getAttribute('aria-checked')).toBe('true')
      // 收起 b 再重新展开 a：沿用本次选择 (a 仍多行)
      await openPanel(b.el)
      await openPanel(a.el)
      expect(modes()[1]?.getAttribute('aria-checked')).toBe('true')
      a.app.unmount()
      a.el.remove()
      // 组件销毁重建恢复字段默认 (单行)
      const again = mountPicker({ options: names })
      try {
        await openPanel(again.el)
        expect(modes()[0]?.getAttribute('aria-checked')).toBe('true')
      } finally {
        again.app.unmount()
        again.el.remove()
      }
    } finally {
      a.el.remove()
      b.app.unmount()
      b.el.remove()
    }
  })

  it('人员标签只显姓名、多 ID 同名可分别查看与移除；非人员保留原名；历史缺项保留原值', async () => {
    const { el, picked } = mountPicker({ options: [
      { v: 'u1', t: '张三 #1', name: '张三', detail: '张三 · 技术部 · 账号 #1' },
      { v: 'u2', t: '张三 #2', name: '张三', detail: '张三 · 行政部 · 账号 #2' },
      { v: 'ind', t: '制造业（已停用）' },
    ] })
    picked.value = ['u1', 'u2', 'ind', 'missing']
    await nextTick()
    expect(chips(el)).toEqual(['张三×', '张三×', '制造业（已停用）×', 'missing×'])
    const names = el.querySelectorAll('.ppk-name')
    names[0]?.dispatchEvent(new MouseEvent('mouseenter'))
    await new Promise((r) => setTimeout(r, 140))
    expect(document.querySelector('.oa-tip')?.textContent).toBe('张三 · 技术部 · 账号 #1')
    names[0]?.dispatchEvent(new MouseEvent('mouseleave'))
    names[1]?.dispatchEvent(new MouseEvent('mouseenter'))
    await new Promise((r) => setTimeout(r, 140))
    expect(document.querySelector('.oa-tip')?.textContent).toBe('张三 · 行政部 · 账号 #2')
    names[1]?.dispatchEvent(new MouseEvent('mouseleave'))
    // 移除第一位同名, 只移除目标 ID
    el.querySelector('.x-tag')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(picked.value).toEqual(['u2', 'ind', 'missing'])
    expect(chips(el)).toEqual(['张三×', '制造业（已停用）×', 'missing×'])
  })

  it('单行按实际宽度尽量多显 +「+N」；加宽后计数消失；悬停 +N 列全部已选且随增删同步', async () => {
    const layout = fakeLayout(160)
    const { el, picked, app } = mountPicker({ options: names })
    try {
      picked.value = ['周敏', '林川', '陈锐']
      await nextTick()
      await nextTick()
      // 160 宽: 放得下前两项 + 余数
      expect(chips(el)).toEqual(['周敏×', '林川×'])
      expect(more(el)).toBe('+1')
      // 悬停「+N」展示全部已选项 (含框内已显示项), 按已选顺序
      el.querySelector('.ppk-more')?.dispatchEvent(new MouseEvent('mouseenter'))
      await nextTick()
      const rows = (): string[] =>
        [...el.querySelectorAll('.ppk-more-row')].map((r) => r.textContent?.trim() ?? '')
      expect(rows()).toEqual(['周敏', '林川', '陈锐'])
      // 增删后名单与余数同步
      picked.value = [...picked.value, '赵六', '孙七', '钱八']
      await nextTick()
      await nextTick()
      expect(rows()).toHaveLength(6)
      expect(rows()[5]).toBe('钱八')
      expect(more(el)).toBe('+4')
      el.querySelector('.x-tag')?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await nextTick()
      await nextTick()
      expect(picked.value).toEqual(['林川', '陈锐', '赵六', '孙七', '钱八'])
      expect(rows()[0]).toBe('林川')
      expect(more(el)).toBe('+3')
      // 放宽到全部放得下: 计数消失, 全部标签可见
      await layout.setWidth(1000)
      expect(chips(el)).toEqual(['林川×', '陈锐×', '赵六×', '孙七×', '钱八×'])
      expect(more(el)).toBe('')
      // 再缩窄: 至少保留一项 + 余数, 不让余数被挤掉
      await layout.setWidth(90)
      expect(chips(el)).toEqual(['林川×'])
      expect(more(el)).toBe('+4')
    } finally {
      layout.restore()
      app.unmount()
      el.remove()
    }
  })

  it('多行显示换行展示全部标签且不显示 +N；切回单行按当前宽度折叠', async () => {
    const layout = fakeLayout(160)
    const { el, picked, app } = mountPicker({ options: names })
    try {
      picked.value = ['周敏', '林川', '陈锐']
      await openPanel(el)
      await nextTick()
      await nextTick()
      expect(chips(el)).toEqual(['周敏×', '林川×'])
      expect(more(el)).toBe('+1')
      const modeBtns = [...document.body.querySelectorAll<HTMLButtonElement>('.oa-pop-mode button')]
      modeBtns[1]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await nextTick()
      await nextTick()
      expect(chips(el)).toEqual(['周敏×', '林川×', '陈锐×'])
      expect(more(el)).toBe('')
      modeBtns[0]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
      await nextTick()
      await nextTick()
      expect(chips(el)).toEqual(['周敏×', '林川×'])
      expect(more(el)).toBe('+1')
    } finally {
      layout.restore()
      app.unmount()
      el.remove()
    }
  })

  it('切到多行后搜索/连续勾选/筛选全选/键盘/中文输入法/禁用候选行为照旧', async () => {
    const { el, picked } = mountPicker({ options: ['周敏', '林川', { v: 'dis', t: '陈锐', disabled: true }] })
    await openPanel(el)
    const modeBtns = (): HTMLButtonElement[] =>
      [...document.body.querySelectorAll<HTMLButtonElement>('.oa-pop-mode button')]
    modeBtns()[1]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    // 搜索筛选 + 连续勾选/取消不关面板
    await type(el, '林')
    expect(optTexts(el)).toEqual(['林川'])
    await clickOpt(el, 0)
    expect(picked.value).toEqual(['林川'])
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    await clickOpt(el, 0)
    expect(picked.value).toEqual([])
    // 筛选后批量全选/取消全选（disabled 不入）
    await type(el, '')
    await clickBar(el, 0)
    expect(picked.value).toEqual(['周敏', '林川'])
    await clickBar(el, 0)
    expect(picked.value).toEqual([])
    // 键盘方向键跳过 disabled + 回车勾选
    await key(el, 'ArrowDown')
    await key(el, 'Enter')
    expect(picked.value).toEqual(['林川'])
    // 中文输入法组词期退格不删已选、回车不加项; 落字后 disabled 候选灰显不可选
    const inp = await compose(el, 'lin')
    await key(el, 'Backspace')
    expect(picked.value).toEqual(['林川'])
    await key(el, 'Enter')
    expect(picked.value).toEqual(['林川'])
    inp.value = '陈'
    inp.dispatchEvent(new CompositionEvent('compositionend', { data: '陈' }))
    await nextTick()
    expect(optTexts(el)).toEqual(['陈锐'])
    await key(el, 'Enter')
    expect(picked.value).toEqual(['林川'])
    await clickOpt(el, 0)
    expect(picked.value).toEqual(['林川'])
    // 切回单行仍保留已选
    modeBtns()[0]?.dispatchEvent(new MouseEvent('click', { bubbles: true }))
    await nextTick()
    expect(chips(el)).toContain('林川×')
  })
})

describe('MultiSelect 批量全选（按当前筛选）', () => {
  it('工具栏「已选 n/N」不随筛选变；全选只加筛选命中的未选项', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    expect(barCount(el)).toBe('已选 0/3')
    await type(el, '林')
    expect(barBtn(el, 0)?.textContent?.trim()).toBe('全选（1）')
    await clickBar(el, 0)
    expect(picked.value).toEqual(['林川'])
    expect(barBtn(el, 0)?.textContent?.trim()).toBe('取消全选（1）')
    await type(el, '')
    expect(barCount(el)).toBe('已选 1/3') // N 是全部可选项数, 不随筛选缩水
    expect(barBtn(el, 0)?.textContent?.trim()).toBe('全选（2）')
    el.remove()
  })

  it('取消全选只移除筛选命中的已选项，筛选外的已选保留', async () => {
    const { el, picked } = mountPicker({ options: names })
    picked.value = ['周敏']
    await nextTick()
    await openPanel(el)
    await type(el, '林')
    await clickBar(el, 0)
    expect(picked.value).toEqual(['周敏', '林川'])
    await clickBar(el, 0)
    expect(picked.value).toEqual(['周敏'])
    el.remove()
  })

  it('无筛选时全选全部非 disabled；命中全被 disabled 时按钮禁用', async () => {
    const { el, picked } = mountPicker({ options: ['周敏', { v: 'linchuan', t: '林川', disabled: true }, '陈锐'] })
    await openPanel(el)
    expect(barCount(el)).toBe('已选 0/2')
    expect(barBtn(el, 0)?.textContent?.trim()).toBe('全选（2）')
    await clickBar(el, 0)
    expect(picked.value).toEqual(['周敏', '陈锐'])
    await type(el, '林')
    expect(barBtn(el, 0)?.textContent?.trim()).toBe('全选（0）')
    expect(barBtn(el, 0)?.disabled).toBe(true)
    el.remove()
  })

  it('清空：空值时禁用，点击清空全部且不关面板', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    expect(barBtn(el, 1)?.textContent?.trim()).toBe('清空')
    expect(barBtn(el, 1)?.disabled).toBe(true)
    await clickBar(el, 0)
    expect(picked.value).toEqual(names)
    expect(barBtn(el, 1)?.disabled).toBe(false)
    await clickBar(el, 1)
    expect(picked.value).toEqual([])
    expect(document.body.querySelector('.oa-pop')).toBeTruthy()
    el.remove()
  })

  it('工具栏在 listbox 之外, 候选行仍唯一归属于内层 listbox', async () => {
    const { el } = mountPicker({ options: names })
    await openPanel(el)
    const pop = document.body.querySelector('.oa-pop')
    expect(pop?.getAttribute('role')).toBeNull()
    const lb = pop?.querySelector('[role="listbox"]')
    expect(lb?.querySelectorAll('[role="option"]').length).toBe(names.length)
    expect(pop?.querySelector('.oa-pop-bar')?.closest('[role="listbox"]')).toBeNull()
    el.remove()
  })
})

describe('MultiSelect 输入法合成态', () => {
  it('组词期间退格不删已选、回车不加项、方向键不移动高亮；组词结束恢复', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await clickOpt(el, 0)
    const inp = await compose(el, 'lin')
    expect(document.body.querySelectorAll('.oa-opt')[0]?.classList.contains('cur')).toBe(true)
    await key(el, 'Backspace')
    expect(picked.value).toEqual(['周敏'])
    await key(el, 'Enter')
    expect(picked.value).toEqual(['周敏'])
    await key(el, 'ArrowDown')
    expect(document.body.querySelectorAll('.oa-opt')[0]?.classList.contains('cur')).toBe(true)
    // 落字: 浏览器把候选写进输入框, compositionend 后 q 取落字文本
    inp.value = '林'
    inp.dispatchEvent(new CompositionEvent('compositionend', { data: '林' }))
    await nextTick()
    expect(optTexts(el)).toEqual(['林川'])
    await key(el, 'Enter')
    expect(picked.value).toEqual(['周敏', '林川'])
    el.remove()
  })

  it('按键自带 isComposing 时同样让位（无 compositionstart 也拦得住）', async () => {
    const { el, picked } = mountPicker({ options: names })
    await openPanel(el)
    await clickOpt(el, 0)
    el.querySelector('.ppk-inp')?.dispatchEvent(
      new KeyboardEvent('keydown', { key: 'Backspace', isComposing: true, bubbles: true, cancelable: true }),
    )
    await nextTick()
    expect(picked.value).toEqual(['周敏'])
    el.remove()
  })
})
