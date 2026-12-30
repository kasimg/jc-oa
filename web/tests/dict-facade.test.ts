// biz/dict 字典读出口 facade (T1): dictEntries/dictLabels/dictChipText —— 外部不摸 values/keys 平行数组
import { describe, expect, it } from 'vitest'
import { dictChipText, dictEntries, dictLabels } from '@/biz/dict'

describe('dictChipText 展示规则单源', () => {
  it('有标识=名称（标识）全角括号; 无标识=纯名称; 空白串视同无标识', () => {
    expect(dictChipText({ label: '现金', code: 'cash' })).toBe('现金（cash）')
    expect(dictChipText({ label: '其他', code: '' })).toBe('其他')
    expect(dictChipText({ label: '其他', code: '   ' })).toBe('其他')
  })
})

describe('dictEntries 下标对齐', () => {
  it('values/keys 对齐产 entries; keys 短于 values 尾部 code 空串; 空白标识归空; row undefined → []', () => {
    const row = { values: ['现金', '银行', '其他'], keys: ['cash', 'bank'] }
    expect(dictEntries(row)).toEqual([
      { label: '现金', code: 'cash' },
      { label: '银行', code: 'bank' },
      { label: '其他', code: '' },
    ])
    expect(dictEntries({ values: ['a'], keys: ['  '] })).toEqual([{ label: 'a', code: '' }])
    expect(dictEntries(undefined)).toEqual([])
  })
})

describe('dictLabels 与原 `findDictRow(x)?.values ?? []` 等价', () => {
  it('只取 label 列; undefined row → []', () => {
    expect(dictLabels({ values: ['甲', '乙'], keys: ['x', 'y'] })).toEqual(['甲', '乙'])
    expect(dictLabels({ values: ['甲', '乙'] })).toEqual(['甲', '乙'])
    expect(dictLabels(undefined)).toEqual([])
  })
})

describe('出口形状无序号占位', () => {
  it('缺标识的 entries: code 全为空串、label 不含（数字）注入, chip 出纯名称', () => {
    const entries = dictEntries({ values: ['甲', '乙', '丙'], keys: [] })
    expect(entries.map((e) => e.code)).toEqual(['', '', ''])
    for (const e of entries) {
      expect(e.label).not.toMatch(/（\d+）/)
      expect(dictChipText(e)).toBe(e.label)
    }
  })
})
