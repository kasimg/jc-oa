// 审批域纯规则（审批线刀2 切片1）—— 校验/预拦/附件七键/lines 汇总单源，逐点镜像 web：
//   buildApprovalPayload（web/src/data/approval.ts 同名函数，文案逐字同源）、
//   reject/undo 前置预拦（web rejectApproval/undoApproval 调用点前置同句）、
//   附件上限与七键构造（web ApprovalAttachPicker 的 maxFiles/slice(0, room)/回包补键）、
//   ctrlLinesSum（web approvalComponents.linesAmountOf 同判据）。
// biz 不 import data —— 表单/附件类型在此单源，data/approval.ts 与页面引这里；审批类型码/名称
// 不在此存表（发起单源化：一律吃服务端 customtype 行投影，见 applyFormTypeOptions/formTypeLabel）。

import { parseDateText } from "./format";

/** 发起类型选项（码/名/止日必填全部出自服务端 customtype 行 —— 内置码表与名称镜像退役；
 *  发起清单 ≡ 流程列表同名，改名即时生效） */
export interface ApprovalFormTypeOption {
  code: number;
  label: string;
  endRequired: boolean;
}

/** 服务端类型行的 app 消费面（launchable = 发起清单判据，endRequired 由服务端 ApprovalTypeEnum 投影） */
interface ApprovalTypeRow {
  formType: number;
  name: string;
  launchable: boolean;
  endRequired: boolean;
}

/** 请假类型码（仅该型透传 leaveType/startSlot/endSlot 三列；镜像 web LEAVE_FORM_TYPE） */
export const LEAVE_FORM_TYPE = 9;

/** 加班类型码（该型 ext.startTime/endTime HH:mm 时段随视图带出；镜像 web OVERTIME_FORM_TYPE） */
export const OVERTIME_FORM_TYPE = 12;

/** 自定义审批类型码基线（2000+，表 hros_approval_custom_type 发号；镜像 web approvalCustom） */
export const CUSTOM_TYPE_BASE = 2000;

/** 是否自定义审批类型（2000+；通用表单事由/开始日可空，金额选填） */
export function isCustomFormType(formType: number | null | undefined): boolean {
  return formType !== null && formType !== undefined && formType >= CUSTOM_TYPE_BASE;
}

/** 审批链级数上限 / 抄送人上限 / 附件个数上限（后端代码默认同值；app 无 /api/config 下发，钉常量） */
export const CHAIN_MAX = 10;
export const CC_MAX = 20;
export const ATTACH_MAX = 10;

/** 审批附件元数据七键（镜像 web ApprovalAttachFile；上传回包四键 + id/at/by 补全成七键） */
export interface ApprovalAttachFile {
  id: string;
  name: string;
  size: number;
  type: string;
  at: string;
  by: string;
  path: string;
}

/** 发起审批表单（镜像 web ApprovalApplyForm，逐字段一致：formType/approverIds/reason/startDate/
 *  endDate/leaveType?/startSlot?/endSlot?/ccUserIds/ext/amount?/attachments? —— 不多不少） */
export interface ApprovalApplyForm {
  formType: number | null;
  approverIds: string[];
  reason: string;
  startDate: string;
  endDate: string;
  leaveType?: number | null;
  startSlot?: number | null;
  endSlot?: number | null;
  ccUserIds: string[];
  ext: string;
  amount?: number | null;
  attachments?: ApprovalAttachFile[];
}

/** 留痕时间戳 'YYYY-MM-DD HH:mm:ss'（web utils/format.nowStr 同式，附件 at 键单源） */
function nowStr(d = new Date()): string {
  const p = (n: number): string => String(n).padStart(2, "0");
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
}

/** 上传回包四键 {name,size,type,path} → 七键附件元素（id/at/by 补全；id 随机段与 web 同款前缀） */
export function toApprovalAttach(meta: { name: string; size: number; type: string; path: string }): ApprovalAttachFile {
  return {
    id: `mu${Math.random().toString(36).slice(2, 10)}`,
    name: meta.name,
    size: meta.size,
    type: meta.type,
    at: nowStr(),
    by: "",
    path: meta.path,
  };
}

/** 已满上限后再选的件不再接受（镜像 web ApprovalAttachPicker：slice(0, max(剩余额度, 0))） */
export function attachRoomPicks<T>(currentCount: number, incoming: readonly T[], max = ATTACH_MAX): T[] {
  return incoming.slice(0, Math.max(max - currentCount, 0));
}

/**
 * 发起审批的预检 + 请求体拼装（镜像 web buildApprovalPayload，逐句同文案）：
 * 链长/止日必填二分 + 抄送/附件上限；事由/开始日必填只对内置型 —— 自定义型（2000+）两者可空。
 * endRequired 由调用方从服务端类型行取（biz 不持有类型码表）。
 */
