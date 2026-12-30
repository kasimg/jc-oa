import { describe, expect, it } from "vitest";

import {
  myOverQty,
  pickMyRow,
  qtyDirty,
  qtyNum,
  settleOf,
  sumMyQty,
  type DailyRowLike,
  type SettleLike,
} from "@/biz/baseDaily";
import { BASE_DAILY_QTY_MAX, baseDailyQtyIssue } from "@/biz/validators";

const row = (empId: string, reportDate: string, qty: string): DailyRowLike => ({ empId, reportDate, qty });

describe("今日填报纯规则 (V238 定案 20③)", () => {
  it("pickMyRow: 按 empId+日期选我的行; empId null (未绑定) 恒 null; 查无日期 null", () => {
    const rows = [row("11", "2026-11-11", "8"), row("22", "2026-11-11", "5"), row("11", "2026-11-10", "3")];
    expect(pickMyRow(rows, "11", "2026-11-11")).toEqual(row("11", "2026-11-11", "8"));
    expect(pickMyRow(rows, "11", "2026-11-12")).toBeNull();
    expect(pickMyRow(rows, null, "2026-11-11")).toBeNull();
  });

  it("pickMyRow: 同任务多成员同日不串行——只认会话人那一行 (旧页 find 任意行的病灶)", () => {
    const rows = [row("22", "2026-11-11", "5")];
    expect(pickMyRow(rows, "11", "2026-11-11")).toBeNull();
  });

  it("qtyNum: 空串/非数折 0 (空输入 = 报 0 停报)", () => {
    expect(qtyNum("")).toBe(0);
    expect(qtyNum("abc")).toBe(0);
    expect(qtyNum("3.5")).toBe(3.5);
  });

  it("qtyDirty: 数值等值判——'3.0' 与 '3' 同值不发; 空输入与已报 0 同值不发; 变了才发", () => {
    expect(qtyDirty("3.0", "3")).toBe(false);
    expect(qtyDirty("", "0")).toBe(false);
    expect(qtyDirty("0", "")).toBe(false);
    expect(qtyDirty("5", "3")).toBe(true);
    expect(qtyDirty("", "3")).toBe(true);
    expect(qtyDirty("3", "")).toBe(true);
  });

  it("sumMyQty: 只累加我的行; empId null 折 0", () => {
    const rows = [row("11", "2026-11-01", "2"), row("22", "2026-11-01", "9"), row("11", "2026-11-02", "3.5")];
    expect(sumMyQty(rows, "11")).toBe(5.5);
    expect(sumMyQty(rows, null)).toBe(0);
  });

  it("settleOf: 按月找量结; 查无 (未点结) null", () => {
    const settles: SettleLike[] = [{ ym: "2026-10", overTotal: "12", settledAt: "2026-11-01 10:00:00", settledName: "王五", rows: [] }];
    expect(settleOf(settles, "2026-10")).toEqual(settles[0]);
    expect(settleOf(settles, "2026-11")).toBeNull();
  });

  it("myOverQty: 我的超量; 未点结/无行/未绑定折 0", () => {
    const settle: SettleLike = { ym: "2026-11", overTotal: "20", settledAt: "2026-11-01 10:00:00", settledName: "王五", rows: [{ empId: "11", overQty: "8" }, { empId: "22", overQty: "12" }] };
    expect(myOverQty(settle, "11")).toBe(8);
    expect(myOverQty(settle, "33")).toBe(0);
    expect(myOverQty(null, "11")).toBe(0);
    expect(myOverQty(settle, null)).toBe(0);
  });
});

describe("任务日报量校验 (红线 C2 单源; server BASE-1014 同判据)", () => {
  it("空输入放行 (报 0 停报), 合法数放行", () => {
    expect(baseDailyQtyIssue("任务A", "")).toBe("");
    expect(baseDailyQtyIssue("任务A", "12.5")).toBe("");
    expect(baseDailyQtyIssue("任务A", String(BASE_DAILY_QTY_MAX))).toBe("");
  });

  it("非数/负数/超上限逐条点名带任务名", () => {
    expect(baseDailyQtyIssue("任务A", "abc")).toBe("「任务A」的当日量不是数字");
    expect(baseDailyQtyIssue("任务A", "-1")).toBe("「任务A」的当日量不能小于 0");
    expect(baseDailyQtyIssue("任务A", String(BASE_DAILY_QTY_MAX + 1))).toBe(
      `「任务A」的当日量不能超过 ${BASE_DAILY_QTY_MAX}`,
    );
  });
});
