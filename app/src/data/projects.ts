import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";
import { PROJECT_STATES } from "@/biz/state-texts.gen";
import { EP } from "@/data/endpoints";

export interface DailyItem {
  type: string;
  unit: string;
  /** 项目环节（2026-10-29 刀加；老数据无此键） */
  stage?: string;
  qty: number;
}

export interface DailyEntry {
  date: string;
  sup: string;
  by: string;
  quality: number | "";
  items: DailyItem[];
  heads: Record<string, number>;
  remark?: string;
}

export interface ProjLog {
  at: string;
  act: string;
  who: string;
  detail: string;
}

/** 项目客户对接人 (服务端行内 customerContacts 元素; 存 id, 显示名由服务端解析) */
export interface ProjContact {
  id: string;
  name: string;
}

/** 换客户将解除的原客户关联单据 (服务端按读取权限过滤后的可见项) */
export interface ProjCustomerUnlink {
  kind: string;
  code: string;
  name: string;
}

/** 项目聚合行（app 消费子集）。state 用中文态（服务端下发即中文，与 web 同口径）；
 *  pricing（客户侧计价行）与 parties（供应商侧条目+区间）只读透传不解读 —— app 不维护计价，
 *  update 不带 pricing（缺键 = 不写该组，避免旧平铺计价覆盖 web 配的双侧拆分配置）。 */
export interface ProjRow {
  id: string;
  name: string;
  pm: string;
  state: string;
  customer: string;
  customerName?: string;
  customerShort?: string;
  customerContacts?: ProjContact[];
  started: string;
  deadline: string;
  accuracy: number | "";
  createdAt: string;
  stages: string[];
  tags: string[];
  insiders: number;
  members: string[];
  logs: ProjLog[];
  daily: DailyEntry[];
  pms: string[];
  bizOwners: string[];
  assistants: string[];
  pricing: unknown[];
  pricingRows?: unknown[];
  parties: unknown[];
  createdBy?: string;
  /** 所属客户已永久锁定 (ADR 0014; 原因 + 新建指引由服务端下发) */
  customerLocked?: boolean;
  customerLockReasons?: string[];
  customerChangeGuide?: string;
  /** 换客户时是否存在原客户关联合同/询报价 (含无权查看详情者) */
  customerChangeHasLinks?: boolean;
  /** 换客户将解除的可见关联单据清单 */
  customerChangeUnlinks?: ProjCustomerUnlink[];
}

export interface ProjectDraft {
  name: string;
  customer: string;
  /** 客户对接人 id 集; 缺键 = 保持后端现值 (缺客户目录时不得清空原对接人) */
  customerContacts?: string[];
  pms: string[];
  bizOwners: string[];
  started: string;
  deadline: string;
  accuracy: number | "";
  insiders: number;
  stages: string[];
  tags: string[];
}

export interface DailyDraft {
  date: string;
  quality: number | "";
  remark: string;
  items: { type: string; unit: string; stage?: string; qty: number }[];
  heads: Record<string, number>;
}

function blank(v: unknown): string {
  return v == null ? "" : String(v);
}

function opt(v: unknown): string | undefined {
  const s = blank(v);
  return s === "" ? undefined : s;
}

