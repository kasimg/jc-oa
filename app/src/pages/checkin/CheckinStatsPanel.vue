<script setup lang="ts">
import { computed, shallowRef } from "vue";

import BizCard from "@/components/BizCard.vue";
import FilterChips from "@/components/FilterChips.vue";
import StatusPill from "@/components/StatusPill.vue";
import AttendanceStatsBody from "@/pages/attendance-stats/AttendanceStatsBody.vue";
import { distanceText, faceText, resultTone, timeOf } from "@/biz/checkin";
import type { CheckinToday } from "@/data/checkin";

/** 打卡页「统计」签：内分段今日记录（默认）/ 考勤统计（月历+日结主体件共用）。
 *  今日行卡走 BizCard（卡片令牌单源，红线 B8）；域私有件平铺页目录（A7）。 */

const props = defineProps<{ today: CheckinToday[] }>();

const seg = shallowRef("today");
const segOptions = computed(() => [
  { label: "今日记录", value: "today" },
  { label: "考勤统计", value: "stats" },
]);
</script>

<template>
  <view class="cs">
    <FilterChips v-model="seg" :options="segOptions" />

    <!-- 今日记录（默认段） -->
    <template v-if="seg === 'today'">
      <BizCard v-if="props.today.length === 0" class="cs__record">
        <text class="cs__muted">今天还没有打卡记录</text>
      </BizCard>
      <BizCard v-for="row in props.today" :key="row.id" class="cs__record">
        <view class="cs__record-head">
          <StatusPill :text="row.punchTypeText" :tone="resultTone(row.result)" />
          <text class="cs__record-time">{{ timeOf(row.checkinTime) }}</text>
        </view>
        <text class="cs__muted">
          {{ row.pointName }} · {{ distanceText(row.distanceM) }} ·
          {{ faceText(row.faceSimilarity, row.facePass) }}
        </text>
      </BizCard>
    </template>

    <!-- 考勤统计段：切段重挂载即新载 -->
    <AttendanceStatsBody v-if="seg === 'stats'" />
  </view>
</template>

<style scoped>
.cs {
  display: flex;
  flex-direction: column;
  gap: 14rpx;
  padding: 20rpx 28rpx;
  padding-bottom: calc(20rpx + env(safe-area-inset-bottom));
}

.cs__record {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.cs__record-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.cs__record-time {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.cs__muted {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  line-height: 1.6;
}
</style>