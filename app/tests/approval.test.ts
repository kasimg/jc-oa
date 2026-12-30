// 审批域纯规则测试（审批线刀2 切片1）—— 例子表逐行照抄 docs/任务计划-app审批刀2-2026-11-15.md §3.1
// （#1-#7 表驱动；#8/#9 为 IO/表单行为，降级为 biz 抛错/选项源断言），文案与键集对账 web 实码
// （web/src/data/approval.ts buildApprovalPayload / ApprovalAttachPicker）。
// 切片2 追加：内置型 ext 构建逐型对账（web ApprovalApplyModal.buildExt）+ 自定义控件载荷拼装
// （web approvalComponents.buildCustomCtrlsPayload）+ 渲染清单投影（web customCtrlRenderList）。
import { describe, expect, it } from "vitest";

import {
  ATTACH_MAX,
  applyFormTypeOptions,
  attachRoomPicks,
  attachCtrlMetaOf,
  blankBuiltinExtFields,
  buildApprovalPayload,
  buildAssetIssueExt,
  buildCustomCtrlsPayload,
  buildExtFor,
  ccCandidatesOf,
  customAmountOnFor,
  customCtrlRenderList,
  ctrlInstanceName,
  ctrlTypeId,
  ctrlValueMax,
  ctrlLinesSum,
  detailActionsOf,
  formTypeLabel,
  nearestPunchTypeOf,
  outingDurationHours,
  outingDurationText,
  overtimeDurationHours,
  PUNCH_TYPE_OPTIONS,
  rejectCommentIssue,
  toApprovalAttach,
  undoReasonIssue,
  type ApprovalApplyForm,
  type ApprovalCtrlMeta,
  type ApprovalDetailAction,
  type ApprovalViewRole,
} from "@/biz/approval";

function form(over: Partial<ApprovalApplyForm> = {}): ApprovalApplyForm {
  return {
    formType: 1,
    approverIds: [],
    reason: "事由",
    startDate: "2026-11-15",
    endDate: "",
    ccUserIds: [],
    ext: "",
    amount: null,
    attachments: [],
    ...over,
  };
}

describe("发起预检（计划档 §3.1 #1-#3；文案对账 web buildApprovalPayload）", () => {
  it.each([
    ["#1 内置型 reason 空", 1, { reason: "" }, false, "申请事由为必填"],
    ["#2 内置型 startDate 空", 1, { startDate: "" }, false, "开始日期为必填"],
    ["#3 自定义型（2000+）两者皆空", 2001, { reason: "", startDate: "" }, false, ""],
  ])("%s", (_name, formType, over, endRequired, expected) => {
    const f = form({ formType, ...over });
    if (expected === "") {
      expect(() => buildApprovalPayload(f, formType, endRequired)).not.toThrow();
    } else {
      expect(() => buildApprovalPayload(f, formType, endRequired)).toThrow(expected);
    }
  });

  it("止日必填吃类型行 endRequired：true 且 endDate 空拦，false 放行（服务端 ApprovalTypeEnum 同判据）", () => {
    expect(() => buildApprovalPayload(form({ formType: 9, endDate: "" }), 9, true)).toThrow("该类型需填写结束日期");
    expect(() => buildApprovalPayload(form({ formType: 10, endDate: "" }), 10, false)).not.toThrow();
  });
});

describe("lines 控件金额汇总（计划档 §3.1 #4；ctrlLinesSum 同源）", () => {
  it("行内 amount 子键逐行求和；无金额列/脏值/非数组折空串（不回填 amount）", () => {
    expect(ctrlLinesSum(JSON.stringify([{ amount: "100" }, { amount: "23.5", note: "x" }]))).toBe("123.5");
    expect(ctrlLinesSum(JSON.stringify([{ note: "无金额列" }]))).toBe("");
    expect(ctrlLinesSum(JSON.stringify([{ amount: "abc" }]))).toBe("");
    expect(ctrlLinesSum("not-json")).toBe("");
    expect(ctrlLinesSum(undefined)).toBe("");
    expect(ctrlLinesSum(JSON.stringify([]))).toBe("0");
  });
});