export function buildApprovalPayload(
  form: ApprovalApplyForm,
  formType: number | null,
  endRequired: boolean,
): Record<string, unknown> {
  const ids = form.approverIds.map((s) => s.trim()).filter(Boolean);
  if (ids.length > CHAIN_MAX) throw new Error(`审批链至多 ${CHAIN_MAX} 级`);
  const custom = isCustomFormType(formType);
  if (!custom && !form.reason.trim()) throw new Error("申请事由为必填");
  if (!custom && !form.startDate) throw new Error("开始日期为必填");
  if (endRequired && !form.endDate) throw new Error("该类型需填写结束日期");
  const ccIds = form.ccUserIds.map((s) => s.trim()).filter(Boolean);
  if (ccIds.length > CC_MAX) throw new Error(`抄送人至多 ${CC_MAX} 人`);
  const attachments = form.attachments ?? [];
  if (attachments.length > ATTACH_MAX) throw new Error(`附件至多 ${ATTACH_MAX} 个`);
  return {
    approverUserIds: ids.length ? ids : undefined,
    reason: form.reason.trim() || undefined,
    startDate: form.startDate || undefined,
    endDate: form.endDate || undefined,
    // 请假扩展三列仅请假型透传（0/null 折 undefined 交后端按全天/未归因兼容旧载荷）
    leaveType: formType === LEAVE_FORM_TYPE ? form.leaveType || undefined : undefined,
    startSlot: formType === LEAVE_FORM_TYPE ? form.startSlot || undefined : undefined,
    endSlot: formType === LEAVE_FORM_TYPE ? form.endSlot || undefined : undefined,
    ccUserIds: ccIds.length ? ccIds : undefined,
    ext: form.ext.trim() || undefined,
    amount: form.amount || undefined,
    attachments: attachments.length ? attachments : undefined,
  };
}

/** 驳回意见必填预拦（镜像 web rejectApproval 调用点前置；后端 APR-1050 双钉第二道） */
export function rejectCommentIssue(comment: string): string {
  return comment.trim() === "" ? "驳回意见为必填" : "";
}

/** 撤销原因长度预拦（镜像 web undoApproval：≤50 字） */
export function undoReasonIssue(reason: string): string {
  return reason.trim().length > 50 ? "撤销原因过长（至多 50 字）" : "";
}

/**
 * lines 控件值（rows JSON 串）金额合计 —— 控件金额自动汇总进 form.amount（ctrlLinesSum 同源）。
 * 判据镜像 web linesAmountOf：行内 amount 子键逐行求和，任一行无金额列/脏值折空串（不回填）。
 */
export function ctrlLinesSum(json: string | undefined): string {
  if (!json) return "";
  let raw: unknown;
  try {
    raw = JSON.parse(json);
  } catch {
    return "";
  }
  if (!Array.isArray(raw)) return "";
  const rows = raw.filter((r): r is Record<string, unknown> => !!r && typeof r === "object" && !Array.isArray(r));
  let total = 0;
  for (const row of rows) {
    const v = row.amount;
    const n = typeof v === "string" ? Number(v.trim()) : NaN;
    if (!Number.isFinite(n)) return "";
    total += n;
  }
  return String(total);
}

/** 发起类型选项（码/名/止日必填全部出自服务端 customtype 行 —— 内置码表与名称镜像退役；
 *  发起清单 ≡ 流程列表同名，改名即时生效） */
export function applyFormTypeOptions(rows: readonly ApprovalTypeRow[]): ApprovalFormTypeOption[] {
  return rows
    .filter((t) => t.launchable)
    .map((t) => ({ code: t.formType, label: t.name, endRequired: t.endRequired }));
}

/** 类型名（发起下拉/回显用；与 options 同一份缓存全量折出 —— 含停发/停用行，历史单回显不缺名；
 *  未知码折空串 —— 列表/详情词面一律吃服务端下发） */
export function formTypeLabel(code: number, rows: readonly Pick<ApprovalTypeRow, "formType" | "name">[]): string {
  return rows.find((t) => t.formType === code)?.name ?? "";
}

// ──── 发起表单分型常量与 ext 构建（切片2；值域与文案逐点镜像 web data/approval.ts 同名常量） ────

/** 公出 / 出差 / 补卡 / 调班 / 销假类型码（分型判定用；加班 ext 时段服务端按排班落值无表单字段） */
export const OUTING_FORM_TYPE = 10;
export const TRIP_FORM_TYPE = 11;
export const PATCH_CARD_FORM_TYPE = 13;
/** 调班类型码（断链修复刀：ext.workDate/targetShiftId 回写消费键，必填闸 APR-1150） */
export const SHIFT_SWAP_FORM_TYPE = 30;
export const CANCEL_LEAVE_FORM_TYPE = 32;

