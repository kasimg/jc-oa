// 审批域数据层（审批线刀2 切片1）—— 契约照 web data/approval.ts + approvalLists.ts + approvalCustom.ts
// 的 app 用到面子集：两 tab 分页列表（todo/mine，page/size 参数照 web）、详情、四动作与发起的 IO、
// customtype 缓存（失败/无行清空不 throw）。Long 键经全局 Jackson 序列化成字符串，本层统一 Number 收敛；
// 写动作失败一律 throw Error（http.ts 统一判 code≠OK 折后端原句），页面经 submitWithToast 收口。
import { defineStore } from "pinia";

import type { Tone } from "@/biz/states";
import {
  ATTACH_MAX,
  type ApprovalApplyForm,
  type ApprovalAttachFile,
  type ApprovalCtrlMeta,
  buildApprovalPayload,
  ctrlInstanceName,
  rejectCommentIssue,
  undoReasonIssue,
} from "@/biz/approval";
import { apiGet, apiPost } from "@/api/http";
import { EP } from "@/data/endpoints";

/** 单据状态码（ApprovalStatusEnum: 1 审批中 2 已通过 3 已驳回 4 已撤销；词面一律吃服务端 statusText） */
export const APPROVAL_STATES = {
  running: 1,
  approved: 2,
  rejected: 3,
  cancelled: 4,
} as const;

/** 审批链节点种类（ApprovalStepView.nodeKind: 1 审批 / 2 抄送，抄送行灰显不出动作） */
export const NODE_KINDS = { approver: 1, cc: 2 } as const;

/** 单据行（镜像 web ApprovalRow；attachments 为 JSONB 原文折出的结构态） */
export interface ApprovalRow {
  id: string;
  formType: number;
  formTypeText: string;
  status: number;
  statusText: string;
  applicantUserId: string;
  applicantName: string;
  reason: string;
  startDate: string;
  endDate: string;
  leaveType: number | null;
  startSlot: number | null;
  endSlot: number | null;
  startTime: string;
  endTime: string;
  undoReason: string;
  createdAt: string;
  ccUserIds: string[];
  ext: string;
  durationHours: number | null;
  routeId: string | null;
  amount: number | null;
  attachments: ApprovalAttachFile[];
}

/** 审批链节点行（镜像 web ApprovalStepRow；action null = 未处理） */
export interface ApprovalStepRow {
  id: string;
  seq: number;
  approverUserId: string;
  approverName: string;
  action: number | null;
  actionText: string;
  comment: string;
  actedAt: string;
  nodeKind: number;
  signModeText: string;
}

/** 单据详情（ApprovalDetailView: {form, steps}） */
export interface ApprovalDetail {
  form: ApprovalRow;
  steps: ApprovalStepRow[];
}

/** 分页列表容器（两 tab 各一份） */
export interface ApprovalPage {
  rows: ApprovalRow[];
  total: number;
  page: number;
  size: number;
}

/** 审批类型行子集（镜像 web ApprovalCustomTypeRow 的 app 用到面：发起选项与控件渲染消费；
 *  全量行含 19 预设 + 2000+ 自建 —— 名称/发起判据/止日必填都吃服务端投影，前端零码表） */
export interface ApprovalCustomTypeRow {
  id: string;
  formType: number;
  name: string;
  /** 发起清单判据（服务端折：自建型看 enabled，预设型看 apply_hidden 取反） */
  launchable: boolean;
  /** 结束日期必填（服务端 ApprovalTypeEnum 单源；纯自定义型恒 false） */
  endRequired: boolean;
  controls: string[];
  /** 业务组件键（绑 leave 组件时发起清单头部插假期类型控件；NULL = 纯自定义） */
  component: string | null;
  /** 控件区位置（true = 通用控件区在业务字段组之前；缺键折 false = 字段组在上） */
  controlsFirst: boolean;
  /** 控件设置（键 = 实例 id；缺键折默认值，照 web toCtrlMeta 同口径） */
  meta: Record<string, ApprovalCtrlMeta>;
}

