/** 工作汇报数据层 (V203) — GET /api/work-report (读键 report) + POST /api/work-report/submit|receiver-cfg
 *  + /api/file/upload-report (附件登录口)。契约照后端 com.jc.oa.report：
 *  周期/是否已交/默认汇报对象全由服务端算好 (09:30 边界口径只在服务端一处, 前端不比时间)；
 *  提交端点没有日期参数 —— 只能交当前开放周期, 覆盖语义 (同周期重复提交 = 原地更新)。
 *  apiPost/apiGet 在请求层已拆信封 (业务码非 OK 抛后端原句 Error), 本层只管形状归一。
 *  分层: 仅 data 层可引 api (arch-guard A1); 本模块为纯函数组 (无跨页共享状态, 不建 store ——
 *  填报是单页一次性表单, 帐号缓存切换无涉及)。
 */
import { apiGet, apiPost } from "@/api/http";

import { uploadReportFile, type UploadFileView } from "@/data/files";
import { EP } from "@/data/endpoints";

/** 汇报对象上限 (后端 ReportConstants.MAX_RECEIVERS 同值, 前端先拦一句人话) */
export const WORK_REPORT_RECEIVER_MAX = 50;
/** 附件个数上限 (后端 ReportConstants.MAX_ATTACHMENTS 同值) */
export const WORK_REPORT_ATTACH_MAX = 10;

/** 附件项 (提交体只带元数据四键, at/by 服务端盖章) */
export interface ReportAttach {
  name: string;
  size: number;
  type: string;
  path: string;
}

/** 汇报对象引用 (id + 姓名快照) */
export interface ReceiverRef {
  id: string;
  name: string;
}

/** 工作汇报行 (当期已交时的预填形状) */
export interface WorkReportRow {
  id: string;
  periodDate: string;
  today: string;
  plan: string;
  others: string;
  receivers: ReceiverRef[];
  attachments: ReportAttach[];
}

/** 填报上下文 (tab=today 一次带回; 窗口三字段 = V287 日报结算口径, 服务端单源) */
export interface ReportToday {
  periodText: string;
  periodRange: string;
  submitted: boolean;
  /** 窗口当前开着的那一篇应交日 (yyyy-MM-dd; 非应交日为空) */
  dueDateText: string;
  /** 截止时间 (「MM-dd 09:30」形; 非应交日为空) */
  deadlineText: string;
  /** 进行中 / 补交中 / 已交 / 非应交日 */
  windowState: string;
  receiverCfg: ReceiverRef[];
  /** 保存的默认名单中存在失效对象 (服务端已剔除, 页面提示重新选择) */
  receiverCfgStale: boolean;
  row: WorkReportRow | null;
}

const text = (v: unknown): string => (v == null ? "" : String(v));

function receiversOf(raw: unknown): ReceiverRef[] {
  const list = Array.isArray(raw) ? raw : [];
  return list
    .map((r) => ({ id: text((r as Record<string, unknown>).id), name: text((r as Record<string, unknown>).name) }))
    .filter((r) => r.id !== "");
}

function rowOf(raw: Record<string, unknown> | null | undefined): WorkReportRow | null {
  if (raw == null) return null;
  return {
    id: text(raw.id),
    periodDate: text(raw.periodDate),
    today: text(raw.today),
    plan: text(raw.plan),
    others: text(raw.others),
    receivers: receiversOf(raw.receivers),
    attachments: (Array.isArray(raw.attachments) ? raw.attachments : [])
      .map((a) => {
        const r = a as Record<string, unknown>;
        return { name: text(r.name), size: Number(r.size ?? 0) || 0, type: text(r.type), path: text(r.path) };
      })
      .filter((a) => a.path !== ""),
  };
}