/** 资产五型码（40 领用 / 41 租借 / 42 归还 / 43 维修 / 44 报废；ext 载荷键照后端 AssetConstants.FIELD_*） */
export const ASSET_ISSUE_FORM_TYPE = 40;
export const ASSET_LOAN_FORM_TYPE = 41;
export const ASSET_RETURN_FORM_TYPE = 42;
export const ASSET_REPAIR_FORM_TYPE = 43;
export const ASSET_SCRAP_FORM_TYPE = 44;
const ASSET_FORM_TYPES = [40, 41, 42, 43, 44];

/** 半日档选项（ApprovalLeaveSlotEnum 1上午/2下午；空 = 全天） */
export const SLOT_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: "上午" },
  { code: 2, label: "下午" },
];

/** 补卡卡类型（AttendancePunchTypeEnum 同码：1 上班 / 2 下班） */
export const PUNCH_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: "上班" },
  { code: 2, label: "下班" },
];

/** 事假假种码（该假种隐藏半天档强制小时制；镜像 web LEAVE_CODES.personal） */
export const LEAVE_CODE_PERSONAL = 1;
/** 资格字段假种码（镜像 web LEAVE_CODES：婚假登记日+再婚 / 丧假亲属+去世日 / 产假子类型+多胞胎） */
export const LEAVE_CODE_MARRIAGE = 3;
export const LEAVE_CODE_BEREAVEMENT = 4;
export const LEAVE_CODE_MATERNITY = 7;

/** 产假子类型选项（ext.maternityKind；天数由后端按子类型+多胞胎自动核算；镜像 web MATERNITY_KIND_OPTIONS） */
export const MATERNITY_KIND_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: "正常产（128 天）" },
  { code: 2, label: "难产（128+15 天）" },
  { code: 3, label: "流产·未满4月（15 天）" },
  { code: 4, label: "流产·满4月（42 天）" },
  { code: 5, label: "流产·满7月（72 天）" },
];

/** 丧假亲属关系选项（ext.relativeType；政策仅限直系四类；镜像 web RELATIVE_TYPE_OPTIONS） */
export const RELATIVE_TYPE_OPTIONS: readonly { code: number; label: string }[] = [
  { code: 1, label: "父母" },
  { code: 2, label: "配偶" },
  { code: 3, label: "子女" },
  { code: 4, label: "配偶父母" },
];

/** 假种下拉兜底（app 无 /attendance/leave-types 端点；与后端 leave-types 种子同词 —— web LEAVE_TYPE_FALLBACKS 同表） */
export const LEAVE_TYPE_FALLBACKS: readonly { code: number; label: string }[] = [
  { code: 1, label: "事假" },
  { code: 2, label: "病假" },
  { code: 3, label: "婚假" },
  { code: 4, label: "丧假" },
  { code: 5, label: "年假" },
  { code: 6, label: "调休假" },
  { code: 7, label: "产假" },
  { code: 8, label: "陪产假" },
  { code: 9, label: "路途假" },
  { code: 10, label: "探亲假" },
  { code: 11, label: "看护假" },
  { code: 12, label: "非出勤假" },
  { code: 13, label: "产检假" },
  { code: 14, label: "哺乳假" },
];

/** 内置型分型表单字段（补卡日期即单据起始日随视图带出；ext 拼装单源吃本形状） */
export interface BuiltinExtFields {
  leaveType: number | null;
  startSlot: number | null;
  endSlot: number | null;
  leaveHours: string;
  // 请假资格字段（婚假登记日+再婚 / 产假子类型+多胞胎 / 丧假亲属+去世日；镜像 web ApprovalLeaveQualFields）
  marriageDate: string;
  reMarried: boolean;
  maternityKind: number;
  babies: number;
  relativeType: number;
  deathDate: string;
  place: string;
  startTime: string;
  endTime: string;
  originFormId: string;
  workDate: string;
  targetShiftId: string;
  punchedAt: string;
  stageNo: number | null;
  assetCode: string;
  assetUse: string;
  assetDueOn: string;
  assetFault: string;
  assetSentOn: string;
  assetVendor: string;
  assetFee: string;
  assetScrapReason: string;
  assetScrapOn: string;
  assetReturnNote: string;
}

/** 空白分型字段（切型复位用） */
export function blankBuiltinExtFields(): BuiltinExtFields {
  return {
    leaveType: 0,
    startSlot: 0,
    endSlot: 0,
    leaveHours: "",
    marriageDate: "",
    reMarried: false,
    maternityKind: 0,
    babies: 0,
    relativeType: 0,
    deathDate: "",
    place: "",
    startTime: "",
    endTime: "",
    originFormId: "",
    workDate: "",
    targetShiftId: "",
    punchedAt: "",
    stageNo: 0,
    assetCode: "",
    assetUse: "",
    assetDueOn: "",
    assetFault: "",
    assetSentOn: "",
    assetVendor: "",
    assetFee: "",
    assetScrapReason: "",
    assetScrapOn: "",
    assetReturnNote: "",
  };
}