// ──── 行归一化（照 web approvalLists 同式：后端行按 unknown 收，逐键落形状，缺键出空串/null） ────

function text(v: unknown): string {
  return v === null || v === undefined ? "" : String(v);
}
function numOpt(v: unknown): number | null {
  if (v === null || v === undefined || v === "") return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
}
function intOr(v: unknown, fallback: number): number {
  return numOpt(v) ?? fallback;
}
function listOf<T>(v: unknown): T[] | null {
  return Array.isArray(v) ? (v as T[]) : null;
}

/** 附件 JSON 原文 → 结构态（脏值/空串折空数组；后端 JSONB 列以原文下发） */
function safeParse(raw: unknown): unknown {
  const s = text(raw);
  if (!s) return [];
  try {
    return JSON.parse(s);
  } catch {
    return [];
  }
}

function toAttach(r: Record<string, unknown>): ApprovalAttachFile {
  return {
    id: text(r.id),
    name: text(r.name),
    size: Number(r.size) || 0,
    type: text(r.type),
    at: text(r.at),
    by: text(r.by),
    path: text(r.path),
  };
}

function toRow(r: Record<string, unknown>): ApprovalRow {
  return {
    id: text(r.id),
    formType: intOr(r.formType, 0),
    formTypeText: text(r.formTypeText),
    status: intOr(r.status, APPROVAL_STATES.running),
    statusText: text(r.statusText),
    applicantUserId: text(r.applicantUserId),
    applicantName: text(r.applicantName),
    reason: text(r.reason),
    startDate: text(r.startDate),
    endDate: text(r.endDate),
    leaveType: numOpt(r.leaveType),
    startSlot: numOpt(r.startSlot),
    endSlot: numOpt(r.endSlot),
    startTime: text(r.startTime),
    endTime: text(r.endTime),
    undoReason: text(r.undoReason),
    createdAt: text(r.createdAt),
    ccUserIds: (listOf<unknown>(r.ccUserIds) ?? []).map((v) => text(v)),
    ext: text(r.ext),
    durationHours: numOpt(r.durationHours),
    routeId: text(r.routeId) || null,
    amount: numOpt(r.amount),
    attachments: (listOf<Record<string, unknown>>(safeParse(r.attachments)) ?? []).map(toAttach),
  };
}

function toStep(r: Record<string, unknown>): ApprovalStepRow {
  return {
    id: text(r.id),
    seq: intOr(r.seq, 0),
    approverUserId: text(r.approverUserId),
    approverName: text(r.approverName),
    action: numOpt(r.action),
    actionText: text(r.actionText),
    comment: text(r.comment),
    actedAt: text(r.actedAt),
    nodeKind: intOr(r.nodeKind, NODE_KINDS.approver),
    signModeText: text(r.signModeText),
  };
}

/** meta 原文折结构态（缺键折默认值，与 web toCtrlMeta 同口径；dictType/maxFiles/children 三键要折） */
function toCtrlMeta(key: string, r: Record<string, unknown>): ApprovalCtrlMeta {
  return {
    name: text(r.name) || ctrlInstanceName(key),
    required: r.required === true,
    hint: text(r.hint),
    content: text(r.content),
    dictType: r.dictType === undefined ? undefined : text(r.dictType),
    maxFiles: typeof r.maxFiles === "number" ? r.maxFiles : undefined,
    children: Array.isArray(r.children)
      ? (listOf<Record<string, unknown>>(r.children) ?? []).map((c) => ({
          t: text(c.t),
          name: text(c.name),
          required: c.required === true,
          dictType: c.dictType === undefined ? undefined : text(c.dictType),
          maxFiles: typeof c.maxFiles === "number" ? c.maxFiles : undefined,
        }))
      : undefined,
  };
}

