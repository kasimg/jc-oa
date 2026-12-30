// 表单格式校验器单测 (T1) —— 正反例逐条钉死后端口径:
// 正则/算法照抄 SupplierConstants.java (:236-252) + SupplierFormatGuard.java,
// 两边不同源就会出现「前端放行、后端 SUP-0018 笼统拒」; 客户开票三件含
// isInvoiceTel (CUS-0012 格式闸, 2026-10-27)。身份证校验位必须含
// 「真号过 / 校验位错拒 / 15 位拒」三例, 手机号含归一化用例 (带空格/全角空格/连字符/+86)。
import { describe, expect, it } from 'vitest'
import {
  decFieldError,
  isAcctNo,
  isBankNo,
  isEmail,
  isIdCard18,
  isInvoiceTel,
  isNonNegInt,
  isPhone,
  isUscc,
  isVatRate,
  normalizeDigits,
  normalizePhone,
} from '@/biz/validators'

describe('normalizePhone 手机号归一 (RE_PHONE_STRIP: 空白/全角空格/连字符)', () => {
  it('剥半角空格、全角空格、连字符', () => {
    expect(normalizePhone(' 139 0000 0001 ')).toBe('13900000001')
    expect(normalizePhone('139　0000　0001')).toBe('13900000001')
    expect(normalizePhone('139-0000-0001')).toBe('13900000001')
    expect(normalizePhone('13900000001')).toBe('13900000001')
  })
})

describe('normalizeDigits 数字归一 (粘贴容错: NFKC + 只留 ASCII 数字)', () => {
  it('全角数字转半角; 零宽/软连字符/空格/连字符全剥', () => {
    expect(normalizeDigits('１０４３６８１０４６２８')).toBe('104368104628')
    expect(normalizeDigits('1043\u200B6810 4628')).toBe('104368104628')
    expect(normalizeDigits('1043-6810-4628')).toBe('104368104628')
    expect(normalizeDigits('1043\u00AD6810\u200E4628')).toBe('104368104628')
    expect(normalizeDigits('104368104628')).toBe('104368104628')
  })
  it('洗不出位数就剩多少算多少 (位数判据照旧拦截)', () => {
    expect(normalizeDigits('')).toBe('')
    expect(normalizeDigits('abc')).toBe('')
    expect(normalizeDigits('1043 abc 6810')).toBe('10436810')
  })
})

describe('isPhone 手机号 (归一后 (\\+?86)?1[3-9]\\d{9} 整体匹配)', () => {
  it('归一化用例: 带空格/全角空格/连字符/+86 前缀都过', () => {
    expect(isPhone('13900000001')).toBe(true)
    expect(isPhone(' 139 0000 0001 ')).toBe(true)
    expect(isPhone('139　0000　0001')).toBe(true)
    expect(isPhone('139-0000-0001')).toBe(true)
    expect(isPhone('+8613900000001')).toBe(true)
    expect(isPhone('8613900000001')).toBe(true)
  })
  it('反例: 座机/400/位数错/第二位越界/全角数字都拒', () => {
    expect(isPhone('0755-88886666')).toBe(false)
    expect(isPhone('4008888888')).toBe(false)
    expect(isPhone('12345678901')).toBe(false)
    expect(isPhone('1390000000')).toBe(false)
    expect(isPhone('139000000011')).toBe(false)
    expect(isPhone('12800000001')).toBe(false)
    expect(isPhone('')).toBe(false)
  })
})

describe('isEmail 邮箱 (RE_EMAIL)', () => {
  it('正例', () => {
    expect(isEmail('a@b.cn')).toBe(true)
    expect(isEmail('zhang.san+oa@company.com.cn')).toBe(true)
  })
  it('反例: 缺 @ / 缺域名点 / 内含空白 / 空串', () => {
    expect(isEmail('a-b.cn')).toBe(false)
    expect(isEmail('a@bcn')).toBe(false)
    expect(isEmail('a b@c.cn')).toBe(false)
    expect(isEmail('')).toBe(false)
  })
})

describe('isUscc 统一社会信用代码 (RE_USCC 18 位字符表剔除 I/O/S/V/Z)', () => {
  it('正例', () => {
    expect(isUscc('91350100MA000100XY')).toBe(true)
    expect(isUscc('564564565464564564')).toBe(true)
  })
  it('反例: 含剔除字母 / 位数不足 / 空串', () => {
    expect(isUscc('91350100MA000100IS')).toBe(false)
    expect(isUscc('91350100MA00010')).toBe(false)
    expect(isUscc('')).toBe(false)
  })
})

