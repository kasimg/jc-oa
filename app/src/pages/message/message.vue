<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import { displayOrDash } from "@/biz/format";
import { useSorting, type SortField } from "@/biz/sort";
import { openLink, DATA_CHANGED_EVENT } from "@/data/push";
import { submitWithToast } from "@/data/feedback";
import { syncMessageBadge, useMessageStore, type Msg } from "@/data/messages";

const store = useMessageStore();

const loadError = shallowRef("");
const firstLoading = shallowRef(true);

/** 排序口径：默认按消息时间倒序（新消息置顶）。 */
const SORT_FIELDS: SortField<Msg>[] = [
  { key: "createdAt", label: "时间", get: (m) => m.createdAt },
  { key: "title", label: "标题", get: (m) => m.title, desc: false },
];
const { state: sort, sorted: sortedRows } = useSorting(() => store.rows, SORT_FIELDS, { key: "createdAt", desc: true });

const countText = computed(() =>
  store.rows.length > 0 ? (store.unreadCount > 0 ? `${store.unreadCount} 条未读` : "全部已读") : undefined,
);

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetch(force);
    syncMessageBadge(store.unreadCount);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onShow(() => {
  void load(true);
});

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

// 推送到达=站内信可能新增,消息页立即重取(tabBar 页常驻,订阅即终身,无需解绑)
uni.$on(DATA_CHANGED_EVENT, () => void load(true));

async function tap(msg: Msg): Promise<void> {
  if (!msg.read) {
    try {
      await store.readOne(msg.id);
      syncMessageBadge(store.unreadCount);
    } catch {
      // 已读失败不拦跳转
    }
  }
  openLink(msg.link);
}

async function readAll(): Promise<void> {
  try {
    await submitWithToast("已全部标记已读", async () => {
      await store.readAll();
      syncMessageBadge(store.unreadCount);
    });
  } catch {
    // 失败原因已由写反馈出口提示
  }
}
</script>

<template>
  <view class="msg">
    <ListScreen
      :count-text="countText"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="消息加载失败"
      :empty="store.rows.length === 0"
      empty-text="还没有消息"
      empty-hint="审批到达你、单据状态变化时都会在这里提醒"
      @retry="load(true)"
    >
      <template #tools>
        <BizButton v-if="store.unreadCount > 0" variant="plain" size="small" @click="readAll">全部已读</BizButton>
      </template>

      <BizCard
        v-for="m in sortedRows"
        :key="String(m.id)"
        hover
        class="msg__card"
        :class="{ 'msg__card--unread': !m.read }"
        @click="tap(m)"
      >
        <view class="msg__head">
          <view class="msg__dot" :class="{ 'msg__dot--on': !m.read }" />
          <text class="msg__title">{{ m.title }}</text>
          <text class="msg__at">{{ displayOrDash(m.at) }}</text>
        </view>
        <text class="msg__body">{{ m.body }}</text>
      </BizCard>
    </ListScreen>
  </view>
</template>

<style scoped>
.msg__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.msg__card--unread {
  background-color: var(--oa-tint-primary);
}

.msg__head {
  display: flex;
  align-items: center;
  gap: 14rpx;
}

.msg__dot {
  width: 14rpx;
  height: 14rpx;
  border-radius: 50%;
  background-color: var(--oa-tint-neutral);
  flex: none;
}

.msg__dot--on {
  background-color: var(--oa-color-danger);
}

.msg__title {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.msg__at {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}

.msg__body {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>
