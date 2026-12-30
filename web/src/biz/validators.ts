// 表单格式校验器 (纯函数, 零依赖) —— 正则与算法逐条照抄后端
// server/src/main/java/com/jc/oa/supplier/SupplierConstants.java (:236-252) 与
// SupplierFormatGuard.java (乙3, 挂 /supplier/save 与 /supplier/change-submit 两口);
// 客户开票三件 (isUscc 复用/isAcctNo 复用/isInvoiceTel) 对应 CUS-0012 格式闸
// (CustomerWriteService, 2026-10-27)。
// 口径红线: 空值一律放行 (必填归必填层), 这里只卡格式; 前端把后端兜底闸的
// 同一套判据提前到字段级提示 —— 两边不同源就会出现「前端放行、后端笼统拒」。

import { parseDec } from './decimal'

/** 手机号归一: 剥空白、全角空格(U+3000, 在 \s 外单列)与连字符 (SupplierConstants.RE_PHONE_STRIP 同式) */
export function normalizePhone(v: string): string {
  return v.replace(/[\s　-]/g, '')
}

/**
 * 数字归一 (粘贴容错, 2026-11-30 生产报障): 全角/兼容形式数字 (０-９ 等) NFKC 转 ASCII 后
 * 只留 ASCII 数字 —— 零宽空格/软连字符/空格/连字符一律剥掉。
 * 从回单/表格复制来的「看着 12 位、实际混了看不见的字符」否则会被 /^\d{12}$/ 拒;
 * 银行行号、收款人账号在拼草稿出口过一遍 (上送即干净值, 后端不改口径)。
 */
export function normalizeDigits(v: string): string {
  return v.normalize('NFKC').replace(/\D/g, '')
}

/** 11 位手机号: 归一后须整体匹配 (\+?86)?1[3-9]\d{9} —— 这个号就是联系人的登录账号 */
export function isPhone(v: string): boolean {
  return /^(\+?86)?1[3-9]\d{9}$/.test(normalizePhone(v))
}

/** 邮箱 (SupplierConstants.RE_EMAIL 同式) */
export function isEmail(v: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(v)
}

/** 统一社会信用代码 18 位 (SupplierConstants.RE_USCC 同式; 字符表剔除 I/O/S/V/Z 易混字母) */
export function isUscc(v: string): boolean {
  return /^[0-9A-HJ-NPQRTUWXY]{18}$/.test(v)
}

/** 纯数字去空白 (SupplierFormatGuard.checkDigits 前半: replaceAll(\s) 后 \\d+) */
function digitsOf(v: string): string {
  return v.replace(/\s/g, '')
}

/** 对公账户: 去空白后 9~25 位纯数字 (ACCT_MIN_LEN/ACCT_MAX_LEN) */
export function isAcctNo(v: string): boolean {
  const d = digitsOf(v)
  return /^\d+$/.test(d) && d.length >= 9 && d.length <= 25
}

/**
 * 开票电话 (客户开票信息, 2026-10-27): 宽松式只拦明显错 —— 去空白后 5~20 位数字/横线/加号。
 * 与后端 CUS-0012 格式闸同式 (CustomerWriteService.normalizeSpace + RE_INVOICE_TEL)。
 */
export function isInvoiceTel(v: string): boolean {
  return /^[0-9+-]{5,20}$/.test(digitsOf(v))
}

/** 银行行号: 去空白后恰 12 位纯数字 (BANK_NO_LEN) */
export function isBankNo(v: string): boolean {
  const d = digitsOf(v)
  return /^\d{12}$/.test(d)
}

/** 18 位身份证加权因子与校验码表 (GB 11643; sum%11 查表, SupplierConstants.ID_WEIGHTS/ID_CHECK_CODES) */
const ID_WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2]
const ID_CHECK_CODES = ['1', '0', 'X', '9', '8', '7', '6', '5', '4', '3', '2']

/**
 * 18 位身份证校验位算法 (GB 11643, SupplierFormatGuard.isIdCard18 逐句同构);
 * 15 位老证不支持 —— 直接拒 (后端同款, 计划风险节在案), 校验位 x/X 不拘大小写。
 */
export function isIdCard18(v: string): boolean {
  if (v.length !== 18) return false
  let sum = 0
  for (let i = 0; i < 17; i++) {
    const c = v[i]
    if (c === undefined || c < '0' || c > '9') return false
    sum += Number(c) * (ID_WEIGHTS[i] ?? 0)
  }
  return v[17] !== undefined && v[17].toUpperCase() === ID_CHECK_CODES[sum % 11]
}

/** 开票税点五值 (DB CHECK V9 同款): 剥 % 后须恰为 13/9/6/3/1 之一 (前端口径比后端 parseVat 严, 不收小数) */
export function isVatRate(v: string): boolean {
  return ['13', '9', '6', '3', '1'].includes(v.replace(/%$/, ''))
}

/** 非负整数 (capital/lastRevenue/people 整数段): 拒小数与负数, 空串交给必填层 */
export function isNonNegInt(v: string): boolean {
  return /^\d+$/.test(v)
}

/**
 * 必填 + 最短长度 (2026-11-14 表单校验补齐刀③): 后端 `@NotBlank` + `@Size(min)` 的前端同源判据。
 * 空串/纯空白一律不合格 (与 `@NotBlank` 同判); 超长不在此判 —— 各输入框 maxlength 已与 `@Size(max)` 同源。
 */
export function isReqLen(v: string, min = 1): boolean {
  return v.trim().length >= Math.max(1, min)
}

/** 定点十进制文本前置闸 (单源): 空串放行; 非数字 → invalidMsg; 负数且 nonNegative → negativeMsg */
export function decFieldError(raw: string, invalidMsg: string, negativeMsg: string, nonNegative = true): string {
  const text = raw.trim()
  if (text === '') return ''
  const d = parseDec(text)
  if (!d) return invalidMsg
  if (nonNegative && d.int < 0n) return negativeMsg
  return ''
}