describe('isIdCard18 身份证校验位 (GB 11643 加权因子 + sum%11 查表; 15 位老证拒)', () => {
  it('真号过: 校验位算得出即过, x/X 不拘大小写', () => {
    expect(isIdCard18('11010519491231002X')).toBe(true)
    expect(isIdCard18('11010519491231002x')).toBe(true)
    expect(isIdCard18('440300199001010016')).toBe(true)
  })
  it('校验位错拒 / 首段含非数字拒', () => {
    expect(isIdCard18('110105194912310021')).toBe(false)
    expect(isIdCard18('440300199001010017')).toBe(false)
    expect(isIdCard18('44030019900101001a')).toBe(false)
    expect(isIdCard18('')).toBe(false)
  })
  it('15 位老证不支持, 直接拒', () => {
    expect(isIdCard18('110105491231002')).toBe(false)
    expect(isIdCard18('440300199001010')).toBe(false)
  })
})

describe('isAcctNo 对公账户 (去空白后 9~25 位纯数字)', () => {
  it('正例: 裸 9 位 / 25 位 / 带空格分组', () => {
    expect(isAcctNo('7559000000')).toBe(true)
    expect(isAcctNo('1234567890123456789012345')).toBe(true)
    expect(isAcctNo(' 3085 8400 0013 ')).toBe(true)
  })
  it('反例: 8 位 / 26 位 / 含字母 / 空串', () => {
    expect(isAcctNo('1111')).toBe(false)
    expect(isAcctNo('12345678901234567890123456')).toBe(false)
    expect(isAcctNo('30858400001a')).toBe(false)
    expect(isAcctNo('')).toBe(false)
  })
})

describe('isInvoiceTel 开票电话 (CUS-0012 客户开票格式, 去空白后 5~20 位数字/横线/加号)', () => {
  it('正例: 座机带横线 / 裸手机号 / 带国家码', () => {
    expect(isInvoiceTel('010-1')).toBe(true)
    expect(isInvoiceTel('13800001234')).toBe(true)
    expect(isInvoiceTel('+86 138 0000 1234')).toBe(true)
  })
  it('反例: 过短 / 含字母 / 空串', () => {
    expect(isInvoiceTel('010-')).toBe(false)
    expect(isInvoiceTel('138abc1234')).toBe(false)
    expect(isInvoiceTel('')).toBe(false)
  })
})

describe('isBankNo 银行行号 (去空白后恰 12 位纯数字)', () => {
  it('正例: 12 位 / 带空格分组', () => {
    expect(isBankNo('308584000013')).toBe(true)
    expect(isBankNo('3085 8400 0013')).toBe(true)
  })
  it('反例: 8 位 / 11 位 / 13 位 / 含横线拒 (归一只剥空白, 不剥连字符)', () => {
    expect(isBankNo('56456456')).toBe(false)
    expect(isBankNo('30858400001')).toBe(false)
    expect(isBankNo('308584000013')).toBe(true)
    expect(isBankNo('1308584000013')).toBe(false)
    expect(isBankNo('3085-8400-0013')).toBe(false)
    expect(isBankNo('')).toBe(false)
  })
})

describe('isVatRate 开票税点五值 (DB CHECK V9 同款)', () => {
  it('五值带 % 裸数都过', () => {
    for (const v of ['13%', '13', '9%', '6%', '3', '1%']) expect(isVatRate(v)).toBe(true)
  })
  it('五值外与小数拒', () => {
    expect(isVatRate('7%')).toBe(false)
    expect(isVatRate('0')).toBe(false)
    expect(isVatRate('6.9')).toBe(false)
    expect(isVatRate('')).toBe(false)
  })
})

describe('isNonNegInt 非负整数 (整数段: capital/lastRevenue/people)', () => {
  it('0 与正整数过, 小数/负数/非数字拒', () => {
    expect(isNonNegInt('0')).toBe(true)
    expect(isNonNegInt('100')).toBe(true)
    expect(isNonNegInt('100.5')).toBe(false)
    expect(isNonNegInt('-5')).toBe(false)
    expect(isNonNegInt('')).toBe(false)
  })
})

describe('decFieldError 定点十进制非负前置闸 (单源)', () => {
  it('空串放行; 非数字与负数按调用方文案返回', () => {
    expect(decFieldError('', 'not-num', 'neg')).toBe('')
    expect(decFieldError('  ', 'not-num', 'neg')).toBe('')
    expect(decFieldError('abc', 'not-num', 'neg')).toBe('not-num')
    expect(decFieldError('.', 'not-num', 'neg')).toBe('not-num')
    expect(decFieldError('-0.01', 'not-num', 'neg')).toBe('neg')
    expect(decFieldError('-0.01', 'not-num', 'neg', false)).toBe('')
    expect(decFieldError('1.0050', 'not-num', 'neg')).toBe('')
  })
})
