import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";

import { describe, expect, it } from "vitest";

import { actionLabel, blankLine, linesToBody, type ApplyLineDraft } from "@/data/settle";
import { applyStateIndexOf, applyStateTone, billStateTone, billUnpaidOf, currentMonth, monthOptions } from "@/biz/settle";
import { WAYS } from "@/biz/state-texts.gen";

describe("linesToBody", () => {
  it("空行摈弃；金额留空按 数量×单价（系数前口径），coef 默认 100；组合键拆回三键", () => {
    const lines: ApplyLineDraft[] = [
      { ...blankLine(), combo: "标识|块|制作", qty: "10", price: "200", amount: "", coef: "" },
      blankLine(),
    ];
    const body = linesToBody(lines);
    expect(body).toHaveLength(1);
    expect(body[0]).toMatchObject({
      type: "标识", unit: "块", stage: "制作", qty: "10", price: "200", amount: "2000", coef: 100, bonus: "0",
    });
  });

  it("手填金额优先（amountEdited=true）；手填单价 priceEdited 上行；bonus 带方向符号（奖+/罚−）", () => {
    const manual = { ...blankLine(), combo: "标识|块|", qty: "10", price: "200", amount: "1500", coef: "80", bonusDir: "-1", bonus: "50", note: "折让", priceTouched: true, amountManual: true };
    const auto = { ...blankLine(), combo: "校对|条|", qty: "5", price: "10", bonus: "30" };
    const body = linesToBody([manual, auto]);
    expect(body[0]).toMatchObject({ amount: "1500", coef: 80, bonus: "-50", amountEdited: true, priceEdited: true });
    expect(body[1]).toMatchObject({ bonus: "30", amount: "50", amountEdited: false, priceEdited: false });
  });

  it("手填过金额但清空后回落自动值，amountEdited=false（服务端按自动行现算）", () => {
    const cleared = { ...blankLine(), combo: "标识|块|", qty: "2", price: "3", amount: "", amountManual: true };
    expect(linesToBody([cleared])[0]).toMatchObject({ amount: "6", amountEdited: false });
  });

  it("数量/单价/金额/奖惩走十进制字符串：不出现浮点尾差，空值保持空串", () => {
    const lines: ApplyLineDraft[] = [
      { ...blankLine(), combo: "标识|块|", qty: "3", price: "0.1" },
      { ...blankLine(), combo: "标识|块|", qty: "1000", price: "0.0055" },
      { ...blankLine(), combo: "标识|块|", qty: "10.00", price: "200.500", amount: "1500.00", amountManual: true, bonusDir: "-1", bonus: "50.250" },
      { ...blankLine(), combo: "标识|块|", qty: "2", price: "" },
    ];
    const body = linesToBody(lines);
    expect(body[0]).toMatchObject({ qty: "3", price: "0.1", amount: "0.3", bonus: "0" });
    expect(body[1]).toMatchObject({ qty: "1000", price: "0.0055", amount: "5.5" });
    expect(body[2]).toMatchObject({ qty: "10", price: "200.5", amount: "1500", bonus: "-50.25", amountEdited: true });
    expect(body[3]).toMatchObject({ qty: "2", price: "", amount: "" });
  });
});

describe("结算单待付金额", () => {
  it("十进制相减，无浮点尾差；缺已付按 0；详情页走单源函数", () => {
    expect(billUnpaidOf("100.00", "33.33")).toBe("66.67");
    expect(billUnpaidOf(0.3, 0.1)).toBe("0.2");
    expect(billUnpaidOf("88.80", undefined)).toBe("88.8");
    const detail = readFileSync(join(process.cwd(), "src/pages/bill-detail/bill-detail.vue"), "utf8");
    expect(detail).toContain("billUnpaidOf(row.amount, row.paidAmount)");
    expect(detail).not.toContain("row.amount - (row.paidAmount");
  });
});

describe("actionLabel", () => {
  it("服务端动作键 → 人话；未知键原样返回", () => {
    expect(actionLabel("pass")).toBe("通过");
    expect(actionLabel("reject")).toBe("驳回");
    expect(actionLabel("draft-submit")).toBe("提交草稿");
    expect(actionLabel("mystery")).toBe("mystery");
  });
});

describe("结算域状态色", () => {
  it("申请：回退红、已结算绿、中间节点琥珀", () => {
    expect(applyStateTone(applyStateIndexOf("已回退"))).toBe("danger");
    expect(applyStateTone(applyStateIndexOf("已结算"))).toBe("success");
    expect(applyStateTone(applyStateIndexOf("待财务审批"))).toBe("warning");
    expect(applyStateTone(applyStateIndexOf("不存在态"))).toBe("neutral");
  });

  it("申请态序号 = 库值：生成物 APPLY_STATES_LIST 的下标逐项等于 state-texts.json 的 value（派生不靠巧合）", () => {
    const json = readFileSync(join(process.cwd(), "../server/src/main/resources/constants/state-texts.json"), "utf8");
    const families = JSON.parse(json).families as { family: string; items: { label: string; value: number }[] }[];
    const items = families.find((f) => f.family === "settle.apply_state")?.items ?? [];
    expect(items.length).toBeGreaterThan(0);
    for (const item of items) expect(applyStateIndexOf(item.label), item.label).toBe(item.value);
  });

  it("结算单：待付款蓝、失败红、退回灰", () => {
    expect(billStateTone("待付款")).toBe("primary");
    expect(billStateTone("支付失败")).toBe("danger");
    expect(billStateTone("已退回")).toBe("neutral");
    expect(billStateTone("未知态")).toBe("neutral");
  });
});

describe("月份工具", () => {
  it("monthOptions 首尾与长度", () => {
    const list = monthOptions(2025, 2026);
    expect(list[0]).toBe("2025-01");
    expect(list[list.length - 1]).toBe("2026-12");
    expect(list).toHaveLength(24);
  });

  it("currentMonth 形如 YYYY-MM", () => {
    expect(currentMonth()).toMatch(/^\d{4}-\d{2}$/);
  });

  it("付款方式三值（生成物 WAYS，与后端 settle_apply.pay_way 词面同源）", () => {
    expect(WAYS).toEqual(["月中（15日）全付", "月末全付", "月中月末各半"]);
  });
});

describe("付款许可已下线（App 止血）", () => {
  const read = (rel: string): string => readFileSync(join(process.cwd(), rel), "utf8");

  it("结算单列表/端点表/数据层/校验器无付款许可入口与代码，弹窗文件已移除", () => {
    expect(read("src/pages/bills/bills.vue")).not.toMatch(/permit|付款许可/i);
    expect(existsSync(join(process.cwd(), "src/pages/bills/BillPermitPopup.vue"))).toBe(false);
    expect(read("src/data/endpoints.ts")).not.toMatch(/permit/i);
    expect(read("src/data/settle.ts")).not.toMatch(/permit/i);
    expect(read("src/biz/validators.ts")).not.toContain("billPermitIssue");
  });
});

