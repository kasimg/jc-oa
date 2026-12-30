import type { Tone } from "@/biz/states";
import { APPLY_STATES_LIST, BILL_KEYS } from "@/biz/state-texts.gen";
import { decAdd, decNumber, decText, parseDec, type Dec } from "@/biz/decimal";
import { moneySub, moneySum, settleLine } from "@/biz/money";

/** 结算域展示口径单源：两张状态机的语义色映射、月份选择器候选。
 *  词面（付款方式 WAYS、申请态 APPLY_STATES、结算单态 BILL_KEYS）直引生成物 state-texts.gen.ts（红线 C4），这里不另抄。 */

/** 结算申请状态（0-6）→ 语义色。 */
const APPLY_TONES: Record<number, Tone> = {
  0: "neutral",
  1: "warning",
  2: "info",
  3: "warning",
  4: "warning",
  5: "success",
  6: "danger",
};

/** 中文态 → 状态序号（读行只带中文态，配色/进度都先过它）：序号 = 生成物 APPLY_STATES_LIST 的库序（status 0~6，
 *  逐项对 JSON value 的钉在 tests/settle.test.ts），未知态归 0。 */
export function applyStateIndexOf(state: string): number {
  return Math.max(0, (APPLY_STATES_LIST as readonly string[]).indexOf(state));
}

export function applyStateTone(status: number): Tone {
  return APPLY_TONES[status] ?? "neutral";
}

type BillState = (typeof BILL_KEYS)[keyof typeof BILL_KEYS];

/** 结算单状态（中文态）→ 语义色。 */
const BILL_TONES: Record<BillState, Tone> = {
  [BILL_KEYS.upload]: "warning",
  [BILL_KEYS.confirm]: "warning",
  [BILL_KEYS.pay]: "primary",
  [BILL_KEYS.paying]: "primary",
  [BILL_KEYS.paid]: "success",
  [BILL_KEYS.fail]: "danger",
  [BILL_KEYS.rejected]: "danger",
  [BILL_KEYS.fin]: "warning",
  [BILL_KEYS.returned]: "neutral",
};

export function billStateTone(state: string): Tone {
  return BILL_TONES[state as BillState] ?? "neutral";
}

/** 金额行形态（读行/草稿行兼容：数字或十进制字符串） */
export interface AmountLineLike {
  qty?: number | string | null;
  price?: number | string | "" | null;
  amount?: number | string | "" | null;
  coef?: number | string | "" | null;
  bonus?: number | string | "" | null;
  amountEdited?: boolean;
  finalAmount?: number | string | "" | null;
}

const ZERO: Dec = { int: 0n, scale: 0 };
function decOf(v: unknown): Dec {
  return parseDec(v as string | number | null | undefined) ?? ZERO;
}
/** 统一委托 App 金额公共模块 settleLine：奖惩 HALF_UP 取分、手工覆盖判定与服务端同式 */
function calcLine(l: AmountLineLike) {
  return settleLine({
    qty: l.qty == null || String(l.qty).trim() === "" ? 0 : l.qty,
    price: l.price == null ? "" : l.price,
    amount: l.amount == null ? "" : l.amount,
    amountEdited: l.amountEdited,
    coef: l.coef == null || String(l.coef).trim() === "" ? 100 : l.coef,
    bonus: l.bonus == null || l.bonus === "" ? 0 : l.bonus,
  });
}
/** 供应商行有效金额（未乘系数；自动行按 qty×price 完整乘积） */
export function lineEffOf(l: AmountLineLike): number {
  return decNumber(calcLine(l).rawProduct);
}
/** 供应商行乘系数取分（不含奖惩） */
export function lineScaledOf(l: AmountLineLike): number {
  return decNumber(calcLine(l).roundedAmount);
}
function lineTotalDec(l: AmountLineLike): Dec {
  if (l.finalAmount != null && l.finalAmount !== "") return decOf(l.finalAmount);
  return decOf(calcLine(l).finalAmount);
}
/** 一行最终金额（已确认 finalAmount 优先；否则 有效金额×系数% 取分 + 奖惩） */
export function lineTotalOf(l: AmountLineLike): number {
  return decNumber(lineTotalDec(l));
}
/** 结算申请行合计 = Σ 行最终金额（系数/奖惩/已确认金额同口径，单据合计等于已确认明细之和）。 */
export function totalOf(lines: readonly AmountLineLike[]): number {
  return decNumber(lines.reduce((s, l) => decAdd(s, lineTotalDec(l)), ZERO));
}
/** 奖惩金额带方向符号的十进制串（空按 0；罚为负，零不带负号） */
export function bonusTextOf(bonus: string, bonusDir: string): string {
  const abs = bonus.trim() === "" ? "0" : decText(bonus.trim()) || "0";
  return bonusDir === "-1" && abs !== "0" ? `-${abs}` : abs;
}

/** 结算单待付金额：应付 - 已付（十进制精确相减；缺已付按 0） */
export function billUnpaidOf(
  amount: number | string | null | undefined,
  paidAmount: number | string | null | undefined,
): string {
  return moneySub(amount, paidAmount ?? 0);
}

/** 表单草稿行预览（字符串输入；手填金额优先，否则 qty×price 不提前舍入） */
export interface DraftAmountLike {
  qty: string;
  price: string;
  amount: string;
  coef: string;
  bonus: string;
  bonusDir: string;
  amountManual?: boolean;
}
export function draftLineTotal(l: DraftAmountLike): string {
  return settleLine({
    qty: l.qty.trim() === "" ? 0 : l.qty.trim(),
    price: l.price.trim(),
    amount: l.amount.trim(),
    amountEdited: l.amountManual === true && l.amount.trim() !== "",
    coef: l.coef.trim() === "" ? 100 : l.coef.trim(),
    bonus: bonusTextOf(l.bonus, l.bonusDir),
  }).finalAmount;
}
export function draftLinesTotal(lines: readonly DraftAmountLike[]): string {
  return moneySum(lines.map((l) => draftLineTotal(l)));
}

/** 月份候选 YYYY-MM：默认 2025 起到 2032，供周期/付款月选择器。 */
export function monthOptions(startYear = 2025, endYear = 2032): string[] {
  const out: string[] = [];
  for (let y = startYear; y <= endYear; y++) {
    for (let m = 1; m <= 12; m++) out.push(`${y}-${String(m).padStart(2, "0")}`);
  }
  return out;
}

/** 当前月 YYYY-MM（周期/付款月默认值）。 */
export function currentMonth(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
}
