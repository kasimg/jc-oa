// 基地任务数据层 (V219; V233 单量简化; V238 今日填报改版) — app 端消费四支端点:
//   GET /api/base/tasks?tab=mine   「我的任务」(在册成员当事人视图, 后端按会话人裁)
//   GET /api/base/task-view        任务详情壳 (任务行 + 成员区间 + 量结留痕 + 各月量结)
//   GET /api/base/task-dailies     任务日报月历 (单量一条)
//   POST /api/base/task/daily      日报提交 (成员自填 empId 空 = 自己; 负责人代改传 empId)
// V238 A-1 契约: /task/daily 请求形状未动 (落痕服务端自动挂); 任务行新增 estQty/settledMonths 随行。
// 轨口径照 projects.ts: 只认真轨, 失败折 Error(后端原句)。
import { reactive } from "vue";
import { apiGet, apiPost } from "@/api/http";
import { EP } from "@/data/endpoints";

/** 任务行 (wire = BaseTaskRowView; Long 键为字符串; BigDecimal 经服务端序列化成字符串) */
export interface BaseTaskRow {
  id: string;
  projectCode: string;
  projectName: string;
  baseId: string;
  baseName: string;
  title: string;
  status: number;
  statusText: string;
  comboText: string;
  floorQty: string;
  estQty: string;
  leaderName: string;
  memberCount: number;
  settledMonths: number;
  remark: string;
}

/** 日报行 (人×日; 单量一条) */
export interface BaseDailyRow {
  id: string;
  empId: string;
  empName: string;
  reportDate: string;
  qty: string;
}

/** 量结人行 (超量值 = Σ max(0, 当日量 − 保底) 点结冻结) */
export interface BaseSettleRow {
  empId: string;
  empName: string;
  overQty: string;
}

/** 量结月行 (wire = BaseSettleView; rows 含人明细) */
export interface BaseSettleMonth {
  id: string;
  ym: string;
  settledAt: string;
  settledName: string;
  overTotal: string;
  rows: BaseSettleRow[];
}

/** 任务详情 (wire = BaseTaskDetailView 的 app 消费面: 任务行 + 各月量结; 成员/留痕不消费) */
export interface BaseTaskDetail {
  task: BaseTaskRow;
  settles: BaseSettleMonth[];
}

const text = (v: unknown): string => (v == null ? "" : String(v));
const numOf = (v: unknown): number => {
  const n = Number(v);
  return Number.isFinite(n) ? n : 0;
};

/** 任务行归一 (tab=mine 与 task-view 的 task 段同 wire 形状) */
function taskRow(raw: Record<string, unknown>): BaseTaskRow {
  return {
    id: text(raw.id),
    projectCode: text(raw.projectCode),
    projectName: text(raw.projectName),
    baseId: text(raw.baseId),
    baseName: text(raw.baseName),
    title: text(raw.title),
    status: numOf(raw.status),
    statusText: text(raw.statusText),
    comboText: text(raw.comboText),
    floorQty: text(raw.floorQty),
    estQty: text(raw.estQty),
    leaderName: text(raw.leaderName),
    memberCount: numOf(raw.memberCount),
    settledMonths: numOf(raw.settledMonths),
    remark: text(raw.remark),
  };
}

/** 「我的任务」台账 (reactive 原地 splice; 页面 onShow 重拉, 登录切换由 resetAccountCaches 清) */
export const MY_BASE_TASKS = reactive<BaseTaskRow[]>([]);

/** 我的任务行集 (tab=mine; rows=null = 整键不发, 保持现值) */
let loadSeq = 0;

export async function loadMyBaseTasks(): Promise<void> {
  const seq = ++loadSeq;
  const data = await apiGet<{ rows?: Record<string, unknown>[] | null }>(`${EP.base.tasks}?tab=mine`);
  if (seq !== loadSeq) return;
  const rows = data?.rows;
  if (!rows) return;
  MY_BASE_TASKS.splice(0, MY_BASE_TASKS.length, ...rows.map(taskRow));
}

/** 任务详情壳 (任务行 + 各月量结; 供「我的任务」只读详情) */
export async function fetchBaseTaskDetail(taskId: string): Promise<BaseTaskDetail> {
  const data = await apiGet<{ rows?: Record<string, unknown>[] | null }>(
    `${EP.base.taskView}?id=${encodeURIComponent(taskId)}`,
  );
  const raw = data?.rows?.[0];
  if (raw == null) throw new Error("任务不存在或不在你的可见范围");
  const task = (raw.task as Record<string, unknown> | undefined) ?? {};
  const settles = (Array.isArray(raw.settles) ? raw.settles : []) as Record<string, unknown>[];
  return {
    task: taskRow(task),
    settles: settles.map((s) => ({
      id: text(s.id),
      ym: text(s.ym),
      settledAt: text(s.settledAt),
      settledName: text(s.settledName),
      overTotal: text(s.overTotal),
      rows: ((Array.isArray(s.rows) ? s.rows : []) as Record<string, unknown>[]).map((r) => ({
        empId: text(r.empId),
        empName: text(r.empName),
        overQty: text(r.overQty),
      })),
    })),
  };
}

/** 任务日报月历 */
export async function fetchBaseTaskDailies(taskId: string, ym: string): Promise<BaseDailyRow[]> {
  const data = await apiGet<{ rows?: Record<string, unknown>[] | null }>(
    `${EP.base.taskDailies}?taskId=${encodeURIComponent(taskId)}&ym=${encodeURIComponent(ym)}`,
  );
  return (data?.rows ?? []).map((raw) => ({
    id: text(raw.id),
    empId: text(raw.empId),
    empName: text(raw.empName),
    reportDate: text(raw.reportDate),
    qty: text(raw.qty),
  }));
}

/** 日报提交 (reportDate 线上形 yyyy-MM-dd; empId 空 = 自己; 同天覆盖; V233 单量一条) */
export async function submitBaseDaily(taskId: string, reportDate: string, qty: number): Promise<void> {
  await apiPost<unknown>(EP.base.taskDaily, {
    taskId: Number(taskId),
    reportDate,
    qty,
  });
}

// ──── 纯展示 (状态词面 app 侧单源; 三态码照后端枚举) ────

export const BASE_TASK_STATE_CODES = { running: 1, done: 2, terminated: 3 } as const;

export function isBaseTaskRunning(row: BaseTaskRow): boolean {
  return row.status === BASE_TASK_STATE_CODES.running;
}
