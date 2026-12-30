<script setup lang="ts">
import { shallowRef, watch } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import BizCard from "@/components/BizCard.vue";
import EmptyState from "@/components/EmptyState.vue";
import OaSheet from "@/components/OaSheet.vue";
import SearchBar from "@/components/SearchBar.vue";
import { docCatText, docFilesText } from "@/biz/docs";
import { useDocsStore, type KbFileRow } from "@/data/docs";
import { previewFile } from "@/data/files";

const store = useDocsStore();

const keyword = shallowRef("");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);
const loadedOnce = shallowRef(false);

const showFiles = shallowRef(false);
const activeDoc = shallowRef<KbFileRow | null>(null);

let timer: ReturnType<typeof setTimeout> | undefined;

async function search(k: string): Promise<void> {
  loadError.value = "";
  try {
    await store.search(k);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
    loadedOnce.value = true;
  }
}

/** 关键词防抖 300ms 走后端模糊筛（title/note）。 */
watch(keyword, (v) => {
  if (timer !== undefined) clearTimeout(timer);
  timer = setTimeout(() => void search(v), 300);
});

onShow(() => {
  if (!loadedOnce.value) void search("");
});

onPullDownRefresh(() => {
  search(keyword.value).finally(() => uni.stopPullDownRefresh());
});

function tapDoc(row: KbFileRow): void {
  if (row.files.length === 0) return;
  if (row.files.length === 1) {
    previewFile(row.files[0]?.path ?? "");
    return;
  }
  activeDoc.value = row;
  showFiles.value = true;
}
</script>

<template>
  <view class="doc">
    <SearchBar v-model="keyword" placeholder="搜索制度标题 / 说明" />

    <wd-loading v-if="firstLoading && loadError === ''" class="doc__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="制度文档加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => search(keyword)"
    />
    <EmptyState
      v-else-if="store.rows.length === 0"
      text="没有符合条件的制度文档"
      :hint="store.keyword !== '' ? '换个关键词试试' : '文档由管理员发布；下拉可刷新'"
    />
    <view v-else class="doc__list">
      <BizCard
        v-for="d in store.rows"
        :key="d.id"
        hover
        class="doc__row"
        @click="tapDoc(d)"
      >
          <view class="doc__head">
            <text class="doc__title">{{ d.title }}</text>
            <text class="doc__cat">{{ docCatText(d.cat) }}</text>
          </view>
          <text v-if="d.note !== ''" class="doc__note">{{ d.note }}</text>
        <text class="doc__meta">{{ docFilesText(d.files) }}{{ d.updatedAt !== "" ? ` · 更新于 ${d.updatedAt}` : "" }}</text>
      </BizCard>
    </view>

    <OaSheet v-model:show="showFiles" :title="activeDoc?.title ?? '附件'">
      <view
        v-for="f in activeDoc?.files ?? []"
        :key="f.path"
        class="doc__file"
        hover-class="doc__file--hover"
        :hover-start-time="40"
        @click="previewFile(f.path)"
      >
        <text class="doc__file-name">{{ f.name }}</text>
        <text class="doc__file-meta">{{ f.size > 0 ? `${f.size} 字节` : "附件" }}</text>
      </view>
    </OaSheet>
  </view>
</template>

<style scoped>
.doc {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  gap: 16rpx;
}

.doc__loading {
  margin-top: 20vh;
}

.doc__list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
}

.doc__row {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.doc__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.doc__title {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc__cat {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}

.doc__note {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc__meta {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.doc__file {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
  padding: 24rpx 8rpx;
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-color-bg);
}

.doc__file--hover {
  opacity: 0.85;
}

.doc__file-name {
  font-size: 26rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.doc__file-meta {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  flex: none;
}
</style>
