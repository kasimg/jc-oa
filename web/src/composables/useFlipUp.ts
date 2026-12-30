// 弹层向上翻单源 (样式统一 刀1 从 OaSelect 抽出, MultiSelect 补同款): 展开时量壳下方「最近裁切容器」
// 还剩多少, 装不下就翻到框上方 (2026-11-30 分页下拉翻向刀: 不再只量窗口 —— 圆角卡 overflow-hidden
// 会在卡底裁掉朝下弹层; 上下都不够时开去空间大的一边)。阈值缺省 248 = main.css .oa-pop max-height
// 240 + 8 缝 (改那边同步改这里)。
import { shallowRef, watch } from 'vue'
import type { Ref } from 'vue'

/** 弹层翻向判定: 下方装不下弹层且上方比下方大 → 朝上 (纯函数, 测试直调) */
export function flipUpOf(
  box: { top: number; bottom: number },
  limit: { top: number; bottom: number },
  need: number,
): boolean {
  const down = limit.bottom - box.bottom
  const up = box.top - limit.top
  return down < need && up > down
}

/** 裁切边界 = 视口 ∩ 所有 overflow 非 visible 祖先 (absolute 弹层只能活在这张框内) */
function limitOf(el: HTMLElement): { top: number; bottom: number } {
  const limit = { top: 0, bottom: window.innerHeight }
  for (let n = el.parentElement; n; n = n.parentElement) {
    const s = getComputedStyle(n)
    if (s.overflowX === 'visible' && s.overflowY === 'visible') continue
    const r = n.getBoundingClientRect()
    limit.top = Math.max(limit.top, r.top)
    limit.bottom = Math.min(limit.bottom, r.bottom)
  }
  return limit
}

/** el: 取壳元素的 getter (useTemplateRef/ref 都能包); open: 展开态 (watch 它来量一次); need: 弹层高 (缺省 248) */
export function useFlipUp(
  el: () => HTMLElement | null,
  open: Readonly<Ref<boolean>>,
  need: () => number = () => 248,
): Readonly<Ref<boolean>> {
  const up = shallowRef(false)
  watch(open, (v) => {
    const box = el()
    if (v && box) up.value = flipUpOf(box.getBoundingClientRect(), limitOf(box), need())
  })
  return up
}