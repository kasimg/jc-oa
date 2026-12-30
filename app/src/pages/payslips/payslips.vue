<script setup lang="ts">
import { shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import OaDialog from "@/components/OaDialog.vue";
import StatusPill from "@/components/StatusPill.vue";
import { slipMonthText, slipStatusTone } from "@/biz/payslip";
import { moneyText } from "@/biz/format";
import { submitWithToast } from "@/data/feedback";
import { usePayslipsStore } from "@/data/payslips";

const store = usePayslipsStore();

const loadError = shallowRef("");
const firstLoading = shallowRef(true);
const expandedId = shallowRef("");

const showConfirm = shallowRef(false);
const confirmId = shallowRef("");
const confirming = shallowRef(false);

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchSlips(force);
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

function toggle(id: string): void {
  expandedId.value = expandedId.value === id ? "" : id;
}

function askConfirm(id: string): void {
  confirmId.value = id;
  showConfirm.value = true;
}

async function doConfirm(): Promise<void> {
  if (confirmId.value === "") return;
  try {
    confirming.value = true;
    await submitWithToast("已确认", async () => {
      await store.confirm(confirmId.value);
    });
    showConfirm.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    confirming.value = false;
  }
}
</script>

<template>
  <view class="ps">
    <wd-loading v-if="firstLoading && loadError === ''" class="ps__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="工资条加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load(true)"
    />
    <EmptyState
      v-else-if="store.slips.length === 0"
      text="暂无工资条"
      hint="工资条由财务发送后可见；下拉可刷新"
    />
    <view v-else class="ps__list">
      <BizCard v-for="s in store.slips" :key="s.id" class="ps__row">
        <view hover-class="ps__row-head--hover" :hover-start-time="40" @click="toggle(s.id)">
          <view class="ps__head">
            <text class="ps__month">{{ slipMonthText(s.statYear, s.statMonth) }}</text>
            <StatusPill :text="s.confirmStatusText" :tone="slipStatusTone(s.confirmStatus)" />
          </view>
          <view class="ps__amount-row">
            <AmountText :value="s.netAmount" />
            <text class="ps__meta">应发 {{ moneyText(s.grossAmount) }} · 个税 {{ moneyText(s.taxAmount) }}</text>
          </view>
        </view>

        <view v-if="expandedId === s.id" class="ps__detail">
          <view v-for="it in s.items" :key="it.itemId" class="ps__line">
            <text class="ps__line-name">{{ it.itemName }}</text>
            <text class="ps__line-amt">{{ moneyText(it.amount) }}</text>
          </view>
          <text v-if="s.feedbackText !== ''" class="ps__feedback">异议：{{ s.feedbackText }}</text>
          <BizButton
            v-if="s.confirmStatus !== 1"
            variant="primary"
            block
            class="ps__confirm"
            @click="askConfirm(s.id)"
          >
            确认无误
          </BizButton>
        </view>
      </BizCard>
    </view>

    <OaDialog
      v-model:show="showConfirm"
      title="确认工资条"
      content="确认后表示已核对本月工资条无误，确定？"
      confirm-text="确认无误"
      :loading="confirming"
      @confirm="doConfirm"
    />
  </view>
</template>

<style scoped>
.ps {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.ps__loading {
  margin-top: 20vh;
}

.ps__list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.ps__row {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.ps__row-head--hover {
  opacity: 0.85;
}

.ps__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.ps__month {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.ps__amount-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 10rpx;
}

.ps__meta {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}

.ps__detail {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  padding-top: 16rpx;
  border-top: 2rpx solid var(--oa-color-line);
}

.ps__line {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16rpx;
}

.ps__line-name {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.ps__line-amt {
  font-size: 26rpx;
  color: var(--oa-color-text);
  font-variant-numeric: tabular-nums;
}

.ps__feedback {
  font-size: 24rpx;
  color: var(--oa-color-danger);
}

.ps__confirm {
  margin-top: 8rpx;
}
</style>
