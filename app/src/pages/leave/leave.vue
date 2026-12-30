<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import KvRow from "@/components/KvRow.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaSheet from "@/components/OaSheet.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import StatusPill from "@/components/StatusPill.vue";
import TimelineList from "@/components/TimelineList.vue";
import { approvalStatusTone, leaveBalanceBar, leaveDurationText, leaveSlotText } from "@/biz/leave";
import { approvalActionLabel, useLeaveStore, type LeaveDetail, type LeaveRecordRow } from "@/data/leave";
import { submitWithToast } from "@/data/feedback";

const store = useLeaveStore();

const loadError = shallowRef("");
const firstLoading = shallowRef(true);

const showDetail = shallowRef(false);
const detailId = shallowRef("");
const detail = shallowRef<LeaveDetail | null>(null);
const detailError = shallowRef("");
const detailLoading = shallowRef(false);

const showConfirm = shallowRef(false);
const confirmAction = shallowRef("");
const acting = shallowRef(false);

/** 余额卡渲染模型（pct/tone 在 biz 钉死，视图只渲染）。 */
const bars = computed(() => store.balances.map(leaveBalanceBar));

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await Promise.all([store.fetchBalances(force), store.fetchLeaveTypes(force), store.fetchRecords(force)]);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onShow(() => {
  void load(false);
});

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

function remainingText(bar: { remainingDays: number }): string {
  return bar.remainingDays < 0 ? `超休 ${-bar.remainingDays} 天` : `剩 ${bar.remainingDays} 天`;
}

function dateRange(r: { startDate: string; endDate: string }): string {
  return r.endDate !== "" && r.endDate !== r.startDate ? `${r.startDate} ~ ${r.endDate}` : r.startDate;
}

function recordMeta(r: LeaveRecordRow): string {
  const parts = [dateRange(r), leaveSlotText(r.startSlot, r.endSlot), leaveDurationText(r.durationHours)];
  return parts.filter((p) => p !== "" && p !== "—").join(" · ");
}

async function openRecord(id: string): Promise<void> {
  detailId.value = id;
  detail.value = null;
  detailError.value = "";
  showDetail.value = true;
  detailLoading.value = true;
  try {
    detail.value = await store.detail(id);
  } catch (e) {
    detailError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    detailLoading.value = false;
  }
}

/** 详情动作口径：view 不下发动作键，按状态推导（审批中→撤销，已驳回→重提，与 web 同口径）。 */
const actions = computed<string[]>(() => {
  const f = detail.value?.form;
  if (f == null) return [];
  if (f.status === 1) return ["withdraw"];
  if (f.status === 3) return ["resubmit"];
  return [];
});

const confirmContent = computed(() =>
  confirmAction.value === "withdraw"
    ? "撤销后单据回到已撤销（终局），确定？"
    : "按原单内容重新提交、重新进入审批链，确定？",
);

function runAction(action: string): void {
  confirmAction.value = action;
  showConfirm.value = true;
}

async function doConfirm(): Promise<void> {
  const action = confirmAction.value;
  const form = detail.value?.form;
  if (form == null || action === "") return;
  try {
    acting.value = true;
    await submitWithToast(`已${approvalActionLabel(action)}`, async () => {
      if (action === "withdraw") await store.withdraw(form.id);
      else await store.resubmit(form);
      await load(true);
    });
    showConfirm.value = false;
    showDetail.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    acting.value = false;
  }
}

const stepItems = computed(() =>
  detail.value == null
    ? []
    : detail.value.steps.map((s) => ({
        title: `第 ${s.seq} 级 · ${s.approverName}`,
        time: s.actedAt,
        detail: s.comment !== "" ? `意见：${s.comment}` : s.actionText,
        state: s.actionText === "已同意" ? ("done" as const) : s.actionText === "未处理" ? ("now" as const) : ("plain" as const),
      })),
);

function detailKv(f: LeaveRecordRow): { label: string; value: string }[] {
  return [
    { label: "假种", value: store.leaveTypeName(f.leaveType) },
    { label: "时间", value: `${dateRange(f)}（${leaveSlotText(f.startSlot, f.endSlot)}）` },
    { label: "时长", value: leaveDurationText(f.durationHours) },
    { label: "事由", value: f.reason },
    ...(f.undoReason !== "" ? [{ label: "撤销原因", value: f.undoReason }] : []),
    { label: "发起", value: `${f.applicantName} · ${f.createdAt}` },
  ];
}
</script>

