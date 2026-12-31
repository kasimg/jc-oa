import type { Directive } from 'vue'

/**
 * v-oa-tip — 全站悬浮提示指令 (图标统一刀 刀A 2026-11-14; §8.6 裁决: 自定义轻量 tooltip
 * 渐进替原生 title —— 原生 ~500ms 延时是行钮「不知道图标什么意思」的痛点, 本指令 ≤80ms)。
 * 形态定案: 指令而非包装组件 —— 挂现有元素零 DOM 结构变化, 长尾 title 替换只改属性名;
 * 全局注册见 main.ts (app.directive), OaTable 表头/单元格/行钮三处先行。
 * 浮层单例挂 body, 样式单源 main.css `.oa-tip` (toast-info 实底 + 白字, E4 浮层禁 *-soft)。
 * 可达性: focusin/focusout 与悬浮同款 (原生 title 同款行为); 读屏文案由元素自带 aria-label 承担。
 */

/** 悬浮延时单源 (§8.6 上限 80ms; 测试用它对表) */
export const OA_TIP_DELAY = 80

let tip: HTMLElement | undefined
let host: HTMLElement | undefined
let timer: number | undefined

/** 触发元素 → 当前文案 (updated 时刷新; 空串/undefined = 不显, 同原生 title 空值) */
const texts = new WeakMap<HTMLElement, string>()
/** 挂了 .overflow 修饰符的元素集合: 仅当文本真实横向溢出时才弹出 */
const overflowOnly = new WeakSet<HTMLElement>()

function canShowTip(el: HTMLElement): boolean {
  if (!texts.get(el)) return false
  if (overflowOnly.has(el) && el.scrollWidth <= el.clientWidth) return false
  return true
}

function hide(): void {
  if (timer !== undefined) {
    clearTimeout(timer)
    timer = undefined
  }
  tip?.remove()
  tip = undefined
  host = undefined
  window.removeEventListener('scroll', hide, true)
  window.removeEventListener('resize', hide)
}

function show(el: HTMLElement): void {
  const text = texts.get(el)
  if (!text || !el.isConnected || !canShowTip(el)) return
  host = el
  tip = document.createElement('div')
  tip.className = 'oa-tip'
  tip.setAttribute('role', 'tooltip')
  tip.textContent = text
  document.body.appendChild(tip)
  // 定位: 触发元素上方 6px 优先, 顶不够翻下方; 水平居中并夹在视口内
  const r = el.getBoundingClientRect()
  const { offsetWidth: tw, offsetHeight: th } = tip
  const x = Math.min(Math.max(8, r.left + r.width / 2 - tw / 2), window.innerWidth - tw - 8)
  const above = r.top - th - 6 >= 8
  tip.style.left = `${Math.round(x)}px`
  tip.style.top = `${Math.round(above ? r.top - th - 6 : r.bottom + 6)}px`
  // 滚动/缩放让锚点失效, 直接藏 (下次悬浮重新定位)
  window.addEventListener('scroll', hide, true)
  window.addEventListener('resize', hide)
}

function onEnter(this: HTMLElement): void {
  hide()
  if (!canShowTip(this)) return
  timer = window.setTimeout(() => {
    timer = undefined
    show(this)
  }, OA_TIP_DELAY)
}

export const vOaTip: Directive<HTMLElement, string | undefined> = {
  mounted(el, { value, modifiers }) {
    texts.set(el, value ?? '')
    if (modifiers.overflow) overflowOnly.add(el)
    el.addEventListener('mouseenter', onEnter)
    el.addEventListener('mouseleave', hide)
    el.addEventListener('focusin', onEnter)
    el.addEventListener('focusout', hide)
  },
  updated(el, { value, modifiers }) {
    texts.set(el, value ?? '')
    if (modifiers.overflow) overflowOnly.add(el)
    else overflowOnly.delete(el)
    // 显示中文案热更 (行数据翻新时 tip 跟着换)
    if (tip && host === el) tip.textContent = value ?? ''
  },
  unmounted(el) {
    if (host === el) hide()
  },
}
