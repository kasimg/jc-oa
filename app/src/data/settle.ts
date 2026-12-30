import { defineStore } from "pinia";

import { comboSplit, type ComboEntry } from "@/biz/pricing";
import { decText } from "@/biz/decimal";
import { settleLine } from "@/biz/money";
import { bonusTextOf } from "@/biz/settle";
import { apiGet, apiPatch, apiPost } from "@/api/http";
import { EP } from "@/data/endpoints";

/** 结算/结算单读行与写端点契约（形状=server SettleApplyView / SettleBillView / SettleMyTaskView）。 */
export interface MyTask {
  code: string;
  /** 单据创建时间（yyyy-MM-dd HH:mm，服务端下发；列表默认按它倒序） */
  at: string;
  projectId: number;
  projectName: string;
  supplierName: string;
  period: string;
  amount: number;
  status: number;
  statusText: string;
  version: number;
  actions: string[];
  /** 待办业务域（多类型待办契约，现阶段恒 "settle"） */
  taskType: string;
  /** 业务域展示文案（server 下发，现阶段「结算审批」） */
  typeText: string;
}

export interface ApplyLine {
  type: string;
  unit: string;
  stage: string;
  /** 金额/单价/数量/奖惩一律十进制字符串透传，不经 JS 浮点中转 (ADR 0005) */
  qty: string | null;
  price: string;
  amount: string;
  bonus: string | "" | null;
  coef: number;
  listPrice: string;
  priceEdited: boolean;
  amountEdited: boolean;
  note: string;
  /** 服务端确认的最终入账金额（含系数/奖惩；规则升级不改写历史确认金额） */
  finalAmount?: string;
}

export interface ApplyStep {
  node: number;
  ok: boolean;
  who: string;
  acct: string;
  role: string;
  at: string;
  note: string;
}

export interface ApplyRow {
  id: string;
  at: string;
  pm: string;
  sup: string;
  supplierName: string;
  proj: string;
  month: string;
  payMonth: string;
  payer: string;
  way: string;
  state: string;
  ver: number;
  note: string;
  steps: ApplyStep[];
  lines: ApplyLine[];
}

export interface BillFile {
  id?: string;
  name: string;
  size?: number;
  type?: string;
  path?: string;
  at?: string;
  by?: string;
}

export interface BillLog {
  at: string;
  act: string;
  who: string;
  acct?: string;
  detail: string;
}

export interface BillRow {
  id: string;
  sup: string;
  supplierName: string;
  payer: string;
  month: string;
  payMonth: string;
  amount: number;
  state: string;
  ver: number;
  rejectNote: string;
  supplement: boolean;
  mid: number;
  end: number;
  bank: string;
  bankNo?: string;
  acct: string;
  holder?: string;
  applies: string[];
  genAt: string;
  genBy: string;
  genAcct?: string;
  batchNote: string;
  payNote: string;
  payNoteLogs: { at: string; who: string; from: string; to: string }[];
  costAt: string;
  costNode: string;
  agreementNo: string;
  agreementSignedOn?: string;
  agreementDateSource?: string;
  periods: string[];
  stampFiles: BillFile[];
  invFiles: BillFile[];
  logs: BillLog[];
  /** V319 分次付款: 已付合计 / 待付 (服务端派生) / 付款登记台账; 旧后端缺键兜底 0/整额/空 */
  paidAmount?: number;
  unpaidAmount?: number;
  payments?: { date: string; amount: number; note: string; who: string; at: string }[];
}

export interface UrgeLog {
  pm: string;
  month: string;
  by: string;
  at: string;
  channels: string[];
  note: string;
}

/** 结算明细行草稿：行 = 计价组合（combo 内部键 type|unit|stage，2026-10-29 刀）+ 数量/单价/金额。
 *  priceTouched/amountManual 是「人改过」锁位（web FormLine priceTouched/manual 同义）：
 *  换结算周期重取价不覆盖 priceTouched 的行；amountManual 后数量单价再变也不重算金额。 */
