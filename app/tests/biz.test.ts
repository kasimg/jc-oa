import { describe, expect, it } from "vitest";

import {
  aggregateMissing,
  canSubmitLogin,
  customerMissing,
  dailyItemsIssue,
  dailyMissing,
  INVOICE_FORMAT_MSG,
  INVOICE_GROUP_MSG,
  invoiceIssues,
  invoiceIsBlank,
  isAcctNo,
  isInvoiceTel,
  isUscc,
  PASSWORD_MISMATCH_MSG,
  PASSWORD_RULE_TEXT,
  PASSWORD_WEAK_MSG,
  passwordIssues,
  projBaseMissing,
  projNameWarn,
  projNameIssue,
  recycleReasonIssue,
  rejectNoteIssue,
  settleApplyIssue,
  settleLineIssue,
  terminateReasonIssue,
  urgeTargetIssue,
  workReportMissing,
} from "@/biz/validators";
import { appRouteOf } from "@/biz/deeplink";
import { toOptions } from "@/biz/options";
import { autoAmount, comboKey, comboLabel, comboSplit, comboText, dailyComboPool, priceAtMonth, priceText, qtyText, rangesText } from "@/biz/pricing";
import { nextFreeDictCode } from "@/biz/dictcode";
import { usePagedRows } from "@/biz/paging";
import { appVersionText, dateText, moneyText, nameList, nameText, parseDateText } from "@/biz/format";
import { versionCode, versionName } from "@/manifest.json";
import { PROJECT_STATES } from "@/biz/state-texts.gen";
import { nextState, projChainSteps, projStateTone, recycleTimesThisMonth } from "@/biz/states";
import { approvalStatusTone, leaveBalanceBar, leaveDurationText, leaveSlotText } from "@/biz/leave";
import { assetState, assetStateTone, logsOfAsset, type AssetLogLike } from "@/biz/assets";
import { slipMonthText, slipStatusTone } from "@/biz/payslip";
import { docCatText, docFilesText } from "@/biz/docs";
import {
  attDayTone,
  canPatchCard,
  cellSubText,
  dayPunchText,
  missingPunchType,
  monthCells,
  monthTitle,
  patchPrefill,
  shiftBoundTimes,
  shiftMonth,
} from "@/biz/attendance";

import type { InvoiceLike } from "@/biz/validators";

const inv = (over: Partial<InvoiceLike>): InvoiceLike => ({
  title: "",
  taxNo: "",
  tel: "",
  bank: "",
  acct: "",
  addr: "",
  mail: "",
  ...over,
});

describe("canSubmitLogin", () => {
  it("账号密码齐全才可提交", () => {
    expect(canSubmitLogin("admin", "DevSmoke123")).toBe(true);
  });

  it("纯空白账号不可提交", () => {
    expect(canSubmitLogin("   ", "DevSmoke123")).toBe(false);
  });

  it("空密码不可提交", () => {
    expect(canSubmitLogin("admin", "")).toBe(false);
  });
});

describe("customerMissing", () => {
  it("名称/代号/商务负责人恒必填（2026-10-28 口径收紧：编辑也不许清空，交接=换人；server CUS-0011 同闸双侧）", () => {
    expect(customerMissing({ name: "", code: " " })).toEqual(["客户名称", "客户代号", "商务负责人"]);
    expect(customerMissing({ name: "某客户", code: "K1", bizOwners: ["老王"] })).toEqual([]);
    expect(customerMissing({ name: "某客户", code: "K1" })).toEqual(["商务负责人"]);
    expect(customerMissing({ name: "某客户", code: "K1", bizOwners: ["", "  "] })).toEqual(["商务负责人"]);
  });

  it("invoiceIssues：成组在前（非空行缺抬头/税号，整条空白行放行）", () => {
    expect(invoiceIssues([inv({ title: "抬头", taxNo: "" }), inv({})], null)).toBe(INVOICE_GROUP_MSG);
    expect(invoiceIssues([inv({ title: "抬头", taxNo: "91110000MA0000001A" }), inv({})], null)).toBe("");
  });

  it("invoiceIssues：格式在后，三件正则与 server CUS-0012 同式，空值放行", () => {
    expect(isUscc("91110000MA0000001A")).toBe(true);
    expect(isUscc("91110000MA000000")).toBe(false);
    expect(isAcctNo("6222 0002 0000 1234 567")).toBe(true);
    expect(isAcctNo("12345678")).toBe(false);
    expect(isInvoiceTel("010-88886666")).toBe(true);
    expect(isInvoiceTel("abc")).toBe(false);
    expect(invoiceIssues([inv({ title: "抬头", taxNo: "SHORT" })], null)).toBe(INVOICE_FORMAT_MSG);
    expect(invoiceIssues([inv({ title: "抬头", taxNo: "91110000MA0000001A", acct: "12a" })], null)).toBe(INVOICE_FORMAT_MSG);
    expect(invoiceIssues([inv({ title: "抬头", taxNo: "91110000MA0000001A", tel: "010-1" })], null)).toBe("");
  });

  it("invoiceIssues：改动行口径——快照同 index 一字未改的存量行不复查（防脏数据卡死编辑）", () => {
    const dirty = inv({ title: "只有抬头", taxNo: "" });
    expect(invoiceIssues([dirty], [dirty])).toBe("");
    expect(invoiceIssues([{ ...dirty, taxNo: "SHORT" }], [dirty])).toBe(INVOICE_FORMAT_MSG);
    expect(invoiceIssues([{ ...dirty, bank: "改了别键也算改动行" }], [dirty])).toBe(INVOICE_GROUP_MSG);
  });

  it("invoiceIsBlank：全空串为空白行", () => {
    expect(invoiceIsBlank({ title: "", taxNo: "", tel: " " })).toBe(true);
    expect(invoiceIsBlank({ title: "有内容", taxNo: "" })).toBe(false);
  });
});