/**
 * 内置型按型拼 ext JSON 原文（逐型镜像 web ApprovalApplyModal.buildExt；空对象折空串 = 请求不带；
 * 必填缺失前置闸与 web 同句，其余值域交后端 APR-1082 原句上屏）。
 * app 偏离 web 一处：离职型无员工候选端点走公共字段（ext 空，审批通过回写按缺 employeeId 留痕跳过）。
 * 请假资格字段（婚/丧/产）已补齐镜像 web；事假时长由前端自动算
 * （起日+时刻 → 止日+时刻完整直差写 hours，镜像 web 切片5；整小时限制退役，缺失/≤0 兜底拦）。
 */
export function buildExtFor(formType: number, f: BuiltinExtFields): string {
  if (ASSET_FORM_TYPES.includes(formType)) {
    if (!f.assetCode.trim()) throw new Error("请填写资产编号");
    if (formType === ASSET_LOAN_FORM_TYPE && !f.assetDueOn) throw new Error("请填写预计归还日期");
    if (formType === ASSET_REPAIR_FORM_TYPE) {
      if (!f.assetFault.trim()) throw new Error("请填写故障描述");
      if (!f.assetSentOn) throw new Error("请填写送修日期");
    }
    if (formType === ASSET_SCRAP_FORM_TYPE) {
      if (!f.assetScrapReason.trim()) throw new Error("请填写报废原因");
      if (!f.assetScrapOn) throw new Error("请填写报废日期");
    }
    return JSON.stringify({
      asset: f.assetCode.trim(),
      use: f.assetUse.trim() || undefined,
      dueOn: f.assetDueOn || undefined,
      fault: f.assetFault.trim() || undefined,
      sentOn: f.assetSentOn || undefined,
      vendor: f.assetVendor.trim() || undefined,
      fee: f.assetFee.trim() || undefined,
      reason: f.assetScrapReason.trim() || undefined,
      scrapOn: f.assetScrapOn || undefined,
      note: f.assetReturnNote.trim() || undefined,
    });
  }
  if (formType === LEAVE_FORM_TYPE) {
    const payload: Record<string, unknown> = {};
    if (f.leaveType === LEAVE_CODE_PERSONAL) {
      // 事假按小时申请（切片5）：时长由表单按两端时刻完整直差自动写回 leaveHours，此处只做兜底闸
      const hours = Number(f.leaveHours);
      if (!f.leaveHours.trim() || !Number.isFinite(hours) || hours <= 0) {
        throw new Error("请先选择事假开始/结束时刻：请假时长由时间自动计算，结束须晚于开始");
      }
      payload.hours = hours;
      payload.startTime = f.startTime || undefined;
      payload.endTime = f.endTime || undefined;
    }
    // 资格字段按假种拼（镜像 web buildLeaveExt；键照后端 ApprovalLeaveRuleTexts，必填缺失不预检交后端 APR-1109~1122 原句）
    if (f.leaveType === LEAVE_CODE_MARRIAGE) {
      payload.marriageDate = f.marriageDate || undefined;
      payload.reMarried = f.reMarried || undefined;
    }
    if (f.leaveType === LEAVE_CODE_MATERNITY) {
      payload.maternityKind = f.maternityKind || undefined;
      payload.babies = f.babies || undefined;
    }
    if (f.leaveType === LEAVE_CODE_BEREAVEMENT) {
      payload.relativeType = f.relativeType || undefined;
      payload.deathDate = f.deathDate || undefined;
    }
    return JSON.stringify(payload);
  }
  if (formType === PATCH_CARD_FORM_TYPE) {
    // 卡类型由后端就近推导（前端只预显示），载荷同 web：workDate/stageNo/punchedAt 完整时刻
    if (!f.punchedAt) throw new Error("请选择补卡时间");
    return JSON.stringify({
      workDate: f.workDate || undefined,
      stageNo: f.stageNo || undefined,
      punchedAt: f.workDate && f.punchedAt ? `${f.workDate} ${f.punchedAt}:00` : undefined,
    });
  }
  if (formType === OUTING_FORM_TYPE || formType === TRIP_FORM_TYPE) {
    // 公出/出差 (V301)：地点 + 开始/结束时刻（选填，填=小时公差窗、空=整天；ext 键复用加班 startTime/endTime；服务端 APR-1137 成对闸）
    return f.place.trim() || f.startTime || f.endTime
      ? JSON.stringify({
          place: f.place.trim() || undefined,
          startTime: f.startTime || undefined,
          endTime: f.endTime || undefined,
        })
      : "";
  }
  if (formType === OVERTIME_FORM_TYPE) {
    // 加班：开始/结束时刻（选填，加班恒单日；成对性/倒挂交后端既有 APR-1107 原句上屏）
    return f.startTime || f.endTime
      ? JSON.stringify({ startTime: f.startTime || undefined, endTime: f.endTime || undefined })
      : "";
  }
  if (formType === SHIFT_SWAP_FORM_TYPE) {
    // 调班（断链修复刀）：workDate/targetShiftId 回写消费键；必填缺失不预检交后端 APR-1150（照 web shiftSwapExtJson 同口径）
    return f.workDate || f.targetShiftId
      ? JSON.stringify({ workDate: f.workDate || undefined, targetShiftId: f.targetShiftId || undefined })
      : "";
  }
  if (formType === CANCEL_LEAVE_FORM_TYPE && f.originFormId.trim()) {
    return JSON.stringify({ originFormId: f.originFormId.trim() });
  }
  return "";
}