describe("驳回/撤销预拦（计划档 §3.1 #5/#6；IO 行为降级为 biz 抛错断言）", () => {
  it("#5 reject 意见空预拦（后端 APR-1050 双钉第二道）", () => {
    expect(rejectCommentIssue("   ")).toBe("驳回意见为必填");
    expect(rejectCommentIssue("ok")).toBe("");
  });

  it("#6 undo 原因 >50 字拦（≤50 放行）", () => {
    expect(undoReasonIssue("字".repeat(51))).toBe("撤销原因过长（至多 50 字）");
    expect(undoReasonIssue(`字`.repeat(50))).toBe("");
  });
});

describe("附件上限（计划档 §3.1 #7；镜像 web AttachPicker slice(0, room)）", () => {
  const incoming = [{ name: "a" }, { name: "b" }];

  it("已 10 件再选不再接受；有额度按剩余额度截断", () => {
    expect(attachRoomPicks(ATTACH_MAX, incoming)).toEqual([]);
    expect(attachRoomPicks(ATTACH_MAX - 1, incoming)).toHaveLength(1);
    expect(attachRoomPicks(ATTACH_MAX - 2, incoming)).toHaveLength(2);
  });
});

describe("类型选项与词面（审批发起单源化：只认服务端行投影，前端零码表）", () => {
  // 形状照 GET /api/approval/customtype 下发行（launchable/endRequired 服务端折）
  const rows = [
    { formType: 1, name: "录用", launchable: true, endRequired: false },
    { formType: 10, name: "外出", launchable: false, endRequired: false }, // apply_hidden
    { formType: 11, name: "出差申请", launchable: true, endRequired: true }, // 改名即时生效
    { formType: 2001, name: "报销", launchable: true, endRequired: false },
    { formType: 2002, name: "停用型", launchable: false, endRequired: false },
  ];

  it("发起选项 = launchable 行，名 = 行 name，endRequired 随行；停发/停用不进清单", () => {
    expect(applyFormTypeOptions(rows)).toEqual([
      { code: 1, label: "录用", endRequired: false },
      { code: 11, label: "出差申请", endRequired: true },
      { code: 2001, label: "报销", endRequired: false },
    ]);
  });

  it("formTypeLabel 折同一份全量行：停发/隐藏行仍可回显名称，未知码折空串", () => {
    expect(formTypeLabel(11, rows)).toBe("出差申请");
    expect(formTypeLabel(10, rows)).toBe("外出");
    expect(formTypeLabel(2002, rows)).toBe("停用型");
    expect(formTypeLabel(999, rows)).toBe("");
  });

  // 同源守卫：发起下拉与流程列表都只从服务端行折出（码与名逐项相等，无第二份名称表）
  it("同源守卫：发起下拉选项集 == 流程列表选项集（码与名逐项相等）", () => {
    const launchableRows = rows.filter((t) => t.launchable);
    const options = applyFormTypeOptions(rows);
    expect(options.map((o) => o.code)).toEqual(launchableRows.map((r) => r.formType));
    expect(options.map((o) => o.label)).toEqual(launchableRows.map((r) => r.name));
  });

  it("同源守卫：formTypeLabel 与下拉同名（同缓存折出，无第二份名称表）", () => {
    for (const o of applyFormTypeOptions(rows)) expect(formTypeLabel(o.code, rows)).toBe(o.label);
  });
});

