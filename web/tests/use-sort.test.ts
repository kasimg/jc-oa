// useSort 纯函数单测: 排序键 + 方向 + 表头翻转 + sorted 计算的通用语义
// (同列翻转 / 新列重置 / 箭头三态 / 数字相减 / 字符串 localeCompare / 未选列原样返回 / 副本不改原数组)
// 无生命周期 (只吃 shallowRef), 照 vue-testing skill「简单 composable 直测」口径直接调用, 不挂载;
// ar/reim 三态循环与 system 无键三态是各页本地实现, 不在本函数语义内 (见 useSort.ts 头注释)
import { describe, expect, it } from 'vitest'
import { useSort } from '@/composables/useSort'

describe('useSort', () => {
  it('初始 key 为空串起步, 方向默认 asc', () => {
    const s = useSort<string>('')
    expect(s.key.value).toBe('')
    expect(s.dir.value).toBe('asc')
  })

  it('同列点击翻转 asc↔desc', () => {
    const s = useSort<string>('')
    s.toggle('amount')
    expect(s.dir.value).toBe('asc')
    s.toggle('amount')
    expect(s.dir.value).toBe('desc')
    s.toggle('amount')
    expect(s.dir.value).toBe('asc')
  })

  it('点新列换键并重置为 asc (缺省 newKeyDir)', () => {
    const s = useSort<string>('')
    s.toggle('amount')
    s.toggle('amount') // 已翻到 desc
    s.toggle('name')
    expect(s.key.value).toBe('name')
    expect(s.dir.value).toBe('asc')
  })

  it('newKeyDir: "desc" 变体 —— 点新列先降序, 同列再点翻回 asc (ProjDailyTab 日报口径)', () => {
    const s = useSort<string>('', { newKeyDir: 'desc' })
    s.toggle('day')
    expect(s.key.value).toBe('day')
    expect(s.dir.value).toBe('desc')
    s.toggle('day')
    expect(s.dir.value).toBe('asc')
  })

  it('initialDir: "desc" 起步, 未点击即生效 (我的申请 /my-requests 口径)', () => {
    const s = useSort('at', { initialDir: 'desc' })
    expect(s.key.value).toBe('at')
    expect(s.dir.value).toBe('desc')
    expect(s.mark('at')).toBe('↓')
  })

  it('mark: 当前列 ↑/↓ 随方向, 其余列 ↕', () => {
    const s = useSort<string>('')
    expect(s.mark('amount')).toBe('↕')
    s.toggle('amount')
    expect(s.mark('amount')).toBe('↑')
    expect(s.mark('name')).toBe('↕')
    s.toggle('amount')
    expect(s.mark('amount')).toBe('↓')
  })

  it('sorted: 数字按相减结果排序, asc/desc 随方向翻', () => {
    const s = useSort('v')
    const rows = [{ v: 30 }, { v: 10 }, { v: 20 }]
    expect(s.sorted(rows, (r) => r.v).map((r) => r.v)).toEqual([10, 20, 30])
    s.toggle('v')
    expect(s.sorted(rows, (r) => r.v).map((r) => r.v)).toEqual([30, 20, 10])
  })

  it('sorted: 字符串走 localeCompare (zh 拼音序), locale 选项可传 zh-CN', () => {
    const s = useSort('name')
    const rows = [{ name: '张三' }, { name: '李四' }, { name: '陈五' }]
    // 拼音序 陈(chen) < 李(li) < 张(zhang), 与码点序 (李 < 陈) 相反 —— 钉住 locale 真传进了 localeCompare
    expect(s.sorted(rows, (r) => r.name).map((r) => r.name)).toEqual(['陈五', '李四', '张三'])
    s.toggle('name')
    expect(s.sorted(rows, (r) => r.name).map((r) => r.name)).toEqual(['张三', '李四', '陈五'])
    const cn = useSort('name', { locale: 'zh-CN' })
    expect(cn.sorted(rows, (r) => r.name).map((r) => r.name)).toEqual(['陈五', '李四', '张三'])
  })

  it('未选列时 sorted 原样返回同一引用 (各页默认排序在调用处兜底)', () => {
    const s = useSort<string>('')
    const rows = [{ v: 2 }, { v: 1 }]
    expect(s.sorted(rows, (r) => r.v)).toBe(rows)
  })

  it('选列后排序返回副本, 不改原数组', () => {
    const s = useSort('v')
    const rows = [{ v: 3 }, { v: 1 }, { v: 2 }]
    const out = s.sorted(rows, (r) => r.v)
    expect(out).not.toBe(rows)
    expect(rows.map((r) => r.v)).toEqual([3, 1, 2]) // 原数组序原样
    expect(out.map((r) => r.v)).toEqual([1, 2, 3])
  })
})