/** HH:mm → 当日分钟（非法折 null；与服务端 LocalTime 值域同口径） */
function minutesOf(text: string): number | null {
  const m = /^(\d{2}):(\d{2})$/.exec(text);
  if (!m) return null;
  const h = Number(m[1]);
  const min = Number(m[2]);
  if (h > 23 || min > 59) return null;
  return h * 60 + min;
}

/**
 * 补卡卡类型就近预显示（逐字镜像 web ApprovalPatchCardFields.nearestPunchType /
 * 服务端 ApprovalPatchCardRuleValidator.nearestPunchType）：|at−上班| vs |at−下班|，
 * 近上班 = 1 上班卡，否则 2 下班卡，等距归上班卡（<=）；班次/时刻缺一 = null。
 * 班次跨夜被写侧闸拒（ATT-1004），两锚同日直接比。
 */
export function nearestPunchTypeOf(at: string, workStart: string, workEnd: string): number | null {
  const a = minutesOf(at);
  const s = minutesOf(workStart);
  const e = minutesOf(workEnd);
  if (a === null || s === null || e === null) return null;
  return Math.abs(a - s) <= Math.abs(a - e) ? 1 : 2;
}

/**
 * 公出外出时长（小时，1 位小数；镜像 web data/approval.outingDurationHours）：两端时刻完整直差，
 * 跨天按完整直差（11-20 09:00 ~ 11-21 12:00 = 27.0）；时刻缺失/非法/同日倒挂一律 null（展示「—」）。
 * 纯展示折算 —— 服务端只做成对合法闸，时长不落库、不影响任何回写。
 */
export function outingDurationHours(
  startDate: string,
  startTime: string,
  endDate: string,
  endTime: string,
): number | null {
  const s = minutesOf(startTime);
  const e = minutesOf(endTime);
  if (s === null || e === null || startDate === "" || endDate === "") return null;
  const start = parseDateText(startDate);
  const end = parseDateText(endDate);
  if (start === null || end === null) return null;
  const total = Math.round((end - start) / 60000) + e - s;
  return total > 0 ? Math.round(total / 6) / 10 : null;
}

/** 外出时长文案（「X.X 小时」/ 两端时刻不齐「—」；镜像 web outingDurationText） */
export function outingDurationText(hours: number | null): string {
  return hours === null ? "—" : `${hours.toFixed(1)} 小时`;
}

/**
 * 加班时长（小时，1 位小数；镜像 web data/approval.overtimeDurationHours）：同日开始/结束时刻
 * 直差（加班恒单日 —— 跨天由后端 OVERTIME_SINGLE_DAY 拒）；时刻缺失/非法/倒挂一律 null（展示「—」）。
 * 表内为预估试算 —— 批准后实发补偿时长仍按打卡口径（AttendanceOvertimeHandler 不动）。
 */
export function overtimeDurationHours(startTime: string, endTime: string): number | null {
  const s = minutesOf(startTime);
  const e = minutesOf(endTime);
  if (s === null || e === null) return null;
  const diff = e - s;
  return diff > 0 ? Math.round(diff / 6) / 10 : null;
}

// ──── 自定义型通用控件词表与载荷拼装（切片2；镜像 web approvalComponents 的 app 用到面子集） ────

/** 通用控件类型键（web approvalComponents CUSTOM_CONTROL_* 同值） */
export const CUSTOM_CONTROL_AMOUNT = "amount";
export const CUSTOM_CONTROL_TEXT = "text";
export const CUSTOM_CONTROL_TEXTAREA = "textarea";
export const CUSTOM_CONTROL_NUMBER = "number";
export const CUSTOM_CONTROL_DATE = "date";
export const CUSTOM_CONTROL_NOTE = "note";
export const CUSTOM_CONTROL_MEMBER = "member";
export const CUSTOM_CONTROL_DEPT = "dept";
export const CUSTOM_CONTROL_LEAVE_TYPE = "leaveType";
export const CUSTOM_CONTROL_DICT_PICK = "dictPick";
export const CUSTOM_CONTROL_ATTACH = "attach";
export const CUSTOM_CONTROL_LINES = "lines";
export const CUSTOM_CONTROL_PROJECT = "project";
export const CUSTOM_CONTROL_CO_ACCOUNT = "coAccount";

