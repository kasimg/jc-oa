// 打款公司单源 = 字典 payer 行 (2026-12-17 打款公司指向字典刀 锚点 3.1 #1~#3):
// 结算域的短名词表/工商全称/甲方落款信息一律从 DICT.payerInfo (PAY_COMPANIES) 现算 ——
// 字典加一行, 结算申请下拉/打款月报筛选/结算单甲方一起有; 字典为空就空, 不回落任何硬编码名单。
import { afterEach, describe, expect, it } from 'vitest'
import { PAY_COMPANIES } from '@/data/system'
import { SETTLE_BILLS, fundByPayer, payerFull, payerProfile, payerShorts } from '@/data/settles'

/** 字典换水 (与真轨 DICT.payerInfo → applyPayerInfo 同一条原地 mutate 路) */
function dict(rows: { short: string, full: string, addr: string, tel: string }[]): void {
  PAY_COMPANIES.splice(0, PAY_COMPANIES.length, ...rows)
}

const THREE = [
  { short: '镇江嘉创', full: '镇江嘉创网络科技有限公司', addr: '镇江市学府路 88 号', tel: '0511-8866****' },
  { short: '毕节嘉创', full: '毕节嘉创数据服务有限公司', addr: '毕节市碧阳大道 22 号', tel: '0857-8322****' },
  { short: '马鞍山', full: '马鞍山嘉创信息技术有限公司', addr: '马鞍山市湖东路 168 号', tel: '0555-2255****' },
]

afterEach(() => dict([]))

describe('打款公司词表读字典 payer 行', () => {
  it('字典三行 → 短名词表按字典序、全称/地址电话取 ext_json', () => {
    dict(THREE)
    expect(payerShorts()).toEqual(['镇江嘉创', '毕节嘉创', '马鞍山'])
    expect(payerFull('镇江嘉创')).toBe('镇江嘉创网络科技有限公司')
    expect(payerProfile('马鞍山')).toEqual({ addr: '马鞍山市湖东路 168 号', phone: '0555-2255****' })
  })

  it('字典新增一家（金华嘉创）→ 词表/资金汇总里立刻有，无需改代码', () => {
    dict(THREE)
    dict([...THREE, { short: '金华嘉创', full: '金华嘉创网络科技有限公司', addr: '金华市双龙南街 1 号', tel: '0579-8000****' }])
    expect(payerShorts()).toContain('金华嘉创')
    expect(payerFull('金华嘉创')).toBe('金华嘉创网络科技有限公司')
    expect(fundByPayer().map((r) => r.payer)).toEqual(['镇江嘉创', '毕节嘉创', '马鞍山', '金华嘉创'])
    expect(fundByPayer().find((r) => r.payer === '金华嘉创')?.billCount).toBe(0)
  })

  it('字典为空（真轨未换水/出厂态）→ 词表空、全称回落短名本身，不回落任何演示公司', () => {
    dict([])
    expect(payerShorts()).toEqual([])
    expect(payerFull('镇江嘉创')).toBe('镇江嘉创')
    expect(payerProfile('镇江嘉创')).toBeUndefined()
    expect(fundByPayer()).toEqual([])
  })

  it('按付款方资金汇总排除已退回结算单（作废单只留审计）', () => {
    dict(THREE)
    const before = fundByPayer().find((r) => r.payer === '镇江嘉创')!
    SETTLE_BILLS.push({ ...SETTLE_BILLS[0]!, id: 'SB-CAL-RET', payer: '镇江嘉创', state: '已退回', amount: 12345, mid: 12345, end: 0 })
    try {
      expect(fundByPayer().find((r) => r.payer === '镇江嘉创')).toEqual(before)
    } finally {
      SETTLE_BILLS.pop()
    }
  })
})
