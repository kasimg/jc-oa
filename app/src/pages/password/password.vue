<script setup lang="ts">
import { computed, shallowRef } from "vue";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import { PASSWORD_RULE_TEXT, passwordIssues } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { unbindPush } from "@/data/push";
import { usePasswordStore } from "@/data/password";
import { useSessionStore } from "@/data/session";

const store = usePasswordStore();
const session = useSessionStore();

const oldPassword = shallowRef("");
const newPassword = shallowRef("");
const confirm = shallowRef("");
const submitting = shallowRef(false);

/** 客户端预检过才亮提交钮（弱密码最终闸在服务端 RE_PASSWORD，前后端文案逐字同）。 */
const canSubmit = computed(
  () =>
    passwordIssues({
      oldPassword: oldPassword.value,
      newPassword: newPassword.value,
      confirm: confirm.value,
    }) === "" && !submitting.value,
);

async function submit(): Promise<void> {
  const issue = passwordIssues({
    oldPassword: oldPassword.value,
    newPassword: newPassword.value,
    confirm: confirm.value,
  });
  if (issue !== "") {
    showHint(issue);
    return;
  }
  try {
    submitting.value = true;
    await submitWithToast("已修改密码", async () => {
      await store.change(oldPassword.value, newPassword.value);
      // 成功后按 app 口径登出回登录页（对齐 App.vue 401 处理的 reLaunch 同式），推送先解绑。
      unbindPush();
      await session.logout();
    });
    uni.reLaunch({ url: "/pages/login/login" });
  } catch {
    // 失败原因已由写反馈出口提示，留在本页
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <view class="pwd">
    <BizCard class="pwd__card">
      <wd-input v-model="oldPassword" placeholder="原密码" show-password />
      <wd-input v-model="newPassword" placeholder="新密码" show-password />
      <wd-input v-model="confirm" placeholder="确认新密码" show-password />
      <text class="pwd__rule">{{ PASSWORD_RULE_TEXT }}</text>
      <BizButton block :disabled="!canSubmit" :loading="submitting" @click="submit">确认修改</BizButton>
      <text class="pwd__hint">修改成功后需要重新登录</text>
    </BizCard>
  </view>
</template>

<style scoped>
.pwd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.pwd__card {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
  margin-top: 16rpx;
}

.pwd__rule {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.pwd__hint {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  text-align: center;
}
</style>