describe("pricing 展示纯函数", () => {
  it("priceText 掩码三态：undefined=无权——、null/空=价未定、数字照显（web 同口径）", () => {
    expect(priceText(undefined)).toBe("——");
    expect(priceText(null)).toBe("价未定");
    expect(priceText("")).toBe("价未定");
    expect(priceText(12.5)).toBe("12.5");
  });

  it("comboText 组合键缺键兜底；qtyText 空值显 —", () => {
    expect(comboText({ type: "点云", unit: "帧", stage: "标注" })).toBe("点云 · 帧 · 标注");
    expect(comboText({})).toBe("组合未填全");
    expect(qtyText(null)).toBe("—");
    expect(qtyText(0)).toBe("0");
  });

  it("rangesText：空数组=legacy 长期一口价；有区间逐档「MM-DD~MM-DD 价」", () => {
    expect(rangesText([])).toBe("长期一口价");
    expect(rangesText(undefined)).toBe("长期一口价");
    expect(rangesText([{ ap: 3, from: "2026-01-01", to: "2026-06-30" }, { ap: null, from: "2026-07-01", to: "2099-12-31" }])).toBe(
      "01-01~06-30 3；07-01~12-31 价未定",
    );
  });
});

describe("projBaseMissing", () => {
  it("五件必填缺一报一（web 同序：名称→客户→项目负人→商务负责人→开始时间）", () => {
    expect(projBaseMissing({ name: "", customer: "", pms: [], bizOwners: [], started: "" })).toEqual([
      "项目名称",
      "客户",
      "项目负责人",
      "商务负责人",
      "开始时间",
    ]);
  });

  it("全齐给空数组", () => {
    expect(
      projBaseMissing({ name: "项目", customer: "1", pms: ["老王"], bizOwners: ["老李"], started: "2026-10-26" }),
    ).toEqual([]);
  });
});

describe("projNameWarn（BR-PRO-9，照 web 移植）", () => {
  const custs = [
    { name: "北京声谷传媒有限公司", short: "声谷传媒", code: "K1" },
    { name: "毕节数据科技有限公司", short: "", code: "K2" },
  ];

  it("项目名含客户别名即警告，文案与 web 逐字同", () => {
    expect(projNameWarn("声谷传媒一期", custs)).toBe(
      "项目名里出现了客户信息「声谷传媒」。项目名应改用客户代号（如 K1-语音标注一期）。",
    );
  });

  it("去掉城市前缀与通用词后仍有核心词的照样命中（项目名写「云图」也算泄露马鞍山客户）", () => {
    const custs2 = [...custs, { name: "马鞍山云图科技", short: "", code: "K3" }];
    expect(projNameWarn("云图标注项目", custs2)).toContain("K3");
    expect(projNameWarn("声谷专项", custs2)).toBe("");
  });

  it("干净项目名与空输入给空串", () => {
    expect(projNameWarn("K1-语音标注一期", custs)).toBe("");
    expect(projNameWarn("", custs)).toBe("");
  });
});

describe("projNameIssue（BR-PRO-9 阻断判据，PRJ-0036 同闸）", () => {
  const custs = [{ name: "北京声谷传媒有限公司", short: "声谷传媒", code: "K1" }];

  it("新建（快照空串）命中即拦，文案同警告", () => {
    expect(projNameIssue("声谷传媒一期", "", custs)).toContain("声谷传媒");
  });

  it("编辑时名字一字未改放行（存量脏项目改别字段不卡死）", () => {
    expect(projNameIssue("声谷传媒老项目", "声谷传媒老项目", custs)).toBe("");
  });

  it("编辑时改了名字才拦", () => {
    expect(projNameIssue("声谷传媒新项目", "声谷传媒老项目", custs)).toContain("声谷传媒");
  });

  it("干净名字放行", () => {
    expect(projNameIssue("K1-语音标注一期", "", custs)).toBe("");
  });
});

describe("toOptions（选择器入参形状单源）", () => {
  it("字符串池映射成 {label,value}，空池给空数组", () => {
    expect(toOptions(["张三", "李四"])).toEqual([
      { label: "张三", value: "张三" },
      { label: "李四", value: "李四" },
    ]);
    expect(toOptions([])).toEqual([]);
  });
});

describe("nextFreeDictCode（快捷添加取号器，与 web 同语义）", () => {
  it("跳过已用取最小两位号", () => {
    expect(nextFreeDictCode(["01", "02"])).toBe("03");
    expect(nextFreeDictCode([])).toBe("01");
    expect(nextFreeDictCode(["01", " 3 "])).toBe("02");
  });

  it("取满 99 返回 null", () => {
    const all = Array.from({ length: 99 }, (_, i) => String(i + 1).padStart(2, "0"));
    expect(nextFreeDictCode(all)).toBe(null);
  });
});

describe("usePagedRows（上拉加载更多客户端切片）", () => {
  it("默认每页 10 条，loadMore 递增，到底 finished", () => {
    const rows = Array.from({ length: 25 }, (_, i) => i);
    const paging = usePagedRows(() => rows, 10);
    expect(paging.visible.value).toHaveLength(10);
    expect(paging.finished.value).toBe(false);
    paging.loadMore();
    expect(paging.visible.value).toHaveLength(20);
    paging.loadMore();
    expect(paging.visible.value).toHaveLength(25);
    expect(paging.finished.value).toBe(true);
    paging.loadMore();
    expect(paging.visible.value).toHaveLength(25);
  });

  it("reset 回第一页；空数据直接 finished", () => {
    const paging = usePagedRows<number>(() => [], 10);
    expect(paging.finished.value).toBe(true);
    const rows = Array.from({ length: 12 }, (_, i) => i);
    const p2 = usePagedRows(() => rows, 10);
    p2.loadMore();
    expect(p2.visible.value).toHaveLength(12);
    p2.reset();
    expect(p2.visible.value).toHaveLength(10);
  });
});