describe("apply payload 对账（计划档 §3.2；逐字段 = web buildApprovalPayload）", () => {
  it("请假型全字段：键集与 web 实码一致；approverIds 去空白摈弃空串", () => {
    const f = form({
      formType: 9,
      approverIds: [" 3 ", "", "7"],
      ccUserIds: ["5", ""],
      reason: " 事由 ",
      startDate: "2026-11-01",
      endDate: "2026-11-02",
      leaveType: 1,
      startSlot: 1,
      endSlot: 2,
    });
    const p = buildApprovalPayload(f, 9, true);
    expect(Object.keys(p).sort()).toEqual(
      ["amount", "approverUserIds", "attachments", "ccUserIds", "endSlot", "endDate", "ext", "leaveType", "reason", "startDate", "startSlot"].sort(),
    );
    expect(p.approverUserIds).toEqual(["3", "7"]);
    expect(p.ccUserIds).toEqual(["5"]);
    expect(p.reason).toBe("事由");
    expect(p.leaveType).toBe(1);
    expect(p.startSlot).toBe(1);
    expect(p.endSlot).toBe(2);
  });

  it("请假扩展三列仅请假型透传；空值折 undefined 交后端兼容旧载荷", () => {
    const p = buildApprovalPayload(form({ formType: 1, leaveType: 1, startSlot: 1, endSlot: 2 }), 1, false);
    expect(p.leaveType).toBeUndefined();
    expect(p.startSlot).toBeUndefined();
    expect(p.endSlot).toBeUndefined();
    expect(p.approverUserIds).toBeUndefined();
    expect(p.reason).toBe("事由");
    expect(p.amount).toBeUndefined();
    expect(p.attachments).toBeUndefined();
  });
});

describe("附件七键对账（计划档 §3.2；{id,name,size,type,at,by,path} 不多不少）", () => {
  it("上传回包四键补 id/at/by 成七键（id/at/by 与 web ApprovalAttachPicker 同口径）", () => {
    const a = toApprovalAttach({ name: "a.png", size: 2048, type: "image/png", path: "approval/2026/a.png" });
    expect(Object.keys(a).sort()).toEqual(["at", "by", "id", "name", "path", "size", "type"]);
    expect(a.name).toBe("a.png");
    expect(a.size).toBe(2048);
    expect(a.type).toBe("image/png");
    expect(a.path).toBe("approval/2026/a.png");
    expect(a.id).toMatch(/^mu\w+$/);
    expect(a.at).toMatch(/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/);
    expect(a.by).toBe("");
  });
});

// ──── 切片3：详情动作可见性（web ApprovalDetailDrawer canReview/canUndo 判定镜像） ────

describe("详情动作可见性（detailActionsOf；动作集四个不多不少）", () => {
  it.each<[string, ApprovalViewRole, boolean, ApprovalDetailAction[]]>([
    ["审批人视角 + 审批中：通过/驳回（web canReview && running 两件）", "review", true, ["reject", "approve"]],
    ["发起人视角 + 审批中：催办/撤销（web canUndo && running + 列表行内催办）", "mine", true, ["urge", "undo"]],
    ["审批人视角 + 终局单（通过/驳回/撤销后）：只读", "review", false, []],
    ["发起人视角 + 终局单：只读", "mine", false, []],
    ["只读视角（深链直达详情无来源 tab）：即使审批中也不出动作", "readonly", true, []],
  ])("%s", (_name, role, running, expected) => {
    expect(detailActionsOf(role, running)).toEqual(expected);
  });

  it("动作键全集中不出现 handover/resubmit（共识动作集 = 四个）", () => {
    const roles: ApprovalViewRole[] = ["review", "mine"];
    const all = roles.flatMap((r) => detailActionsOf(r, true));
    expect(all).toEqual(expect.arrayContaining(["approve", "reject", "undo", "urge"]));
    expect(all).toHaveLength(4);
  });
});

// ──── 切片2：内置型 ext 构建逐型对账（web ApprovalApplyModal.buildExt 同键同文案） ────

function fields(over: Partial<ReturnType<typeof blankBuiltinExtFields>> = {}) {
  return { ...blankBuiltinExtFields(), ...over };
}

