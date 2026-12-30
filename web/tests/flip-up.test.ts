// 弹层翻向判定单测 (2026-11-30 分页下拉翻向刀): 卡底只剩十余像素时, 窗口有余量也必须朝上 ——
// 现行实现只量窗口 (ActionMenu 手写版) 会朝下开被 overflow-hidden 圆角卡裁掉, 本测试先红。
// 上下都不够时开去空间大的一边 (用户拍板)。纯函数直测, 不挂载 (照 use-pager.test.ts 口径)。
import { describe, expect, it } from 'vitest'
import { flipUpOf } from '@/composables/useFlipUp'

describe('flipUpOf', () => {
  const cases: [string, { top: number, bottom: number }, { top: number, bottom: number }, number, boolean][] = [
    // 卡底: 下方只剩 13px、窗口上方充足 → 朝上 (复现红: 定位就在这行)
    ['卡底 13px 朝上', { top: 500, bottom: 526 }, { top: 0, bottom: 539 }, 102, true],
    // 下方够高 → 朝下
    ['下方够高朝下', { top: 100, bottom: 126 }, { top: 0, bottom: 900 }, 102, false],
    // 上下都不够 (下 60 / 上 40) → 开去较大的下方
    ['都不够选下方', { top: 40, bottom: 60 }, { top: 0, bottom: 120 }, 102, false],
    // 上下都不够 (下 13 / 上 80) → 开去较大的上方
    ['都不够选上方', { top: 80, bottom: 93 }, { top: 0, bottom: 106 }, 102, true],
  ]
  it.each(cases)('%s', (_label, box, limit, need, expected) => {
    expect(flipUpOf(box, limit, need)).toBe(expected)
  })
})