describe("dailyMissing", () => {
  it("整行空白跳过，选了类型就要单位与数量", () => {
    const missing = dailyMissing({
      date: "2026-10-26",
      quality: "",
      items: [
        { type: "", unit: "", qty: "" },
        { type: "标识", unit: "", qty: "10" },
        { type: "标识", unit: "块", qty: "abc" },
      ],
    });
    expect(missing).toEqual(["第 2 行明细未选类型/单位", "第 3 行数量不是数字"]);
  });

  it("合格率：非数字与越界 0~100 拦（server PRJ-0035 同判据），空与边界放行", () => {
    const items = [{ type: "标识", unit: "块", qty: "10" }];
    expect(dailyMissing({ date: "2026-10-26", quality: "150", items })).toEqual(["合格率要在 0~100 之间"]);
    expect(dailyMissing({ date: "2026-10-26", quality: "-1", items })).toEqual(["合格率要在 0~100 之间"]);
    expect(dailyMissing({ date: "2026-10-26", quality: "abc", items })).toEqual(["合格率不是数字"]);
    expect(dailyMissing({ date: "2026-10-26", quality: "0", items })).toEqual([]);
    expect(dailyMissing({ date: "2026-10-26", quality: "100", items })).toEqual([]);
    expect(dailyMissing({ date: "2026-10-26", quality: "", items })).toEqual([]);
  });

  it("计价组合池：空池 = 项目没配计价点名拦；池外组合逐行拦（含历史预填旧值），池内放行", () => {
    const items = [
      { type: "标识", unit: "块", stage: "验收", qty: "10" },
      { type: "标注", unit: "条", stage: "", qty: "5" },
    ];
    expect(
      dailyMissing({ date: "2026-10-26", quality: "", items, allowedCombos: [{ type: "标识", unit: "块", stage: "验收" }] }),
    ).toEqual(["第 2 行组合不在项目计价里"]);
    expect(
      dailyMissing({
        date: "2026-10-26",
        quality: "",
        items,
        allowedCombos: [
          { type: "标识", unit: "块", stage: "验收" },
          { type: "标注", unit: "条", stage: "" },
        ],
      }),
    ).toEqual([]);
    expect(dailyMissing({ date: "2026-10-26", quality: "", items, allowedCombos: [] })).toEqual([
      "项目尚未配置计价，先在网页端「计价配置」里维护",
    ]);
    expect(dailyMissing({ date: "2026-10-26", quality: "", items })).toEqual([]);
  });

  it("三键同 type/unit 不同环节是不同组合；老数据无 stage（undefined）按空环节与池匹配", () => {
    const items = [{ type: "标识", unit: "块", stage: "抽检", qty: "3" }];
    expect(
      dailyMissing({ date: "2026-10-26", quality: "", items, allowedCombos: [{ type: "标识", unit: "块", stage: "验收" }] }),
    ).toEqual(["第 1 行组合不在项目计价里"]);
    const legacy = [{ type: "标识", unit: "块", qty: "3" }];
    expect(
      dailyMissing({ date: "2026-10-26", quality: "", items: legacy, allowedCombos: [{ type: "标识", unit: "块", stage: "" }] }),
    ).toEqual([]);
  });
});

describe("dailyComboPool / comboKey / comboLabel / comboSplit", () => {
  it("组合池：三键 (type,unit,stage) 去重，半填行不入池，环节空串是合法键值", () => {
    const pool = dailyComboPool([
      { type: "标识", unit: "块", stage: "验收" },
      { type: "标识", unit: "块", stage: "抽检" },
      { type: "标识", unit: "块", stage: "验收" },
      { type: "标注", unit: "", stage: "验收" },
      { type: "", unit: "条" },
      { type: "审核", unit: "条" },
    ]);
    expect(pool).toEqual([
      { type: "标识", unit: "块", stage: "验收" },
      { type: "标识", unit: "块", stage: "抽检" },
      { type: "审核", unit: "条", stage: "" },
    ]);
    expect(dailyComboPool([])).toEqual([]);
  });

  it("键与展示串互转：三键往返一致；旧两键键拆出空环节；无分隔符脏值整串进 type 让校验点名", () => {
    const c = { type: "标识", unit: "块", stage: "验收" };
    expect(comboKey(c)).toBe("标识|块|验收");
    expect(comboLabel(c)).toBe("标识 · 块 · 验收");
    expect(comboSplit(comboKey(c))).toEqual(c);
    expect(comboSplit("标识|块")).toEqual({ type: "标识", unit: "块", stage: "" });
    expect(comboSplit("怪值")).toEqual({ type: "怪值", unit: "", stage: "" });
    expect(comboLabel({ type: "标识", unit: "块", stage: "" })).toBe("标识 · 块");
  });
});

describe("priceAtMonth / autoAmount", () => {
  it("区间取价：与结算月重叠才命中，跨档取覆盖天数最多者，无区间走 legacy flat ap，未命中 = null", () => {
    const flat = { ap: 0.8 };
    expect(priceAtMonth(flat, "2026-09")).toBe(0.8);
    expect(priceAtMonth({}, "2026-09")).toBeNull();
    const split = {
      ap: 9,
      ranges: [
        { ap: 1, from: "2026-09-20", to: "2026-10-05" },
        { ap: 2, from: "2026-09-01", to: "2026-09-30" },
      ],
    };
    expect(priceAtMonth(split, "2026-09")).toBe(2);
    expect(priceAtMonth(split, "2026-10")).toBe(1);
    expect(priceAtMonth(split, "2026-11")).toBeNull();
  });

  it("autoAmount：数量×单价两位小数；空/非正侧 = 空串（显得住自动占位，web 同口径）", () => {
    expect(autoAmount("1000", "0.8")).toBe("800");
    expect(autoAmount("3", "0.335")).toBe("1.005");
    expect(autoAmount("", "0.8")).toBe("");
    expect(autoAmount("0", "0.8")).toBe("");
    expect(autoAmount("10", "")).toBe("");
    expect(autoAmount("abc", "1")).toBe("");
  });
});