describe("内置型 ext 构建（buildExtFor；键名与必填文案逐字段对齐 web）", () => {
  it("资产五型：asset/use/dueOn/fault/sentOn/vendor/fee/reason/scrapOn/note 十键；空值键折掉", () => {
    const ext = buildExtFor(
      40,
      fields({ assetCode: " A-001 ", assetUse: "新员工办公" }),
    );
    expect(JSON.parse(ext)).toEqual({ asset: "A-001", use: "新员工办公" });
  });

  it.each([
    [40, "请填写资产编号", fields({})],
    [41, "请填写预计归还日期", fields({ assetCode: "A-1" })],
  ])("资产型 %i 必填闸（app 手填编号词面；键与 web 同）", (formType, msg, f) => {
    expect(() => buildExtFor(formType, f)).toThrow(msg);
  });

  it("资产维修/报废各必填闸（故障/送修/报废原因/报废日期）", () => {
    expect(() => buildExtFor(43, fields({ assetCode: "A-1", assetFault: " " }))).toThrow("请填写故障描述");
    expect(() => buildExtFor(43, fields({ assetCode: "A-1", assetFault: "坏", assetSentOn: "" }))).toThrow("请填写送修日期");
    expect(() => buildExtFor(44, fields({ assetCode: "A-1", assetScrapReason: "" }))).toThrow("请填写报废原因");
    expect(() => buildExtFor(44, fields({ assetCode: "A-1", assetScrapReason: "旧", assetScrapOn: "" }))).toThrow("请填写报废日期");
  });

  it("请假：非事假空对象 {}（web buildLeaveExt 同形）；事假 hours 自动值 + 时刻双键（切片5 §3.1 #13）", () => {
    expect(buildExtFor(9, fields({ leaveType: 0 }))).toBe("{}");
    // 自动算出的正数小时不再受整小时限制（8.5 照收），ext 同时带 startTime/endTime
    expect(JSON.parse(buildExtFor(9, fields({
      leaveType: 1, leaveHours: "8.5", startTime: "09:00", endTime: "17:30",
    })))).toEqual({ hours: 8.5, startTime: "09:00", endTime: "17:30" });
    // 缺失/≤0 兜底拦（正常由表单禁提交先挡；文案与 web buildLeaveExt 逐字同）
    expect(() => buildExtFor(9, fields({ leaveType: 1, leaveHours: "" }))).toThrow(
      "请先选择事假开始/结束时刻：请假时长由时间自动计算，结束须晚于开始",
    );
    expect(() => buildExtFor(9, fields({ leaveType: 1, leaveHours: "0" }))).toThrow(
      "请先选择事假开始/结束时刻：请假时长由时间自动计算，结束须晚于开始",
    );
  });

  it("请假资格字段（婚/丧/产 app 补齐，镜像 web buildLeaveExt）：按假种出键、空值折掉", () => {
    // 婚假 3：登记日 + 再婚
    expect(JSON.parse(buildExtFor(9, fields({
      leaveType: 3, marriageDate: "2026-05-01", reMarried: true,
    })))).toEqual({ marriageDate: "2026-05-01", reMarried: true });
    // 产假 7：子类型 + 多胞胎
    expect(JSON.parse(buildExtFor(9, fields({
      leaveType: 7, maternityKind: 2, babies: 2,
    })))).toEqual({ maternityKind: 2, babies: 2 });
    // 丧假 4：亲属关系 + 去世日期
    expect(JSON.parse(buildExtFor(9, fields({
      leaveType: 4, relativeType: 1, deathDate: "2026-11-01",
    })))).toEqual({ relativeType: 1, deathDate: "2026-11-01" });
    // 空值键折掉（reMarried=false / babies=0 / 未选子类型 → 不带，交后端 APR-1109~1122 原句）
    expect(buildExtFor(9, fields({ leaveType: 3 }))).toBe("{}");
    expect(JSON.parse(buildExtFor(9, fields({ leaveType: 7, maternityKind: 1 })))).toEqual({ maternityKind: 1 });
    // 非资格假种（年假 5）不出资格键
    expect(buildExtFor(9, fields({ leaveType: 5, marriageDate: "2026-05-01" }))).toBe("{}");
  });

  it.each<[string, string, number | null]>([
    ["09:00", "17:30", 8.5],
    ["09:00", "09:00", null],
  ])("事假时长自动直差（%s ~ %s → %s 小时；结束<=开始 = null 前端禁提交）", (st, et, hours) => {
    expect(outingDurationHours("2026-11-20", st, "2026-11-20", et)).toBe(hours);
  });

  it("补卡：punchedAt 必选闸；workDate/stageNo/punchedAt 三键、完整时刻拼装（与 web 同形）", () => {
    expect(() => buildExtFor(13, fields({ workDate: "2026-11-15", punchedAt: "" }))).toThrow(
      "请选择补卡时间",
    );
    expect(JSON.parse(buildExtFor(13, fields({
      workDate: "2026-11-15", punchedAt: "18:05", stageNo: 1,
    })))).toEqual({
      workDate: "2026-11-15",
      stageNo: 1,
      punchedAt: "2026-11-15 18:05:00",
    });
  });

  it.each([
    ["09:02", "上班"],
    ["17:58", "下班"],
    ["13:30", "上班"],
    ["09:00", "上班"],
    ["18:00", "下班"],
  ])("补卡卡类型就近预显示（班次 09:00~18:00, 时刻 %s → %s）", (at, label) => {
    const code = nearestPunchTypeOf(at, "09:00", "18:00");
    expect(PUNCH_TYPE_OPTIONS.find((p) => p.code === code)?.label).toBe(label);
  });

  it("补卡卡类型就近预显示：班次/时刻缺一 = null", () => {
    expect(nearestPunchTypeOf("", "09:00", "18:00")).toBeNull();
    expect(nearestPunchTypeOf("09:02", "", "18:00")).toBeNull();
    expect(nearestPunchTypeOf("09:02", "09:00", "")).toBeNull();
  });

  it("调班：workDate/targetShiftId 双键（断链修复刀）；空值键折掉、全空不带 ext（必填交后端 APR-1150）", () => {
    expect(JSON.parse(buildExtFor(30, fields({
      workDate: "2026-12-04", targetShiftId: "4",
    })))).toEqual({ workDate: "2026-12-04", targetShiftId: "4" });
    expect(JSON.parse(buildExtFor(30, fields({ workDate: "2026-12-04" })))).toEqual({ workDate: "2026-12-04" });
    expect(buildExtFor(30, fields())).toBe("");
  });

  it("出差/公出 place、销假 originFormId：有值出键、空值不带 ext", () => {
    expect(JSON.parse(buildExtFor(11, fields({ place: " 杭州 " })))).toEqual({ place: "杭州" });
    expect(buildExtFor(10, fields())).toBe("");
    expect(JSON.parse(buildExtFor(10, fields({ place: " 杭州 " })))).toEqual({ place: "杭州" });
    expect(JSON.parse(buildExtFor(32, fields({ originFormId: "9x" })))).toEqual({ originFormId: "9x" });
    expect(buildExtFor(1, fields())).toBe("");
  });

  it("外出/出差：地点 + 开始/结束时刻（选填）同拼 ext；时刻键复用加班 startTime/endTime", () => {
    expect(JSON.parse(buildExtFor(10, fields({
      place: " 杭州 ", startTime: "09:00", endTime: "17:30",
    })))).toEqual({ place: "杭州", startTime: "09:00", endTime: "17:30" });
    expect(JSON.parse(buildExtFor(10, fields({ startTime: "09:00" })))).toEqual({ startTime: "09:00" });
    expect(JSON.parse(buildExtFor(10, fields({ endTime: "17:30" })))).toEqual({ endTime: "17:30" });
    // V301: 出差同吃时刻键（填=小时公差窗、空=整天），与公出同口径
    expect(JSON.parse(buildExtFor(11, fields({ place: "杭州", startTime: "09:00" })))).toEqual({ place: "杭州", startTime: "09:00" });
    expect(JSON.parse(buildExtFor(11, fields({ place: "杭州" })))).toEqual({ place: "杭州" });
  });

  it.each([
    ["2026-11-20", "09:00", "2026-11-20", "17:30", 8.5, "8.5 小时"],
    ["2026-11-20", "09:00", "2026-11-21", "12:00", 27, "27.0 小时"],
  ])("公出外出时长（%s %s ~ %s %s）→ %s 小时", (sd, st, ed, et, hours, text) => {
    const value = outingDurationHours(sd, st, ed, et);
    expect(value).toBe(hours);
    expect(outingDurationText(value)).toBe(text);
  });

  it("公出外出时长：缺时刻/同日倒挂 = null → 「—」", () => {
    expect(outingDurationHours("2026-11-20", "", "2026-11-20", "17:30")).toBeNull();
    expect(outingDurationHours("2026-11-20", "09:00", "2026-11-20", "")).toBeNull();
    expect(outingDurationHours("", "09:00", "", "17:30")).toBeNull();
    expect(outingDurationHours("2026-11-20", "17:30", "2026-11-20", "09:00")).toBeNull();
    expect(outingDurationText(null)).toBe("—");
  });

  it("加班：开始/结束时刻（选填）拼 ext；空值不带 ext（与 web 同形）", () => {
    expect(JSON.parse(buildExtFor(12, fields({ startTime: "18:00", endTime: "21:00" })))).toEqual({
      startTime: "18:00", endTime: "21:00",
    });
    expect(JSON.parse(buildExtFor(12, fields({ startTime: "18:00" })))).toEqual({ startTime: "18:00" });
    expect(buildExtFor(12, fields())).toBe("");
  });

  it.each([
    ["18:00", "21:00", 3, "3.0 小时"],
    ["18:00", "20:30", 2.5, "2.5 小时"],
  ])("加班时长（%s ~ %s）→ %s 小时", (st, et, hours, text) => {
    const value = overtimeDurationHours(st, et);
    expect(value).toBe(hours);
    expect(outingDurationText(value)).toBe(text);
  });

  it("加班时长：缺时刻/倒挂/零时长 = null → 「—」（后端 APR-1107 拒倒挂）", () => {
    expect(overtimeDurationHours("", "21:00")).toBeNull();
    expect(overtimeDurationHours("18:00", "")).toBeNull();
    expect(overtimeDurationHours("21:00", "18:00")).toBeNull();
    expect(overtimeDurationHours("18:00", "18:00")).toBeNull();
  });
});

