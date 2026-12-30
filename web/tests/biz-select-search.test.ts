// 下拉/人员选择的搜索口径（照 SRC/web/src/biz/__tests__/selectSearch.test.js 的相关段落）
import { describe, expect, it } from 'vitest'
import { filterOptions, matchOption, normKey } from '@/biz/selectSearch'
import type { SearchOption } from '@/biz/selectSearch'

const O = (label: string, value: string = label): SearchOption => ({ label, value })
const CUST: SearchOption[] = [
  O('请选择', ''),
  O('声谷传媒（KF-001）', 'c1'),
  O('字节（ZJ）', 'c2'),
  O('TEST-CUS-甲公司（TEST-CUS-k01）', 'c3'),
  O('TEST-CUS-乙公司（TEST-CUS-k02）', 'c4'),
]

describe('normKey', () => {
  it('大小写不敏感、全角转半角、去掉分隔符', () => {
    expect(normKey('KF-001')).toBe('kf001')
    expect(normKey('（ZJ）')).toBe('zj')
    expect(normKey('  a b  ')).toBe('ab')
    expect(normKey(null)).toBe('')
  })
})

describe('matchOption', () => {
  it('打编号能命中括号里的部分', () => {
    expect(matchOption(CUST[3]!, 'k01')).toBe(true)
    expect(matchOption(CUST[3]!, 'cusk01')).toBe(true) // 去掉了中间的 '-'
    expect(matchOption(CUST[3]!, 'K01')).toBe(true)
  })
  it('多个词是与关系，不是或关系', () => {
    expect(matchOption(CUST[3]!, '甲 k01')).toBe(true)
    expect(matchOption(CUST[3]!, '甲 k02')).toBe(false)
  })
  it('空查询全部命中', () => {
    expect(matchOption(CUST[1]!, '')).toBe(true)
    expect(matchOption(CUST[1]!, '   ')).toBe(true)
  })
  it('也能按 value 找', () => {
    expect(matchOption(CUST[2]!, 'c2')).toBe(true)
  })
})

describe('filterOptions', () => {
  it('空查询原样返回，含占位项', () => {
    expect(filterOptions(CUST, '')).toHaveLength(CUST.length)
  })
  it('有查询时占位项被筛掉', () => {
    expect(filterOptions(CUST, '公司').map((o) => o.value)).toEqual(['c3', 'c4'])
  })
  it('无命中返回空数组而不是全量', () => {
    expect(filterOptions(CUST, 'zzz')).toEqual([])
  })
})