describe("settleLineIssue", () => {
  const pool = [
    { type: "内容审核", unit: "条", stage: "" },
    { type: "标识", unit: "块", stage: "验收" },
  ];
  const line = (
    over: Partial<{
      combo: string; qty: string; price: string; coef: string; bonus: string; amount: string; amountManual: boolean;
    }> = {},
  ) => ({
    combo: "内容审核|条|",
    qty: "10",
    price: "1",
    coef: "100",
    ...over,
  });

  it("未选组合 / 池外组合逐行点名（STL-0025 客户侧镜像）；空池 = 供应商未配价直接点名", () => {
    expect(settleLineIssue([line({ combo: "" })], false, pool)).toBe("第 1 行明细未选计价组合");
    expect(settleLineIssue([line({ combo: "标注|条|" })], false, pool)).toBe("第 1 行组合不在该供应商的项目计价里");
    expect(settleLineIssue([line(), line({ combo: "怪" })], false, pool)).toBe("第 2 行组合不在该供应商的项目计价里");
    expect(settleLineIssue([line({ qty: "0" })], true, [])).toBe("该供应商在这个项目还没有计价条目，先在网页端「计价配置」里维护");
    expect(settleLineIssue([line()], false)).toBe("");
  });

  it("负数量拦（STL-0023 文案带组合类型），草稿同拦", () => {
    expect(settleLineIssue([line({ qty: "-5" })], false, pool)).toBe("「内容审核」的结算数量不能小于 0");
    expect(settleLineIssue([line({ qty: "-5" })], true, pool)).toBe("「内容审核」的结算数量不能小于 0");
  });

  it("系数越界拦（STL-0011 同文案），整数 0~100 含边界放行", () => {
    expect(settleLineIssue([line({ coef: "101" })], false, pool)).toBe("「内容审核」的系数要在 0~100 之间");
    expect(settleLineIssue([line({ coef: "-1" })], false, pool)).toBe("「内容审核」的系数要在 0~100 之间");
    expect(settleLineIssue([line({ coef: "100.5" })], false, pool)).toBe("「内容审核」的系数要在 0~100 之间");
    expect(settleLineIssue([line({ coef: "0" })], false, pool)).toBe("");
    expect(settleLineIssue([line({ coef: "" })], false, pool)).toBe("");
  });

  it("奖惩金额要为正数（罚走方向选择——digit 键盘无负号键，符号由方向落库时决定），空放行", () => {
    expect(settleLineIssue([line({ bonus: "-5" })], false, pool)).toBe("「内容审核」的奖惩金额要为正数（罚选「罚」方向）");
    expect(settleLineIssue([line({ bonus: "abc" })], false, pool)).toBe("「内容审核」的奖惩金额不是数字");
    expect(settleLineIssue([line({ bonus: "20" })], false, pool)).toBe("");
    expect(settleLineIssue([line({ bonus: "" })], false, pool)).toBe("");
  });

  it("非数字输入与负单价/负手填金额逐行拦；数量单价金额走定点十进制", () => {
    expect(settleLineIssue([line({ qty: "abc" })], false, pool)).toBe("「内容审核」的结算数量不是数字");
    expect(settleLineIssue([line({ price: "abc" })], false, pool)).toBe("「内容审核」的执行结算单价不是数字");
    expect(settleLineIssue([line({ price: "-1" })], false, pool)).toBe("「内容审核」的执行结算单价不能小于 0");
    expect(settleLineIssue([line({ coef: "abc" })], false, pool)).toBe("「内容审核」的系数要在 0~100 之间");
    expect(settleLineIssue([line({ amount: "abc", amountManual: true })], false, pool)).toBe("「内容审核」的结算金额不是数字");
    expect(settleLineIssue([line({ amount: "-1", amountManual: true })], false, pool)).toBe("「内容审核」的结算金额不能小于 0");
    expect(settleLineIssue([line({ amount: "-1", amountManual: true })], true, pool)).toBe("「内容审核」的结算金额不能小于 0");
    expect(settleLineIssue([line({ amount: "10.005", amountManual: true })], true, pool)).toBe("");
  });

  it("正式提交阻断金额合计不大于零；草稿放行", () => {
    expect(settleLineIssue([line({ price: "0" })], true, pool)).toContain("金额合计必须大于 0");
    expect(settleLineIssue([line({ price: "0" })], false, pool)).toBe("");
    expect(settleLineIssue([line({ price: "1" })], true, pool)).toBe("");
  });

  it("提交至少一行数量>0（STL-0024 web 同文案），草稿放行；整行空白跳过", () => {
    expect(settleLineIssue([line({ qty: "0" })], true, pool)).toBe("至少有一行结算数量要大于 0");
    expect(settleLineIssue([line({ qty: "0" })], false, pool)).toBe("");
    expect(settleLineIssue([{ combo: "", qty: "", price: "", coef: "" }], true, pool)).toBe(
      "至少有一行结算数量要大于 0",
    );
    expect(settleLineIssue([line({ qty: "0" }), line({ qty: "3" })], true, pool)).toBe("");
  });
});

describe("aggregateMissing", () => {
  it("聚合成一句请填写", () => {
    expect(aggregateMissing([])).toBe("");
    expect(aggregateMissing(["客户名称", "客户代号"])).toBe("请填写：客户名称、客户代号");
  });
});

describe("C2 收编单字段校验（2026-11-11 刀，文案逐字保真）", () => {
  it("rejectNoteIssue：驳回意见必填（STL-0003 原句）", () => {
    expect(rejectNoteIssue("   ")).toBe("驳回意见为必填");
    expect(rejectNoteIssue("缺附件，退回补传")).toBe("");
  });

  it("terminateReasonIssue：终止原因必填（web views/project 同句）", () => {
    expect(terminateReasonIssue("")).toBe("终止原因为必填");
    expect(terminateReasonIssue("项目暂停，客户要求")).toBe("");
  });

  it("recycleReasonIssue：逆流转原因必填（PRJ-0069，web 同句）", () => {
    expect(recycleReasonIssue("  ")).toBe("回到执行中必须填原因");
    expect(recycleReasonIssue("10 月结算完成，下月继续")).toBe("");
  });

  it("recycleTimesThisMonth：只数本月「状态逆流转」留痕", () => {
    const logs = [
      { at: "2026-12-18 09:00:00", act: "状态逆流转" },
      { at: "2026-12-01 09:00:00", act: "状态推进" },
      { at: "2026-11-30 23:59:59", act: "状态逆流转" },
    ];
    expect(recycleTimesThisMonth(logs, "2026-12")).toBe(1);
    expect(recycleTimesThisMonth(logs, "2026-11")).toBe(1);
    expect(recycleTimesThisMonth(logs, "2027-01")).toBe(0);
  });

  it("urgeTargetIssue：催办对象必填", () => {
    expect(urgeTargetIssue("")).toBe("请选择催办对象");
    expect(urgeTargetIssue("张三")).toBe("");
  });

  it("dailyItemsIssue：至少一行非空白产量明细（整行空白不计）", () => {
    expect(dailyItemsIssue([{ combo: "", qty: "" }])).toBe("请至少填写一行产量明细");
    expect(dailyItemsIssue([{ combo: "", qty: "  " }])).toBe("请至少填写一行产量明细");
    expect(dailyItemsIssue([{ combo: "标注|件|初验", qty: "" }])).toBe("");
  });
});

