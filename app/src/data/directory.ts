import { defineStore } from "pinia";

import { apiGet } from "@/api/http";
import { EP } from "@/data/endpoints";

export interface DirectoryRow {
  username: string;
  displayName: string;
  role?: string;
  roleName?: string;
}

export const useDirectoryStore = defineStore("directory", {
  state: () => ({
    rows: [] as DirectoryRow[],
    loaded: false,
  }),
  actions: {
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const d = await apiGet<DirectoryRow[] | null>(EP.directory);
      this.rows = Array.isArray(d) ? d : [];
      this.loaded = true;
    },
    /** 人员候选（显示名去重，拼音序）：负责人/商务负责人的池 = 通讯录全员（UI1/UI5 口径）。 */
    displayNames(): string[] {
      return [...new Set(this.rows.map((r) => r.displayName).filter((n) => n !== ""))].sort((a, b) =>
        a.localeCompare(b, "zh"),
      );
    },
  },
});