/** 内置型控件库禁用三件 (镜像 web BUILTIN_CTRL_BLOCKED): 金额/假期类型与内置顶层列双轨, 明细是领用域件;
 *  附件 2026-11-16 移出禁用 (内置型模板可自行配, 控件件内跳过, 附件区承载)。 */
export const BUILTIN_CTRL_BLOCKED: readonly string[] = [
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_LEAVE_TYPE, CUSTOM_CONTROL_LINES,
];

/** 明细子控件配置（镜像 web ApprovalCtrlChild） */
export interface ApprovalCtrlChild {
  t: string;
  name: string;
  required: boolean;
  dictType?: string;
  maxFiles?: number;
}

/** 控件设置（镜像 web ApprovalCtrlMeta；缺省键折默认值在服务端归一） */
export interface ApprovalCtrlMeta {
  name: string;
  required: boolean;
  hint: string;
  content: string;
  dictType?: string;
  maxFiles?: number;
  children?: ApprovalCtrlChild[];
}

/** 控件池词表（key → 渲染形态 + 默认名；镜像 web APPROVAL_CTRL_POOL 十四件） */
const CTRL_POOL: readonly { key: string; type: string; defaultName: string }[] = [
  { key: CUSTOM_CONTROL_AMOUNT, type: "amount", defaultName: "金额" },
  { key: CUSTOM_CONTROL_TEXT, type: "text", defaultName: "单行输入" },
  { key: CUSTOM_CONTROL_TEXTAREA, type: "textarea", defaultName: "多行输入" },
  { key: CUSTOM_CONTROL_NUMBER, type: "number", defaultName: "数字" },
  { key: CUSTOM_CONTROL_DATE, type: "date", defaultName: "日期" },
  { key: CUSTOM_CONTROL_NOTE, type: "note", defaultName: "说明文字" },
  { key: CUSTOM_CONTROL_MEMBER, type: "member", defaultName: "成员" },
  { key: CUSTOM_CONTROL_DEPT, type: "dept", defaultName: "部门" },
  { key: CUSTOM_CONTROL_LEAVE_TYPE, type: "leaveType", defaultName: "假期类型" },
  { key: CUSTOM_CONTROL_DICT_PICK, type: "dictPick", defaultName: "字典单选" },
  { key: CUSTOM_CONTROL_ATTACH, type: "attach", defaultName: "附件" },
  { key: CUSTOM_CONTROL_LINES, type: "lines", defaultName: "明细" },
  { key: CUSTOM_CONTROL_PROJECT, type: "project", defaultName: "项目" },
  { key: CUSTOM_CONTROL_CO_ACCOUNT, type: "coAccount", defaultName: "公司账户" },
];

/** 实例 id → 类型键（# 前段；镜像 web ctrlTypeId） */
export function ctrlTypeId(id: string): string {
  const i = id.indexOf("#");
  return i < 0 ? id : id.slice(0, i);
}

/** 实例 id 序号（裸键 = 1；非规范整数折 0） */
function ctrlInstanceSeq(id: string): number {
  const i = id.indexOf("#");
  if (i < 0) return 1;
  const suffix = id.slice(i + 1);
  const n = Number(suffix);
  return Number.isInteger(n) && String(n) === suffix ? n : 0;
}

/** 控件键 → 默认名（池外折原键） */
export function ctrlDefaultName(key: string): string {
  return CTRL_POOL.find((c) => c.key === key)?.defaultName ?? key;
}

/** 实例 id → 默认名（序号 ≥2 尾号区分同型多实例） */
export function ctrlInstanceName(id: string): string {
  const seq = ctrlInstanceSeq(id);
  const base = ctrlDefaultName(ctrlTypeId(id));
  return seq > 1 ? base + seq : base;
}

/** 实例 id → 渲染形态（池外折 text） */
export function ctrlTypeOf(key: string): string {
  return CTRL_POOL.find((c) => c.key === ctrlTypeId(key))?.type ?? "text";
}

/** 值控件填写长度上限（镜像 web ctrlValueMax：textarea 2000 / number 20 / 实体 300 / 其余 200） */
export function ctrlValueMax(key: string): number {
  const t = ctrlTypeId(key);
  if (t === CUSTOM_CONTROL_TEXTAREA) return 2000;
  if (t === CUSTOM_CONTROL_NUMBER) return 20;
  if (t === CUSTOM_CONTROL_PROJECT || t === CUSTOM_CONTROL_CO_ACCOUNT) return 300;
  return 200;
}