describe("settleApplyIssue（settle-apply-form validate 整体收编，顺序逐字保真）", () => {
  const base = {
    proj: "P1",
    sup: "S1",
    month: "2026-10",
    payMonth: "2026-11",
    requirePayer: true,
    payer: "嘉创",
    lines: [{ combo: "标注|件|初验", qty: "3", price: "10", coef: "100" }],
    allowedCombos: [{ type: "标注", unit: "件", stage: "初验" }],
  };

  it("归属三选按序拦：项目 → 供应商 → 结算周期", () => {
    expect(settleApplyIssue({ ...base, proj: "" })).toBe("请选择项目");
    expect(settleApplyIssue({ ...base, sup: "" })).toBe("请选择供应商");
    expect(settleApplyIssue({ ...base, month: "" })).toBe("请选择结算周期");
  });

  it("付款月早于结算周期拦；打款公司存草稿也必填（2026-12-17 刀 2）与至少一行明细", () => {
    expect(settleApplyIssue({ ...base, payMonth: "2026-09" })).toBe("付款月不能早于结算周期");
    expect(settleApplyIssue({ ...base, payer: "" })).toBe("请选择打款公司");
    expect(settleApplyIssue({ ...base, requirePayer: false, payer: "" })).toBe("请选择打款公司");
    expect(settleApplyIssue({ ...base, lines: [{ combo: "", qty: "", price: "", coef: "" }] })).toBe(
      "请至少填写一行计价明细",
    );
  });

  it("无门户账号仅正式提交阻断，存草稿放行；零操作指引文案与 Web 同口径", () => {
    const msg = settleApplyIssue({ ...base, supNoAcct: true });
    expect(msg).toContain("门户账号");
    expect(msg).toContain("系统账号");
    expect(msg).not.toContain("请先");
    expect(msg).not.toContain("联系");
    expect(settleApplyIssue({ ...base, supNoAcct: true, requirePayer: false })).toBe("");
  });

  it("明细细则转手 settleLineIssue（草稿跳过提交级数量与单价判据；正式提交正数量行缺单价拦）", () => {
    expect(settleApplyIssue({ ...base, requirePayer: false, lines: [{ combo: "标注|件|初验", qty: "0", price: "", coef: "100" }] })).toBe("");
    expect(settleApplyIssue({ ...base, requirePayer: true, lines: [{ combo: "标注|件|初验", qty: "3", price: "", coef: "100" }] })).toContain("未填写执行结算单价");
    expect(settleApplyIssue({ ...base, requirePayer: true, lines: [{ combo: "标注|件|初验", qty: "3", price: "0", coef: "100" }] })).toContain("金额合计必须大于 0");
    expect(
      settleApplyIssue({ ...base, lines: [{ combo: "别家|件|初验", qty: "1", price: "10", coef: "100" }] }),
    ).toBe("第 1 行组合不在该供应商的项目计价里");
  });
});

describe("projectRefPriceOf", () => {
  it("按执行计价明细优先、三层组合行兜底回退项目执行参考价", async () => {
    const { projectRefPriceOf } = await import("@/biz/pricing");
    expect(projectRefPriceOf({
      pricingRows: [{ stages: [{ details: [{ id: "D1", comboId: "D1", ap: 6.5 }] }] }],
    }, "D1")).toBe(6.5);
    expect(projectRefPriceOf({
      lines: [{ combos: [{ id: "C2", ap: 0 }] }],
    }, "C2")).toBe(0);
    expect(projectRefPriceOf({ pricingRows: [] }, "MISSING")).toBeNull();
  });
});

describe("appRouteOf", () => {
  it("带单号的站内信链接直达 app 详情页（server V171 jump_url 口径）", () => {
    expect(appRouteOf("/settle?id=SA-2603-001")).toBe("/pages/settle-detail/settle-detail?id=SA-2603-001");
    expect(appRouteOf("/settle?billId=SB-2603-001")).toBe("/pages/bill-detail/bill-detail?id=SB-2603-001");
    expect(appRouteOf("/portal/settle?billId=SB-2603-002")).toBe("/pages/bill-detail/bill-detail?id=SB-2603-002");
    expect(appRouteOf("/approval?id=AF-1")).toBe("/pages/approval-detail/approval-detail?id=AF-1");
  });

  it("无单号/带 web 专属参数的老链接照旧落列表页；app 原生链接与未知路由原样透传/空串", () => {
    expect(appRouteOf("/settle")).toBe("/pages/settles/settles");
    expect(appRouteOf("/settle?tab=bill&new=1")).toBe("/pages/settles/settles");
    expect(appRouteOf("/portal/settle")).toBe("/pages/bills/bills");
    expect(appRouteOf("/approval")).toBe("/pages/approvals/approvals");
    expect(appRouteOf("/todo")).toBe("/pages/todo/todo");
    expect(appRouteOf("/pages/settle-detail/settle-detail?id=SA-1")).toBe(
      "/pages/settle-detail/settle-detail?id=SA-1",
    );
    expect(appRouteOf("/unknown/path")).toBe("");
    expect(appRouteOf("")).toBe("");
  });
});

