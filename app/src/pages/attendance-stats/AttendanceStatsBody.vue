<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from "vue";

import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import StatusPill from "@/components/StatusPill.vue";
import {
  applyDailies,
  monthGrid,
  timelineRows,
  type DailyRow,
  type PunchRow,
  type ShiftAnchor,
  type TimelineRow,
} from "@/biz/attendance";
import { fetchMyDailies, fetchMyEmployeeId, fetchMyPunches } from "@/data/attendance";
import { fetchSelf } from "@/data/checkin";

/** 考勤统计主体（月历格 + 选中日结/时间线）：从 attendance-stats 页抽出的域私有件，
 *  页壳与打卡页统计签共用；数据自取，mounted 首载，宿主持 ref 调 refresh 重载。 */

const loading = shallowRef(true);
const loadError = shallowRef("");

/** 当前月（yyyy, M）与选中日（yyyy-MM-dd；默认今天） */
const now = new Date();
const year = ref(now.getFullYear());
const month = ref(now.getMonth() + 1);
const selected = ref(todayText());
const employeeId = shallowRef<number | null>(null);

const dailies = shallowRef<DailyRow[]>([]);
const punches = shallowRef<PunchRow[]>([]);
const todayShift = shallowRef<ShiftAnchor | null>(null);

const WEEKS = ["一", "二", "三", "四", "五", "六", "日"];

/** 月历格：dailies 一并进 computed 链（状态回填在求值时完成，保证响应性） */
const grid = computed(() => {
  const g = monthGrid(year.value, month.value);
  applyDailies(g, dailies.value);
  return g;
});
const monthLabel = computed(() => `${year.value} 年 ${month.value} 月`);
const selectedDaily = computed(() =>
  dailies.value.find((d) => d.workDate === selected.value) ?? null,
);
const timeline = computed<TimelineRow[]>(() => {
  const anchor = selected.value === todayText() ? todayShift.value : null;
  return timelineRows(anchor, punches.value);
});

function todayText(): string {
  const p = (n: number): string => String(n).padStart(2, "0");
  return `${now.getFullYear()}-${p(now.getMonth() + 1)}-${p(now.getDate())}`;
}

function pick(cellWorkDate: string): void {
  selected.value = cellWorkDate;
  void loadDay();
}

function prevMonth(): void {
  if (month.value === 1) {
    year.value -= 1;
    month.value = 12;
  } else {
    month.value -= 1;
  }
  selected.value = `${year.value}-${String(month.value).padStart(2, "0")}-01`;
  void loadMonth();
}

function nextMonth(): void {
  if (month.value === 12) {
    year.value += 1;
    month.value = 1;
  } else {
    month.value += 1;
  }
  selected.value = `${year.value}-${String(month.value).padStart(2, "0")}-01`;
  void loadMonth();
}

async function loadMonth(): Promise<void> {
  if (employeeId.value == null) return;
  const lastDay = new Date(year.value, month.value, 0).getDate();
  const to = `${year.value}-${String(month.value).padStart(2, "0")}-${String(lastDay).padStart(2, "0")}`;
  const from = `${year.value}-${String(month.value).padStart(2, "0")}-01`;
  try {
    dailies.value = await fetchMyDailies(employeeId.value, from, to);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "月历加载失败";
  }
}

async function loadDay(): Promise<void> {
  if (employeeId.value == null) return;
  try {
    punches.value = await fetchMyPunches(employeeId.value, selected.value);
  } catch (e) {
    punches.value = [];
    loadError.value = e instanceof Error ? e.message : "当日流水加载失败";
  }
}

async function load(): Promise<void> {
  loadError.value = "";
  loading.value = true;
  try {
    employeeId.value = await fetchMyEmployeeId();
    if (employeeId.value != null) {
      const self = await fetchSelf();
      todayShift.value = self.shift;
      await Promise.all([loadMonth(), loadDay()]);
    }
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    loading.value = false;
  }
}

onMounted(() => {
  void load();
});

defineExpose({ refresh: load });
</script>