export interface ApplyLineDraft {
  combo: string;
  qty: string;
  price: string;
  amount: string;
  coef: string;
  /** 奖/罚方向（"1"|"−1"）；手机数字键盘无负号键，符号由方向决定（linesToBody 落库时乘上） */
  bonusDir: string;
  bonus: string;
  note: string;
  priceTouched: boolean;
  amountManual: boolean;
}

/** 新行模板（页面加行/换供应商重置共用） */
export function blankLine(): ApplyLineDraft {
  return {
    combo: "", qty: "", price: "", amount: "", coef: "100",
    bonusDir: "1", bonus: "", note: "", priceTouched: false, amountManual: false,
  };
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

function numOr(v: unknown, fallback = 0): number {
  if (v === "" || v === null || v === undefined) return fallback;
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

/** 接口十进制字符串金额保持字符串透传 (ADR 0005), 不转 Number 防浮点尾差; 空串形状保持 */
function decStr(v: unknown): string {
  if (v === "" || v === null || v === undefined) return "";
  if (typeof v === "string") return v;
  if (typeof v === "number" && Number.isFinite(v)) return String(v);
  return "";
}
function normApplyLine(raw: ApplyLine): ApplyLine {
  return {
    ...raw,
    qty: raw.qty == null ? null : decStr(raw.qty),
    price: decStr(raw.price),
    amount: decStr(raw.amount),
    bonus: raw.bonus == null ? raw.bonus : decStr(raw.bonus),
    coef: numOr(raw.coef, 100),
    listPrice: decStr(raw.listPrice),
    finalAmount: raw.finalAmount == null ? undefined : decStr(raw.finalAmount),
  };
}
function normApplyRow(raw: ApplyRow): ApplyRow {
  return { ...raw, lines: arr<ApplyLine>(raw.lines).map(normApplyLine) };
}
function normTask(raw: MyTask): MyTask {
  return {
    ...raw,
    projectId: numOr(raw.projectId),
    amount: numOr(raw.amount),
    status: numOr(raw.status),
    version: numOr(raw.version, 1),
  };
}
function normBillRow(raw: BillRow): BillRow {
  const amount = numOr(raw.amount);
  return {
    ...raw,
    amount,
    mid: numOr(raw.mid),
    end: numOr(raw.end),
    paidAmount: numOr(raw.paidAmount),
    unpaidAmount: raw.unpaidAmount == null ? amount : numOr(raw.unpaidAmount),
    payments: arr<NonNullable<BillRow["payments"]>[number]>(raw.payments).map((p) => ({ ...p, amount: numOr(p.amount) })),
  };
}

/** 「我发起的」列表行：mine 是单号数组，按 myApplies 原序收窄；mine 里已不可见的单号忽略。 */
export function mineAppliesOf(rows: ApplyRow[], mine: string[]): ApplyRow[] {
  const ids = new Set(mine);
  return rows.filter((r) => ids.has(r.id));
}

/** 写端点成功 data=重读后的该行 View，单行重注保持「数组只有一份真相」。 */
export const useSettleStore = defineStore("settle", {
  state: () => ({
    pending: [] as MyTask[],
    mine: [] as MyTask[],
    tasksLoaded: false,
    applies: [] as ApplyRow[],
    appliesLoaded: false,
    myApplies: [] as ApplyRow[],
    myMine: [] as string[],
    myAppliesLoaded: false,
    bills: [] as BillRow[],
    billsLoaded: false,
    urges: [] as UrgeLog[],
    urgesLoaded: false,
  }),
  actions: {
    async fetchMyTasks(force = false): Promise<void> {
      if (this.tasksLoaded && !force) return;
      const d = await apiGet<{ pending?: MyTask[]; mine?: MyTask[] }>(EP.settle.myTasks);
      this.pending = arr<MyTask>(d.pending).map(normTask);
      this.mine = arr<MyTask>(d.mine).map(normTask);
      this.tasksLoaded = true;
    },
    async fetchApplies(force = false): Promise<void> {
      if (this.appliesLoaded && !force) return;
      const d = await apiGet<{ rows?: ApplyRow[] | null }>(EP.settle.applies);
      if (d.rows) this.applies = d.rows.map(normApplyRow);
      this.appliesLoaded = true;
    },
    /** 结算记录新读口：rows=null（供应商会话）保持现值；mine 是单号数组。
     *  响应里的 pending/allVisible 是 web 记录页用的，app 列表只吃 mine，不落 store。 */
    async fetchMyApplies(force = false): Promise<void> {
      if (this.myAppliesLoaded && !force) return;
      const d = await apiGet<{ rows?: ApplyRow[] | null; mine?: string[] }>(EP.settle.myApplies);
      if (Array.isArray(d.rows)) this.myApplies = d.rows.map(normApplyRow);
      this.myMine = arr<string>(d.mine);
      this.myAppliesLoaded = true;
    },
    /** 基础角色（mine 数据范围）可能整键不发（rows=null）：保持现值，视图按空态处理。 */
    async fetchBills(force = false): Promise<void> {
      if (this.billsLoaded && !force) return;
      const d = await apiGet<{ rows?: BillRow[] | null }>(EP.settle.bills);
      if (d.rows) this.bills = d.rows.map(normBillRow);
      this.billsLoaded = true;
    },
    async fetchUrges(force = false): Promise<void> {
      if (this.urgesLoaded && !force) return;
      const d = await apiGet<{ rows?: UrgeLog[] | null }>(EP.settle.urgeLogs);
      if (d.rows) this.urges = d.rows;
      this.urgesLoaded = true;
    },
    findApply(id: string): ApplyRow | undefined {
      // 双源：待办/项目详情走全量轨，结算列表 mine 行走新读口。
      return this.applies.find((a) => a.id === id) ?? this.myApplies.find((a) => a.id === id);
    },
    findBill(id: string): BillRow | undefined {
      return this.bills.find((b) => b.id === id);
    },
    upsertApply(row: ApplyRow): void {
      row = normApplyRow(row);
      const i = this.applies.findIndex((a) => a.id === row.id);
      if (i >= 0) this.applies.splice(i, 1, row);
      else this.applies.unshift(row);
      // 写动作会挪动待办归属，标记待办重取（不阻塞当前操作）
      this.tasksLoaded = false;
    },
    upsertBill(row: BillRow): void {
      row = normBillRow(row);
      const i = this.bills.findIndex((b) => b.id === row.id);
      if (i >= 0) this.bills.splice(i, 1, row);
      else this.bills.unshift(row);
    },

    // —— 结算申请动作（供应商确认节点不出 app，没有 confirm 包装）——
    async pass(id: string): Promise<void> {
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.pass, { id }));
    },
    async reject(id: string, note: string): Promise<void> {
      const why = note.trim();
      if (why === "") throw new Error("驳回意见为必填");
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.reject, { id, note: why }));
    },
    async draftSubmit(id: string): Promise<void> {
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.draftSubmit, { id }));
    },
    async resubmit(id: string): Promise<void> {
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.resubmit, { id }));
    },
    async withdraw(id: string): Promise<void> {
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.withdraw, { id }));
    },
    /** 发起结算申请（可存草稿）；行落列表并刷新待办。 */
    async createApply(body: Record<string, unknown>): Promise<void> {
      this.upsertApply(await apiPost<ApplyRow>(EP.settle.create, body));
    },

    // —— 结算单动作（成单/传材是供应商侧，不出 app）——
    async billApprove(id: string, pass: boolean, note: string, bank?: string, acct?: string): Promise<void> {
      if (!pass && note.trim() === "") throw new Error("退回原因为必填");
      this.upsertBill(
        await apiPost<BillRow>(EP.settle.billApprove, {
          id,
          pass,
          note: note.trim(),
          ...(pass && bank != null ? { bank } : {}),
          ...(pass && acct != null ? { acct } : {}),
        }),
      );
    },
    async billFinanceConfirm(id: string, pass: boolean, note: string): Promise<void> {
      if (!pass && note.trim() === "") throw new Error("驳回意见为必填");
      this.upsertBill(
        await apiPost<BillRow>(EP.settle.billFinanceConfirm, { id, pass, note: note.trim() }),
      );
    },
    /** 打款执行：mark-paid 批量口径单行调用；结果行不含金额变更，标记后整单重取。 */
    async markPaid(id: string, note: string): Promise<void> {
      const d = await apiPost<{ updated: number }>(EP.settle.markPaid, { ids: [id], note: note.trim() });
      if (d.updated < 1) throw new Error("标记未生效，单据状态可能已变化");
      await this.fetchBills(true);
    },
    async billMarkResult(id: string, ok: boolean, note: string): Promise<void> {
      this.upsertBill(await apiPost<BillRow>(EP.settle.billMarkResult, { id, ok, note: note.trim() }));
    },
    async billRepay(id: string, note: string): Promise<void> {
      const why = note.trim();
      if (why === "") throw new Error("重付原因为必填");
      this.upsertBill(await apiPost<BillRow>(EP.settle.billRepay, { id, note: why }));
    },
    /** 付款备注：PATCH，空串=清空；服务端留痕 from/to。 */
    async billPaynote(id: string, note: string): Promise<void> {
      this.upsertBill(await apiPatch<BillRow>(EP.settle.billPaynote, { id, note }));
    },
    /** 催办：服务端按模板组装站内信发给被催的项目负责人并落留痕（2026-11-07 起真发）；
     *  渠道恒为站内消息（企业微信/邮件不做，服务端收到别的渠道值即拒），这里只交催办说明。 */
    async urgePm(pm: string, month: string, note: string): Promise<void> {
      await apiPost(EP.settle.urgePm, { pm, month, channels: ["站内消息"], note: note.trim() });
      await this.fetchUrges(true);
    },
  },
});