describe("states", () => {
  it("状态机下一态：到已收款为止", () => {
    expect(nextState("试标中")).toBe("执行中");
    expect(nextState("已开票")).toBe("已收款");
    expect(nextState("已收款")).toBe("");
    expect(nextState(PROJECT_STATES.done)).toBe("");
  });

  it("状态色映射：与 web PROJECT_BADGE 口径对齐（执行中=info、已验收=success、已对账=warning）", () => {
    expect(projStateTone("试标中")).toBe("neutral");
    expect(projStateTone("执行中")).toBe("info");
    expect(projStateTone("已验收")).toBe("success");
    expect(projStateTone("已对账")).toBe("warning");
    expect(projStateTone("已开票")).toBe("warning");
    expect(projStateTone("已收款")).toBe("success");
    expect(projStateTone("已终止")).toBe("danger");
    expect(projStateTone("未知状态")).toBe("neutral");
  });

  it("链进度点：当前位置 now，之前 done", () => {
    expect(projChainSteps("已验收")).toEqual([
      { label: "试标中", state: "done" },
      { label: "执行中", state: "done" },
      { label: "已验收", state: "now" },
      { label: "已对账", state: "todo" },
      { label: "已开票", state: "todo" },
      { label: "已收款", state: "todo" },
    ]);
  });
});

describe("format", () => {
  it("金额：千分位两位小数，非数给—", () => {
    expect(moneyText(86400)).toBe("¥86,400.00");
    expect(moneyText("152300.5")).toBe("¥152,300.50");
    expect(moneyText(null)).toBe("—");
  });

  it("nameList：数组优先，空回落单值", () => {
    expect(nameList(["甲", "乙"], "丙")).toEqual(["甲", "乙"]);
    expect(nameList([], "丙")).toEqual(["丙"]);
    expect(nameList(undefined, "")).toEqual([]);
  });

  it("nameText：空名单给未指定", () => {
    expect(nameText(["甲", "乙"])).toBe("甲、乙");
    expect(nameText([])).toBe("未指定");
  });

  it("parseDateText：YYYY-MM-DD → 本地当日零点（dateText 逆运算），脏输入给 null", () => {
    expect(dateText(parseDateText("2026-10-26")!)).toBe("2026-10-26");
    expect(parseDateText("2026-10-26 上午")).toBeNull();
    expect(parseDateText("")).toBeNull();
    expect(parseDateText("not-a-date")).toBeNull();
  });
});

describe("workReportMissing（V203 工作汇报，与 server REPORT-1001/1003 同口径）", () => {
  it("今日工作必填、汇报对象至少一人", () => {
    expect(workReportMissing({ today: "", receiverCount: 0 })).toEqual(["今日工作", "汇报对象"]);
    expect(workReportMissing({ today: "   ", receiverCount: 2 })).toEqual(["今日工作"]);
    expect(workReportMissing({ today: "写了", receiverCount: 0 })).toEqual(["汇报对象"]);
    expect(workReportMissing({ today: "写了", receiverCount: 1 })).toEqual([]);
  });
});

describe("assetState（oa-src app-unix/biz/empx.uts 逐行移植，状态机口径钉死）", () => {
  const log = (assetId: string, kind: string, who: string, at: string): AssetLogLike => ({ assetId, kind, who, at });

  it("无日志 = 闲置、无持有人；dead=false", () => {
    expect(assetState([], "A1")).toEqual({
      holder: "",
      state: "闲置",
      since: "",
      logs: [],
      last: null,
      dead: false,
    });
  });

  it("领用在用 → 归还回闲置；乱序日志按发生时间升序归位", () => {
    const logs = [log("A1", "归还", "", "2026-06-02"), log("A1", "领用", "员工甲", "2026-06-01")];
    const s = assetState(logs, "A1");
    expect(s.state).toBe("闲置");
    expect(s.holder).toBe("");
    expect(s.since).toBe("2026-06-02");
    expect(logsOfAsset(logs, "A1")[0]!.at).toBe("2026-06-01");
    // 只取本资产日志，且返回的 logs 是排序后的副本
    expect(logsOfAsset([...logs, log("A2", "领用", "员工乙", "2026-06-03")], "A1")).toHaveLength(2);
  });

  it("调拨换持有人；领用后 holder 跟随 who", () => {
    const s = assetState([log("A1", "领用", "员工甲", "2026-01-01"), log("A1", "调拨", "员工乙", "2026-02-01")], "A1");
    expect(s.holder).toBe("员工乙");
    expect(s.state).toBe("在用");
    expect(s.last?.kind).toBe("调拨");
  });

  it("送修记 prev（holder 保留）→ 修复回送修前状态", () => {
    const s = assetState(
      [log("A1", "领用", "员工甲", "2026-01-01"), log("A1", "送修", "", "2026-02-01"), log("A1", "修复", "", "2026-03-01")],
      "A1",
    );
    expect(s.state).toBe("在用");
    expect(s.holder).toBe("员工甲");
  });

  it("送修后直接修复（无领用前史）回闲置；无 prev 修复按 holder 推断", () => {
    expect(assetState([log("A1", "送修", "", "2026-01-01"), log("A1", "修复", "", "2026-02-01")], "A1").state).toBe(
      "闲置",
    );
  });

  it("报废清 holder 终态；丢失保 holder 终态（dead 两者皆 true）", () => {
    const scrapped = assetState([log("A1", "领用", "员工甲", "2026-01-01"), log("A1", "报废", "", "2026-02-01")], "A1");
    expect(scrapped).toMatchObject({ holder: "", state: "已报废", since: "2026-02-01", dead: true });
    const lost = assetState([log("A1", "领用", "员工甲", "2026-01-01"), log("A1", "丢失", "员工甲", "2026-02-01")], "A1");
    expect(lost).toMatchObject({ holder: "员工甲", state: "已丢失", dead: true });
  });

  it("未识别动作（如盘点）不改状态", () => {
    const s = assetState([log("A1", "领用", "员工甲", "2026-01-01"), log("A1", "盘点", "员工甲", "2026-02-01")], "A1");
    expect(s.state).toBe("在用");
    expect(s.since).toBe("2026-01-01");
  });

  it("assetStateTone 词面→语义色，未知归 neutral", () => {
    expect(assetStateTone("在用")).toBe("primary");
    expect(assetStateTone("闲置")).toBe("neutral");
    expect(assetStateTone("维修中")).toBe("warning");
    expect(assetStateTone("已报废")).toBe("danger");
    expect(assetStateTone("已丢失")).toBe("danger");
    expect(assetStateTone("未知")).toBe("neutral");
  });
});