<template>
  <view class="lv">
    <BizCard class="lv__card">
      <text class="lv__card-title">今年假期余额</text>
      <text v-if="bars.length === 0 && !firstLoading && loadError === ''" class="lv__card-empty">
        今年暂无额度记录
      </text>
      <view v-for="bar in bars" :key="bar.key" class="lv__bar">
        <view class="lv__bar-head">
          <text class="lv__bar-name">{{ bar.name }}</text>
          <text class="lv__bar-nums">{{ remainingText(bar) }} · 用 {{ bar.usedDays }}/{{ bar.grantedDays }} 天</text>
        </view>
        <view class="lv__bar-track">
          <view class="lv__bar-fill" :class="`lv__bar-fill--${bar.tone}`" :style="{ width: bar.pct + '%' }" />
        </view>
      </view>
    </BizCard>

    <SectionHeader title="今年请假记录" />

    <wd-loading v-if="firstLoading && loadError === ''" class="lv__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="请假数据加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load(true)"
    />
    <EmptyState
      v-else-if="store.records.length === 0"
      text="今年还没有请假记录"
      hint="请假在网页端/门户发起；下拉可刷新"
    />
    <view v-else class="lv__list">
      <BizCard
        v-for="r in store.records"
        :key="r.id"
        hover
        class="lv__row"
        @click="openRecord(r.id)"
      >
          <view class="lv__row-head">
            <text class="lv__row-name">{{ store.leaveTypeName(r.leaveType) }}</text>
            <StatusPill :text="r.statusText" :tone="approvalStatusTone(r.status)" />
          </view>
          <text class="lv__row-meta">{{ recordMeta(r) }}</text>
          <text class="lv__row-reason">{{ r.reason }}</text>
      </BizCard>
    </view>

    <OaSheet v-model:show="showDetail" :title="`请假单 ${detailId}`">
      <wd-loading v-if="detailLoading" class="lv__sheet-loading" />
      <template v-else-if="detailError !== ''">
        <text class="lv__sheet-error">{{ detailError }}</text>
        <BizButton variant="plain" size="small" @click="openRecord(detailId)">重试</BizButton>
      </template>
      <template v-else-if="detail != null">
        <view class="lv__sheet-panel">
          <KvRow v-for="kv in detailKv(detail.form)" :key="kv.label" :label="kv.label" :value="kv.value" />
        </view>
        <SectionHeader title="审批轨迹" />
        <view class="lv__sheet-panel">
          <TimelineList v-if="stepItems.length > 0" :items="stepItems" />
          <text v-else class="lv__sheet-empty">还没有审批轨迹</text>
        </view>
        <view v-if="actions.length > 0" class="lv__sheet-actions">
          <BizButton
            v-for="action in actions"
            :key="action"
            :variant="action === 'withdraw' ? 'plain' : 'primary'"
            block
            @click="runAction(action)"
          >
            {{ approvalActionLabel(action) }}
          </BizButton>
        </view>
      </template>
    </OaSheet>

    <OaDialog
      v-model:show="showConfirm"
      :title="approvalActionLabel(confirmAction)"
      :content="confirmContent"
      confirm-text="确认"
      :loading="acting"
      @confirm="doConfirm"
    />
  </view>
</template>

<style scoped>
.lv {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.lv__card {
  display: flex;
  flex-direction: column;
  gap: 24rpx;
}

.lv__card-title {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.lv__card-empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.lv__bar {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.lv__bar-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16rpx;
}

.lv__bar-name {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.lv__bar-nums {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}

.lv__bar-track {
  height: 12rpx;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-neutral);
  overflow: hidden;
}

.lv__bar-fill {
  height: 100%;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-color-primary);
}

.lv__bar-fill--warning {
  background-color: var(--oa-color-warning);
}

.lv__bar-fill--danger {
  background-color: var(--oa-color-danger);
}

.lv__loading {
  margin-top: 20vh;
}

.lv__list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.lv__row {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.lv__row-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.lv__row-name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.lv__row-meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.lv__row-reason {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lv__sheet-loading {
  margin: 40rpx auto;
}

.lv__sheet-error {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.lv__sheet-panel {
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-color-bg);
  padding: 8rpx 24rpx;
}

.lv__sheet-empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.lv__sheet-actions {
  display: flex;
  gap: 20rpx;
}
</style>
