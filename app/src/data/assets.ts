import { defineStore } from "pinia";

import { apiGet } from "@/api/http";

/** 我的资产读行契约（形状=server AssetItemView / AssetLogView，行类型一一对应）。
 *  台账不出状态/持有人键：由 biz/assetState 从流转记录现算（老系统 app/web 同口径移植）。 */

export interface AssetItemRow {
  id: string;
  name: string;
  org: string;
  cat: string;
  sn: string;
  model: string;
  dept: string;
  project: string;
  projectName: string;
  place: string;
  buyOn: string;
  price: number | string;
  lease: boolean | null;
  consumable: boolean | null;
  leaseTo: string;
  useTo: string;
  note: string;
  at: string;
  by: string;
}

/** 流转行（kind 是中文动作词面，AssetKindEnum 转换后下发；logs 由创建时间倒序下发，现算时按发生时间升序重排）。 */
export interface AssetLogRow {
  id: string;
  assetId: string;
  kind: string;
  who: string;
  at: string;
  note: string;
  by: string;
  dueOn: string;
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

export const useAssetsStore = defineStore("assets", {
  state: () => ({
    items: [] as AssetItemRow[],
    logs: [] as AssetLogRow[],
    loaded: false,
  }),
  actions: {
    /** 台账 + 流转两读口并发（无参数，身份会话反查；壳 {rows, hiddenColumns}）。 */
    async fetchAssets(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const [di, dl] = await Promise.all([
        apiGet<{ rows?: AssetItemRow[] | null }>("/api/assetItems"),
        apiGet<{ rows?: AssetLogRow[] | null }>("/api/assetLogs"),
      ]);
      this.items = arr<AssetItemRow>(di.rows);
      this.logs = arr<AssetLogRow>(dl.rows);
      this.loaded = true;
    },
  },
});
