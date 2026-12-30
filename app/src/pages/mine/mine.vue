<script setup lang="ts">
import { computed, shallowRef } from "vue";

import BizButton from "@/components/BizButton.vue";
import EmptyState from "@/components/EmptyState.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaSheet from "@/components/OaSheet.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { appVersionText } from "@/biz/format";
import { suppressAutoLogin } from "@/data/credentials";
import { submitWithToast } from "@/data/feedback";
import { useDirectoryStore } from "@/data/directory";
import { unbindPush } from "@/data/push";
import { useSessionStore } from "@/data/session";
import { versionCode, versionName } from "@/manifest.json";

const session = useSessionStore();
const directory = useDirectoryStore();

const appVersion = appVersionText(versionName, versionCode);

const avatarChar = computed(() => (session.name !== "" ? session.name.slice(0, 1) : "嘉"));
const isSupplierLike = computed(() => session.role === "供应商");
const showLogout = shallowRef(false);
const loggingOut = shallowRef(false);

interface Tile {
  key: string;
  label: string;
  char: string;
  tone: "primary" | "success" | "warning" | "danger";
  url: string;
}

/** 员工服务宫格：入口键照 workbench 汉字色块 tile 语言（单汉字 + 四 tone）。 */
const tiles: Tile[] = [
  { key: "attendance", label: "考勤", char: "勤", tone: "primary", url: "/pages/attendance/attendance" },
  { key: "leave", label: "请假申请", char: "假", tone: "primary", url: "/pages/leave/leave" },
  { key: "payslips", label: "工资条", char: "薪", tone: "success", url: "/pages/payslips/payslips" },
  { key: "assets", label: "我的资产", char: "资", tone: "warning", url: "/pages/assets/assets" },
  { key: "docs", label: "制度文档", char: "制", tone: "danger", url: "/pages/docs/docs" },
  { key: "password", label: "修改密码", char: "密", tone: "primary", url: "/pages/password/password" },
];

const showHr = shallowRef(false);

/** 人事/行政联系人：roleName 含「人事/行政」即入选（displayName 去重）。 */
const hrRows = computed(() => {
  const hit = directory.rows.filter((r) => {
    const roleName = r.roleName ?? "";
    return roleName.includes("人事") || roleName.includes("行政");
  });
  const seen = new Set<string>();
  const out: { name: string; roleName: string }[] = [];
  for (const r of hit) {
    const name = r.displayName;
    if (name === "" || seen.has(name)) continue;
    seen.add(name);
    out.push({ name, roleName: r.roleName ?? "" });
  }
  return out;
});

function tap(tile: Tile): void {
  uni.navigateTo({ url: tile.url });
}

function goPassword(): void {
  uni.navigateTo({ url: "/pages/password/password" });
}

function openHr(): void {
  showHr.value = true;
  directory.fetch(false).catch(() => {
    // 读失败按空态提示（联系人非关键路径，不打扰）
    directory.rows = [];
  });
}

async function doLogout(): Promise<void> {
  try {
    loggingOut.value = true;
    unbindPush();
    await submitWithToast("已退出", () => session.logout());
    suppressAutoLogin(); // 退出后停驻登录页；记住的账密保留（拍板 Q2），下次冷启恢复自动登
    showLogout.value = false;
    uni.reLaunch({ url: "/pages/login/login" });
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    loggingOut.value = false;
  }
}
</script>

