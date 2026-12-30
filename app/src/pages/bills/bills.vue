<script setup lang="ts">
import { computed, shallowRef, watch } from "vue";
import { onPullDownRefresh, onReachBottom, onShow } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import StatusPill from "@/components/StatusPill.vue";
import { billStateTone } from "@/biz/settle";
import { BILL_KEYS, BILL_KEYS_LIST } from "@/biz/state-texts.gen";
import { usePagedRows } from "@/biz/paging";
import { useSorting, type SortField } from "@/biz/sort";
import { useSettleStore, type BillRow } from "@/data/settle";

const store = useSettleStore();

const keyword = shallowRef("");
const state = shallowRef("全部");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

/** 筛选序是视图常量：待财务审批（财务待办）置首，其余按库序。 */
const STATE_WORDS = [BILL_KEYS.fin, ...BILL_KEYS_LIST.filter((w) => w !== BILL_KEYS.fin)];
const stateOptions = computed(() => [
  { label: "全部", value: "全部", count: store.bills.length },
  ...STATE_WORDS.map((w) => ({ label: w, value: w, count: store.bills.filter((b) => b.state === w).length })),
]);

const filtered = computed(() =>
  store.bills.filter((b) => {
    if (state.value !== "全部" && b.state !== state.value) return false;
    const k = keyword.value.trim();
    if (k === "") return true;
    return b.id.includes(k) || b.supplierName.includes(k) || b.month.includes(k) || b.payMonth.includes(k);
  }),
);

/** 排序口径：默认按生成时间倒序（新成单置顶）。 */
const SORT_FIELDS: SortField<BillRow>[] = [
  { key: "genAt", label: "生成时间", get: (b) => b.genAt },
  { key: "amount", label: "结算金额", get: (b) => b.amount },
  { key: "month", label: "结算周期", get: (b) => b.month },
];
const { state: sort, sorted } = useSorting(() => filtered.value, SORT_FIELDS, { key: "genAt", desc: true });

/** 客户端分页（接口无服务端分页，与 web 每页 10 条同口径）；切筛选/排序回第一页。顶层解构让模板自动解包。 */
const { visible: pageRows, loadMore: loadMorePage, reset: resetPage } = usePagedRows(
  () => sorted.value,
  10,
);
watch([state, keyword], () => resetPage());
watch(sort, () => resetPage());
onReachBottom(() => loadMorePage());

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchBills(force);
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

function open(id: string): void {
  uni.navigateTo({ url: `/pages/bill-detail/bill-detail?id=${encodeURIComponent(id)}` });
}

function metaText(b: { month: string; payMonth: string; applies: string[]; supplement: boolean }): string {
  const parts = [`${b.month} · 付款 ${b.payMonth}`];
  if (b.applies.length > 0) parts.push(`含申请 ${b.applies.length} 笔`);
  if (b.supplement) parts.push("补结算");
  return parts.join(" · ");
}
</script>

<template>
  <view class="bl">
    <ListScreen
      v-model:search="keyword"
      search-placeholder="搜索单号 / 供应商 / 月份"
      v-model:filter="state"
      :filters="stateOptions"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :count-text="`共 ${filtered.length} 张结算单`"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="结算单加载失败"
      :empty="filtered.length === 0"
      empty-text="没有可见的结算单"
      empty-hint="结算单按数据范围下发（与网页端一致）；下拉可刷新"
      :shown="pageRows.length"
      :total="filtered.length"
      @retry="load(true)"
    >
      <BizCard v-for="b in pageRows" :key="`${b.id}-${b.ver}`" hover class="bl__card" @click="open(b.id)">
        <view class="bl__head">
          <text class="bl__name">{{ b.supplierName === "" ? b.sup : b.supplierName }}</text>
          <StatusPill :text="b.state" :tone="billStateTone(b.state)" />
        </view>
        <text class="bl__meta">{{ metaText(b) }}</text>
        <view class="bl__amount-row">
          <AmountText :value="b.amount" />
          <text class="bl__code">{{ b.id }}</text>
        </view>
      </BizCard>
    </ListScreen>
  </view>
</template>

<style scoped>
.bl__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.bl__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.bl__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bl__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.bl__amount-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.bl__code {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}
</style>
