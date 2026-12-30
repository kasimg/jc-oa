<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import StatusPill from "@/components/StatusPill.vue";
import { assetState, assetStateTone } from "@/biz/assets";
import { useAssetsStore } from "@/data/assets";
import { useSessionStore } from "@/data/session";

const store = useAssetsStore();
const session = useSessionStore();

const loadError = shallowRef("");
const firstLoading = shallowRef(true);

/** 本人持有口径：assetState 从流转记录现算 holder，与会话 displayName 比对（老 app/web 同口径移植）。 */
const held = computed(() =>
  store.items
    .map((item) => ({ item, st: assetState(store.logs, item.id) }))
    .filter((r) => r.st.holder === session.name)
    .sort((a, b) => (a.st.since < b.st.since ? 1 : -1)),
);

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchAssets(force);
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

function metaText(a: { cat: string; model: string; sn: string }): string {
  const parts = [a.cat, a.model, a.sn].filter((p) => p.trim() !== "");
  return parts.length > 0 ? parts.join(" · ") : "—";
}
</script>

<template>
  <view class="ast">
    <wd-loading v-if="firstLoading && loadError === ''" class="ast__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="资产数据加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load(true)"
    />
    <EmptyState
      v-else-if="held.length === 0"
      text="你名下暂无资产"
      hint="领用/调拨到岗后自动出现在这里；下拉可刷新"
    />
    <view v-else class="ast__list">
      <BizCard v-for="{ item, st } in held" :key="item.id" class="ast__row">
        <view class="ast__head">
          <text class="ast__name">{{ item.name }}</text>
          <StatusPill :text="st.state" :tone="assetStateTone(st.state)" />
        </view>
        <text class="ast__meta">{{ metaText(item) }}</text>
        <text class="ast__code">编号 {{ item.id }}{{ st.since !== "" ? ` · 更新于 ${st.since}` : "" }}</text>
      </BizCard>
    </view>
  </view>
</template>

<style scoped>
.ast {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.ast__loading {
  margin-top: 20vh;
}

.ast__list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.ast__row {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.ast__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.ast__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ast__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.ast__code {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}
</style>