function toCustomTypeRow(r: Record<string, unknown>): ApprovalCustomTypeRow {
  const controls = (listOf<unknown>(r.controls) ?? ["amount"]).map((v) => text(v));
  const metaRaw =
    r.meta && typeof r.meta === "object" && !Array.isArray(r.meta) ? (r.meta as Record<string, unknown>) : {};
  // 全键折叠（照 web 同式：非对象值折默认名空设置）
  const meta: Record<string, ApprovalCtrlMeta> = {};
  for (const key of Object.keys(metaRaw)) {
    const m = metaRaw[key];
    meta[key] =
      m && typeof m === "object" && !Array.isArray(m)
        ? toCtrlMeta(key, m as Record<string, unknown>)
        : { name: ctrlInstanceName(key), required: false, hint: "", content: "" };
  }
  return {
    id: text(r.id),
    formType: intOr(r.formType, 0),
    name: text(r.name),
    // 发起判据/止日必填只认服务端投影（缺键 = 存量旧服务端 → 不可发起/不强制止日，保守不误放）
    launchable: r.launchable === true,
    endRequired: r.endRequired === true,
    // controls 缺省 = 金额控件（照 web toCustomTypeRow 同兜底）
    controls,
    component: r.component == null ? null : text(r.component),
    controlsFirst: r.controlsFirst === true,
    meta,
  };
}

// ──── 展示派生（镜像 web approvalLists 同式；标签/判定单源 data 层，视图不重复造） ────

/** 状态码 → 徽标色档（照 web statusBadge 色语义折 app Tone：2 通过绿 / 3 驳回红 / 1 审批中琥珀 / 其余灰） */
export function statusTone(status: number): Tone {
  if (status === APPROVAL_STATES.approved) return "success";
  if (status === APPROVAL_STATES.rejected) return "danger";
  if (status === APPROVAL_STATES.running) return "warning";
  return "neutral";
}

/** 半日档词面（1 上午 / 2 下午 / null = 全天；镜像 web slotText） */
function slotText(v: number | null): string {
  return v === 1 ? "上午" : v === 2 ? "下午" : "全天";
}

/** 日期区间摘要（公出止日空 = 单日；请假半日档有归因时同步缀词面，单日同档只出一次 —— 镜像 web dateRangeText） */
export function dateRangeText(row: Pick<ApprovalRow, "startDate" | "endDate" | "startSlot" | "endSlot">): string {
  if (!row.startDate) return "—";
  const span = row.endDate && row.endDate !== row.startDate ? `${row.startDate} ~ ${row.endDate}` : row.startDate;
  if (row.startSlot === null && row.endSlot === null) return span;
  if (row.startSlot === row.endSlot) return `${span} (${slotText(row.startSlot)})`;
  return `${span} (${slotText(row.startSlot)}~${slotText(row.endSlot)})`;
}

/** 附件大小人话（KB/MB 二档；纯函数单源住 biz —— 组件层（附件选择卡）与页面共用） */
export { attachSize } from "@/biz/approval";

/** 轨迹节点是否抄送行（nodeKind 2；灰显、不出动作徽标） */
export function isCcStep(step: Pick<ApprovalStepRow, "nodeKind">): boolean {
  return step.nodeKind === NODE_KINDS.cc;
}

// ──── 明细回显（镜像 web approvalComponents.parseLinesBlocks：吃 form.ext.lines 服务端权威快照） ────

/** 明细回显块（快照 n/cols 为服务端权威列头，不依赖当前模板） */
export interface LinesBlock {
  k: string;
  n: string;
  cols: { t: string; n: string }[];
  rows: Record<string, unknown>[];
}