describe("leaveBalanceBar（余额条渲染模型）", () => {
  const bal = (over: Partial<Parameters<typeof leaveBalanceBar>[0]>) => ({
    id: "1",
    leaveTypeText: "年假",
    grantedDays: 5,
    usedDays: 1,
    remainingDays: 4,
    ...over,
  });

  it("pct = 已用/额度，tone 按 80% 分界", () => {
    expect(leaveBalanceBar(bal({ usedDays: 2 })).pct).toBe(40);
    expect(leaveBalanceBar(bal({ usedDays: 2 })).tone).toBe("primary");
    expect(leaveBalanceBar(bal({ usedDays: 4 })).tone).toBe("warning");
    expect(leaveBalanceBar(bal({ usedDays: 4, remainingDays: 1 })).tone).toBe("warning");
  });

  it("remaining<0 显式超休 → danger，pct 截到 100", () => {
    const bar = leaveBalanceBar(bal({ usedDays: 6, remainingDays: -1 }));
    expect(bar.tone).toBe("danger");
    expect(bar.pct).toBe(100);
  });

  it("额度 0：无超用 pct=0，有超用 pct=100", () => {
    expect(leaveBalanceBar(bal({ grantedDays: 0, usedDays: 0, remainingDays: 0 })).pct).toBe(0);
    expect(leaveBalanceBar(bal({ grantedDays: 0, usedDays: 1, remainingDays: -1 })).pct).toBe(100);
  });
});

describe("leave 记录词面与审批状态色", () => {
  it("approvalStatusTone：1 审批中 / 2 已通过 / 3 已驳回 / 4 已撤销", () => {
    expect(approvalStatusTone(1)).toBe("primary");
    expect(approvalStatusTone(2)).toBe("success");
    expect(approvalStatusTone(3)).toBe("danger");
    expect(approvalStatusTone(4)).toBe("neutral");
    expect(approvalStatusTone(99)).toBe("neutral");
  });

  it("leaveSlotText：皆空=全天，同档=单档，跨档=区间", () => {
    expect(leaveSlotText(null, null)).toBe("全天");
    expect(leaveSlotText(1, 1)).toBe("上午");
    expect(leaveSlotText(2, 2)).toBe("下午");
    expect(leaveSlotText(1, 2)).toBe("上午~下午");
  });

  it("leaveDurationText：8 小时=1 天，余数折天+小时，非法给—", () => {
    expect(leaveDurationText(8)).toBe("1 天");
    expect(leaveDurationText(4)).toBe("4 小时");
    expect(leaveDurationText(12)).toBe("1 天 4 小时");
    expect(leaveDurationText(null)).toBe("—");
    expect(leaveDurationText(0)).toBe("—");
  });
});

describe("slipStatusTone / slipMonthText（工资条状态口径）", () => {
  it("0 未确认 / 1 已确认 / 2 有异议 → warning/success/danger，未知 neutral", () => {
    expect(slipStatusTone(0)).toBe("warning");
    expect(slipStatusTone(1)).toBe("success");
    expect(slipStatusTone(2)).toBe("danger");
    expect(slipStatusTone(9)).toBe("neutral");
  });

  it("月份词面", () => {
    expect(slipMonthText(2026, 10)).toBe("2026 年 10 月");
  });
});

describe("docs 行模型", () => {
  it("docCatText：空分类兜底未分类", () => {
    expect(docCatText("")).toBe("未分类");
    expect(docCatText("  ")).toBe("未分类");
    expect(docCatText("考勤")).toBe("考勤");
  });

  it("docFilesText：无附件 / 1 个 / N 个，非数组按无附件", () => {
    expect(docFilesText([])).toBe("无附件");
    expect(docFilesText([{ path: "a" }])).toBe("1 个附件");
    expect(docFilesText([{ path: "a" }, { path: "b" }])).toBe("2 个附件");
    expect(docFilesText(null)).toBe("无附件");
  });
});

describe("passwordIssues（改密客户端预检，与 web/server 逐字同文案）", () => {
  const box = (over: Partial<{ oldPassword: string; newPassword: string; confirm: string }>) => ({
    oldPassword: "OldPass1",
    newPassword: "NewPass123",
    confirm: "NewPass123",
    ...over,
  });

  it("规则提示文案与 web login 页逐字一致", () => {
    expect(PASSWORD_RULE_TEXT).toBe("密码规则：至少 8 位，且同时包含字母与数字。");
    expect(PASSWORD_WEAK_MSG).toBe("密码至少 8 位, 且须同时包含字母和数字");
    expect(PASSWORD_MISMATCH_MSG).toBe("两次输入的新密码不一致");
  });

  it("必填在前：原密码/新密码空各归各位", () => {
    expect(passwordIssues(box({ oldPassword: "" }))).toBe("请输入原密码");
    expect(passwordIssues(box({ newPassword: "" }))).toBe("请输入新密码");
  });

  it("弱密码：短于 8 位 / 缺数字 / 缺字母都拦，文案即 server SYS-0005 原句", () => {
    expect(passwordIssues(box({ newPassword: "Ab1", confirm: "Ab1" }))).toBe(PASSWORD_WEAK_MSG);
    expect(passwordIssues(box({ newPassword: "onlyletters", confirm: "onlyletters" }))).toBe(PASSWORD_WEAK_MSG);
    expect(passwordIssues(box({ newPassword: "12345678", confirm: "12345678" }))).toBe(PASSWORD_WEAK_MSG);
    expect(passwordIssues(box({ newPassword: "abcd1234", confirm: "abcd1234" }))).toBe("");
  });

  it("两次新密码不一致拦在弱密码之后；新旧相同不拦（前后端均无此校验）", () => {
    expect(passwordIssues(box({ confirm: "Other1234" }))).toBe(PASSWORD_MISMATCH_MSG);
    expect(passwordIssues(box({ newPassword: "OldPass1", confirm: "OldPass1" }))).toBe("");
  });
});