// ──── 切片2：自定义型控件载荷与渲染清单（web approvalComponents/customCtrlRenderList 同口径） ────

describe("动态控件渲染清单投影（customCtrlRenderList；绑 leave 组件头部插假期类型）", () => {
  it("无行 = 空清单；绑 leave 组件且池未挂 leaveType 时头部插入；池内已挂不重复", () => {
    expect(customCtrlRenderList(undefined)).toEqual([]);
    expect(customCtrlRenderList({ controls: ["amount", "text"], component: "leave" })).toEqual([
      "leaveType",
      "amount",
      "text",
    ]);
    expect(customCtrlRenderList({ controls: ["leaveType", "text"], component: "leave" })).toEqual(["leaveType", "text"]);
    expect(customCtrlRenderList({ controls: ["text"], component: null })).toEqual(["text"]);
  });
});

describe("控件实例投影（ctrlTypeId/ctrlInstanceName/ctrlValueMax；镜像 web 多实例刀）", () => {
  it("实例 id 按 # 前段判型；序号 ≥2 尾号区分；长度上限分型", () => {
    expect(ctrlTypeId("text#2")).toBe("text");
    expect(ctrlInstanceName("text")).toBe("单行输入");
    expect(ctrlInstanceName("text#2")).toBe("单行输入2");
    expect(ctrlValueMax("textarea#1")).toBe(2000);
    expect(ctrlValueMax("number")).toBe(20);
    expect(ctrlValueMax("project")).toBe(300);
    expect(ctrlValueMax("text")).toBe(200);
  });
});

