// 团队分类选项源单测 (2026-11-30 字典化): 字典 teamCat 加项 → 表单下拉与筛选值域跟着变;
// 现档分类不在字典里时兜底补进选项, 老档案打开不被看成「未填」
import { afterEach, describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { DICT_ROWS } from '@/data/system'
import { supCatOptions, supCatValues } from '@/data/suppliers'

const teamCat = DICT_ROWS.find((d) => d.code === 'teamCat')!
const seedValues = [...teamCat.values]

afterEach(() => {
  teamCat.values.splice(0, teamCat.values.length, ...seedValues)
})

describe('团队分类选项源', () => {
  it('字典加一项, 值域和下拉选项同时多一项', () => {
    teamCat.values.splice(0, teamCat.values.length, '标注团队', '采集团队', '采集+标注团队')
    expect(supCatValues()).toEqual(['标注团队', '采集团队', '采集+标注团队'])
    expect(supCatOptions('').map((o) => o.v)).toEqual(['', '标注团队', '采集团队', '采集+标注团队'])
  })

  it('现档分类不在字典里时补进选项末位', () => {
    expect(supCatOptions('历史分类').map((o) => o.v)).toEqual(['', ...teamCat.values, '历史分类'])
  })
})