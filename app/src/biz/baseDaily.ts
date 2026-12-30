// 今日填报纯规则 (V238 定案 20③): 我的当日行选取 / dirty 判据 / 月合计 / 量结选取。
// biz 层纯函数: 结构化入参 (禁 import data, 守卫机拦), 供页面与 vitest 消费。

/** 日报行最小形状 (与 data 层 BaseDailyRow 结构解耦) */
export interface DailyRowLike {
  empId: string;
  reportDate: string;
  qty: string;
}

/** 量值归一: 空/非数折 0 (空输入 = 报 0 停报, A-2 决策 14 口径) */
export function qtyNum(v: string): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
}

/** 我的当日行 (empId 会话反查; 未绑定员工档案 = null → 恒 null, 无预填无覆盖提示) */
export function pickMyRow(rows: DailyRowLike[], empId: string | null, date: string): DailyRowLike | null {
  if (empId == null) return null;
  return rows.find((r) => r.empId === empId && r.reportDate === date) ?? null;
}

/** dirty 判据 (数值等值: "3.0" 与 "3" 同值不发; 空输入与已报 0 同值不发 —— 服务端值不变不落痕) */
export function qtyDirty(input: string, loaded: string): boolean {
  return qtyNum(input) !== qtyNum(loaded);
}

/** 我的当月已报合计 (只读详情展示) */
export function sumMyQty(rows: DailyRowLike[], empId: string | null): number {
  if (empId == null) return 0;
  return rows.filter((r) => r.empId === empId).reduce((sum, r) => sum + qtyNum(r.qty), 0);
}

/** 量结月行最小形状 (与 data 层 BaseSettleMonth 结构解耦) */
export interface SettleLike {
  ym: string;
  overTotal: string;
  settledAt: string;
  settledName: string;
  rows: { empId: string; overQty: string }[];
}

/** 某月量结 (查无 = 未点结) */
export function settleOf(settles: SettleLike[], ym: string): SettleLike | null {
  return settles.find((s) => s.ym === ym) ?? null;
}

/** 我在某月量结里的超量 (未点结/无行 = 0) */
export function myOverQty(settle: SettleLike | null, empId: string | null): number {
  if (settle == null || empId == null) return 0;
  const row = settle.rows.find((r) => r.empId === empId);
  return row == null ? 0 : qtyNum(row.overQty);
}
