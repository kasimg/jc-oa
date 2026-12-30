<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import BizFab from "@/components/BizFab.vue";
import ListScreen from "@/components/ListScreen.vue";
import OaPicker from "@/components/OaPicker.vue";
import OaSheet from "@/components/OaSheet.vue";
import { currentMonth, monthOptions } from "@/biz/settle";
import { displayOrDash } from "@/biz/format";
import { toOptions } from "@/biz/options";
import { useSorting, type SortField } from "@/biz/sort";
import { urgeTargetIssue } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { useDirectoryStore } from "@/data/directory";
import { useSettleStore, type UrgeLog } from "@/data/settle";
import { useSessionStore } from "@/data/session";

const store = useSettleStore();
const directory = useDirectoryStore();
const session = useSessionStore();

const loadError = shallowRef("");
const firstLoading = shallowRef(true);
const showUrge = shallowRef(false);
const saving = shallowRef(false);

const pm = shallowRef("");
const month = shallowRef(currentMonth());
const note = shallowRef("");

const monthList = monthOptions();
const pmOptions = computed(() => toOptions(directory.displayNames()));
const canUrge = computed(() => session.hasPoint("settle.urge"));

/** 排序口径：默认按催办时间倒序（最近一次置顶）。 */
const SORT_FIELDS: SortField<UrgeLog>[] = [
  { key: "at", label: "时间", get: (u) => u.at },
  { key: "month", label: "结算周期", get: (u) => u.month },
];
const { state: sort, sorted: sortedRows } = useSorting(() => store.urges, SORT_FIELDS, { key: "at", desc: true });

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await Promise.all([store.fetchUrges(force), directory.fetch()]);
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

async function save(): Promise<void> {
  const issue = urgeTargetIssue(pm.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  try {
    saving.value = true;
    // 2026-11-07 起催办真发站内信（服务端组装正文），回执照实说发给了谁
    await submitWithToast(`已向 ${pm.value} 发送站内催办消息`, () => store.urgePm(pm.value, month.value, note.value));
    showUrge.value = false;
    note.value = "";
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}

function onFab(key: string): void {
  if (key === "urge") showUrge.value = true;
}
</script>

<template>
  <view class="ur">
    <ListScreen
      :count-text="canUrge ? `共 ${store.urges.length} 条催办` : undefined"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="催办记录加载失败"
      :empty="store.urges.length === 0"
      empty-text="还没有催办记录"
      empty-hint="结算或日报拖了，点右下角发起一次催办"
      @retry="load(true)"
    >
      <BizCard v-for="(u, i) in sortedRows" :key="`${u.at}-${i}`" class="ur__card">
        <view class="ur__head">
          <text class="ur__pm">催 {{ u.pm }}</text>
          <text class="ur__at">{{ u.at }}</text>
        </view>
        <text class="ur__meta">周期 {{ u.month }}</text>
        <text v-if="u.note !== ''" class="ur__note">{{ u.note }}</text>
        <text class="ur__by">发起：{{ displayOrDash(u.by) }}</text>
      </BizCard>
    </ListScreen>

    <BizFab v-if="canUrge" :main="[{ key: 'urge', icon: 'add', text: '' }]" @act="onFab" />

    <OaSheet v-model:show="showUrge" title="发起催办">
      <OaPicker
        v-if="pmOptions.length > 0"
        v-model="pm"
        label="催办对象"
        placeholder="选择 PM"
        :columns="pmOptions"
        :z-index="860"
      />
      <wd-input v-else v-model="pm" label="催办对象" placeholder="PM 姓名" />
      <wd-picker v-model="month" label="结算周期" :columns="monthList" :z-index="860" />
      <wd-textarea v-model="note" label="催办说明" placeholder="≤500 字，随站内消息一起发给被催人" :maxlength="500" />
      <template #footer>
        <BizButton variant="plain" block class="ur__sheet-btn" @click="showUrge = false">取消</BizButton>
        <BizButton block class="ur__sheet-btn" :loading="saving" @click="save">发起</BizButton>
      </template>
    </OaSheet>
  </view>
</template>

<style scoped>
.ur__card {
  display: flex;
  flex-direction: column;
  gap: 10rpx;
}

.ur__head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.ur__pm {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.ur__at {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.ur__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.ur__note {
  font-size: 24rpx;
  color: var(--oa-color-text);
}

.ur__by {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.ur__sheet-btn {
  flex: 1;
}
</style>
