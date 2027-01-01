<script setup lang="ts">
import { computed, shallowRef, watch } from "vue";
import { onShow } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import KvRow from "@/components/KvRow.vue";
import OaPicker from "@/components/OaPicker.vue";
import OaSheet from "@/components/OaSheet.vue";
import {
  attDayTone,
  canPatchCard,
  cellSubText,
  monthCells,
  monthTitle,
  patchPrefill,
  shiftMonth,
  thisMonth,
} from "@/biz/attendance";
import { dateText } from "@/biz/format";
import { patchCardIssue } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import {
  useAttendanceStore,
  type AttendanceCalendarDayRow,
  type AttendanceMonthlyRow,
} from "@/data/attendance";

const store = useAttendanceStore();

const month = shallowRef(thisMonth());
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

/** 点日格弹层：detail=当日详情，patch=发起补卡表单（同一 OaSheet 两态）。 */
const showSheet = shallowRef(false);
const sheetMode = shallowRef<"detail" | "patch">("detail");
const activeDay = shallowRef<AttendanceCalendarDayRow | null>(null);

/** 补卡表单（预填模型在 biz）。 */
const punchType = shallowRef("");
const punchAt = shallowRef("");
const reason = shallowRef("");
const submitting = shallowRef(false);

const today = dateText(Date.now());

const calendar = computed(() => store.calendar);
const monthly = computed<AttendanceMonthlyRow | null>(() => calendar.value?.monthly ?? null);
const monthMeta = computed(() => {
  const m = /^(\d{4})-(\d{2})$/.exec(month.value);
  return m == null ? { year: 0, mo: 0 } : { year: Number(m[1]), mo: Number(m[2]) };
});
/** 日格矩阵：周一开头，前导 null = 月外空格。 */
const grid = computed(() => monthCells(calendar.value?.days ?? [], monthMeta.value.year, monthMeta.value.mo));
const weekdays = ["一", "二", "三", "四", "五", "六", "日"];