/** form.ext → 明细回显块数组（详情页按行回显；脏形状折空不出块） */
export function parseLinesBlocks(ext: string | undefined): LinesBlock[] {
  if (!ext) return [];
  let raw: unknown;
  try {
    raw = JSON.parse(ext);
  } catch {
    return [];
  }
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return [];
  const lines = (raw as Record<string, unknown>).lines;
  if (!Array.isArray(lines)) return [];
  const out: LinesBlock[] = [];
  for (const item of lines) {
    if (!item || typeof item !== "object" || Array.isArray(item)) continue;
    const o = item as Record<string, unknown>;
    if (typeof o.k !== "string" || !Array.isArray(o.rows) || !Array.isArray(o.cols)) continue;
    const cols = (listOf<Record<string, unknown>>(o.cols) ?? [])
      .map((c) => ({ t: text(c.t), n: text(c.n) }))
      .filter((c) => c.t !== "");
    out.push({
      k: o.k,
      n: typeof o.n === "string" ? o.n : o.k,
      cols,
      rows: o.rows.filter((r): r is Record<string, unknown> => !!r && typeof r === "object" && !Array.isArray(r)),
    });
  }
  return out;
}

/** 明细行内单元格人话（非字符串/空值折「—」；attach 子键数组折名称清单） */
export function linesCellText(row: Record<string, unknown>, col: string): string {
  if (col === "attach") {
    const v = row.attach;
    if (!Array.isArray(v)) return "—";
    const names = v
      .filter((a): a is Record<string, unknown> => !!a && typeof a === "object" && !Array.isArray(a))
      .map((a) => text(a.name))
      .filter((n) => n !== "");
    return names.length > 0 ? names.join("、") : "—";
  }
  const v = row[col];
  return typeof v === "string" && v.trim() !== "" ? v : "—";
}

