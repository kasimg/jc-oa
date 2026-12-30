<script setup lang="ts">
import { computed, shallowRef, watch } from "vue";
import { onPullDownRefresh, onReachBottom, onShow } from "@dcloudio/uni-app";

import BizCard from "@/components/BizCard.vue";
import BizFab from "@/components/BizFab.vue";
import FilterChips from "@/components/FilterChips.vue";
import ListScreen from "@/components/ListScreen.vue";
import StatusPill from "@/components/StatusPill.vue";
import { nameText } from "@/biz/format";
import { usePagedRows } from "@/biz/paging";
import { useSorting, type SortField } from "@/biz/sort";
import { CUSTOMER_STATES_LIST } from "@/biz/state-texts.gen";
import { customerStatusTone } from "@/biz/states";
import { useCustomerStore, type Customer } from "@/data/customers";
import { DICT_CODES, useDictStore } from "@/data/dict";
import { useSessionStore } from "@/data/session";

const store = useCustomerStore();
const dict = useDictStore();
const session = useSessionStore();

const keyword = shallowRef("");
const status = shallowRef("全部");
const industry = shallowRef("");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

const statusOptions = computed(() => [
  { label: "全部", value: "全部", count: store.rows.length },
  ...CUSTOMER_STATES_LIST.map((w) => ({ label: w, value: w, count: store.rows.filter((c) => c.status === w).length })),
]);
const industryOptions = computed(() => [
  { label: "全部行业", value: "", count: store.rows.length },
  ...dict.labels(DICT_CODES.industry).map((l) => ({
    label: l,
    value: l,
    count: store.rows.filter((c) => c.industry.includes(l)).length,
  })),
]);

const filtered = computed(() =>
  store.rows.filter((c) => {
    if (status.value !== "全部" && c.status !== status.value) return false;
    if (industry.value !== "" && !c.industry.includes(industry.value)) return false;
    const k = keyword.value.trim();
    if (k === "") return true;
    return c.name.includes(k) || c.short.includes(k) || c.code.includes(k) || c.bizOwners.some((o) => o.includes(k));
  }),
);

const canCreate = computed(() => session.hasPoint("customer.edit"));

/** 「没有权限」与「有权限但筛空了」必须分开说，否则用户会以为是自己的关键词筛没了 */
const emptyText = computed(() => (store.denied ? "当前账号没有客户数据权限" : "没有匹配的客户"));
const emptyHint = computed(() =>
  store.denied ? "可联系管理员开通客户查看范围；下拉可刷新" : "换个关键词或筛选条件试试；下拉可刷新",
);
/** 字段权限 MASK 把 name/short 都换成了子表别名（回落即 code） */
const maskedNames = computed(() =>
  store.rows.some((c) => c.code !== "" && c.name === c.code && c.short === c.code),
);

/** 排序口径：默认按创建时间倒序；名称首字母序走 asc（点一次换向）。 */
const SORT_FIELDS: SortField<Customer>[] = [
  { key: "createdAt", label: "创建时间", get: (c) => c.createdAt },
  { key: "name", label: "客户名称", get: (c) => c.short !== "" && c.short !== c.name ? c.short : c.name, desc: false },
];
const { state: sort, sorted } = useSorting(() => filtered.value, SORT_FIELDS, { key: "createdAt", desc: true });

/** 客户端分页（接口无服务端分页，与 web 每页 10 条同口径）；切筛选/排序回第一页。顶层解构让模板自动解包。 */
const { visible: pageRows, loadMore: loadMorePage, reset: resetPage } = usePagedRows(
  () => sorted.value,
  10,
);
watch([status, industry, keyword], () => resetPage());
watch(sort, () => resetPage());
onReachBottom(() => loadMorePage());

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await Promise.all([store.fetch(force), dict.fetch()]);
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
  uni.navigateTo({ url: `/pages/customer-detail/customer-detail?id=${encodeURIComponent(id)}` });
}

function metaText(c: { code: string; industry: string[] }): string {
  return c.industry.length > 0 ? `${c.code} · ${c.industry.join(" / ")}` : c.code;
}

function onFab(key: string): void {
  if (key === "create") uni.navigateTo({ url: "/pages/customer-edit/customer-edit" });
}
</script>

<template>
  <view class="cust">
    <ListScreen
      v-model:search="keyword"
      v-model:filter="status"
      search-placeholder="搜索名称 / 代号 / 商务负责人"
      :filters="statusOptions"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :count-text="`共 ${filtered.length} 家客户`"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      :empty="filtered.length === 0"
      :empty-text="emptyText"
      :empty-hint="emptyHint"
      :shown="pageRows.length"
      :total="filtered.length"
      @retry="load(true)"
    >
      <template #tools>
        <text v-if="maskedNames" class="cust__mask">客户名称已按权限显示为代号</text>
      </template>
      <template #filters-extra>
        <FilterChips v-if="industryOptions.length > 1" v-model="industry" :options="industryOptions" />
      </template>

      <BizCard v-for="c in pageRows" :key="c.id" hover class="cust__card" @click="open(c.id)">
        <view class="cust__head">
          <text class="cust__name">{{ c.short !== "" && c.short !== c.name ? c.short : c.name }}</text>
          <StatusPill :text="c.status" :tone="customerStatusTone(c.status)" />
        </view>
        <text v-if="c.short !== '' && c.short !== c.name" class="cust__full">{{ c.name }}</text>
        <text class="cust__meta">{{ metaText(c) }}</text>
        <text class="cust__meta">商务：{{ nameText(c.bizOwners) }}</text>
      </BizCard>
    </ListScreen>

    <BizFab v-if="canCreate" :main="[{ key: 'create', icon: 'add', text: '' }]" @act="onFab" />
  </view>
</template>

<style scoped>
.cust__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.cust__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cust__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.cust__full {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cust__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.cust__mask {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}
</style>
