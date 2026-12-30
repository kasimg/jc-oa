import { describe, expect, it } from "vitest";

import { sortRows, type SortField, type SortState } from "@/biz/sort";

interface Row {
  name: string;
  at: string;
  amount: number | string;
}

const FIELDS: SortField<Row>[] = [
  { key: "at", label: "创建时间", get: (r) => r.at },
  { key: "amount", label: "金额", get: (r) => r.amount },
];

const rows: Row[] = [
  { name: "A", at: "2026-10-01 09:00", amount: 300 },
  { name: "B", at: "2026-10-03 09:00", amount: 100 },
  { name: "C", at: "", amount: 200 },
  { name: "D", at: "2026-10-02 09:00", amount: "" },
];

const names = (list: Row[]): string[] => list.map((r) => r.name);

describe("列表排序（App 本地口径）", () => {
  it("时间文本降序 = 新的在前；空值沉底", () => {
    const state: SortState = { key: "at", desc: true };
    expect(names(sortRows(rows, FIELDS, state))).toEqual(["B", "D", "A", "C"]);
  });

  it("切升序只翻有值行，空值仍沉底", () => {
    const state: SortState = { key: "at", desc: false };
    expect(names(sortRows(rows, FIELDS, state))).toEqual(["A", "D", "B", "C"]);
  });

  it("金额按数值比较，不做字符串序", () => {
    const state: SortState = { key: "amount", desc: true };
    // 1000 与 90 若走字符串序会排反
    const money: Row[] = [
      { name: "x", at: "", amount: 90 },
      { name: "y", at: "", amount: 1000 },
    ];
    expect(names(sortRows(money, FIELDS, state))).toEqual(["y", "x"]);
  });

  it("后端下发的金额数字文本（\"10000.00\"）也按数值比", () => {
    const money: Row[] = [
      { name: "a", at: "", amount: "1000.00" },
      { name: "b", at: "", amount: "10000.00" },
      { name: "c", at: "", amount: "1200.00" },
      { name: "d", at: "", amount: "450.00" },
    ];
    const amountField: SortField<Row>[] = [{ key: "amount", label: "金额", get: (r) => r.amount }];
    expect(names(sortRows(money, amountField, { key: "amount", desc: false }))).toEqual(["d", "a", "c", "b"]);
    expect(names(sortRows(money, amountField, { key: "amount", desc: true }))).toEqual(["b", "c", "a", "d"]);
  });

  it("同值保持原始相对顺序（稳定排序）", () => {
    const same: Row[] = [
      { name: "first", at: "2026-10-01", amount: 1 },
      { name: "second", at: "2026-10-01", amount: 1 },
      { name: "third", at: "2026-10-01", amount: 1 },
    ];
    const state: SortState = { key: "at", desc: true };
    expect(names(sortRows(same, FIELDS, state))).toEqual(["first", "second", "third"]);
  });

  it("未知排序键原样返回且不改入参", () => {
    const state: SortState = { key: "nope", desc: true };
    const out = sortRows(rows, FIELDS, state);
    expect(names(out)).toEqual(["A", "B", "C", "D"]);
    expect(names(rows)).toEqual(["A", "B", "C", "D"]);
    expect(out).not.toBe(rows);
  });
});
