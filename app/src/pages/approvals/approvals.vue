<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onReachBottom, onShow } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import StatusPill from "@/components/StatusPill.vue";
import { dateRangeText, statusTone, useApprovalStore } from "@/data/approval";

/** 审批中心列表页（审批线刀2 切片1）：待办/我发起两 tab，服务端分页（page/size 参数照 web）；
 *  状态词面一律吃服务端 statusText，配色按状态码走 data 层单源。
 *  切片2：「我发起」tab 列表头接入口，跳发起表单页。 */
const store = useApprovalStore();

const PAGE_SIZE = 20;
const tab = shallowRef(0);
const firstLoading = shallowRef(true);
const loadingMore = shallowRef(false);
const loadError = shallowRef("");

const current = computed(() => (tab.value === 0 ? store.todo : store.mine));
const rows = computed(() => current.value.rows);
const noMore = computed(() => rows.value.length >= current.value.total);

async function load(): Promise<void> {
  loadError.value = "";
  try {
    await Promise.all([
      store.loadTodoPage(1, PAGE_SIZE),
      store.loadMinePage({ formType: "", status: "", page: 1, size: PAGE_SIZE }),
    ]);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onShow(() => {
  void load();
});

onPullDownRefresh(() => {
  load().finally(() => uni.stopPullDownRefresh());
});

/** 上拉加载：当前 tab 续页追加（服务端分页脚注由 ListScreen 收口） */
onReachBottom(() => {
  void loadMore();
});

async function loadMore(): Promise<void> {
  const cur = current.value;
  if (loadingMore.value || noMore.value || loadError.value !== "") return;
  loadingMore.value = true;
  try {
    if (tab.value === 0) await store.loadTodoPage(cur.page + 1, cur.size);
    else await store.loadMinePage({ formType: "", status: "", page: cur.page + 1, size: cur.size });
  } catch {
    // 续页失败不打断列表，下拉刷新重试
  } finally {
    loadingMore.value = false;
  }
}

/** 行点入详情带视角（web ApprovalDetailDrawer 的 canReview/canUndo 载体）：待办 tab = 当前节点
 *  审批人，我发起 tab = 发起人；后端仍是最终闸（APR-1030/1040）。 */
function open(id: string): void {
  const role = tab.value === 0 ? "review" : "mine";
  uni.navigateTo({ url: `/pages/approval-detail/approval-detail?id=${encodeURIComponent(id)}&role=${role}` });
}

function startApply(): void {
  uni.navigateTo({ url: "/pages/approval-apply-form/approval-apply-form" });
}
</script>

<template>
  <view class="ap">
    <wd-tabs v-model="tab" class="ap__tabs">
      <wd-tab title="待办" />
      <wd-tab title="我发起" />
    </wd-tabs>
    <ListScreen
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="审批列表加载失败"
      :empty="rows.length === 0"
      :empty-text="tab === 0 ? '没有待你审批的单据' : '你还没有发起过审批'"
      empty-hint="与网页端审批中心同源；下拉可刷新"
      :count-text="`${current.total} 单`"
      :shown="rows.length"
      :total="current.total"
      @retry="load"
    >
      <template #tools>
        <BizButton v-if="tab === 1" size="small" @click="startApply">发起审批</BizButton>
      </template>
      <BizCard v-for="r in rows" :key="r.id" hover class="ap__card" @click="open(r.id)">
        <view class="ap__head">
          <text class="ap__type">{{ r.formTypeText === "" ? "审批单" : r.formTypeText }}</text>
          <StatusPill :text="r.statusText" :tone="statusTone(r.status)" />
        </view>
        <text class="ap__meta">{{ r.applicantName === "" ? "—" : r.applicantName }} · {{ dateRangeText(r) }}</text>
        <text v-if="r.reason !== ''" class="ap__reason">{{ r.reason }}</text>
      </BizCard>
    </ListScreen>
  </view>
</template>

<style scoped>
.ap {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.ap__tabs {
  background-color: var(--oa-color-surface);
}

.ap__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.ap__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.ap__type {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ap__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.ap__reason {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
