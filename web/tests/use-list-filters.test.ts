// useListFilters 纯函数单测: 关键词多列命中任一保留 / 下拉等值 (行值 String 比较) /
// 关键词×下拉叠加 / 未选不筛 / reset 全清 / hasActive / rows getter 响应式联动 /
// null/undefined 字段字符串化不炸
// 无生命周期 (只吃 shallowRef + reactive + computed), 照 use-pager.test.ts「简单 composable 直测」口径
import { describe, expect, it } from 'vitest'
import { ref } from 'vue'
import { useListFilters } from '@/composables/useListFilters'

interface Row {
  name: string
  cat: number
  enabled: boolean
  note?: string
}

const ROWS: Row[] = [
  { name: '基本工资', cat: 1, enabled: true },
  { name: '事假扣除', cat: 2, enabled: true, note: '按日折算' },
  { name: '个税', cat: 2, enabled: false },
]

function setup(): ReturnType<typeof useListFilters<Row, 'name' | 'cat' | 'enabled' | 'note'>> {
  return useListFilters<Row, 'name' | 'cat' | 'enabled' | 'note'>(() => ROWS, {
    keywordKeys: ['name', 'note'],
    selects: [
      { key: 'cat', options: [{ v: '1', t: '应发' }, { v: '2', t: '扣项' }] },
      { key: 'enabled', options: [{ v: 'true', t: '启用' }, { v: 'false', t: '停用' }] },
    ],
  })
}

describe('useListFilters', () => {
  it('未筛 = 全量原样', () => {
    expect(setup().filtered.value).toEqual(ROWS)
  })

  it('关键词多列匹配: name 与 note 任一命中即保留; 前后空白裁掉', () => {
    const f = setup()
    f.keyword.value = '工资'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['基本工资'])
    f.keyword.value = ' 折算 '
    expect(f.filtered.value.map((r) => r.name)).toEqual(['事假扣除'])
  })

  it('关键词全不命中 = 空', () => {
    const f = setup()
    f.keyword.value = '不存在'
    expect(f.filtered.value).toEqual([])
  })

  it('下拉等值: 数字/布尔行值经 String 比较; 未选 (空串) 不筛', () => {
    const f = setup()
    f.selects.cat = '2'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['事假扣除', '个税'])
    f.selects.enabled = 'false'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['个税'])
    f.selects.cat = ''
    expect(f.filtered.value.map((r) => r.name)).toEqual(['个税'])
  })

  it('关键词 × 下拉叠加 (交集)', () => {
    const f = setup()
    f.keyword.value = '扣除'
    f.selects.cat = '1'
    expect(f.filtered.value).toEqual([])
    f.selects.cat = '2'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['事假扣除'])
  })

  it('reset 清空全部 + hasActive 随动', () => {
    const f = setup()
    expect(f.hasActive.value).toBe(false)
    f.keyword.value = '工资'
    f.selects.cat = '1'
    expect(f.hasActive.value).toBe(true)
    f.reset()
    expect(f.hasActive.value).toBe(false)
    expect(f.keyword.value).toBe('')
    expect(f.selects.cat).toBe('')
    expect(f.filtered.value).toEqual(ROWS)
  })

  it('rows 传 getter: 上游响应式源变化后 filtered 联动重算', () => {
    const rows = ref<Row[]>([])
    const f = useListFilters<Row, 'name' | 'cat' | 'enabled' | 'note'>(() => rows.value, { keywordKeys: ['name'] })
    expect(f.filtered.value).toEqual([])
    rows.value.push(...ROWS)
    expect(f.filtered.value).toHaveLength(3)
    f.keyword.value = '个税'
    expect(f.filtered.value).toHaveLength(1)
  })

  it('undefined 字段字符串化为空串不炸 (可选列进关键词匹配)', () => {
    const f = setup()
    f.keyword.value = '按日'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['事假扣除'])
  })

  it('ignoreCase 为 true 时忽略大小写匹配关键词', () => {
    const rows = [{ name: 'Alpha' }, { name: 'beta' }]
    const f = useListFilters(() => rows, { keywordKeys: ['name'], ignoreCase: true })
    f.keyword.value = 'ALPHA'
    expect(f.filtered.value.map((r) => r.name)).toEqual(['Alpha'])
  })
})
