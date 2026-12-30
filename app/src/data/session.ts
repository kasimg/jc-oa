import { defineStore } from "pinia";

import { apiBaseUrl, apiGet, apiPost } from "@/api/http";
import { useCustomerStore } from "@/data/customers";
import { useMessageStore } from "@/data/messages";
import { useProjectStore } from "@/data/projects";
import { useSettleStore } from "@/data/settle";
import { useSupplierStore } from "@/data/suppliers";
import { EP } from "@/data/endpoints";

/** POST /api/auth/login 的 data（契约 §1-A）。 */
interface LoginPayload {
  id: string;
  username: string;
  nickname: string;
  mustChangePassword: boolean;
  permissions: string[];
}

/** GET /api/sysadmin/me 中 app 消费的子集（role.can 已剥 act: 前缀，与 web 同口径）。 */
interface MePayload {
  user?: { username?: string; displayName?: string };
  role?: { code?: string; name?: string; can?: string[] };
}

/** 账号作用域的列表缓存：换号/退出必须清空。
 *  各 store 的 fetch 见 loaded=true 就早退，不清会把上一个账号拉到的行当成本账号数据展示
 *  （2026-10-31 真机实证：admin 退出后员工登录、未下拉刷新时看到 admin 的 16 条项目）。
 *  字典/人员目录是组织级公共数据，保持缓存不清（换号不闪）。 */
function resetAccountCaches(): void {
  useCustomerStore().$reset();
  useMessageStore().$reset();
  useProjectStore().$reset();
  useSettleStore().$reset();
  useSupplierStore().$reset();
}

export const useSessionStore = defineStore("session", {
  state: () => ({
    loggedIn: false,
    name: "",
    account: "",
    role: "",
    can: [] as string[],
  }),
  actions: {
    /** 权限点判定（页面按钮显隐用；越权的最终闸在服务端）。 */
    hasPoint(point: string): boolean {
      return this.can.includes(point);
    },
    /** 多点任一：推进按钮这类「多个目标态权限点都行」的判定。 */
    hasAnyPoint(points: string[]): boolean {
      return points.some((p) => this.can.includes(p));
    },
    /** 当前接口地址（「我的」页展示；视图层不直连 api 模块）。 */
    apiBase(): string {
      return apiBaseUrl();
    },
    async login(username: string, password: string): Promise<void> {
      // 401 过期重登时上一段会话的列表还在内存里，先清再拉
      resetAccountCaches();
      const payload = await apiPost<LoginPayload>(EP.auth.login, { username, password });
      if (payload.mustChangePassword) {
        throw new Error("请先在网页端修改初始密码，再来登录 App");
      }
      const me = await apiGet<MePayload>(EP.session.me);
      const roleName = me.role?.name ?? "";
      if (me.role?.code === "supplier" || roleName === "供应商") {
        // 供应商侧环节不在 app（拍板 Q3）：清掉刚建的会话，留在登录页。
        try {
          await apiPost(EP.auth.logout, {});
        } catch {
          // 登出失败不拦提示
        }
        throw new Error("供应商账号请使用网页门户办理");
      }
      this.loggedIn = true;
      this.name = me.user?.displayName ?? payload.nickname ?? username;
      this.account = me.user?.username ?? username;
      this.role = roleName;
      // 权限点取并集: role.can 只装角色功能点 (approval_staff 这类角色恒空), 登录响应的
      // permissions 才是服务端实际执行的逐用户并集 (含 checkin.punch.self 等业务点)
      const roleCan = Array.isArray(me.role?.can) ? me.role.can.map((p) => String(p)) : [];
      this.can = Array.from(new Set([...(payload.permissions ?? []), ...roleCan]));
    },
    async logout(): Promise<void> {
      try {
        await apiPost(EP.auth.logout, {});
      } finally {
        this.loggedIn = false;
        this.name = "";
        this.account = "";
        this.role = "";
        this.can = [];
        resetAccountCaches();
      }
    },
  },
});