describe("金额控件开关与附件控件设置（customAmountOnFor/attachCtrlMetaOf）", () => {
  it("缺行/缺 controls = 存量口径有金额；无 amount 控件 = 关；内置型恒关", () => {
    expect(customAmountOnFor(2001, undefined)).toBe(true);
    expect(customAmountOnFor(2001, { controls: ["text"] })).toBe(false);
    expect(customAmountOnFor(2001, { controls: ["text", "amount"] })).toBe(true);
    expect(customAmountOnFor(9, { controls: ["amount"] })).toBe(false);
  });

  it("attach 控件设置：无 = undefined；有 = 该实例 meta（标签/必传/上限按配置）", () => {
    const meta: Record<string, ApprovalCtrlMeta> = {
      attach: { name: "发票", required: true, hint: "", content: "", maxFiles: 5 },
    };
    expect(attachCtrlMetaOf(["text"], meta)).toBeUndefined();
    expect(attachCtrlMetaOf(["text", "attach"], meta)?.maxFiles).toBe(5);
  });
});

describe("自定义控件载荷拼装（buildCustomCtrlsPayload；文案与 web buildCustomCtrlsPayload 逐字同源）", () => {
  const metaOf = (m: Partial<ApprovalCtrlMeta>): ApprovalCtrlMeta => ({
    name: "",
    required: false,
    hint: "",
    content: "",
    ...m,
  });

  it("值控件收 {k,v}；空值跳过；全空 = 空串不带 ext", () => {
    const meta = { note: metaOf({ content: "说明" }), text: metaOf({ name: "事项" }) };
    expect(buildCustomCtrlsPayload(["note", "text"], meta, { text: " x " })).toBe('{"ctrls":[{"k":"text","v":"x"}]}');
    expect(buildCustomCtrlsPayload(["text"], meta, {})).toBe("");
  });

  it("必填/长度/数字/日期前置闸（后端 APR-1099 同口径文案）", () => {
    const meta = {
      req: metaOf({ name: "报销事由", required: true }),
      number: metaOf({ name: "份数" }),
      date: metaOf({ name: "发生时间" }),
    };
    expect(() => buildCustomCtrlsPayload(["req"], meta, {})).toThrow("请填写「报销事由」");
    expect(() =>
      buildCustomCtrlsPayload(["req"], meta, { req: "x".repeat(201) }),
    ).toThrow("「报销事由」过长（至多 200 字）");
    expect(() => buildCustomCtrlsPayload(["number"], meta, { number: "abc" })).toThrow("「份数」须填写数字");
    expect(() => buildCustomCtrlsPayload(["date"], meta, { date: "2026/11/15" })).toThrow(
      "「发生时间」须为合法日期（yyyy-MM-dd）",
    );
  });

  it("lines 拆 ext.lines 顶层键：至少一行 + 行内必填；attach 格必填判据 = 数组非空", () => {
    const meta = {
      lines: metaOf({
        name: "明细",
        children: [
          { t: "amount", name: "金额", required: true },
          { t: "attach", name: "票据", required: true },
        ],
      }),
    };
    expect(() => buildCustomCtrlsPayload(["lines"], meta, {})).toThrow("「明细」须至少填写一行明细");
    expect(() =>
      buildCustomCtrlsPayload(["lines"], meta, { lines: JSON.stringify([{ amount: "1" }]) }),
    ).toThrow("「明细」第 1 行的「票据」未填写");
    const ext = buildCustomCtrlsPayload(
      ["lines"],
      meta,
      { lines: JSON.stringify([{ amount: "1", attach: [{ name: "a.png" }] }]) },
    );
    expect(JSON.parse(ext)).toEqual({
      lines: [{ k: "lines", rows: [{ amount: "1", attach: [{ name: "a.png" }] }] }],
    });
  });
});