/** 业务实体控件值拼装（project/coAccount：值 = JSON {id,name} 文本快照，服务端权威重写名） */
export function entityValueJson(id: string, name: string): string {
  return JSON.stringify({ id, name });
}

/** 业务实体控件值解析（发起回显取 id；脏值折 null） */
export function parseEntityValue(v: string | undefined): { id: string; name: string } | null {
  if (!v || !v.trim().startsWith("{")) return null;
  try {
    const raw: unknown = JSON.parse(v);
    if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
    const o = raw as Record<string, unknown>;
    return typeof o.id === "string" && typeof o.name === "string" ? { id: o.id, name: o.name } : null;
  } catch {
    return null;
  }
}

/** rows JSON 串 → 明细行数组（脏值折 null；镜像 web parseLinesRows） */
export function parseLinesRows(json: string | undefined): Record<string, unknown>[] | null {
  if (!json) return null;
  try {
    const raw: unknown = JSON.parse(json);
    if (!Array.isArray(raw)) return null;
    return raw.filter((r): r is Record<string, unknown> => !!r && typeof r === "object" && !Array.isArray(r));
  } catch {
    return null;
  }
}

/**
 * 发起渲染清单（镜像 web customCtrlRenderList）：池控件清单为底；绑 leave 组件且池未挂
 * leaveType 时头部插入组件假期类型字段（池内已挂 = 池序优先，不重复插）。
 */
export function customCtrlRenderList(row: { controls: string[]; component?: string | null } | undefined): string[] {
  const controls = row?.controls ?? [];
  if (row?.component === "leave" && !controls.includes(CUSTOM_CONTROL_LEAVE_TYPE)) {
    return [CUSTOM_CONTROL_LEAVE_TYPE, ...controls];
  }
  return controls;
}

/** 自定义型金额控件开关（镜像 web customAmountOnFor：缺行/缺 controls = 存量口径有金额） */
export function customAmountOnFor(
  formType: number | null | undefined,
  row: { controls: string[] } | undefined,
): boolean {
  return (
    isCustomFormType(formType) && (row?.controls ?? [CUSTOM_CONTROL_AMOUNT]).includes(CUSTOM_CONTROL_AMOUNT)
  );
}

/** 附件控件设置（自定义型模板配了 attach 才出附件区；标签/必传/上限按配置；无 = undefined 走通用口径） */
export function attachCtrlMetaOf(
  controls: readonly string[],
  meta: Record<string, ApprovalCtrlMeta>,
): ApprovalCtrlMeta | undefined {
  const key = controls.find((k) => ctrlTypeId(k) === CUSTOM_CONTROL_ATTACH);
  return key ? meta[key] : undefined;
}

/**
 * 自定义型通用控件载荷拼装（镜像 web buildCustomCtrlsPayload；必填/长度/数字/日期前置闸与后端
 * APR-1099 同口径）：note/attach 不收值，amount 值落单据顶层 amount 列不进 ctrls（必填缺填同句拒），
 * lines 键拆出 ext.lines 顶层键；产出 {"ctrls":[...], "lines":[...]} 原文（全空 = 空串 = 请求不带 ext）。
 */
export function buildCustomCtrlsPayload(
  controls: readonly string[],
  meta: Record<string, ApprovalCtrlMeta>,
  values: Record<string, string>,
): string {
  const ctrls: { k: string; v: string }[] = [];
  const lines: { k: string; rows: Record<string, unknown>[] }[] = [];
  for (const key of controls) {
    const type = ctrlTypeId(key);
    if (type === CUSTOM_CONTROL_NOTE || type === CUSTOM_CONTROL_ATTACH) continue;
    const name = meta[key]?.name || ctrlInstanceName(key);
    // v5 金额控件并入控件区: 必填缺填与其余控件同句拒; 值永不写 ctrls (落单据顶层 amount 列)
    if (type === CUSTOM_CONTROL_AMOUNT) {
      if (!(values[key] ?? "").trim() && meta[key]?.required) throw new Error(`请填写「${name}」`);
      continue;
    }
    if (type === CUSTOM_CONTROL_LINES) {
      const rows = collectLinesRows(name, meta[key]?.children ?? [], values[key]);
      if (rows.length) lines.push({ k: key, rows });
      continue;
    }
    const v = (values[key] ?? "").trim();
    if (!v) {
      if (meta[key]?.required) throw new Error(`请填写「${name}」`);
      continue;
    }
    const max = ctrlValueMax(key);
    if (v.length > max) throw new Error(`「${name}」过长（至多 ${max} 字）`);
    if (type === CUSTOM_CONTROL_NUMBER && !Number.isFinite(Number(v))) {
      throw new Error(`「${name}」须填写数字`);
    }
    if (type === CUSTOM_CONTROL_DATE && !/^\d{4}-\d{2}-\d{2}$/.test(v)) {
      throw new Error(`「${name}」须为合法日期（yyyy-MM-dd）`);
    }
    ctrls.push({ k: key, v });
  }
  if (!ctrls.length && !lines.length) return "";
  const payload: Record<string, unknown> = {};
  if (ctrls.length) payload.ctrls = ctrls;
  if (lines.length) payload.lines = lines;
  return JSON.stringify(payload);
}

