<script setup lang="ts">
import { ref } from "vue";
import { onShow } from "@dcloudio/uni-app";

import AttendanceStatsBody from "./AttendanceStatsBody.vue";

/** 考勤统计独立页（深链保留）：页面形态壳 + 主体件；打卡页统计签共用同一主体件。 */
const body = ref<InstanceType<typeof AttendanceStatsBody> | null>(null);

onShow(() => {
  body.value?.refresh();
});
</script>

<template>
  <view class="at-page">
    <AttendanceStatsBody ref="body" />
  </view>
</template>

<style scoped>
.at-page {
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: calc(var(--oa-space-page) + env(safe-area-inset-bottom));
  background-color: var(--oa-tint-neutral);
}
</style>