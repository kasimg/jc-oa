import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";
import { EP } from "@/data/endpoints";

/** 站内信行（GET /api/messages 的 rows；形状=web data/messages.ts 的 Msg）。 */
export interface Msg {
  id: number | string;
  type: string;
  title: string;
  body: string;
  link: string;
  to?: string[];
  at: string;
  createdAt: string;
  read: boolean;
}

export const TAB_MESSAGE_INDEX = 1;

export const useMessageStore = defineStore("messages", {
  state: () => ({
    rows: [] as Msg[],
    loaded: false,
  }),
  getters: {
    unreadCount: (state) => state.rows.filter((m) => !m.read).length,
  },
  actions: {
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const d = await apiGet<{ rows?: Msg[] | null }>(EP.msg.list);
      if (d.rows) this.rows = d.rows;
      this.loaded = true;
    },
    /** 单条已读（幂等；他人/不存在 {updated:0} 也算成功）。 */
    async readOne(id: number | string): Promise<void> {
      await apiPost(EP.msg.read, { id });
      const row = this.rows.find((m) => m.id === id);
      if (row != null) row.read = true;
    },
    async readAll(): Promise<void> {
      await apiPost(EP.msg.readAll, {});
      for (const m of this.rows) m.read = true;
    },
  },
});

/** 消息 tab 红点（原生 tabbar badge；index 固定 1=消息）。 */
export function syncMessageBadge(count: number): void {
  if (count > 0) {
    uni.setTabBarBadge({ index: TAB_MESSAGE_INDEX, text: String(Math.min(count, 99)) });
  } else {
    uni.removeTabBarBadge({ index: TAB_MESSAGE_INDEX });
  }
}

/** 待办 tab 红点（index 0=待办，按 my-tasks 的 pending 数）。 */
export function syncTodoBadge(count: number): void {
  if (count > 0) {
    uni.setTabBarBadge({ index: 0, text: String(Math.min(count, 99)) });
  } else {
    uni.removeTabBarBadge({ index: 0 });
  }
}
