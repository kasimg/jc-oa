import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";

/** 请假自助读行与写端点契约（形状=server AttendanceLeaveBalanceView / AttendanceLeaveTypeView /
 *  ApprovalFormView / ApprovalStepView，行类型一一对应，不防御性改名）。
 *  假种名单源：attendance 域本表字典 GET /api/attendance/leave-types（读键登记见 data/dict.ts DICT_CODES.attendanceLeaveTypes）。 */

export interface LeaveBalanceRow {
  id: string;
  leaveType: number;
  leaveTypeText: string;
  statYear: number;
  grantedDays: number;
  usedDays: number;
  remainingDays: number;
  remark: string;
}

export interface LeaveTypeRow {
  code: number;
  name: string;
}

export interface LeaveRecordRow {
  id: string;
  formType: number;
  formTypeText: string;
  /** 1 审批中 / 2 已通过 / 3 已驳回 / 4 已撤销（statusText 服务端单源）。 */
  status: number;
  statusText: string;
  applicantName: string;
  reason: string;
  startDate: string;
  endDate: string;
  leaveType: number | null;
  startSlot: number | null;
  endSlot: number | null;
  undoReason: string;
  createdAt: string;
  durationHours: number | null;
  resubmitFromId: string | null;
}

export interface ApprovalStepRow {
  seq: number;
  approverName: string;
  /** 节点动作词面：已同意/已驳回，未处理给「未处理」（服务端 actionText 单源）。 */
  actionText: string;
  comment: string;
  actedAt: string;
  nodeKind: number;
  signModeText: string;
}

export interface LeaveDetail {
  form: LeaveRecordRow;
  steps: ApprovalStepRow[];
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

/** 写动作后可做的事（view 不下发动作键，按 form.status 推导：审批中可撤销、已驳回可重提，与 web 同口径）。 */
export function approvalActionLabel(action: string): string {
  switch (action) {
    case "withdraw":
      return "撤销";
    case "resubmit":
      return "重新提交";
    default:
      return action;
  }
}

export const useLeaveStore = defineStore("leave", {
  state: () => ({
    balances: [] as LeaveBalanceRow[],
    balancesLoaded: false,
    leaveTypes: [] as LeaveTypeRow[],
    typesLoaded: false,
    records: [] as LeaveRecordRow[],
    recordsLoaded: false,
  }),
  getters: {
    /** 假种名映射：字典未加载/无此码时回落「假种 N」，不让行裸码上屏。 */
    leaveTypeName: (s) => {
      return (code: number | null): string => {
        if (code == null) return "";
        return s.leaveTypes.find((t) => t.code === code)?.name ?? `假种 ${code}`;
      };
    },
  },
  actions: {
    /** 本人今年余额（year 缺省当前年；壳双层 rows：data.rows.rows）。 */
    async fetchBalances(force = false): Promise<void> {
      if (this.balancesLoaded && !force) return;
      const year = new Date().getFullYear();
      const d = await apiGet<{ rows?: { rows?: LeaveBalanceRow[] | null } | null }>(
        `/api/attendance/self/leave-balance?year=${year}`,
      );
      this.balances = arr<LeaveBalanceRow>(d.rows?.rows);
      this.balancesLoaded = true;
    },
    /** 假种字典（本域表字典，enabled 行照单全收；壳双层 rows）。 */
    async fetchLeaveTypes(force = false): Promise<void> {
      if (this.typesLoaded && !force) return;
      const d = await apiGet<{ rows?: { rows?: LeaveTypeRow[] | null } | null }>("/api/attendance/leave-types");
      this.leaveTypes = arr<LeaveTypeRow>(d.rows?.rows).filter((t) => typeof t.code === "number");
      this.typesLoaded = true;
    },
    /** 我的请假记录：审批域 formType=9 精确筛；size 100 覆盖年度量级（接口默认 20 不够）。 */
    async fetchRecords(force = false): Promise<void> {
      if (this.recordsLoaded && !force) return;
      const d = await apiGet<{ rows?: { rows?: LeaveRecordRow[] | null } | null }>(
        "/api/approval/mine?formType=9&size=100",
      );
      this.records = arr<LeaveRecordRow>(d.rows?.rows);
      this.recordsLoaded = true;
    },
    /** 单请假单详情（query id；data.rows = {form, steps}）。 */
    async detail(id: string): Promise<LeaveDetail> {
      const d = await apiGet<{ rows?: { form?: LeaveRecordRow; steps?: ApprovalStepRow[] | null } | null }>(
        `/api/approval/detail?id=${encodeURIComponent(id)}`,
      );
      if (d.rows?.form == null) throw new Error("单据不存在或已被移除");
      return { form: d.rows.form, steps: arr<ApprovalStepRow>(d.rows.steps) };
    },
    /** 撤销（审批中→已撤销，终局）：不写原因，拒因服务端原句上抛。 */
    async withdraw(id: string): Promise<void> {
      await apiPost("/api/approval/form/undo", { id });
      this.recordsLoaded = false;
      this.balancesLoaded = false;
    },
    /** 重提（已驳回→新单，formType 由后端取旧单）：请假扩展三列按原单内容原样重发。 */
    async resubmit(form: LeaveRecordRow): Promise<void> {
      await apiPost("/api/approval/form/resubmit", {
        id: form.id,
        reason: form.reason,
        startDate: form.startDate,
        endDate: form.endDate,
        ...(form.leaveType != null ? { leaveType: form.leaveType } : {}),
        ...(form.startSlot != null ? { startSlot: form.startSlot } : {}),
        ...(form.endSlot != null ? { endSlot: form.endSlot } : {}),
      });
      this.recordsLoaded = false;
    },
  },
});
