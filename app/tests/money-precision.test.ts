import { describe, expect, it } from "vitest";

import { decFixed, decMul, decNumber, decRound, decShift, decText, moneyFixed, parseDec, wanToYuanFixed } from "@/biz/decimal";
import { autoAmount } from "@/biz/pricing";
import { draftLineTotal, draftLinesTotal, lineEffOf, lineScaledOf, lineTotalOf, totalOf } from "@/biz/settle";
import { moneyText } from "@/biz/format";

describe("App 十进制金额规则 (P01-P04 跨端算例)", () => {
  it("金额两位小数展示; 单价/数量省略无效尾零; 万元换算元", () => {
    expect(moneyFixed("5.5")).toBe("5.50");
    expect(decText("1.0050")).toBe("1.005");
    expect(decText("1000.00")).toBe("1000");
    expect(wanToYuanFixed("1.5")).toBe("15000.00");
    expect(moneyText("5.5")).toBe("¥5.50");
  });

  it("P01 数量 1000 × 单价 0.0055 = 5.50 (不提前舍入单价)", () => {
    const raw = decMul(parseDec("1000")!, parseDec("0.0055")!);
    expect(moneyFixed(raw)).toBe("5.50");
    expect(autoAmount("1000", "0.0055")).toBe("5.5");
  });

  it("P02 数量 1 × 单价 1.0050, 系数 50%: 乘积 1.0050, 中间值 0.5025, 入账 0.50", () => {
    const raw = decMul(parseDec("1")!, parseDec("1.0050")!);
    expect(decFixed(raw, 4)).toBe("1.0050");
    expect(decText(decShift(decMul(raw, parseDec("50")!), -2))).toBe("0.5025");
    expect(decFixed(decRound(decShift(decMul(raw, parseDec("50")!), -2), 2), 2)).toBe("0.50");
    const l = { qty: 1, price: 1.005, amount: "", coef: 50, bonus: 0, amountEdited: false };
    expect(lineEffOf(l)).toBe(1.005);
    expect(lineScaledOf(l)).toBe(0.5);
    expect(lineTotalOf(l)).toBe(0.5);
  });

  it("parseDec 拒绝孤立小数点，仅在小数点后紧跟数字时补前导零", () => {
    expect(parseDec(".")).toBeNull();
    expect(parseDec("-")).toBeNull();
    expect(parseDec("-.")).toBeNull();
    expect(parseDec("+.")).toBeNull();
    expect(decText(".5")).toBe("0.5");
    expect(decText("-.5")).toBe("-0.5");
    expect(decText("+.5")).toBe("0.5");
  });

  it("parseDec 科学计数法指数有安全上下限，越界返回 null", () => {
    expect(decText("1e2")).toBe("100");
    expect(decText("1e-2")).toBe("0.01");
    expect(decText("1e308")).toBe("1" + "0".repeat(308));
    expect(decText("1e-308")).toBe("0." + "0".repeat(307) + "1");
    expect(parseDec("1e309")).toBeNull();
    expect(parseDec("1e-309")).toBeNull();
    expect(parseDec("1e999999999999")).toBeNull();
  });

  it("P03 客户结算两行各 1 × 1.0050: 每行 1.01, 合计 2.02", () => {
    const one = decRound(decMul(parseDec("1")!, parseDec("1.0050")!), 2);
    expect(decFixed(one, 2)).toBe("1.01");
    const sum = decNumber(parseDec(one)!) + decNumber(parseDec(one)!);
    expect(Number(moneyFixed(parseDec(sum)!))).toBe(2.02);
  });

  it("P04 人工覆盖 10.01、系数 50%、奖惩 -0.20: 5.01, 最终 4.81", () => {
    const l = { amount: 10.01, qty: 1, price: 1, coef: 50, bonus: -0.2, amountEdited: true };
    expect(lineEffOf(l)).toBe(10.01);
    expect(lineScaledOf(l)).toBe(5.01);
    expect(lineTotalOf(l)).toBe(4.81);
  });

  it("App 结算行计费委托公共金额模块：奖惩 HALF_UP 取分，手工覆盖判定与服务端一致", () => {
    expect(lineTotalOf({ qty: 0, price: 60, coef: 100, bonus: 0.005 })).toBe(0.01);
    expect(totalOf([{ qty: 0, price: 60, coef: 100, bonus: 0.005 }])).toBe(0.01);
    expect(lineTotalOf({ qty: 1, price: 1, amount: 10, coef: 100, bonus: 0, amountEdited: false })).toBe(1);
    // 服务端口径：单价缺失且未显式标 manual 时不把手填金额当覆盖
    expect(lineTotalOf({ qty: 1, price: "", amount: 10, coef: 100, bonus: 0 })).toBe(0);
    expect(lineTotalOf({ qty: 1, price: "", amount: 10, coef: 100, bonus: 0, amountEdited: true })).toBe(10);
  });

  it("单据合计等于已确认明细金额之和 (finalAmount 优先)", () => {
    const lines = [
      { qty: 1, price: 1.005, amount: 1.005, coef: 50, bonus: 0, amountEdited: false, finalAmount: 0.5 },
      { qty: 1, price: 1, amount: 10.01, coef: 50, bonus: -0.2, amountEdited: true, finalAmount: 4.81 },
    ];
    expect(totalOf(lines)).toBe(5.31);
    expect(lineTotalOf(lines[0]!)).toBe(0.5);
  });

  it("表单行预览: 手填金额优先; 自动行保留 qty×price 完整乘积后乘系数取分再加奖惩", () => {
    expect(draftLineTotal({
      qty: "1000", price: "0.0055", amount: "", coef: "100", bonus: "", bonusDir: "1", amountManual: false,
    })).toBe("5.50");
    expect(draftLinesTotal([
      { qty: "1", price: "1.0050", amount: "1.01", coef: "50", bonus: "0", bonusDir: "1", amountManual: false },
      { qty: "1", price: "1", amount: "10.01", coef: "50", bonus: "0.20", bonusDir: "-1", amountManual: true },
    ])).toBe("5.31");
  });
});
