import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";

/** 工资条自助读行与写端点契约（形状=server PayrollSelfSlipsReadResult.SelfSlipRow，行类型一一对应）。
 *  状态文案 confirmStatusText 服务端单源；语义色见 biz/payslip。 */

export interface SlipItemView {
  itemId: string;
  itemName: string;
  amount: number;
}

export interface SlipRow {
  id: string;
  batchId: string;
  statYear: number;
  statMonth: number;
  grossAmount: number;
  taxAmount: number;
  netAmount: number;
  items: SlipItemView[];
  /** 0 未确认 / 1 已确认 / 2 有异议（confirmStatusText 词面服务端单源）。 */
  confirmStatus: number;
  confirmStatusText: string;
  feedbackText: string;
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

export const usePayslipsStore = defineStore("payslips", {
  state: () => ({
    slips: [] as SlipRow[],
    loaded: false,
  }),
  actions: {
    /** 本人已发送批次的工资条（年月倒序服务端保证；data.rows 直接是行数组）。 */
    async fetchSlips(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const d = await apiGet<{ rows?: SlipRow[] | null }>("/api/payroll/self/slips");
      this.slips = arr<SlipRow>(d.rows);
      this.loaded = true;
    },
    /** 确认签收：服务端 0/2→1 幂等；返回体不含行，本地行置已确认（词面对齐 PayrollSlipConfirmStatusEnum）。 */
    async confirm(id: string): Promise<void> {
      await apiPost("/api/payroll/self/slip/confirm", { id });
      const row = this.slips.find((s) => s.id === id);
      if (row != null) {
        row.confirmStatus = 1;
        row.confirmStatusText = "已确认";
        row.feedbackText = "";
      }
    },
  },
});