/** my-tasks 行的动作文案映射（服务端下发动作键，这里只管人话）。 */
export function actionLabel(action: string): string {
  switch (action) {
    case "pass":
      return "通过";
    case "reject":
      return "驳回";
    case "withdraw":
      return "撤回";
    case "resubmit":
      return "重新提交";
    case "draft-submit":
      return "提交草稿";
    default:
      return action;
  }
}

/** 结算申请计价行草稿 → 请求体 lines。
 *  口径：行 amount 是「系数前」金额（amountTotal = Σ(ROUND(amount×coef/100)+bonus)，SettleLineStore），
 *  自动补=数量×单价，coef 由服务端再乘；不在此处预乘系数。bonus 带方向符号（奖+/罚−）。
 *  amountEdited = 实填金额（amountManual 且金额非空）；手填过但清空了回落自动值且不算人工覆盖（服务端同款现算口径）。
 *  combos = 该供应商组合池：命中带 comboId 的条目时同时上送 comboId 与三键；缺池/缺键回退旧三键。 */
export function linesToBody(
  lines: ApplyLineDraft[],
  combos?: readonly ComboEntry[],
  refPrice?: (comboKey: string) => string,
): Record<string, unknown>[] {
  return lines
    .filter((l) => l.combo !== "")
    .map((l) => {
      const hit = combos?.find((c) => c.key === l.combo);
      const { type, unit, stage } = hit ?? comboSplit(l.combo);
      const qty = l.qty.trim() === "" ? "" : decText(l.qty.trim());
      const coef = l.coef.trim() === "" ? 100 : Number(l.coef);
      const bonus = bonusTextOf(l.bonus, l.bonusDir);
      const manual = l.amountManual && l.amount.trim() !== "";
      const calc = settleLine({
        qty,
        price: l.price.trim(),
        amount: l.amount.trim(),
        amountEdited: manual,
        coef,
        bonus,
      });
      const amount = !manual && (qty === "" || calc.price === "") ? "" : calc.rawProduct;
      return {
        ...(hit?.comboId ? { comboId: hit.comboId } : {}),
        type,
        unit,
        stage,
        qty,
        price: calc.price,
        amount,
        coef,
        bonus,
        listPrice: refPrice ? refPrice(l.combo) : "",
        priceEdited: l.priceTouched,
        amountEdited: manual,
        note: l.note,
      };
    });
}
