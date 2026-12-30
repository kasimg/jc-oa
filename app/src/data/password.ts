import { defineStore } from "pinia";

import { apiPost } from "@/api/http";

/** 修改密码写口（ChangePasswordRequest：oldPassword/newPassword；弱密码闸在 server RE_PASSWORD）。
 *  成功后服务端重建会话主体（mustChangePassword 清除）；app 侧口径：登出回登录页（调用方负责 logout+reLaunch）。 */
export const usePasswordStore = defineStore("password", {
  state: () => ({}),
  actions: {
    async change(oldPassword: string, newPassword: string): Promise<void> {
      await apiPost("/api/auth/password", { oldPassword, newPassword });
    },
  },
});
