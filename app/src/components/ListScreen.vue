<script setup lang="ts">
import { computed, useSlots } from "vue";

// 钦定样板 (仓根模板映射表引用): 列表页骨架照此 —— 搜索/筛选/计数/加载/错误/空态/分页脚注收口一处 (红线 B5)。

import EmptyState from "@/components/EmptyState.vue";
import FilterChips, { type ChipOption } from "@/components/FilterChips.vue";
import SearchBar from "@/components/SearchBar.vue";
import SortBar from "@/components/SortBar.vue";
import type { SortOption, SortState } from "@/biz/sort";

/** 列表页骨架单源（红线 B5）：搜索条 + 筛选 chips + 排序条 + 计数条(动作槽) + 加载/错误/空态 + 行插槽 + 分页脚注。
 *  列表页一律套本骨架，禁自写搜索条/筛选条/排序条/空态/分页脚注；卡片行用 BizCard（唯一卡片容器）。
 *  无搜索/筛选/排序的页面不传对应 props 即可（消息/催办口径）。 */
const props = withDefaults(
  defineProps<{
    search?: string;
    searchPlaceholder?: string;
    filters?: ChipOption[];
    filter?: string;
    /** 可排字段（SortBar 单源）；不传 = 该页无排序 */
    sorts?: SortOption[];
    sort?: SortState;
    countText?: string;
    loading?: boolean;
    /** 非空 = 错误态（显示重试钮） */
    error?: string;
    errorTitle?: string;
    empty?: boolean;
    emptyText?: string;
    emptyHint?: string;
    /** 已显条数 + 总条数：total 传入才渲染分页脚注（客户端切片口径） */
    shown?: number;
    total?: number;
  }>(),
  { errorTitle: "加载失败", emptyText: "暂无数据", loading: false, empty: false },
);

const emit = defineEmits<{
  "update:search": [value: string];
  "update:filter": [value: string];
  "update:sort": [value: SortState];
  retry: [];
}>();

const searchModel = computed({
  get: () => props.search ?? "",
  set: (v: string) => emit("update:search", v),
});
const filterModel = computed({
  get: () => props.filter ?? "",
  set: (v: string) => emit("update:filter", v),
});

const hasBar = computed(() => props.countText !== undefined || !!useSlots().tools);
const hasFooter = computed(() => props.total !== undefined && !props.empty && (props.error ?? "") === "" && !props.loading);
const finished = computed(() => props.total !== undefined && (props.shown ?? 0) >= props.total);
</script>

<template>
  <view class="ls">
    <SearchBar v-if="props.search !== undefined" v-model="searchModel" :placeholder="props.searchPlaceholder" />
    <FilterChips v-if="props.filters !== undefined" v-model="filterModel" :options="props.filters" />
    <!-- 第二排筛选（仍必须用 FilterChips 组件，B6 单源不变） -->
    <slot name="filters-extra" />
    <SortBar
      v-if="props.sorts !== undefined && props.sorts.length > 0 && props.sort !== undefined"
      :options="props.sorts"
      :model-value="props.sort"
      @update:model-value="(v: SortState) => emit('update:sort', v)"
    />

    <view v-if="hasBar" class="ls__bar">
      <text v-if="props.countText !== undefined" class="ls__count">{{ props.countText }}</text>
      <slot name="tools" />
    </view>

    <wd-loading v-if="props.loading" class="ls__loading" />
    <EmptyState
      v-else-if="(props.error ?? '') !== ''"
      :text="props.errorTitle"
      :hint="props.error"
      action-text="重试"
      @action="emit('retry')"
    />
    <EmptyState v-else-if="props.empty" :text="props.emptyText" :hint="props.emptyHint" />
    <template v-else>
      <view class="ls__list">
        <slot />
      </view>
      <text v-if="hasFooter && !finished" class="ls__more">上拉加载更多（{{ props.shown ?? 0 }}/{{ props.total }}）</text>
      <wd-loadmore v-else-if="hasFooter" state="finished" finished-text="没有更多了" />
    </template>
  </view>
</template>

<style scoped>
.ls {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  gap: 16rpx;
}

.ls__bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-top: 8rpx;
  min-height: 48rpx;
}

.ls__count {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.ls__loading {
  margin-top: 20vh;
}

.ls__list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.ls__more {
  padding: 8rpx 0;
  text-align: center;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}
</style>