// ──── 切片4（计划档 §3.1 D1–D4）：领用 lines / 金额必填 / 拄送候选收窄 ────

describe("领用型 40 模板 lines 与数量预检（D1/D2；镜像 web buildExt 领用分支）", () => {
  const metaOf = (m: Partial<ApprovalCtrlMeta>): ApprovalCtrlMeta => ({
    name: "",
    required: false,
    hint: "",
    content: "",
    ...m,
  });
  const meta: Record<string, ApprovalCtrlMeta> = {
    lines: metaOf({
      name: "领用明细",
      children: [
        { t: "asset", name: "资产", required: true },
        { t: "number", name: "数量", required: true },
      ],
    }),
  };

  it("D1 填资产 A-1、数量 1 → ext.lines 行含 asset/number，无旧 asset/use 单键", () => {
    const ext = buildAssetIssueExt(["lines"], meta, {
      lines: JSON.stringify([{ asset: "A-1", number: "1" }]),
    });
    const raw = JSON.parse(ext) as Record<string, unknown>;
    expect(raw).toEqual({ lines: [{ k: "lines", rows: [{ asset: "A-1", number: "1" }] }] });
    expect(raw.asset).toBeUndefined();
    expect(raw.use).toBeUndefined();
  });

  it("D2 无行/数量 0 或小于 1 被拒（不得静默通过）", () => {
    expect(() => buildAssetIssueExt(["lines"], meta, {})).toThrow("「领用明细」须至少填写一行明细");
    expect(() =>
      buildAssetIssueExt(["lines"], meta, { lines: JSON.stringify([{ asset: "A-1", number: "0" }]) }),
    ).toThrow("领用明细第 1 行的数量须不小于 1");
    expect(() =>
      buildAssetIssueExt(["lines"], meta, { lines: JSON.stringify([{ asset: "A-1", number: "0.5" }]) }),
    ).toThrow("领用明细第 1 行的数量须不小于 1");
    expect(() =>
      buildAssetIssueExt(["lines"], meta, { lines: JSON.stringify([{ asset: "A-1", number: "1" }, { asset: "A-2", number: "-1" }]) }),
    ).toThrow("领用明细第 2 行的数量须不小于 1");
  });
});