<template>
  <view class="mine">
    <view class="mine__head">
      <view class="mine__avatar">
        <text class="mine__avatar-text">{{ avatarChar }}</text>
      </view>
      <view class="mine__who">
        <text class="mine__name">{{ session.name !== "" ? session.name : "未登录" }}</text>
        <text class="mine__role">{{ session.role !== "" ? session.role : " " }}</text>
      </view>
    </view>

    <SectionHeader title="员工服务" />
    <view class="mine__grid">
      <view
        v-for="tile in tiles"
        :key="tile.key"
        class="mine__tile"
        hover-class="mine__tile--hover"
        :hover-start-time="40"
        @click="tap(tile)"
      >
        <view class="mine__char" :class="`mine__char--${tile.tone}`">
          <text class="mine__char-text">{{ tile.char }}</text>
        </view>
        <text class="mine__tile-label">{{ tile.label }}</text>
      </view>
    </view>

    <view class="mine__panel">
      <view
        class="mine__entry"
        hover-class="mine__entry--hover"
        :hover-start-time="40"
        @click="goPassword"
      >
        <text class="mine__entry-label">账号与安全</text>
        <wd-icon name="arrow-right" custom-class="mine__entry-icon" />
      </view>
      <view class="mine__entry" hover-class="mine__entry--hover" :hover-start-time="40" @click="openHr">
        <text class="mine__entry-label">联系人事</text>
        <wd-icon name="arrow-right" custom-class="mine__entry-icon" />
      </view>
      <view class="mine__kv">
        <text class="mine__kv-label">账号</text>
        <text class="mine__kv-value">{{ session.account !== "" ? session.account : "—" }}</text>
      </view>
      <view class="mine__kv">
        <text class="mine__kv-label">接口地址</text>
        <text class="mine__kv-value">{{ session.apiBase() }}</text>
      </view>
      <view class="mine__kv">
        <text class="mine__kv-label">版本</text>
        <text class="mine__kv-value">{{ appVersion }}</text>
      </view>
    </view>

    <view v-if="isSupplierLike" class="mine__warn">
      <text class="mine__warn-text">供应商账号的操作在网页门户完成</text>
    </view>

    <BizButton variant="danger-plain" block class="mine__logout" @click="showLogout = true">退出登录</BizButton>

    <OaSheet v-model:show="showHr" title="联系人事">
      <wd-loading v-if="!directory.loaded && hrRows.length === 0" class="mine__hr-loading" />
      <EmptyState
        v-else-if="hrRows.length === 0"
        text="未找到人事/行政联系人"
        hint="请联系管理员维护通讯录角色"
      />
      <view v-for="r in hrRows" :key="r.name" class="mine__hr-row">
        <text class="mine__hr-name">{{ r.name }}</text>
        <text class="mine__hr-role">{{ r.roleName }}</text>
      </view>
    </OaSheet>

    <OaDialog
      v-model:show="showLogout"
      title="退出登录"
      content="确定退出当前账号？"
      confirm-text="确认退出"
      danger
      :loading="loggingOut"
      @confirm="doLogout"
    />
  </view>
</template>

<style scoped>
.mine {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.mine__head {
  display: flex;
  align-items: center;
  gap: 28rpx;
  padding: 40rpx 8rpx 8rpx;
}

.mine__avatar {
  width: 120rpx;
  height: 120rpx;
  border-radius: 50%;
  background: var(--oa-grad-primary);
  display: flex;
  align-items: center;
  justify-content: center;
  flex: none;
}

.mine__avatar-text {
  font-size: 48rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
}

.mine__who {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.mine__name {
  font-size: 38rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.mine__role {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.mine__grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20rpx;
}

.mine__tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14rpx;
  padding: 28rpx 8rpx 24rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
}

.mine__tile--hover {
  transform: scale(0.97);
}

.mine__char {
  width: 84rpx;
  height: 84rpx;
  border-radius: var(--oa-radius-tile);
  display: flex;
  align-items: center;
  justify-content: center;
}

.mine__char-text {
  font-size: 36rpx;
  font-weight: 600;
}

.mine__char--primary {
  background-color: var(--oa-tint-primary);
}

.mine__char--primary .mine__char-text {
  color: var(--oa-color-primary);
}

.mine__char--success {
  background-color: var(--oa-tint-success);
}

.mine__char--success .mine__char-text {
  color: var(--oa-color-success);
}

.mine__char--warning {
  background-color: var(--oa-tint-warning);
}

.mine__char--warning .mine__char-text {
  color: var(--oa-color-warning);
}

.mine__char--danger {
  background-color: var(--oa-tint-danger);
}

.mine__char--danger .mine__char-text {
  color: var(--oa-color-danger);
}

.mine__tile-label {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.mine__panel {
  margin-top: 28rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.mine__entry {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24rpx;
  padding: 24rpx 0;
}

.mine__entry--hover {
  opacity: 0.7;
}

.mine__entry + .mine__entry,
.mine__entry + .mine__kv,
.mine__kv + .mine__entry,
.mine__kv + .mine__kv {
  border-top: 2rpx solid var(--oa-color-line);
}

.mine__entry-label {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.mine__entry-icon {
  font-size: 28rpx;
  color: var(--oa-color-text-disabled);
}

.mine__kv {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 24rpx;
  padding: 24rpx 0;
}

.mine__kv-label {
  font-size: 26rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}

.mine__kv-value {
  font-size: 26rpx;
  color: var(--oa-color-text);
  word-break: break-all;
  text-align: right;
}

.mine__hr-loading {
  margin: 40rpx auto;
}

.mine__hr-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
  padding: 20rpx 8rpx;
}

.mine__hr-row + .mine__hr-row {
  border-top: 2rpx solid var(--oa-color-line);
}

.mine__hr-name {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.mine__hr-role {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.mine__warn {
  margin-top: 24rpx;
  padding: 20rpx 28rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-tint-warning);
}

.mine__warn-text {
  font-size: 24rpx;
  color: var(--oa-color-warning);
}

.mine__logout {
  margin-top: auto;
}
</style>
