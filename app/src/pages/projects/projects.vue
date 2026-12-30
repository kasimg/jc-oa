<script setup lang="ts">
import { computed, shallowRef, watch } from "vue";
import { onLoad, onPullDownRefresh, onReachBottom, onShow } from "@dcloudio/uni-app";

import BizCard from "@/components/BizCard.vue";
import BizFab from "@/components/BizFab.vue";
import FilterChips from "@/components/FilterChips.vue";
import ListScreen from "@/components/ListScreen.vue";
import StatusPill from "@/components/StatusPill.vue";
import { nameList, nameText } from "@/biz/format";
import { usePagedRows } from "@/biz/paging";
import { useSorting, type SortField } from "@/biz/sort";
import { PROJECT_STATES_LIST } from "@/biz/state-texts.gen";
import { projStateTone } from "@/biz/states";
import { useCustomerStore } from "@/data/customers";
import { useProjectStore, type ProjRow } from "@/data/projects";
import { useSessionStore } from "@/data/session";

const store = useProjectStore();
const customers = useCustomerStore();
const session = useSessionStore();

const keyword = shallowRef("");
const state = shallowRef("全部");
/** 客户筛选维（web UI9 同口径）：存展示名（简称||全称）做文本相等判定，空串=全部。 */
const cust = shallowRef("");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

function custCell(p: { customerShort?: string; customerName?: string }): string {
  return p.customerShort ?? p.customerName ?? "";
}

const stateOptions = computed(() => [
  { label: "全部", value: "全部" },
  ...PROJECT_STATES_LIST.map((s) => ({ label: s, value: s, count: store.rows.filter((p) => p.state === s).length })),
]);

const custOptions = computed(() => {
  const counts = new Map<string, number>();
  for (const p of store.rows) {
    const label = custCell(p);
    if (label !== "") counts.set(label, (counts.get(label) ?? 0) + 1);
  }
  const opts = [
    { label: "全部客户", value: "", count: store.rows.length },
    ...[...counts.entries()]
      .sort((a, b) => a[0].localeCompare(b[0], "zh"))
      .map(([label, count]) => ({ label, value: label, count })),
  ];
  // 带参预置的客户还没有项目时选项里没有它，补一项 count=0 保住筛选可清
  if (cust.value !== "" && !counts.has(cust.value)) opts.push({ label: cust.value, value: cust.value, count: 0 });
  return opts;
});

const filtered = computed(() =>
  store.rows.filter((p) => {
    if (state.value !== "全部" && p.state !== state.value) return false;
    if (cust.value !== "" && custCell(p) !== cust.value) return false;
    const k = keyword.value.trim();
    if (k === "") return true;
    const custName = custCell(p);
    return p.name.includes(k) || p.id.includes(k) || custName.includes(k) || nameList(p.pms, p.pm).some((n) => n.includes(k));
  }),
);

const canCreate = computed(() => session.hasPoint("project.create"));

/** 「没有权限」与「有权限但筛空了」必须分开说，否则用户会以为是自己的关键词筛没了 */
const emptyText = computed(() => (store.denied ? "当前账号没有项目数据权限" : "没有匹配的项目"));
const emptyHint = computed(() =>
  store.denied ? "可联系管理员开通项目查看范围；下拉可刷新" : "换个关键词或状态筛选；下拉可刷新",
);

/** 排序口径：项目列表默认按开始时间倒序（最近开始的项目置顶），另可按创建/截止时间与名称排。 */
const SORT_FIELDS: SortField<ProjRow>[] = [
  { key: "started", label: "开始时间", get: (p) => p.started },
  { key: "createdAt", label: "创建时间", get: (p) => p.createdAt },
  { key: "deadline", label: "截止时间", get: (p) => p.deadline },
  { key: "name", label: "项目名称", get: (p) => p.name, desc: false },
];
const { state: sort, sorted } = useSorting(() => filtered.value, SORT_FIELDS, { key: "started", desc: true });

/** 客户端分页（接口无服务端分页，与 web 每页 10 条同口径）；切筛选/排序回第一页。顶层解构让模板自动解包。 */
const { visible: pageRows, loadMore: loadMorePage, reset: resetPage } = usePagedRows(
  () => sorted.value,
  10,
);
watch([state, keyword, cust], () => resetPage());
watch(sort, () => resetPage());
onReachBottom(() => loadMorePage());

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetch(force);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onLoad(async (query) => {
  // 客户详情「查看项目」带 ?cust=<客户id> 进来预置客户筛选（app 列表页带参进入首例，仿详情页 onLoad 惯例）
  const cid = typeof query?.cust === "string" ? query.cust : "";
  if (cid === "") return;
  try {
    await customers.fetch(false);
  } catch {
    return; // 客户档拉不齐就不预置，列表照常全量展示
  }
  const c = customers.find(cid);
  if (c != null) cust.value = c.short !== "" && c.short !== c.name ? c.short : c.name;
});

onShow(() => {
  void load(false);
});

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

function open(id: string): void {
  uni.navigateTo({ url: `/pages/project-detail/project-detail?id=${encodeURIComponent(id)}` });
}

function metaText(p: { customerShort?: string; customerName?: string; pms: string[]; pm: string }): string {
  const cust = p.customerShort ?? p.customerName ?? "";
  const pm = nameText(nameList(p.pms, p.pm));
  return cust === "" ? `负责人：${pm}` : `${cust} · ${pm}`;
}

function rangeText(p: { started: string; deadline: string }): string {
  // 后端日期即 YYYY-MM-DD 文本，直接截展示位，不走 Date 解析（免时区偏移）。
  const start = p.started === "" ? "—" : p.started.slice(0, 10);
  const end = p.deadline === "" ? "未定" : p.deadline.slice(0, 10);
  return `${start} ~ ${end}`;
}

function onFab(key: string): void {
  if (key === "create") uni.navigateTo({ url: "/pages/project-form/project-form" });
}
</script>

<template>
  <view class="prj">
    <ListScreen
      v-model:search="keyword"
      search-placeholder="搜索项目名 / 编号 / 客户 / 负责人"
      v-model:filter="state"
      :filters="stateOptions"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :count-text="`共 ${filtered.length} 个项目`"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="项目加载失败"
      :empty="filtered.length === 0"
      :empty-text="emptyText"
      :empty-hint="emptyHint"
      :shown="pageRows.length"
      :total="filtered.length"
      @retry="load(true)"
    >
      <template #filters-extra>
        <FilterChips v-if="custOptions.length > 1" v-model="cust" :options="custOptions" />
      </template>

      <BizCard v-for="p in pageRows" :key="p.id" hover class="prj__card" @click="open(p.id)">
        <view class="prj__head">
          <text class="prj__name">{{ p.name }}</text>
          <StatusPill :text="p.state" :tone="projStateTone(p.state)" />
        </view>
        <text class="prj__meta">{{ metaText(p) }}</text>
        <text class="prj__meta">{{ rangeText(p) }} · {{ p.id }}</text>
      </BizCard>
    </ListScreen>

    <BizFab v-if="canCreate" :main="[{ key: 'create', icon: 'add', text: '' }]" @act="onFab" />
  </view>
</template>

<style scoped>
.prj__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.prj__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.prj__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.prj__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