describe("金额控件必填闸（D3；与网页 buildCustomCtrlsPayload 同句）", () => {
  const meta: Record<string, ApprovalCtrlMeta> = {
    amount: { name: "费用金额", required: true, hint: "单位元", content: "" },
    text: { name: "报销事由", required: false, hint: "", content: "" },
  };

  it("required 且未填 → 拒「请填写「<控件名>」」；填了/非必填放行且金额不入 ctrls", () => {
    expect(() => buildCustomCtrlsPayload(["amount", "text"], meta, { text: "出差" })).toThrow(
      "请填写「费用金额」",
    );
    expect(() => buildCustomCtrlsPayload(["amount", "text"], meta, { amount: "  ", text: "出差" })).toThrow(
      "请填写「费用金额」",
    );
    expect(buildCustomCtrlsPayload(["amount", "text"], meta, { amount: "120", text: "出差" })).toBe(
      '{"ctrls":[{"k":"text","v":"出差"}]}',
    );
    const optional = { amount: { ...meta.amount, required: false } };
    expect(buildCustomCtrlsPayload(["amount"], optional, {})).toBe("");
  });
});

describe("拄送候选按 ccUserIds 允许集收窄（D4；null = 不限）", () => {
  const candidates = [
    { id: "1", name: "甲" },
    { id: "2", name: "乙" },
    { id: "3", name: "丙" },
  ];

  it("非空允许集 → 仅剩集合内候选；null → 不限（全集）", () => {
    expect(ccCandidatesOf(candidates, ["2"]).map((c) => c.id)).toEqual(["2"]);
    expect(ccCandidatesOf(candidates, null).map((c) => c.id)).toEqual(["1", "2", "3"]);
    expect(ccCandidatesOf(candidates, []).map((c) => c.id)).toEqual([]);
  });
});