async function load(m: string, force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchCalendar(m, force);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

watch(month, (m) => void load(m, false));

onShow(() => {
  if (store.loadedMonth !== month.value) void load(month.value, false);
});

function prevMonth(): void {
  month.value = shiftMonth(month.value, -1);
}

function nextMonth(): void {
  month.value = shiftMonth(month.value, 1);
}

function backThisMonth(): void {
  month.value = thisMonth();
}

/** 月汇总卡行（照 AttendanceMonthlyView 列口径，缺卡/旷工等并列计数档）。 */
const monthlyRows = computed<{ label: string; value: string }[]>(() => {
  const m = monthly.value;
  if (m == null) return [];
  const rows = [
    { label: "应出勤", value: `${m.shouldDays} 天` },
    { label: "实出勤", value: `${m.attendDays} 天` },
    { label: "迟到", value: `${m.lateCount} 次 · ${m.lateMinutes} 分钟` },
    { label: "早退", value: `${m.earlyCount} 次 · ${m.earlyMinutes} 分钟` },
    { label: "缺卡", value: `${m.missCardCount} 次` },
    { label: "旷工", value: `${m.absentDays} 天` },
    { label: "请假天数", value: `${m.leaveDays} 天` },
    { label: "加班次数", value: `${m.overtimeCount} 次` },
  ];
  if (m.confirmStatusText !== "") rows.push({ label: "月度确认", value: m.confirmStatusText });
  return rows;
});

/** 日格异常点：有日结行且非正常才亮（休日/未重算不亮）。 */
function showDot(day: AttendanceCalendarDayRow): boolean {
  return day.status != null && day.status !== 1;
}

function tapDay(day: AttendanceCalendarDayRow | null): void {
  if (day == null) return;
  activeDay.value = day;
  sheetMode.value = "detail";
  showSheet.value = true;
}

/** 详情 → 补卡表单：预填缺哪一边（两边缺留空让用户选）+ 默认时刻 + 班段。 */
function goPatch(): void {
  const day = activeDay.value;
  if (day == null || !canPatchCard(day, today)) return;
  const prefill = patchPrefill(day);
  punchType.value = prefill.punchType == null ? "" : String(prefill.punchType);
  punchAt.value = prefill.punchType === 2 ? prefill.outAt.slice(11, 16) : prefill.inAt.slice(11, 16);
  reason.value = "";
  sheetMode.value = "patch";
}

const punchTypeOptions = [
  { label: "上班卡", value: "1" },
  { label: "下班卡", value: "2" },
];

const patchable = computed(() => (activeDay.value == null ? false : canPatchCard(activeDay.value, today)));

async function submitPatch(): Promise<void> {
  const day = activeDay.value;
  if (day == null) return;
  const issue = patchCardIssue(punchType.value, punchAt.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  const hm = punchAt.value.trim();
  try {
    submitting.value = true;
    await submitWithToast("已提交补卡申请", async () => {
      await store.applyPatchCard({
        workDate: day.workDate,
        punchType: Number(punchType.value),
        stageNo: patchPrefill(day).stageNo,
        punchedAt: `${day.workDate} ${hm}:00`,
        reason: reason.value,
      });
      await load(month.value, true);
    });
    showSheet.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    submitting.value = false;
  }
}

function detailRows(day: AttendanceCalendarDayRow): { label: string; value: string }[] {
  return [
    { label: "日期", value: day.workDate },
    { label: "班次", value: day.shiftName === "" ? "未排班" : `${day.shiftName} ${day.shiftSpan}`.trim() },
    { label: "状态", value: day.statusText === "" ? "—" : day.statusText },
    { label: "卡时刻", value: cellSubText(day) },
  ];
}
</script>

<template>
  <view class="at">
    <view class="at__bar">
      <view class="at__nav" hover-class="at__nav--hover" :hover-start-time="40" @click="prevMonth">
        <wd-icon name="arrow-left" custom-class="at__nav-icon" />
      </view>
      <text class="at__title">{{ monthTitle(month) }}</text>
      <view class="at__nav" hover-class="at__nav--hover" :hover-start-time="40" @click="nextMonth">
        <wd-icon name="arrow-right" custom-class="at__nav-icon" />
      </view>
      <BizButton v-if="month !== thisMonth()" variant="plain" size="small" @click="backThisMonth">
        回本月
      </BizButton>
    </view>

    <BizCard class="at__panel">
      <KvRow v-for="r in monthlyRows" :key="r.label" :label="r.label" :value="r.value" />
    </BizCard>

    <wd-loading v-if="firstLoading && loadError === ''" class="at__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="考勤日历服务未就绪"
      :hint="loadError"
      action-text="重试"
      @action="() => load(month, true)"
    />
    <template v-else-if="calendar != null">
      <view class="at__week">
        <text v-for="w in weekdays" :key="w" class="at__weekday">{{ w }}</text>
      </view>
      <view class="at__grid">
        <view
          v-for="(cell, i) in grid"
          :key="i"
          class="at__cell"
          :class="{ 'at__cell--day': cell != null, 'at__cell--rest': cell != null && !cell.workday }"
          hover-class="at__cell--hover"
          :hover-start-time="40"
          @click="tapDay(cell)"
        >
          <template v-if="cell != null">
            <view class="at__cell-head">
              <text class="at__cell-day">{{ Number(cell.workDate.slice(8)) }}</text>
              <view v-if="showDot(cell)" class="at__cell-dot" :class="`at__cell-dot--${attDayTone(cell.status)}`" />
            </view>
            <text class="at__cell-sub">{{ cellSubText(cell) }}</text>
          </template>
        </view>
      </view>
      <text class="at__legend">绿=正常 · 红=迟到/早退/缺卡/旷工 · 灰=休息/未排班 · 点日期看详情，异常日可一键补卡</text>
    </template>

    <OaSheet v-model:show="showSheet" :title="sheetMode === 'patch' ? `补卡 ${activeDay?.workDate ?? ''}` : `考勤 ${activeDay?.workDate ?? ''}`">
      <template v-if="activeDay != null && sheetMode === 'detail'">
        <view class="at__sheet-panel">
          <KvRow v-for="r in detailRows(activeDay)" :key="r.label" :label="r.label" :value="r.value" />
          <KvRow
            v-for="p in activeDay.punches"
            :key="p.id"
            :label="`${p.punchTypeText} · 第 ${p.stageNo ?? 1} 段`"
            :value="`${p.punchedAt.slice(11, 16)}（${p.sourceText}）`"
          />
        </view>
        <BizButton v-if="patchable" variant="primary" block @click="goPatch">发起补卡</BizButton>
      </template>

      <template v-else-if="activeDay != null">
        <view class="at__sheet-panel">
          <KvRow label="补卡日期" :value="activeDay.workDate" />
          <KvRow label="班次" :value="activeDay.shiftName === '' ? '—' : `${activeDay.shiftName} ${activeDay.shiftSpan}`.trim()" />
        </view>
        <OaPicker
          v-model="punchType"
          label="补哪一卡"
          :columns="punchTypeOptions"
          :disabled="patchPrefill(activeDay).punchType != null"
          required
        />
        <wd-input v-model="punchAt" label="补卡时刻" placeholder="HH:mm（默认取班次上下班点）" />
        <wd-textarea v-model="reason" placeholder="补卡事由（必填）" :maxlength="500" />
      </template>

      <template v-if="activeDay != null && sheetMode === 'patch'" #footer>
        <BizButton variant="plain" block @click="sheetMode = 'detail'">返回</BizButton>
        <BizButton variant="primary" block :loading="submitting" @click="submitPatch">提交补卡</BizButton>
      </template>
    </OaSheet>
  </view>
</template>

<style scoped>
.at {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  gap: 20rpx;
}

.at__bar {
  display: flex;
  align-items: center;
  gap: 20rpx;
}

.at__nav {
  padding: 10rpx;
  display: flex;
  align-items: center;
}

.at__nav--hover {
  opacity: 0.6;
}

.at__nav-icon {
  font-size: 32rpx;
  color: var(--oa-color-text);
}

.at__title {
  flex: 1;
  text-align: center;
  font-size: 32rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.at__panel {
  padding: 8rpx 28rpx;
}

.at__loading {
  margin-top: 20vh;
}

.at__week {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  margin-top: 8rpx;
}

.at__weekday {
  text-align: center;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  padding: 8rpx 0;
}

.at__grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 8rpx;
}

.at__cell {
  min-height: 96rpx;
  padding: 10rpx 8rpx;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 6rpx;
}

.at__cell--day {
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-color-surface);
  border: 1rpx solid var(--oa-color-line);
}

.at__cell--hover {
  opacity: 0.8;
}

.at__cell--rest {
  opacity: 0.55;
}

.at__cell-head {
  display: flex;
  align-items: center;
  gap: 8rpx;
}

.at__cell-day {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  font-variant-numeric: tabular-nums;
}

.at__cell-dot {
  width: 12rpx;
  height: 12rpx;
  border-radius: 50%;
  background-color: var(--oa-color-text-disabled);
}

.at__cell-dot--success {
  background-color: var(--oa-color-success);
}

.at__cell-dot--danger {
  background-color: var(--oa-color-danger);
}

.at__cell-dot--info {
  background-color: var(--oa-color-info);
}

.at__cell-dot--neutral {
  background-color: var(--oa-color-text-disabled);
}

.at__cell-sub {
  font-size: 18rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}

.at__legend {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.at__sheet-panel {
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-color-bg);
  padding: 8rpx 24rpx;
}
</style>
