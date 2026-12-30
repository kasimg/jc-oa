import { describe, expect, it } from "vitest";

import { comboKey, partyComboPool } from "@/biz/pricing";
import { settleApplyIssue, settleLineIssue } from "@/biz/validators";
import { blankLine, linesToBody } from "@/data/settle";

const items = [
  { comboId: "c1", type: "点云", unit: "帧", stage: "标注", ap: 1 },
  { comboId: "c2", type: "点云", unit: "帧", stage: "标注", ap: 2 },
];

describe("结算组合池按 comboId 区分（F1/F3）", () => {
  it("同 type/unit/stage 不同 comboId 各出一条，可分别选择", () => {
    const pool = partyComboPool(items);
    expect(pool.map((c) => c.key)).toEqual(["c1", "c2"]);
    expect(pool.map((c) => c.comboId)).toEqual(["c1", "c2"]);
    expect(pool[0]?.item.ap).toBe(1);
    expect(pool[1]?.item.ap).toBe(2);
  });

  it("提交行分别带 comboId=c1/c2 与三键，池内校验均通过（STL-0025 前哨）", () => {
    const pool = partyComboPool(items);
    const lines = [
      { ...blankLine(), combo: "c1", qty: "10", price: "1" },
      { ...blankLine(), combo: "c2", qty: "5", price: "2" },
    ];
    const body = linesToBody(lines, pool);
    expect(body).toHaveLength(2);
    expect(body[0]).toMatchObject({ comboId: "c1", type: "点云", unit: "帧", stage: "标注", qty: "10", amount: "10" });
    expect(body[1]).toMatchObject({ comboId: "c2", type: "点云", unit: "帧", stage: "标注", qty: "5", amount: "10" });
    expect(settleLineIssue(lines, true, pool)).toBe("");
    expect(
      settleApplyIssue({
        proj: "P1",
        sup: "SUP-1",
        month: "2026-12",
        payMonth: "2026-12",
        requirePayer: true,
        payer: "打款公司",
        lines,
        allowedCombos: pool,
      }),
    ).toBe("");
  });
});

describe("legacy 行回退旧三键（F2）", () => {
  const legacyItems = [{ type: "标识", unit: "块", stage: "制作", ap: 3 }];

  it("无 comboId 的条目键 = 旧三键，池内一条", () => {
    const pool = partyComboPool(legacyItems);
    expect(pool.map((c) => c.key)).toEqual([comboKey({ type: "标识", unit: "块", stage: "制作" })]);
    expect(pool[0]?.comboId).toBeUndefined();
  });

  it("legacy 行回退三键选择与提交，提交不带 comboId 键", () => {
    const pool = partyComboPool(legacyItems);
    const lines = [{ ...blankLine(), combo: "标识|块|制作", qty: "2", price: "3" }];
    const body = linesToBody(lines, pool);
    expect(body[0]).toMatchObject({ type: "标识", unit: "块", stage: "制作", qty: "2", amount: "6" });
    expect(body[0]).not.toHaveProperty("comboId");
    expect(settleLineIssue(lines, true, pool)).toBe("");
  });

  it("无 combos 入参时照旧拆三键（既有调用兼容）", () => {
    const body = linesToBody([{ ...blankLine(), combo: "标识|块|", qty: "1", price: "2" }]);
    expect(body[0]).toMatchObject({ type: "标识", unit: "块", stage: "" });
    expect(body[0]).not.toHaveProperty("comboId");
  });
});

describe("池外 comboId 校验拒（F4）", () => {
  const pool = partyComboPool(items);

  it("池外 comboId 逐行点名拒，草稿与提交同拦", () => {
    const lines = [{ ...blankLine(), combo: "c9", qty: "1", price: "1" }];
    expect(settleLineIssue(lines, false, pool)).toBe("第 1 行组合不在该供应商的项目计价里");
    expect(settleLineIssue(lines, true, pool)).toBe("第 1 行组合不在该供应商的项目计价里");
  });

  it("空池直接点名（供应商未绑定/未配价）", () => {
    const lines = [{ ...blankLine(), combo: "c1", qty: "1", price: "1" }];
    expect(settleLineIssue(lines, true, [])).toBe("该供应商在这个项目还没有计价条目，先在网页端「计价配置」里维护");
  });
});

describe("计价项停用与参考价优先级 (ticket 03)", () => {
  const project = {
    pricingRows: [{
      disabled: false,
      stages: [{ details: [
        { id: "d1", comboId: "d1", ap: 5, disabled: false, available: true },
        { id: "d2", comboId: "d2", ap: 4, disabled: true, available: false },
      ] }],
    }, {
      disabled: true,
      stages: [{ details: [{ id: "d3", comboId: "d3", ap: 8, disabled: false, available: false }] }],
    }],
  };
  const allItems = [
    { comboId: "d1", type: "点云", unit: "帧", stage: "标注", ap: null as number | null },
    { comboId: "d2", type: "点云", unit: "帧", stage: "标注", ap: null as number | null },
    { comboId: "d3", type: "点云", unit: "帧", stage: "标注", ap: null as number | null },
  ];

  it("新申请候选过滤自身停用明细及父行停用的全部明细", async () => {
    const { partyComboPool } = await import("@/biz/pricing");
    const pool = partyComboPool(allItems, project);
    expect(pool.map((c) => c.comboId)).toEqual(["d1"]);
  });

  it("停用项提交被逐行点名拦下; 改用有效项后放行", async () => {
    const { partyComboPool } = await import("@/biz/pricing");
    const pool = partyComboPool(allItems, project);
    const bad = [{ ...blankLine(), combo: "d2", qty: "10", price: "4" }];
    expect(settleLineIssue(bad, true, pool)).toBe("第 1 行组合不在该供应商的项目计价里");
    const good = [{ ...blankLine(), combo: "d1", qty: "10", price: "5" }];
    expect(settleLineIssue(good, true, pool)).toBe("");
  });

  it("参考价优先供应商适用区间价, 其次项目执行参考价, 均无留空", async () => {
    const { comboRefPrice } = await import("@/biz/pricing");
    const ranged = { ...allItems[0]!, ranges: [{ ap: 3, from: "2026-12-01", to: "2099-12-31" }] };
    expect(comboRefPrice(project, ranged, "2026-12")).toBe(3);
    expect(comboRefPrice(project, allItems[0]!, "2026-12")).toBe(5);
    expect(comboRefPrice({ pricingRows: [] }, { comboId: "d9", type: "点云", unit: "帧", stage: "标注", ap: null }, "2026-12")).toBeNull();
  });

  it("提交行带上申请时的参考价快照 listPrice", async () => {
    const { partyComboPool } = await import("@/biz/pricing");
    const pool = partyComboPool(allItems, project);
    const lines = [{ ...blankLine(), combo: "d1", qty: "10", price: "5" }];
    const body = linesToBody(lines, pool, () => "5");
    expect(body[0]).toMatchObject({ comboId: "d1", listPrice: "5" });
    const noRef = linesToBody(lines, pool);
    expect(noRef[0]).toMatchObject({ listPrice: "" });
  });
});
