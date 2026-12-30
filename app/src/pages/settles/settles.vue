<script setup lang="ts">
import { computed, shallowRef, watch } from "vue";
import { onPullDownRefresh, onReachBottom, onShow } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import StatusPill from "@/components/StatusPill.vue";
import { applyStateIndexOf, applyStateTone, totalOf } from "@/biz/settle";
import { APPLY_STATES_LIST } from "@/biz/state-texts.gen";
import { usePagedRows } from "@/biz/paging";
import { useSorting, type SortField } from "@/biz/sort";
import { useSettleStore, mineAppliesOf, type ApplyRow } from "@/data/settle";

const store = useSettleStore();

const keyword = shallowRef("");
const state = shallowRef("全部");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

/** 列表只吃「我发起的」：mine 单号数组收窄新读口行（排序/状态筛选/关键词过滤仍按既有形态叠在它上面）。 */
const mineRows = computed(() => mineAppliesOf(store.myApplies, store.myMine));

const stateOptions = computed(() => [
  { label: "全部", value: "全部", count: mineRows.value.length },
  ...APPLY_STATES_LIST.map((w) => ({ label: w, value: w, count: mineRows.value.filter((a) => a.state === w).length })),
]);

/** 列表行 status 不下发（ApplyRow.state 是中文词），配色经 biz/settle 单源反查。 */

/** 排序口径：默认按创建时间倒序（新发起的单置顶；后端按单号排的周期序不再决定列表序）。 */
const SORT_FIELDS: SortField<ApplyRow>[] = [
  { key: "at", label: "创建时间", get: (a) => a.at },
  { key: "amount", label: "结算金额", get: (a) => totalOf(a.lines) },
  { key: "month", label: "结算周期", get: (a) => a.month },
];
const { state: sort, sorted } = useSorting(() => filtered.value, SORT_FIELDS, { key: "at", desc: true });

/** 客户端分页（接口无服务端分页，与 web 每页 10 条同口径）；切筛选/排序回第一页。顶层解构让模板自动解包。 */
const { visible: pageRows, loadMore: loadMorePage, reset: resetPage } = usePagedRows(
  () => sorted.value,
  10,
);
watch([state, keyword], () => resetPage());
watch(sort, () => resetPage());
onReachBottom(() => loadMorePage());

const filtered = computed(() =>
  mineRows.value.filter((a) => {
    if (state.value !== "全部" && a.state !== state.value) return false;
    const k = keyword.value.trim();
    if (k === "") return true;
    return (
      a.id.includes(k) || a.proj.includes(k) || a.supplierName.includes(k) || a.pm.includes(k) || a.month.includes(k)
    );
  }),
);

/** 空态两档: 有筛选条件 = 没有匹配; 否则 = 还没有我发起的单（列表已按发起人隔离）。 */
const filtering = computed(() => state.value !== "全部" || keyword.value.trim() !== "");
const emptyText = computed(() => (filtering.value ? "没有匹配的结算申请" : "还没有你发起的结算申请"));
const emptyHint = computed(() =>
  filtering.value ? "换个关键词或状态再试；下拉可刷新" : "从项目详情或工作台发起结算；下拉可刷新",
);

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchMyApplies(force);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onShow(() => {
  // 写动作只注全量轨，mine 行必须每次露面重取。
  void load(true);
});

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

function open(id: string): void {
  uni.navigateTo({ url: `/pages/settle-detail/settle-detail?id=${encodeURIComponent(id)}` });
}
</script>

<template>
  <view class="st">
    <ListScreen
      v-model:search="keyword"
      search-placeholder="搜索单号 / 项目 / 供应商 / 发起人"
      v-model:filter="state"
      :filters="stateOptions"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="结算单加载失败"
      :empty="filtered.length === 0"
      :empty-text="emptyText"
      :empty-hint="emptyHint"
      :shown="pageRows.length"
      :total="filtered.length"
      @retry="load(true)"
    >
      <BizCard v-for="a in pageRows" :key="`${a.id}-${a.ver}`" hover class="st__card" @click="open(a.id)">
        <view class="st__head">
          <text class="st__name">{{ a.supplierName === "" ? a.sup : a.supplierName }}</text>
          <StatusPill :text="a.state" :tone="applyStateTone(applyStateIndexOf(a.state))" />
        </view>
        <text class="st__meta">{{ a.proj }} · 周期 {{ a.month }} · 付款 {{ a.payMonth }}</text>
        <view class="st__amount-row">
          <AmountText :value="totalOf(a.lines)" />
          <text class="st__code">{{ a.id }} · {{ a.pm }}</text>
        </view>
      </BizCard>
    </ListScreen>
  </view>
</template>

<style scoped>
.st__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.st__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.st__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.st__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.st__amount-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.st__code {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}
</style>