describe("attendance 月历渲染模型（日状态色/卡时刻文本）", () => {
  it("attDayTone：正常 success / 迟到早退缺卡旷工 danger / 请假 info / 无日结 neutral", () => {
    expect(attDayTone(1)).toBe("success");
    expect(attDayTone(2)).toBe("danger");
    expect(attDayTone(3)).toBe("danger");
    expect(attDayTone(4)).toBe("danger");
    expect(attDayTone(5)).toBe("danger");
    expect(attDayTone(6)).toBe("info");
    expect(attDayTone(null)).toBe("neutral");
    expect(attDayTone(99)).toBe("neutral");
  });

  const punch = (type: number, at: string) => ({ punchType: type, punchedAt: at });

  it("dayPunchText：首条上班卡 + 末条下班卡 HH:mm；缺一边显—；无卡显无卡", () => {
    expect(
      dayPunchText([punch(1, "2026-10-26 09:02:11"), punch(1, "2026-10-26 09:05:00"), punch(2, "2026-10-26 18:11:00")]),
    ).toBe("09:02 ~ 18:11");
    expect(dayPunchText([punch(2, "2026-10-26 18:00:00")])).toBe("— ~ 18:00");
    expect(dayPunchText([punch(1, "2026-10-26 09:00:00")])).toBe("09:00 ~ —");
    expect(dayPunchText([])).toBe("无卡");
  });

  it("cellSubText：休息日显休，应上班日显时刻", () => {
    expect(cellSubText({ workDate: "2026-10-24", workday: false, punches: [] })).toBe("休");
    expect(cellSubText({ workDate: "2026-10-26", workday: true, punches: [punch(1, "2026-10-26 09:00:00")] })).toBe(
      "09:00 ~ —",
    );
  });
});

describe("attendance 补卡判定与预填（老 app 同口径）", () => {
  const day = (over: Partial<{ workDate: string; workday: boolean; punches: { punchType: number }[] }>) => ({
    workDate: "2026-10-26",
    workday: true,
    punches: [] as { punchType: number }[],
    ...over,
  });

  it("canPatchCard：今天/过去 + 应上班 + 缺任一边才可补；未来日/休息日/两卡齐不可", () => {
    expect(canPatchCard(day({ punches: [{ punchType: 2 }] }), "2026-10-26")).toBe(true);
    expect(canPatchCard(day({ punches: [{ punchType: 1 }] }), "2026-10-26")).toBe(true);
    expect(canPatchCard(day({}), "2026-10-26")).toBe(true);
    expect(canPatchCard(day({ workDate: "2026-10-27" }), "2026-10-26")).toBe(false);
    expect(canPatchCard(day({ workday: false }), "2026-10-26")).toBe(false);
    expect(
      canPatchCard(day({ punches: [{ punchType: 1 }, { punchType: 2 }] }), "2026-10-27"),
    ).toBe(false);
  });

  it("missingPunchType：只缺上班→1、只缺下班→2、两边缺/两卡齐→null", () => {
    expect(missingPunchType(day({ punches: [{ punchType: 2 }] }))).toBe(1);
    expect(missingPunchType(day({ punches: [{ punchType: 1 }] }))).toBe(2);
    expect(missingPunchType(day({}))).toBe(null);
    expect(missingPunchType(day({ punches: [{ punchType: 1 }, { punchType: 2 }] }))).toBe(null);
  });

  it("shiftBoundTimes：单段取起止、多段取首起末止、空串给 null", () => {
    expect(shiftBoundTimes("09:00~18:00")).toEqual({ inTime: "09:00", outTime: "18:00" });
    expect(shiftBoundTimes("09:00~12:00 13:00~18:00")).toEqual({ inTime: "09:00", outTime: "18:00" });
    expect(shiftBoundTimes("")).toEqual({ inTime: null, outTime: null });
    expect(shiftBoundTimes("全天班")).toEqual({ inTime: null, outTime: null });
  });

  it("patchPrefill：班次时刻优先，缺省 09:00/18:00；stageNo 照日格已有卡，缺省 1", () => {
    expect(
      patchPrefill({
        workDate: "2026-10-26",
        shiftSpan: "08:30~17:30",
        punches: [{ punchType: 2, stageNo: 2 }],
      }),
    ).toEqual({ punchType: 1, stageNo: 2, inAt: "2026-10-26 08:30:00", outAt: "2026-10-26 17:30:00" });
    expect(patchPrefill({ workDate: "2026-10-26", shiftSpan: "", punches: [] })).toEqual({
      punchType: null,
      stageNo: 1,
      inAt: "2026-10-26 09:00:00",
      outAt: "2026-10-26 18:00:00",
    });
  });
});

describe("attendance 月份导航与格矩阵", () => {
  it("shiftMonth：跨月跨年进位，非法输入原样返回", () => {
    expect(shiftMonth("2026-01", -1)).toBe("2025-12");
    expect(shiftMonth("2026-12", 1)).toBe("2027-01");
    expect(shiftMonth("2026-10", 1)).toBe("2026-11");
    expect(shiftMonth("abc", 1)).toBe("abc");
  });

  it("monthTitle：YYYY 年 M 月（去前导零）", () => {
    expect(monthTitle("2026-10")).toBe("2026 年 10 月");
    expect(monthTitle("2026-01")).toBe("2026 年 1 月");
  });

  it("monthGrid：周一开头，1 号周四补 3 个前导空格", () => {
    // 2026-10-01 是周四 → 周一开头前导 3 格
    const grid = monthCells([1, 2, 3], 2026, 10);
    expect(grid).toEqual([null, null, null, 1, 2, 3]);
    // 2026-06-01 是周一 → 无前导
    expect(monthCells([1], 2026, 6)).toEqual([1]);
  });
});

describe("appVersionText", () => {
  it("versionName + versionCode 合成展示文本；缺 code 只出 name，缺 name 给—", () => {
    expect(appVersionText("1.0.1", "101")).toBe("1.0.1 (101)");
    expect(appVersionText("1.0.1", 101)).toBe("1.0.1 (101)");
    expect(appVersionText("1.0.1", "")).toBe("1.0.1");
    expect(appVersionText("1.0.1", null)).toBe("1.0.1");
    expect(appVersionText("", "101")).toBe("—");
    expect(appVersionText(null, null)).toBe("—");
  });

  it("manifest.json 版本号格式合法且非空", () => {
    expect(versionName).toMatch(/^\d+\.\d+\.\d+$/);
    expect(Number(versionCode)).toBeGreaterThanOrEqual(101);
    expect(appVersionText(versionName, versionCode)).toBe(`${versionName} (${versionCode})`);
  });
});
