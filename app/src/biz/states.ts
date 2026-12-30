import { CUSTOMER_STATES, PROJECT_STATES } from "@/biz/state-texts.gen";

/** 状态→语义色映射单源：状态徽标/进度点的颜色都从这里出，页面不自选色。
 *  项目链口径与 web PROJECT_BADGE 对齐（执行中=信息蓝、已验收=绿、已对账=橙黄），跨端看色不分裂。
 *  词面单源 = 生成物 state-texts.gen.ts（红线 C4）：本文件只补链序与配色，表键用计算键引生成物，不手抄词面。 */
export type Tone = "primary" | "success" | "warning" | "danger" | "info" | "neutral";

/** 项目状态（七态含链外终止态）与客户启停态：类型从生成物派生。 */
export type ProjState = (typeof PROJECT_STATES)[keyof typeof PROJECT_STATES];
export type CustomerStatus = (typeof CUSTOMER_STATES)[keyof typeof CUSTOMER_STATES];

/** 项目状态机主链：只能按顺序往前推；终止态 PROJECT_STATES.done 为链外特殊态。 */
export const PROJ_FLOW = [
  PROJECT_STATES.trial,
  PROJECT_STATES.running,
  PROJECT_STATES.accepted,
  PROJECT_STATES.reconciled,
  PROJECT_STATES.invoiced,
  PROJECT_STATES.paid,
] as const;
export type ProjFlowState = (typeof PROJ_FLOW)[number];

const PROJ_TONES: Record<ProjState, Tone> = {
  [PROJECT_STATES.trial]: "neutral",
  [PROJECT_STATES.running]: "info",
  [PROJECT_STATES.accepted]: "success",
  [PROJECT_STATES.reconciled]: "warning",
  [PROJECT_STATES.invoiced]: "warning",
  [PROJECT_STATES.paid]: "success",
  [PROJECT_STATES.done]: "danger",
};

export function projStateTone(state: string): Tone {
  return PROJ_TONES[state as ProjState] ?? "neutral";
}

/** 下一状态；已收款/已终止无下一步（服务端是推进的权威，这里只做展示预判）。 */
export function nextState(state: string): ProjState | "" {
  const i = PROJ_FLOW.indexOf(state as ProjFlowState);
  return i >= 0 && i < PROJ_FLOW.length - 1 ? PROJ_FLOW[i + 1]! : "";
}

/** 推进边点：当前态推下一条边要持有的「状态:x → y」权限点，与 web PROJ_EDGE_POINT、
 *  服务端 ProjectWriteService.gateEdge 的 to∈{1..5} 映射同构；终态（已收款/已终止）无下一条边不出键。 */
export const PROJ_EDGE_POINT: Partial<Record<ProjState, string>> = {
  [PROJECT_STATES.trial]: "status.exec",
  [PROJECT_STATES.running]: "status.accept",
  [PROJECT_STATES.accepted]: "status.recon",
  [PROJECT_STATES.reconciled]: "status.invoice",
  [PROJECT_STATES.invoiced]: "status.paid",
};

/** 详情页推进钮显隐：该态有边可推 且 持有那条边的点（holds 注入判定，biz 不摸会话）。 */
export function canAdvanceEdge(state: string, holds: (point: string) => boolean): boolean {
  const pt = PROJ_EDGE_POINT[state as ProjState];
  return pt !== undefined && holds(pt);
}

export interface ChainStep {
  label: string;
  state: "done" | "now" | "todo" | "back";
}

/** 审批/推进链进度点序列：done=已过 now=当前 todo=未到 back=被驳回的节点。 */
export function projChainSteps(state: string): ChainStep[] {
  const idx = PROJ_FLOW.indexOf(state as ProjFlowState);
  return PROJ_FLOW.map((label, i) => ({
    label,
    state: idx < 0 ? "todo" : i < idx ? "done" : i === idx ? "now" : "todo",
  }));
}

export function customerStatusTone(status: string): Tone {
  return status === CUSTOMER_STATES.active ? "success" : "neutral";
}

/** 逆流转留痕动作词（与 server ProjectLogActionEnum.RECYCLE 同词）。 */
export const PROJ_RECYCLE_ACT = "状态逆流转";

/** 同自然月逆流转次数（at 形如 yyyy-MM-dd HH:mm:ss；monthPrefix = 当前 YYYY-MM），供弹层提示。 */
export function recycleTimesThisMonth(
  logs: ReadonlyArray<{ at: string; act: string }>,
  monthPrefix: string,
): number {
  return logs.filter((l) => l.act === PROJ_RECYCLE_ACT && l.at.startsWith(monthPrefix)).length;
}
