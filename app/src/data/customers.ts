import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";
import { nameList } from "@/biz/format";
import { CUSTOMER_STATES } from "@/biz/state-texts.gen";
import type { CustomerStatus } from "@/biz/states";
import { invoiceIsBlank } from "@/biz/validators";
import { EP } from "@/data/endpoints";

export interface CustInvoice {
  title: string;
  taxNo: string;
  tel: string;
  bank: string;
  acct: string;
  addr: string;
  mail: string;
}

export interface CustContact {
  id: string;
  name: string;
}

export interface Customer {
  id: string;
  code: string;
  name: string;
  short: string;
  industry: string[];
  bizOwners: string[];
  contact: string;
  phone: string;
  contacts: CustContact[];
  status: CustomerStatus;
  note: string;
  createdAt: string;
  invoices: CustInvoice[];
}

export type CustomerDraft = {
  id: string;
  name: string;
  code: string;
  short: string;
  industry: string[];
  bizOwners: string[];
  status: CustomerStatus;
  note: string;
  invoices: CustInvoice[];
};

interface RawCustomer {
  id?: string;
  code?: string;
  name?: string;
  short?: string;
  industry?: string;
  bizOwners?: string | string[];
  bizOwner?: string;
  contact?: string;
  phone?: string;
  contacts?: { id?: string; name?: string }[];
  status?: string;
  note?: string;
  createdAt?: string;
  invoices?: CustInvoice[];
}

export function emptyInvoice(): CustInvoice {
  return { title: "", taxNo: "", tel: "", bank: "", acct: "", addr: "", mail: "" };
}

function blank(v: unknown): string {
  return v == null ? "" : String(v);
}

/** 后端行 → app Customer：逐字段映射不整行 assign；industry 库内逗号串，bizOwners 收逗号串/数组/缺键三形态。 */
export function rowToCustomer(raw: RawCustomer): Customer {
  const industryText = blank(raw.industry);
  return {
    id: blank(raw.id),
    code: blank(raw.code),
    name: blank(raw.name),
    short: blank(raw.short),
    industry: industryText === "" ? [] : industryText.split(",").filter((s) => s !== ""),
    bizOwners: nameList(raw.bizOwners, raw.bizOwner),
    contact: blank(raw.contact),
    phone: blank(raw.phone),
    contacts: (raw.contacts ?? []).map((c) => ({ id: blank(c.id), name: blank(c.name) })),
    status: raw.status === CUSTOMER_STATES.disabled ? CUSTOMER_STATES.disabled : CUSTOMER_STATES.active,
    note: blank(raw.note),
    createdAt: blank(raw.createdAt),
    invoices: (raw.invoices ?? []).map((i) => ({ ...emptyInvoice(), ...i })),
  };
}

export const useCustomerStore = defineStore("customers", {
  state: () => ({
    rows: [] as Customer[],
    loaded: false,
    loading: false,
    /** 服务端整键不发 (rows=null) = 当前角色无客户数据权限；与「有权限但库里没数据」分开 */
    denied: false,
  }),
  actions: {
    /** 列表全量（接口无服务端分页，与 web 同口径）。rows=null 必须清空:
     *  留着上一个账号的行 = 换号后把别人的客户当自己的展示（2026-10-31 真机实证 P0）。 */
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      this.loading = true;
      try {
        const d = await apiGet<{ rows?: RawCustomer[] | null }>(EP.customer.list);
        this.denied = d.rows == null;
        this.rows = (d.rows ?? []).map(rowToCustomer);
        this.loaded = true;
      } finally {
        this.loading = false;
      }
    },
    find(id: string): Customer | undefined {
      return this.rows.find((c) => c.id === id);
    },
    apply(row: Customer): void {
      const i = this.rows.findIndex((c) => c.id === row.id);
      if (i >= 0) this.rows.splice(i, 1, row);
      else this.rows.unshift(row);
    },
    /** 新增/编辑合一：id 空串=新增；开票空白行摈弃不落库；返回落库后的行（新增跳详情要用返回的真 id）。 */
    async save(draft: CustomerDraft): Promise<Customer> {
      const row = await apiPost<RawCustomer | null>(EP.customer.save, {
        id: draft.id,
        name: draft.name.trim(),
        code: draft.code.trim(),
        short: draft.short.trim() !== "" ? draft.short.trim() : draft.name.trim(),
        industry: draft.industry,
        bizOwners: draft.bizOwners,
        bizOwner: draft.bizOwners[0] ?? "",
        status: draft.status,
        note: draft.note.trim(),
        invoices: draft.invoices.filter((i) => !invoiceIsBlank(i)),
      });
      if (!row) throw new Error("客户不存在或已删除");
      const saved = rowToCustomer(row);
      this.apply(saved);
      return saved;
    },
    /** 停用/启用（没有删除）。 */
    async setStatus(id: string, status: CustomerStatus): Promise<void> {
      const row = await apiPost<RawCustomer | null>(EP.customer.status, { id, status });
      if (!row) throw new Error("客户不存在或已删除");
      this.apply(rowToCustomer(row));
    },
  },
});
