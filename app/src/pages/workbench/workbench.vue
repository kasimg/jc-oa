<script setup lang="ts">
import { computed } from "vue";

import { useSessionStore } from "@/data/session";
import { showHint } from "@/data/feedback";

const session = useSessionStore();

interface Tile {
  key: string;
  label: string;
  char: string;
  tone: "primary" | "success" | "warning" | "danger";
  url?: string;
  ready: boolean;
}

/** 工作台宫格：ready=false 的入口是后续刀的位子，点了明说，不藏也不假装。 */
const tiles: Tile[] = [
  { key: "checkin", label: "打卡", char: "卡", tone: "primary", url: "/pages/checkin/checkin", ready: true },
  { key: "customers", label: "客户", char: "客", tone: "primary", url: "/pages/customers/customers", ready: true },
  { key: "projects", label: "项目", char: "项", tone: "success", url: "/pages/projects/projects", ready: true },
  { key: "settle", label: "结算管理", char: "结", tone: "primary", url: "/pages/settles/settles", ready: true },
  { key: "bills", label: "结算单", char: "单", tone: "success", url: "/pages/bills/bills", ready: true },
  { key: "urges", label: "催办记录", char: "催", tone: "warning", url: "/pages/urges/urges", ready: true },
  { key: "settle-new", label: "发起结算", char: "发", tone: "danger", url: "/pages/settle-apply-form/settle-apply-form", ready: true },
  // 工作汇报 (V203): 全员填报不设点闸 (任务中心口径), 无权限显隐 —— app 会话不读菜单键
  { key: "workreport", label: "工作汇报", char: "汇", tone: "primary", url: "/pages/work-report-form/work-report-form", ready: true },

  // 我的任务 (V219 基地任务): tab=mine 当事人视图, 无点闸 (在册成员即入口)
  { key: "mytasks", label: "我的任务", char: "任", tone: "success", url: "/pages/my-tasks/my-tasks", ready: true },

  // 审批中心 (审批线刀2): hros_approval 域 app 入口, 列表/详情只读先行, 发起与动作随后续切片
  { key: "approvals", label: "审批中心", char: "批", tone: "primary", url: "/pages/approvals/approvals", ready: true },
];

const greeting = computed(() => (session.name !== "" ? `你好，${session.name}` : "嘉创 OA"));

function tap(tile: Tile): void {
  if (!tile.ready || tile.url == null) {
    showHint("该功能随后续版本上线");
    return;
  }
  uni.navigateTo({ url: tile.url });
}
</script>

<template>
  <view class="wb">
    <text class="wb__hi">{{ greeting }}</text>
    <view class="wb__grid">
      <view
        v-for="tile in tiles"
        :key="tile.key"
        class="wb__tile"
        :class="{ 'wb__tile--off': !tile.ready }"
        hover-class="wb__tile--hover"
        :hover-start-time="40"
        @click="tap(tile)"
      >
        <view class="wb__char" :class="`wb__char--${tile.tone}`">
          <text class="wb__char-text">{{ tile.char }}</text>
        </view>
        <text class="wb__label">{{ tile.label }}</text>
      </view>
    </view>
  </view>
</template>

<style scoped>
.wb {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.wb__hi {
  font-size: 44rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  margin: 16rpx 4rpx 32rpx;
}

.wb__grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 20rpx;
}

.wb__tile {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 14rpx;
  padding: 28rpx 8rpx 24rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
}

.wb__tile--off {
  opacity: 0.45;
}

.wb__tile--hover {
  transform: scale(0.97);
}

.wb__char {
  width: 84rpx;
  height: 84rpx;
  border-radius: var(--oa-radius-tile);
  display: flex;
  align-items: center;
  justify-content: center;
}

.wb__char-text {
  font-size: 36rpx;
  font-weight: 600;
}

.wb__char--primary {
  background-color: var(--oa-tint-primary);
}
.wb__char--primary .wb__char-text {
  color: var(--oa-color-primary);
}

.wb__char--success {
  background-color: var(--oa-tint-success);
}
.wb__char--success .wb__char-text {
  color: var(--oa-color-success);
}

.wb__char--warning {
  background-color: var(--oa-tint-warning);
}
.wb__char--warning .wb__char-text {
  color: var(--oa-color-warning);
}

.wb__char--danger {
  background-color: var(--oa-tint-danger);
}
.wb__char--danger .wb__char-text {
  color: var(--oa-color-danger);
}

.wb__label {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>
