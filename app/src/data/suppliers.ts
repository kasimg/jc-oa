import { defineStore } from "pinia";

import { apiGet } from "@/api/http";
import { SUPPLIER_STATES } from "@/biz/state-texts.gen";
import { EP } from "@/data/endpoints";

export interface SupplierOption {
  id: string;
  name: string;
  status: string;
}

interface RawSupplier {
  id?: string;
  name?: string;
  status?: string;
}

/** 供应商档案轻行（发起结算的选择池）。 */
export const useSupplierStore = defineStore("suppliers", {
  state: () => ({
    rows: [] as SupplierOption[],
    loaded: false,
  }),
  actions: {
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const d = await apiGet<{ rows?: RawSupplier[] | null }>(EP.supplier.list);
      if (d.rows) {
        this.rows = d.rows.map((r) => ({
          id: r.id ?? "",
          name: r.name ?? "",
          status: r.status ?? "",
        }));
      }
      this.loaded = true;
    },
    /** 发起结算/许可只认启用档案（服务端 SettleSupplierGate 同口径）。 */
    enabled(): SupplierOption[] {
      return this.rows.filter((s) => s.status === SUPPLIER_STATES.active && s.id !== "");
    },
  },
});