/**
 * 领用型（40）发起 ext（镜像 web ApprovalApplyModal.buildExt 领用分支）：ext 全权 = 模板控件载荷
 * （lines 明细 asset+number + 追加自定义件），不再拼旧 {asset,use} 单键；行数量 ≥1 在此前置阻。
 */
export function buildAssetIssueExt(
  controls: readonly string[],
  meta: Record<string, ApprovalCtrlMeta>,
  values: Record<string, string>,
): string {
  for (const key of controls) {
    if (ctrlTypeId(key) !== CUSTOM_CONTROL_LINES) continue;
    const rows = parseLinesRows(values[key]) ?? [];
    for (let i = 0; i < rows.length; i++) {
      const qty = Number(rows[i]?.number);
      if (!Number.isFinite(qty) || qty < 1) {
        throw new Error(`领用明细第 ${i + 1} 行的数量须不小于 1`);
      }
    }
  }
  return buildCustomCtrlsPayload(controls, meta, values);
}

/** 抄送候选收窄（flowdef ccUserIds 允许集；null = 不限；镜像 web cc-allowed 判据） */
export function ccCandidatesOf<T extends { id: string }>(
  candidates: readonly T[],
  allowed: readonly string[] | null,
): T[] {
  return allowed === null ? [...candidates] : candidates.filter((c) => allowed.includes(c.id));
}

/** 明细行收集（镜像 web collectLinesRows）：至少一行 + 行内必填前置闸；只带已填格 */
function collectLinesRows(
  name: string,
  children: ApprovalCtrlChild[],
  raw: string | undefined,
): Record<string, unknown>[] {
  const rows = parseLinesRows(raw) ?? [];
  if (!rows.length) throw new Error(`「${name}」须至少填写一行明细`);
  const out: Record<string, unknown>[] = [];
  for (let i = 0; i < rows.length; i++) {
    const clean: Record<string, unknown> = {};
    for (const child of children) {
      const cell = rows[i]?.[child.t];
      const text = typeof cell === "string" ? cell.trim() : "";
      const label = child.name || child.t;
      const isAttach = child.t === CUSTOM_CONTROL_ATTACH;
      const filled = isAttach ? Array.isArray(cell) && cell.length > 0 : !!text;
      if (!filled) {
        if (child.required) throw new Error(`「${name}」第 ${i + 1} 行的「${label}」未填写`);
        if (!isAttach) continue;
      }
      clean[child.t] = cell;
    }
    if (Object.keys(clean).length) out.push(clean);
  }
  return out;
}

/** 附件大小人话（KB/MB 二档；web ApprovalDetailDrawer.attachSize 同口径，组件层共用单源） */
export function attachSize(bytes: number): string {
  if (bytes >= 1024 * 1024) return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
  return `${Math.max(1, Math.round(bytes / 1024))} KB`;
}

// ──── 详情动作可见性（切片3；镜像 web ApprovalDetailDrawer 的 canReview/canUndo 判定） ────

/** 详情页视角（镜像 web 抽屉 props：待办 tab 打开 = 当前节点审批人 canReview，
 *  我发起 tab 打开 = 发起人 canUndo；深链/未知来源只读。后端仍是最终闸（APR-1030/1040）。 */
export type ApprovalViewRole = "review" | "mine" | "readonly";

/** 详情页动作键（动作集 = 四个，不多不少：无 handover/resubmit） */
export type ApprovalDetailAction = "approve" | "reject" | "undo" | "urge";

/**
 * 详情页动作可见集（web 判定的 app 落法，不多不少）：审批人视角 + 审批中 →
 * 通过/驳回（web canReview && running 动作区两件）；发起人视角 + 审批中 →
 * 撤销（web canUndo && running）+ 催办（web 在我发起列表行内、发起人对在途单，app 收进详情动作区）；
 * 终局单/只读视角 → 空。「已审后撤销」等细闸不前端拦（web 同口径，APR-1041 原句上屏）。
 */
export function detailActionsOf(role: ApprovalViewRole, running: boolean): ApprovalDetailAction[] {
  if (!running) return [];
  if (role === "review") return ["reject", "approve"];
  if (role === "mine") return ["urge", "undo"];
  return [];
}
