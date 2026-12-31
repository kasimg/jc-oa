// OaSelect 交互测试助手 (2026-11-05 下拉框全仓统一刀随刀落):
// 换装后弹层是自绘 div(.oa-pop/.oa-opt) 而非原生 <select>, DOM 驱动口径统一收这里 ——
// 打开 = 点壳(失焦 120ms 才关, jsdom 里 setTimeout 由 flushPromises 排空), 选中 = mousedown 候选行。
// 词面断言用 oaOptionsOf / oaSelectedOf, 与旧测试里「读 option 文案」同语义。
// 本仓测试不装 @vue/test-utils: 壳面只要 { element: Element } 一个字段 —— wrapper 的根元素、
// 裸 createApp 挂载根、测试自带的 OaLike 适配器都能直接喂进来。
import { flushPromises } from './flushPromises'

/** 可喂给助手的最小壳面: 任何带根元素的对象 (结构类型, 多余字段无妨) */
export interface OaLike {
  element: Element
}

type Sel = string | OaLike | { element: Element }

function resolve(host: OaLike, sel: Sel): Element {
  if (typeof sel !== 'string') return sel.element
  const direct = host.element.querySelector(sel)
  if (!direct) throw new Error(`OaSelect 助手: 找不到 ${sel}`)
  return direct
}

function findPop(root: Element): Element | null {
  const id = root.getAttribute('aria-controls') ?? root.querySelector('[aria-controls]')?.getAttribute('aria-controls')
  if (id) return document.getElementById(id)
  return root.querySelector('.oa-pop') ?? document.body.querySelector('.oa-pop')
}

/** 选中候选: 点开壳 (已开着不再点 —— 点壳是开合切换, 2026-11-06) → 点中词面为 label 的那一行 (exact 优先, 兼容子串) */
export async function pickOa(host: OaLike, sel: Sel, label: string): Promise<void> {
  const root = resolve(host, sel)
  if (!findPop(root)) {
    root.dispatchEvent(new Event('click'))
    await flushPromises()
  }
  const pop = findPop(root)
  const opt = [...(pop ?? root).querySelectorAll('.oa-opt')].map((el) => ({ el, text: el.textContent?.trim() ?? '' }))
    .find((o) => o.text === label || o.text.includes(label))
  if (!opt) throw new Error(`OaSelect 助手: ${sel} 里没有候选「${label}」; 实有: ${oaOptionsOf(host, sel).join(' / ')}`)
  opt.el.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true }))
  await flushPromises()
}

/** 当前候选词面清单 (对应旧测试 findAll('option').map(o => o.text)) */
export function oaOptionsOf(host: OaLike, sel: Sel): string[] {
  const root = resolve(host, sel)
  const pop = findPop(root)
  return [...(pop ?? root).querySelectorAll('.oa-opt')].map((o) => o.textContent?.trim() ?? '')
}

/** 当前选中词面: 有值 = .oas-cur 文本; 空值/未选 = input placeholder 或禁用态 .oas-none 词面 */
export function oaSelectedOf(host: OaLike, sel: Sel): string {
  const root = resolve(host, sel)
  const cur = root.querySelector('.oas-cur')
  if (cur) return cur.textContent?.trim() ?? ''
  const none = root.querySelector('.oas-none')
  if (none) return none.textContent?.trim() ?? ''
  const inp = root.querySelector('input')
  return inp?.getAttribute('placeholder') ?? ''
}
