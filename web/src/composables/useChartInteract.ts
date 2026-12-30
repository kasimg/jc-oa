// 图表族悬浮/点击单源 (样式统一 刀1): 九件图表只管画, 扩展信息与下钻都在这里 ——
// 悬浮 = v-oa-tip 跟随式纯文本 (图表原生 title 禁绝), 点击 = sectionClick, 下落由页面接 usePaneJump。
import type { PaneJump } from './usePaneJump'

export interface ChartHit {
  /** 命中的数据键 (原值, 页面自用) */
  key: string
  /** 悬浮主文案 (纯文本: v-oa-tip 走 textContent, 不吃 HTML) */
  text: string
  /** 有下钻目标才可点 */
  jump?: PaneJump
}

/** 模板三连: v-oa-tip="tip(h)" @click="click(h)" :class="cls(h)" */
export function useChartInteract(emit: (e: 'sectionClick', hit: ChartHit) => void): {
  tip: (hit: ChartHit) => string
  click: (hit: ChartHit) => void
  cls: (hit: ChartHit) => string
} {
  return {
    tip: (hit: ChartHit): string => (hit.jump ? `${hit.text} ↗ 查看` : hit.text),
    click: (hit: ChartHit): void => {
      if (hit.jump) emit('sectionClick', hit)
    },
    cls: (hit: ChartHit): string => (hit.jump ? 'cursor-pointer' : ''),
  }
}
