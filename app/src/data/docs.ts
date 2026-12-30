import { defineStore } from "pinia";

import { apiGet } from "@/api/http";

/** 制度文档读行契约（形状=server KbFileRowView，行类型一一对应；keyword 服务端模糊筛 title/note）。 */

export interface KbFileItem {
  path: string;
  name: string;
  size: number;
  type: string;
}

export interface KbFileRow {
  id: string;
  title: string;
  cat: string;
  note: string;
  files: KbFileItem[];
  createdBy: string;
  createdAt: string;
  updatedAt: string;
}

function arr<T>(v: unknown): T[] {
  return Array.isArray(v) ? (v as T[]) : [];
}

export const useDocsStore = defineStore("docs", {
  state: () => ({
    rows: [] as KbFileRow[],
    keyword: "",
  }),
  actions: {
    /** 关键词搜索（服务端筛，不落缓存——每次关键词变化都重查；cat 暂不分筛，空串占位）。 */
    async search(keyword: string): Promise<void> {
      const k = keyword.trim();
      const d = await apiGet<{ rows?: KbFileRow[] | null }>(
        `/api/kbfiles?keyword=${encodeURIComponent(k)}&cat=`,
      );
      this.rows = arr<KbFileRow>(d.rows);
      this.keyword = k;
    },
  },
});
