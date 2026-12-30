// 十进制高精度纯函数 (ADR 0005): 无第三方依赖, 基于 BigInt 的定点十进制。
// 交易金额以人民币元为单位, 加减乘保留完整精度, 入账节点 HALF_UP 取到分;
// Web 主站 / 供应商门户 / App 共用同一组规则 (App 侧镜像实现, 算例逐条对齐)。
export type DecInput = string | number | null | undefined

/** 定点十进制: 值 = int / 10^scale */
export interface Dec {
  int: bigint
  scale: number
}

export type DecLike = DecInput | Dec

function isDec(v: unknown): v is Dec {
  return typeof v === 'object' && v !== null && typeof (v as Dec).int === 'bigint' && typeof (v as Dec).scale === 'number'
}

const RE = /^([+-]?)(\d+)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/
/** 科学计数法指数安全上下限：拒极端值，防 10n ** 大指数或超长补零撑爆内存 */
const MAX_EXP = 308

function formatScaled(int: bigint, scale: number): string {
  const neg = int < 0n
  let digits = (neg ? -int : int).toString()
  if (scale > 0) {
    if (digits.length <= scale) digits = '0'.repeat(scale - digits.length + 1) + digits
    digits = `${digits.slice(0, digits.length - scale)}.${digits.slice(digits.length - scale)}`
  }
  return `${neg && int !== 0n ? '-' : ''}${digits}`
}

function canon(int: bigint, scale: number): Dec {
  if (int === 0n) return { int: 0n, scale: 0 }
  let i = int
  let s = scale
  while (s > 0 && i % 10n === 0n) {
    i /= 10n
    s -= 1
  }
  return { int: i, scale: s }
}

function plainOfNumber(n: number): string {
  // String(n) 可能出指数形 (如 1e-7), 下方 RE 的 e/E 分支按指数统一解析
  return String(n)
}

/** 解析十进制输入; 空串/空值/非法/非有限 → null */
export function parseDec(input: DecLike): Dec | null {
  if (input == null) return null
  if (isDec(input)) return input
  if (typeof input === 'number' && !Number.isFinite(input)) return null
  let s = typeof input === 'number' ? plainOfNumber(input) : String(input).trim()
  if (s === '') return null
  if (/^\.\d/.test(s)) s = `0${s}`
  else if (/^[-+]\.\d/.test(s)) s = `${s[0]}0${s.slice(1)}`
  const m = RE.exec(s)
  if (!m) return null
  const sign = m[1] === '-' ? -1n : 1n
  const frac = m[3] ?? ''
  const digits = `${m[2]}${frac}`.replace(/^0+/, '') || '0'
  const exp = m[4] ? Number(m[4]) : 0
  if (!Number.isFinite(exp) || Math.abs(exp) > MAX_EXP) return null
  let int = BigInt(digits) * sign
  let scale = frac.length - exp
  if (scale < 0) {
    int *= 10n ** BigInt(-scale)
    scale = 0
  }
  return canon(int, scale)
}

/** 转为普通十进制字符串 (省略无效尾零); 非法 → 空串 */
export function decText(input: DecLike): string {
  const d = parseDec(input)
  return d ? formatScaled(d.int, d.scale) : ''
}

/** 固定小数位 HALF_UP 字符串; 非法 → 空串 */
export function decFixed(input: DecLike, scale = 2): string {
  const d = parseDec(input)
  if (!d) return ''
  const r = decRound(d, scale)
  const int = r.scale < scale ? r.int * 10n ** BigInt(scale - r.scale) : r.int
  return formatScaled(int, scale)
}

export function decAdd(a: Dec, b: Dec): Dec {
  const scale = Math.max(a.scale, b.scale)
  return canon(a.int * 10n ** BigInt(scale - a.scale) + b.int * 10n ** BigInt(scale - b.scale), scale)
}

export function decSub(a: Dec, b: Dec): Dec {
  return decAdd(a, { int: -b.int, scale: b.scale })
}

export function decMul(a: Dec, b: Dec): Dec {
  return canon(a.int * b.int, a.scale + b.scale)
}

/** 十进制移位: 值 × 10^delta (delta 可为负; 除以 100 即 delta=-2), 不丢精度 */
export function decShift(a: Dec, delta: number): Dec {
  if (delta >= 0) return canon(a.int * 10n ** BigInt(delta), a.scale)
  return canon(a.int, a.scale - delta)
}

/** HALF_UP (远离零) 舍入到指定小数位 */
export function decRound(a: Dec, scale: number): Dec {
  if (a.scale <= scale) return canon(a.int * 10n ** BigInt(scale - a.scale), scale)
  const div = 10n ** BigInt(a.scale - scale)
  const neg = a.int < 0n
  const abs = neg ? -a.int : a.int
  const q = abs / div
  const r = abs % div
  const rounded = r * 2n >= div ? q + 1n : q
  return canon(neg ? -rounded : rounded, scale)
}

/** 十进制除法 HALF_UP (远离零) 到指定小数位; 除数为 0/非法 → null */
export function decDiv(a: DecLike, b: DecLike, scale = 2): Dec | null {
  const left = parseDec(a)
  const right = parseDec(b)
  if (!left || !right || right.int === 0n) return null
  let num = left.int * 10n ** BigInt(right.scale + scale)
  let den = right.int * 10n ** BigInt(left.scale)
  if (den < 0n) {
    num = -num
    den = -den
  }
  const neg = num < 0n
  const abs = neg ? -num : num
  const q = abs / den
  const r = abs % den
  const rounded = r * 2n >= den ? q + 1n : q
  return canon(neg ? -rounded : rounded, scale)
}

/** 多个十进制数精确求和 → Number (展示/合计用; 先加再转, 避免浮点漂移) */
export function decSum(values: readonly DecLike[]): number {
  const zero: Dec = { int: 0n, scale: 0 }
  const sum = values.reduce<Dec>((s, v) => decAdd(s, parseDec(v) ?? zero), zero)
  return decNumber(sum)
}

/** 转 Number (用于既有数值型展示/比较; 金额仍在十进制上先完成舍入) */
export function decNumber(input: DecLike): number {
  const d = parseDec(input)
  return d == null ? 0 : Number(formatScaled(d.int, d.scale))
}

/** 金额 (元) 两位小数字符串 */
export function moneyFixed(input: DecLike): string {
  return decFixed(input, 2)
}

/** 万元登记值换算为元 (参与交易计算/展示前换算; 不修改原字段) */
export function wanToYuanFixed(amountWan: DecLike): string {
  const d = parseDec(amountWan)
  if (!d) return ''
  return decFixed(decShift(d, 4), 2)
}