/** 拉填报上下文 (当前周期 + 是否已交 + 记住的默认汇报对象 + 当期已交行) */
export async function fetchReportToday(): Promise<ReportToday> {
  const d = await apiGet<{ rows?: Record<string, unknown>[] | null; context?: Record<string, unknown> | null }>(
    `${EP.report.today}?tab=today`,
  );
  if (d.rows == null) {
    throw new Error("工作汇报未开启或无权使用");
  }
  const ctx = (d.context ?? {}) as Record<string, unknown>;
  return {
    periodText: text(ctx.periodText),
    periodRange: text(ctx.periodRange),
    submitted: ctx.submitted === true,
    dueDateText: text(ctx.dueDateText),
    deadlineText: text(ctx.deadlineText),
    windowState: text(ctx.windowState),
    receiverCfg: receiversOf(ctx.receiverCfg),
    receiverCfgStale: ctx.receiverCfgStale === true,
    row: rowOf(d.rows.length > 0 ? d.rows[0] : null),
  };
}

/**
 * 汇报对象候选 = GET /api/approval/candidates 派生的在册启用视图 (与 web personSource
 * PERSON_ACCOUNTS 同口径): 绑定在册员工 (workStatus 1~3) 且账号启用 (enabled !== false),
 * 显示名吃服务端 displayName 单源; 无档案 / 离职档案 / 停用账号均不可作候选。
 */
export async function fetchReportCandidates(): Promise<ReceiverRef[]> {
  const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.approval.candidates);
  return (d.rows ?? [])
    .filter((u) => {
      const ws = Number(u.workStatus);
      return text(u.employeeId) !== "" && Number.isFinite(ws) && ws >= 1 && ws <= 3 && u.enabled !== false;
    })
    .map((u) => ({ id: text(u.id), name: text(u.displayName) }))
    .filter((u) => u.id !== "");
}

/** 提交入参 (receivers = sys_user.id 串列表) */
export interface WorkReportSubmitInput {
  today: string;
  plan: string;
  others: string;
  attachments: ReportAttach[];
  receiverIds: string[];
}

/** 提交 (首交/覆盖同口; 前端只拦必填两句, 其余值域吃后端原句 REPORT-1xxx) */
export async function submitWorkReport(input: WorkReportSubmitInput): Promise<void> {
  if (input.today.trim() === "") throw new Error("今日工作不能为空");
  const receiverIds = [...new Set(input.receiverIds.map((s) => s.trim()).filter(Boolean))];
  if (receiverIds.length === 0) throw new Error("请至少选择一个汇报对象");
  if (receiverIds.length > WORK_REPORT_RECEIVER_MAX) {
    throw new Error(`汇报对象最多 ${WORK_REPORT_RECEIVER_MAX} 人`);
  }
  await apiPost(EP.report.submit, {
    today: input.today.trim(),
    plan: input.plan.trim(),
    others: input.others.trim(),
    attachments: input.attachments,
    receiverIds,
  });
}

/** 保存默认汇报对象 (提交成功后静默回存, 失败不打断主回执) */
export async function saveReportReceiverCfg(receiverIds: string[]): Promise<void> {
  const ids = [...new Set(receiverIds.map((s) => s.trim()).filter(Boolean))];
  if (ids.length === 0) throw new Error("请至少选择一个汇报对象");
  await apiPost(EP.report.receiverCfg, { receiverIds: ids });
}

/** 选图片附件 (拍照/相册; app 端无通用文件选择, 文档附件走 web —— 划界 2026-11-03) */
export function pickReportImages(): Promise<string[]> {
  return new Promise((resolve, reject) => {
    uni.chooseImage({
      count: WORK_REPORT_ATTACH_MAX,
      sizeType: ["compressed"],
      success: (res) => {
        // uni 类型 tempFilePaths 是 string | string[]（H5/App 形状不一），归一成数组
        const raw = res.tempFilePaths;
        const paths = Array.isArray(raw) ? raw : raw ? [raw] : [];
        resolve(paths);
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "未取到图片"));
      },
    });
  });
}

/** 上传一个附件 (选完即传; 失败抛后端原句, 由调用方 toast) */
export function uploadOneReportImage(filePath: string): Promise<UploadFileView> {
  return uploadReportFile(filePath);
}