function num(v: unknown): number | "" {
  if (typeof v === "number" && Number.isFinite(v)) return v;
  if (typeof v === "string" && v.trim() !== "" && Number.isFinite(Number(v))) return Number(v);
  return "";
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

/** 后端回读行 → ProjRow：可能缺省的数组键一律兜成 []（nameList 读到空数组会回落单值 pm）。 */
export function rowToProject(raw: Record<string, unknown>): ProjRow {
  return {
    id: blank(raw.id),
    name: blank(raw.name),
    pm: blank(raw.pm),
    state: blank(raw.state) === "" ? PROJECT_STATES.trial : blank(raw.state),
    customer: blank(raw.customer),
    customerName: opt(raw.customerName),
    customerShort: opt(raw.customerShort),
    customerContacts: arr<ProjContact>(raw.customerContacts),
    started: blank(raw.started),
    deadline: blank(raw.deadline),
    accuracy: num(raw.accuracy),
    createdAt: blank(raw.createdAt),
    stages: arr<string>(raw.stages),
    tags: arr<string>(raw.tags),
    insiders: typeof raw.insiders === "number" ? raw.insiders : Number(raw.insiders) || 0,
    members: arr<string>(raw.members),
    logs: arr<ProjLog>(raw.logs),
    daily: arr<DailyEntry>(raw.daily),
    pms: arr<string>(raw.pms),
    bizOwners: arr<string>(raw.bizOwners),
    assistants: arr<string>(raw.assistants),
    pricing: arr<unknown>(raw.pricing),
    pricingRows: arr<unknown>(raw.pricingRows),
    parties: arr<unknown>(raw.parties),
    createdBy: opt(raw.createdBy),
    customerLocked: raw.customerLocked === true,
    customerLockReasons: arr<string>(raw.customerLockReasons),
    customerChangeGuide: opt(raw.customerChangeGuide),
    customerChangeHasLinks: raw.customerChangeHasLinks === true,
    customerChangeUnlinks: arr<ProjCustomerUnlink>(raw.customerChangeUnlinks),
  };
}

/** create/update 请求体公共段：pms 首位回写 pm，bizOwners 首位回写 bizOwner（与 web baseBody 同形）。
 *  members 恒发 []：成员管理留 web，后端 update 链本就不落 members 列，发 [] 无副作用。 */
function baseBody(d: ProjectDraft): Record<string, unknown> {
  return {
    name: d.name.trim(),
    customer: d.customer,
    ...(d.customerContacts === undefined ? {} : { customerContacts: d.customerContacts }),
    pm: d.pms[0] ?? "",
    pms: d.pms,
    bizOwners: d.bizOwners,
    bizOwner: d.bizOwners[0] ?? "",
    started: d.started,
    deadline: d.deadline,
    accuracy: d.accuracy,
    insiders: d.insiders,
    members: [],
    tags: d.tags,
    stages: d.stages,
  };
}

export const useProjectStore = defineStore("projects", {
  state: () => ({
    rows: [] as ProjRow[],
    loaded: false,
    loading: false,
    /** 服务端整键不发 (rows=null) = 当前角色无项目数据权限 */
    denied: false,
  }),
  actions: {
    /** 列表聚合行全量（接口无服务端分页，与 web 同口径）。rows=null 必须清空:
     *  留着上一个账号的行 = 换号后把别人的项目当自己的展示（2026-10-31 真机实证 P0）。 */
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      this.loading = true;
      try {
        const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(EP.project.list);
        this.denied = d.rows == null;
        this.rows = (d.rows ?? []).map(rowToProject);
        this.loaded = true;
      } finally {
        this.loading = false;
      }
    },
    /** 详情单行（列表行可能缺页签数据，详情以 /api/project/{id} 为准），写后同款重注。 */
    async fetchOne(id: string): Promise<ProjRow> {
      const d = await apiGet<{ rows?: Record<string, unknown>[] | null }>(`${EP.project.base}/${encodeURIComponent(id)}`);
      const raw = d.rows?.[0];
      if (!raw) throw new Error("项目不存在或无权访问");
      const row = rowToProject(raw);
      this.apply(row);
      return row;
    },
    find(id: string): ProjRow | undefined {
      return this.rows.find((p) => p.id === id);
    },
    apply(row: ProjRow): void {
      const i = this.rows.findIndex((p) => p.id === row.id);
      if (i >= 0) this.rows.splice(i, 1, row);
      else this.rows.unshift(row);
    },
    /** 新建：状态由服务端定为「试标中」；计价行留 web 配，app 建 pricing:[]（零行放行口径）。 */
    async create(draft: ProjectDraft): Promise<void> {
      const row = await apiPost<Record<string, unknown>>(EP.project.create, { ...baseBody(draft), pricing: [] });
      if (!row) throw new Error("创建项目失败");
      this.apply(rowToProject(row));
    },
    /** 编辑基础信息/环节：不带 pricing —— 缺键 = 后端保持既有计价（含双侧拆分配置）不重写。 */
    async update(id: string, draft: ProjectDraft): Promise<void> {
      const row = await apiPost<Record<string, unknown>>(EP.project.update, {
        id,
        ...baseBody(draft),
      });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
    /** 状态推进：服务端算下一态并校验角色×边；detail 为推进备注。 */
    async advance(id: string, detail: string): Promise<void> {
      const row = await apiPost<Record<string, unknown>>(EP.project.advance, { id, detail: detail.trim() });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
    /** 状态逆流转：已收款 → 执行中（月度轮回；原因必填 PRJ-0069；同月重复不拦）。 */
    async recycle(id: string, reason: string): Promise<void> {
      const why = reason.trim();
      if (why === "") throw new Error("回到执行中必须填原因");
      const row = await apiPost<Record<string, unknown>>(EP.project.recycle, { id, reason: why });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
    /** 终止：原因必填（PRJ-0003），终态不可逆。 */
    async terminate(id: string, reason: string): Promise<void> {
      const why = reason.trim();
      if (why === "") throw new Error("终止原因为必填");
      const row = await apiPost<Record<string, unknown>>(EP.project.terminate, { id, reason: why });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
    /** 汇总日报：同日重填=覆盖；请求无 sup 字段（汇总哨兵只在读侧）。 */
    async addDaily(id: string, entry: DailyDraft): Promise<void> {
      const row = await apiPost<Record<string, unknown>>(EP.project.dailyAdd, {
        id,
        date: entry.date,
        quality: entry.quality,
        remark: entry.remark,
        items: entry.items.map((i) => ({ type: i.type, unit: i.unit, stage: i.stage ?? "", qty: Number(i.qty) || 0 })),
        heads: entry.heads,
      });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
    /** 删除日报（按天物理删，后端留痕 change_log「删除日报」；dates=日报日期集）。 */
    async delDaily(id: string, dates: string[]): Promise<void> {
      const row = await apiPost<Record<string, unknown>>(EP.project.dailyDel, { id, dates });
      if (!row) throw new Error("项目不存在或已删除");
      this.apply(rowToProject(row));
    },
  },
});
