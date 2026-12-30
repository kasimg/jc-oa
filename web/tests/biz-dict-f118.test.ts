// biz/dict 打款公司与付款时机校验单源 (F118 · SRC biz/dict.js payerNext/settleParamsNext 同文)
// 纯函数: 回字符串 = 拒绝的理由; 回数组/对象 = 可以写 —— 与 SRC 同一约定
import { describe, expect, it } from 'vitest'
import { payerNext, settleParamsNext } from '@/biz/dict'

const BASE = [{ short: '镇江嘉创', full: '镇江嘉创网络科技有限公司', addr: '', tel: '' }]

describe('payerNext (F118 · SRC dict.js:302-318 同文)', () => {
  it('新增态: 简称/全称必填两条带注文案 + 简称查重 + trim 后追加', () => {
    expect(payerNext([], { short: '  ', full: 'x', addr: '', tel: '' })).toBe('简称必填 —— 结算申请上选的就是它')
    expect(payerNext([], { short: '甲', full: '', addr: '', tel: '' })).toBe('全称必填 —— 结算单抬头印的是全称')
    expect(payerNext(BASE, { short: '镇江嘉创', full: 'x', addr: '', tel: '' })).toBe('简称「镇江嘉创」已经存在')
    // 与既有行同名的编辑态 (was=自己) 不算撞名 —— 查重排除 was
    expect(payerNext(BASE, { short: '镇江嘉创', full: 'x', addr: '', tel: '', was: '镇江嘉创' })).not.toBe('简称「镇江嘉创」已经存在')

    const next = payerNext(BASE, { short: ' 新甲 ', full: ' 新甲全称 ', addr: ' a ', tel: ' b ' })
    expect(Array.isArray(next)).toBe(true)
    expect(next).toHaveLength(2)
    expect(next[1]).toEqual({ short: '新甲', full: '新甲全称', addr: 'a', tel: 'b' })
    // 原表不被改写 (返回整张新表)
    expect(BASE).toHaveLength(1)
  })

  it('编辑态: was=自己放行覆写; was≠简称拦「简称是标识符」+ 被结算单据引用附注', () => {
    const next = payerNext(BASE, { short: '镇江嘉创', full: ' 全称改 ', addr: 'a2', tel: 'b2', was: '镇江嘉创' })
    expect(Array.isArray(next)).toBe(true)
    expect(next[0]).toEqual({ short: '镇江嘉创', full: '全称改', addr: 'a2', tel: 'b2' })

    expect(payerNext(BASE, { short: '改了名', full: 'x', addr: '', tel: '', was: '镇江嘉创' }, new Set(['镇江嘉创'])))
      .toBe('简称是标识符，不能改（原来是「镇江嘉创」），它已经被结算单据引用 —— 全称、地址、电话可以改')
    expect(payerNext(BASE, { short: '改了名', full: 'x', addr: '', tel: '', was: '镇江嘉创' }))
      .toBe('简称是标识符，不能改（原来是「镇江嘉创」） —— 全称、地址、电话可以改')
  })
})

describe('settleParamsNext (F118 · SRC dict.js:325-328 同文)', () => {
  it('1~31 边界: 1 与 31 过、0/32 拒、非负整数串以外一律拒', () => {
    expect(settleParamsNext('1')).toEqual({ dueDay: 1 })
    expect(settleParamsNext(' 31 ')).toEqual({ dueDay: 31 })
    expect(settleParamsNext(15)).toEqual({ dueDay: 15 })
    for (const bad of ['0', '32', '1.5', '-3', '', '  ', 'abc', '12a', null, undefined, Number.NaN]) {
      expect(settleParamsNext(bad)).toBe('期望完成日须为 1~31 的整数')
    }
  })
})