<template>
  <view class="at">
    <wd-loading v-if="loading" class="at__loading" />
    <EmptyState
      v-else-if="employeeId == null"
      text="账号未绑定员工档案"
      hint="考勤统计跟随员工档案，请联系人事在「人事管理」里把账号与档案绑定"
    />
    <template v-else>
      <view v-if="loadError !== ''" class="at__error">{{ loadError }}</view>

      <!-- 月份切换 + 月历 -->
      <BizCard class="at__card">
        <view class="at__monthbar">
          <text class="at__nav" @click="prevMonth">‹</text>
          <text class="at__month">{{ monthLabel }}</text>
          <text class="at__nav" @click="nextMonth">›</text>
        </view>
        <view class="at__weeks">
          <text v-for="w in WEEKS" :key="w" class="at__week">{{ w }}</text>
        </view>
        <view v-for="(row, ri) in grid" :key="ri" class="at__row">
          <view v-for="(cell, ci) in row" :key="ci" class="at__cell-wrap">
            <view
              v-if="cell != null"
              class="at__cell"
              :class="{
                'at__cell--on': cell.workDate === selected,
                'at__cell--future': cell.tone == null,
              }"
              @click="pick(cell.workDate)"
            >
              <text class="at__day" :class="cell.tone != null ? `at__day--${cell.tone}` : ''">
                {{ cell.day }}
              </text>
              <view v-if="cell.tone != null" class="at__dot" :class="`at__dot--${cell.tone}`" />
            </view>
            <view v-else class="at__cell at__cell--empty" />
          </view>
        </view>
      </BizCard>

      <!-- 选中日：日结判定 + 时间线 -->
      <BizCard class="at__card">
        <view class="at__daybar">
          <text class="at__date">{{ selected }}</text>
          <StatusPill
            v-if="selectedDaily != null"
            :text="selectedDaily.statusText"
            :tone="selectedDaily.status === 1 ? 'success' : selectedDaily.status === 6 ? 'info' : selectedDaily.status === 2 || selectedDaily.status === 3 ? 'warning' : 'danger'"
          />
          <text v-else class="at__muted">无考勤记录</text>
        </view>
        <view v-if="selectedDaily != null" class="at__facts">
          <text class="at__muted">
            首卡 {{ selectedDaily.firstPunchAt === "" ? "—" : selectedDaily.firstPunchAt.slice(11) }}
            · 末卡 {{ selectedDaily.lastPunchAt === "" ? "—" : selectedDaily.lastPunchAt.slice(11) }}
          </text>
          <text v-if="selectedDaily.lateMinutes > 0" class="at__warn">迟到 {{ selectedDaily.lateMinutes }} 分钟</text>
          <text v-if="selectedDaily.earlyMinutes > 0" class="at__warn">早退 {{ selectedDaily.earlyMinutes }} 分钟</text>
        </view>

        <view class="at__timeline">
          <text class="at__subtitle">当日时间线</text>
          <view v-if="timeline.length === 0" class="at__tlrow">
            <text class="at__muted">这一天没有打卡流水</text>
          </view>
          <view v-for="(row, i) in timeline" :key="i" class="at__tlrow">
            <text class="at__tltime">{{ row.time }}</text>
            <view class="at__tldot" :class="`at__tldot--${row.tone}`" />
            <text class="at__tllabel">{{ row.label }}</text>
          </view>
        </view>
      </BizCard>
    </template>
  </view>
</template>

<style scoped>
.at {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.at__loading {
  margin-top: 30vh;
}

.at__error {
  font-size: 24rpx;
  color: var(--oa-color-danger);
  padding: 12rpx 20rpx;
  background-color: var(--oa-color-surface);
  border-radius: var(--oa-radius-tile);
}

.at__card {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.at__monthbar {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.at__month {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.at__nav {
  font-size: 40rpx;
  color: var(--oa-color-primary);
  padding: 0 24rpx;
}

.at__weeks,
.at__row {
  display: flex;
}

.at__week {
  flex: 1;
  text-align: center;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.at__cell-wrap {
  flex: 1;
  display: flex;
  justify-content: center;
}

.at__cell {
  width: 64rpx;
  height: 88rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4rpx;
  border-radius: var(--oa-radius-tile);
}

.at__cell--empty {
  height: 0;
}

.at__cell--on {
  background-color: var(--oa-tint-primary);
}

.at__cell--future .at__day {
  color: var(--oa-color-text-disabled);
}

.at__day {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.at__day--success {
  color: var(--oa-color-success-deep);
}

.at__day--warning {
  color: var(--oa-color-warning-deep);
}

.at__day--danger {
  color: var(--oa-color-danger-deep);
}

.at__day--info {
  color: var(--oa-color-primary-deep);
}

.at__dot {
  width: 10rpx;
  height: 10rpx;
  border-radius: 50%;
}

.at__dot--success {
  background-color: var(--oa-color-success);
}

.at__dot--warning {
  background-color: var(--oa-color-warning);
}

.at__dot--danger {
  background-color: var(--oa-color-danger);
}

.at__dot--info {
  background-color: var(--oa-color-primary);
}

.at__dot--neutral {
  background-color: var(--oa-color-text-disabled);
}

.at__daybar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.at__date {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.at__facts {
  display: flex;
  flex-direction: column;
  gap: 6rpx;
}

.at__muted {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  line-height: 1.6;
}

.at__warn {
  font-size: 24rpx;
  color: var(--oa-color-warning-deep);
}

.at__subtitle {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  margin-top: 8rpx;
}

.at__timeline {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.at__tlrow {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.at__tltime {
  width: 110rpx;
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.at__tldot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background-color: var(--oa-color-text-disabled);
}

.at__tldot--success {
  background-color: var(--oa-color-success);
}

.at__tldot--danger {
  background-color: var(--oa-color-danger);
}

.at__tldot--warning {
  background-color: var(--oa-color-warning);
}

.at__tldot--info {
  background-color: var(--oa-color-primary);
}

.at__tllabel {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>