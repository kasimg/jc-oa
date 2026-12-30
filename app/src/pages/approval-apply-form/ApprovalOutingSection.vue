<script setup lang="ts">
import { computed } from "vue";

import { dateText } from "@/biz/format";
import { outingDurationHours, outingDurationText } from "@/biz/approval";

/**
 * 发起表单·外出/出差字段区（页面私有件，镜像 web ApprovalTripOutingFields）：开始/结束时刻选填
 * （D38 过渡期 app 端未收紧）+ 只读时长 = 起止日期+时刻完整直减（main 三段式 D39：服务端自算
 * 分钟落 ext.durationMinutes，本件展示同源直减；2026-12-04 合 main 拍板：试算窗口工时展示让位）。
 * 时刻缺一/倒挂 → 「—」。ext 键经 v-model 回写父页（提交/ext 拼装仍由父页统一）。本件因页面顶 800 行闸拆出。
 */
const props = withDefaults(defineProps<{ startTs: number; endTs: number; durationLabel?: string }>(), {
  durationLabel: "外出时长",
});
const startTime = defineModel<string>("startTime", { required: true });
const endTime = defineModel<string>("endTime", { required: true });

const outingDurationDisplay = computed(() => outingDurationText(outingDurationHours(
  dateText(props.startTs), startTime.value, dateText(props.endTs) || dateText(props.startTs), endTime.value)));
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
      <text class="aaf__static-label">{{ durationLabel }}</text>
      <text class="aaf__static-val">{{ outingDurationDisplay }}</text>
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
