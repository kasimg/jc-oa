import { describe, expect, it } from 'vitest'
import { csvRow } from '../src/utils/csv'

describe('csvRow 导出转义', () => {
  it('普通单元格不加引号', () => {
    expect(csvRow(['名称', 1234.5, '合计'])).toBe('名称,1234.5,合计')
  })
  it('含逗号/引号/换行按 RFC4180 包裹并加倍内嵌引号', () => {
    expect(csvRow(['A,B'])).toBe('"A,B"')
    expect(csvRow(['say "hi"'])).toBe('"say ""hi"""')
    expect(csvRow(['两\n行'])).toBe('"两\n行"')
  })
  it('公式注入前缀 = @ + 加单引号中和', () => {
    expect(csvRow(['=SUM(A1:A9)'])).toBe("'=SUM(A1:A9)")
    expect(csvRow(['@cmd|calc'])).toBe("'@cmd|calc")
    expect(csvRow(['+1+1'])).toBe("'+1+1")
  })
  it('负数保持可计算: 数字类型与负金额字符串均不加前缀', () => {
    expect(csvRow([-5000, (-5000.5).toFixed(2)])).toBe('-5000,-5000.50')
  })
  it('空串/undefined 落为空单元格', () => {
    expect(csvRow(['', undefined as unknown as string, 'x'])).toBe(',,x')
  })
})
