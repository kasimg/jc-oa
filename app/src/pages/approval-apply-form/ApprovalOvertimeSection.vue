<script setup lang="ts">
import { computed } from "vue";

import { outingDurationText, overtimeDurationHours } from "@/biz/approval";

/**
 * 发起表单·加班字段区（页面私有件，镜像 web ApprovalOvertimeFields）：开始/结束时刻选填 +
 * 只读加班时长（同日开始/结束时刻直差；两端齐才出值否则「—」，倒挂也「—」）。
 * ext 键经 v-model 回写父页（提交/ext 拼装仍由父页统一）。本件因页面顶 800 行闸拆出。
 */
const startTime = defineModel<string>("startTime", { required: true });
const endTime = defineModel<string>("endTime", { required: true });

const overtimeDurationDisplay = computed(() =>
  outingDurationText(overtimeDurationHours(startTime.value, endTime.value)));
</script>

<template>
  <view>
    <view class="aaf__time-row">
      <view class="aaf__time-cell">
        <wd-datetime-picker v-model="startTime" type="time" label="开始时刻" />
      </view>
      <view class="aaf__time-cell">
        <wd-datetime-picker v-model="endTime" type="time" label="结束时刻" />
      </view>
    </view>
    <view class="aaf__static">
      <text class="aaf__static-label">加班时长</text>
      <text class="aaf__static-val">{{ overtimeDurationDisplay }}</text>
    </view>
  </view>
</template>

<style scoped>
.aaf__time-row {
  display: flex;
  align-items: center;
  gap: 12rpx;
}

.aaf__time-cell {
  flex: 1;
  min-width: 0;
}

.aaf__static {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 26rpx 0;
}

.aaf__static-label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.aaf__static-val {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}
</style>
