<script setup lang="ts">
import { onLoad } from "@dcloudio/uni-app";
import { computed, onMounted, shallowRef } from "vue";

import { REDIRECT_KEY, redirectTargetOf, type RedirectTarget } from "@/biz/loginRedirect";
import { canSubmitLogin } from "@/biz/validators";
import BizButton from "@/components/BizButton.vue";
import {
  clearRememberedLogin,
  isAutoLoginSuppressed,
  loadRememberedLogin,
  resetAutoLoginSuppress,
  saveRememberedLogin,
} from "@/data/credentials";
import { submitWithToast } from "@/data/feedback";
import { bindPush } from "@/data/push";
import { useSessionStore } from "@/data/session";

// vue-best-practices 约定：原始值一律 shallowRef
const username = shallowRef("");
const password = shallowRef("");
const submitting = shallowRef(false);
const remember = shallowRef(true);
/** 登录回跳目标（2026-11-07 B6b）：401 出口带来的 redirect 参数，只认 pages.json 登记页；无/不合格 = 照旧落待办 */
const backTo = shallowRef<RedirectTarget | null>(null);

const session = useSessionStore();
const canSubmit = computed(() => canSubmitLogin(username.value, password.value) && !submitting.value);

onLoad((query) => {
  backTo.value = redirectTargetOf(query?.[REDIRECT_KEY]);
});

/**
 * 登录后去处：tabBar 目标直接 switchTab（tab 页不收参数）；其它目标先 switchTab 落待办再 navigateTo ——
 * 登录页随 switchTab 关闭，目标页「返回」落回待办。不用 reLaunch/redirectTo 直达：uni App 端 reLaunch
 * 打开的页记为退出页（无返回钮、返回键直接退 App），redirectTo 后栈里只剩它（返回钮点了没反应），
 * 两者都会把人困在详情页（uni-app-plus initRouteOptions 的 isQuit 判定）。
 */
function enterApp(): void {
  const target = backTo.value;
  if (target?.tab === true) {
    uni.switchTab({ url: target.url });
    return;
  }
  uni.switchTab({
    url: "/pages/todo/todo",
    success: () => {
      if (target !== null) uni.navigateTo({ url: target.url });
    },
  });
}

/** 登录并进入（有回跳目标回原页，否则进待办）；成功返回 true，失败原因已由写反馈出口提示、留在登录页。 */
async function doLogin(account: string, secret: string): Promise<boolean> {
  submitting.value = true;
  try {
    await submitWithToast("已登录", () => session.login(account, secret));
    bindPush();
    enterApp();
    return true;
  } catch {
    return false;
  } finally {
    submitting.value = false;
  }
}

async function submit(): Promise<void> {
  if (!canSubmit.value) {
    return;
  }
  const account = username.value.trim();
  if (await doLogin(account, password.value)) {
    if (remember.value) {
      saveRememberedLogin({ account, password: password.value });
    } else {
      clearRememberedLogin();
    }
    resetAutoLoginSuppress();
  }
}

onMounted(() => {
  // 自动登录（拍板 Q2）：有记住的账密就静默登录；「退出登录」压制后不自动登，停在登录页等手动。
  if (isAutoLoginSuppressed()) {
    return;
  }
  const saved = loadRememberedLogin();
  if (saved == null) {
    return;
  }
  username.value = saved.account;
  password.value = saved.password;
  remember.value = true;
  void doLogin(saved.account, saved.password);
});
</script>

<template>
  <view class="login">
    <text class="login-title">嘉创 OA</text>
    <text class="login-subtitle">移动办公</text>
    <view class="login-form">
      <wd-input v-model="username" placeholder="账号" clearable />
      <wd-input v-model="password" placeholder="密码" show-password />
      <wd-checkbox v-model="remember">记住密码</wd-checkbox>
      <BizButton block :disabled="!canSubmit" @click="submit">
        {{ submitting ? "登录中…" : "登录" }}
      </BizButton>
    </view>
  </view>
</template>

<style scoped>
.login {
  display: flex;
  flex-direction: column;
  justify-content: center;
  min-height: 100vh;
  padding: 0 var(--oa-space-page);
  background-color: var(--oa-color-bg);
}

.login-title {
  font-size: 56rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.login-subtitle {
  margin-top: 8rpx;
  font-size: 28rpx;
  color: var(--oa-color-text-secondary);
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
  margin-top: 64rpx;
  padding: var(--oa-space-page);
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
}
</style>
