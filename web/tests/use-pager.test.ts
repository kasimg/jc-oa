// usePager 纯函数单测: 页数向上取整 / 当前页切片 / rangeLabel 四态 / reset 回一页 /
// rows getter 动态增长联动 / initialSize 自定义; 另有 pageSlots (分页条页码槽) 的表驱动钉死
// 无生命周期 (只吃 shallowRef + computed), 照 vue-testing skill「简单 composable 直测」口径直接调用, 不挂载;
// 全角连接符等各页自有变体保留本地实现, 不在本函数语义内 (见 usePager.ts 头注释)
import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import { pageSlots, usePager } from '@/composables/usePager'

describe('usePager', () => {
  it('pageCount 向上取整: 10 条每页 3 → 4 页; 整除时不空翻', () => {
    const rows = Array.from({ length: 10 }, (_, i) => i)
    expect(usePager(() => rows, 3).pageCount.value).toBe(4)
    expect(usePager(() => rows, 5).pageCount.value).toBe(2)
  })

  it('paged 只切当前页那段 (中段 4-6)', () => {
    const rows = [1, 2, 3, 4, 5, 6, 7, 8, 9, 10]
    const p = usePager(() => rows, 3)
    p.page.value = 2
    expect(p.paged.value).toEqual([4, 5, 6])
  })

  it('rangeLabel 四态: 共 0 条 / 首页 1-10 / 中段 11-20 / 尾页 min 截断', () => {
    const empty = usePager<number>(() => [], 10)
    expect(empty.rangeLabel.value).toBe('共 0 条')

    const rows = Array.from({ length: 25 }, (_, i) => i + 1)
    const p = usePager(() => rows, 10)
    expect(p.rangeLabel.value).toBe('共 25 条，第 1-10 条') // 首页
    p.page.value = 2
    expect(p.rangeLabel.value).toBe('共 25 条，第 11-20 条') // 中段
    p.page.value = 3
    expect(p.rangeLabel.value).toBe('共 25 条，第 21-25 条') // 尾页 min 截断
  })

  it('reset 回第一页', () => {
    const rows = Array.from({ length: 25 }, (_, i) => i)
    const p = usePager(() => rows, 10)
    p.page.value = 3
    p.reset()
    expect(p.page.value).toBe(1)
    expect(p.paged.value).toEqual(rows.slice(0, 10))
  })

  it('rows 传 getter: 上游响应式源动态增长后 pageCount 联动重算', () => {
    // 生产形态 getter 读 computed/ref (如 () => filtered.value) —— 普通数组无响应性, computed 不追
    const rows = ref<number[]>([])
    const p = usePager(() => rows.value, 10)
    expect(p.pageCount.value).toBe(1)
    rows.value.push(...Array.from({ length: 21 }, (_, i) => i))
    expect(p.pageCount.value).toBe(3) // computed 随 getter 的响应式依赖重算
  })

  it('initialSize 自定义每页条数', () => {
    const rows = Array.from({ length: 7 }, (_, i) => i)
    const p = usePager(() => rows, 3)
    expect(p.pageSize.value).toBe(3)
    expect(p.paged.value).toEqual([0, 1, 2])
    expect(p.pageCount.value).toBe(3)
  })

  // 2026-11-14 列表统一刀②: 缺省 20 是单源真值, 各页不再显式传参 (传 10/20 一律删)
  it('缺省每页 20 条', () => {
    const rows = Array.from({ length: 45 }, (_, i) => i)
    const p = usePager(() => rows)
    expect(p.pageSize.value).toBe(20)
    expect(p.pageCount.value).toBe(3)
    expect(p.paged.value).toHaveLength(20)
    expect(p.rangeLabel.value).toBe('共 45 条，第 1-20 条')
  })
})

// 分页条页码槽 (2026-11-13 薪酬修毛病刀): 首页 + 末页 + 当前页前后各一页, 断开处插不可点 '…'
describe('pageSlots', () => {
  const cases: [string, number, number, (number | '…')[]][] = [
    ['1/1', 1, 1, [1]],
    ['3/2', 3, 2, [1, 2, 3]],
    ['5/4', 5, 4, [1, '…', 3, 4, 5]],
    ['5/1', 5, 1, [1, 2, '…', 5]],
    ['5/2', 5, 2, [1, 2, 3, '…', 5]],
    // 6/3: 槽 = {1, 2, 3, 4, 6}, 4 与 6 断开 → 省略号; 计划档原表「1 2 3 4 5 6」与规则冲突, 以规则为准
    ['6/3', 6, 3, [1, 2, 3, 4, '…', 6]],
    ['20/10', 20, 10, [1, '…', 9, 10, 11, '…', 20]],
    ['20/2', 20, 2, [1, 2, 3, '…', 20]],
    ['20/1', 20, 1, [1, 2, '…', 20]],
  ]
  it.each(cases)('%s', (_label, total, cur, expected) => {
    expect(pageSlots(total, cur)).toEqual(expected)
  })

  it('入参越界兜底: cur clamp 到 [1, total], total 至少按 1 页', () => {
    expect(pageSlots(1, 1)).toEqual([1])
    expect(pageSlots(1, 9)).toEqual([1])
    expect(pageSlots(0, 1)).toEqual([1])
    expect(pageSlots(20, 0)).toEqual([1, 2, '…', 20])
    expect(pageSlots(20, 99)).toEqual([1, '…', 19, 20])
  })
})