/** 选审批附件图片（拍照/相册；照 pickReportImages 先例：app 端无通用文件选择，文档附件走 web —— 划界 2026-11-03） */
export function pickApprovalImages(count = ATTACH_MAX): Promise<string[]> {
  return new Promise((resolve, reject) => {
    uni.chooseImage({
      count,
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

// ──── 竞态序号（web utils/reqSeq 同式：晚到响应丢弃，不覆盖新结果） ────

function seq() {
  let n = 0;
  return {
    next: () => ++n,
    isLatest: (my: number) => my === n,
  };
}
const todoSeq = seq();
const mineSeq = seq();

/** 我发起的最近一次查询（写后按最近 query 重拉，视图不必把筛选穿透写函数 —— 照 web 同口径） */
let lastMine: { formType: string; status: string; page: number; size: number } = { formType: "", status: "", page: 1, size: 20 };

export const useApprovalStore = defineStore("approval", {
  state: () => ({
    todo: { rows: [], total: 0, page: 1, size: 20 } as ApprovalPage,
    mine: { rows: [], total: 0, page: 1, size: 20 } as ApprovalPage,
    /** 审批类型行（服务端读序：sort 升 NULL 尾随 + formType 升；全量行含预设/停发；失败/无行清空
     *  —— 发起下拉无选项，不挡主流程；名称回显同吃此数组 —— 故用数组不用 Record（数字键会按码重排，
     *  手工排序失效） */
    customTypes: [] as ApprovalCustomTypeRow[],
    customTypesLoaded: false,
    /** 审批链/抄送候选（GET /approval/candidates 全启用账号池；发起表单打开即拉，失败留空名单） */
    candidates: [] as { id: string; name: string }[],
    /** 实体候选（自定义型 project/coAccount 控件下拉；窄端点只投影 id+name，失败留空名单） */
    projectCandidates: [] as { id: string; name: string }[],
    coAccountCandidates: [] as { id: string; name: string }[],
  }),
  getters: {
    /** 服务端读序原样（sort 升 NULL 尾随 / formType 升 —— 发起下拉排序即此序） */
    customTypeRows: (state) => state.customTypes,
  },
  actions: {
    /** 待我审批分页（page=1 重置列表，其余续页追加；下拉刷新与上拉加载共用） */
    async loadTodoPage(page: number, size: number): Promise<void> {
      const my = todoSeq.next();
      const d = await apiGet<{ rows?: Record<string, unknown> }>(`${EP.approval.todo}?page=${page}&size=${size}`);
      if (!todoSeq.isLatest(my)) return; // 竞态守卫：晚到响应丢弃
      const p = d.rows ?? {};
      const rows = (listOf<Record<string, unknown>>(p.rows) ?? []).map(toRow);
      this.todo.rows = page <= 1 ? rows : [...this.todo.rows, ...rows];
      this.todo.total = intOr(p.total, 0);
      this.todo.page = intOr(p.page, page);
      this.todo.size = intOr(p.size, size);
    },

    /** 我发起的分页（formType/status 传字符串码或空串 = 未筛选，参数照 web） */
    async loadMinePage(q: { formType: string; status: string; page: number; size: number }): Promise<void> {
      lastMine = { ...q };
      const my = mineSeq.next();
      const parts = [`page=${q.page}`, `size=${q.size}`];
      if (q.formType) parts.push(`formType=${encodeURIComponent(q.formType)}`);
      if (q.status) parts.push(`status=${encodeURIComponent(q.status)}`);
      const d = await apiGet<{ rows?: Record<string, unknown> }>(`${EP.approval.mine}?${parts.join("&")}`);
      if (!mineSeq.isLatest(my)) return; // 竞态守卫：晚到响应丢弃
      const p = d.rows ?? {};
      const rows = (listOf<Record<string, unknown>>(p.rows) ?? []).map(toRow);
      this.mine.rows = q.page <= 1 ? rows : [...this.mine.rows, ...rows];
      this.mine.total = intOr(p.total, 0);
      this.mine.page = intOr(p.page, q.page);
      this.mine.size = intOr(p.size, q.size);
    },

    /** 单据详情（单据 + 审批链轨迹 seq 升序；非相关人被拒 APR-1060 原句折 Error 上屏） */
    async fetchDetail(id: string): Promise<ApprovalDetail> {
      const d = await apiGet<{ rows?: Record<string, unknown> }>(
        `${EP.approval.detail}?id=${encodeURIComponent(id)}`,
      );
      const view = d.rows ?? {};
      return {
        form: toRow((view.form ?? {}) as Record<string, unknown>),
        steps: (listOf<Record<string, unknown>>(view.steps) ?? []).map(toStep),
      };
    },

    /** 审批类型全集（登录即可读；失败/无行清空缓存不 throw —— 发起下拉无选项，不挡主流程。
     *  全量行入缓存（19 预设 + 2000+ 自建）: 名称/发起判据/止日必填唯一来源 = 服务端行投影） */
    async loadCustomTypes(force = false): Promise<void> {
      if (this.customTypesLoaded && !force) return;
      try {
        const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.approval.customType);
        this.customTypes = (d.rows ?? []).map(toCustomTypeRow);
        this.customTypesLoaded = true;
      } catch {
        this.customTypes = [];
      }
    },

    /** 审批链/抄送候选（镜像 web loadApprovalUsers 投影：displayName → 名、enabled 过滤；失败清空留空名单） */
    async loadCandidates(): Promise<void> {
      try {
        const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.approval.candidates);
        this.candidates = (d.rows ?? [])
          .filter((u) => u.enabled !== false)
          .map((u) => ({ id: text(u.id), name: text(u.displayName) }))
          .filter((u) => u.id !== "");
      } catch {
        this.candidates = [];
      }
    },

    /** 实体候选（project/coAccount 窄端点，值形态 {id,name}；失败留空名单不挡主流程） */
    async loadEntityCandidates(): Promise<void> {
      const pick = (rows: Record<string, unknown>[] | null | undefined) =>
        (rows ?? [])
          .map((r) => ({ id: text(r.id), name: text(r.name) }))
          .filter((r) => r.id !== "");
      try {
        const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.approval.projectCandidates);
        this.projectCandidates = pick(d.rows);
      } catch {
        this.projectCandidates = [];
      }
      try {
        const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.approval.coAccountCandidates);
        this.coAccountCandidates = pick(d.rows);
      } catch {
        this.coAccountCandidates = [];
      }
    },

    /**
     * 选中类型的流程定义链信息（发起链二分 + 申请人自选范围过滤）：enabled = 定义启用
     * （启用 = 链由配置物化；未建/停用 = 手选）；needsChoice = 树内含申请人自选节点
     * （手机端出手选，让范围过滤有意义）；choiceUserIds = 带范围节点允许集交集；
     * ccUserIds = 自选抄送允许集（逐项字符串化；null/非数组 = 不限）。读失败 throw 由页面 catch 折手选。
     */
    async fetchFlowDefChains(formType: number): Promise<{
      enabled: boolean;
      needsChoice: boolean;
      choiceUserIds: string[] | null;
      ccUserIds: string[] | null;
    }> {
      const d = await apiGet<{ rows?: {
        def?: Record<string, unknown> | null;
        needsChoice?: unknown;
        choiceUserIds?: unknown;
        ccUserIds?: unknown;
      } | null }>(`${EP.approval.flowDef}?formType=${formType}`);
      const raw = d.rows?.def;
      const ids = d.rows?.choiceUserIds;
      const ccIds = d.rows?.ccUserIds;
      // def 行以 formType 键判存在（照 web loadApprovalFlowDefs 同判式），enabled 缺省 = true
      return {
        enabled: !!raw && typeof raw === "object" && "formType" in raw && raw.enabled !== false,
        needsChoice: d.rows?.needsChoice === true,
        choiceUserIds: Array.isArray(ids) ? ids.map((v) => String(v)).filter((v) => v !== "") : null,
        ccUserIds: Array.isArray(ccIds) ? ccIds.map((v) => String(v)).filter((v) => v !== "") : null,
      };
    },

    /** 写成功后统一重拉（两 tab 按第 1 页 + 最近 mine query，回「最近状态」不误翻态） */
    async refreshAfterWrite(): Promise<void> {
      await Promise.all([
        this.loadTodoPage(1, this.todo.size),
        this.loadMinePage({ ...lastMine, page: 1 }),
      ]);
    },

    /** 发起审批（提交即「审批中」，无草稿态；预检走 biz.buildApprovalPayload，拒因原句上屏；
     *  止日必填吃类型行服务端投影 —— 缓存缺行保守不强制，后端 ApprovalTypeEnum 同判据兜底） */
    async apply(form: ApprovalApplyForm): Promise<void> {
      if (form.formType === null) throw new Error("审批类型为必填");
      const endRequired = this.customTypeRows.find((t) => t.formType === form.formType)?.endRequired === true;
      const body = { formType: form.formType, ...buildApprovalPayload(form, form.formType, endRequired) };
      await apiPost(EP.approval.apply, body);
      await this.refreshAfterWrite();
    },

    /** 同意当前节点（仅当前处理人；意见可空；越权 APR-1030 / 终局后动作 APR-1032 原句上屏） */
    async approve(id: string, comment: string): Promise<void> {
      await apiPost(EP.approval.approve, { id, comment: comment.trim() || undefined });
      await this.refreshAfterWrite();
    },

    /** 驳回当前节点（意见必填 = 后端 APR-1050 双钉第二道，前端 biz 同口径预拦；驳回即终局） */
    async reject(id: string, comment: string): Promise<void> {
      const issue = rejectCommentIssue(comment);
      if (issue !== "") throw new Error(issue);
      await apiPost(EP.approval.reject, { id, comment: comment.trim() });
      await this.refreshAfterWrite();
    },

    /** 撤销（仅发起人 + 审批中 + 未审前；APR-1040/1041/1032 拒因原句上屏；原因 ≤50 字 biz 预拦） */
    async undo(id: string, reason: string): Promise<void> {
      const issue = undoReasonIssue(reason);
      if (issue !== "") throw new Error(issue);
      await apiPost(EP.approval.undo, { id, reason: reason.trim() || undefined });
      await this.refreshAfterWrite();
    },

    /** 催办（仅发起人 + 审批中；当前节点未处理审批人各收一条站内信，回提醒人数） */
    async urge(id: string): Promise<number> {
      const n = await apiPost<number | string>(EP.approval.urge, { id });
      return Number(n);
    },
  },
});
