<script setup lang="ts">
// 我的任务 (基地任务) — 在册成员当事人视图 (GET /api/base/tasks?tab=mine, V219)。
// V238 定案 20③ 转查看入口: 行点击开任务详情弹层 (只读, 当月已点结量随行展示);
// 填报入口 = 卡片「去填报」跳今日填报页 (base-daily, 全任务一起填)。
// 状态色三态; 列表骨架走 ListScreen 单源 (红线 B5); 详情弹层为页面私有件 (红线 A7)。
// 无搜索/筛选 (本人任务量级个位数), 不传对应 props 即可。
import { computed, shallowRef } from "vue";
import { onShow } from "@dcloudio/uni-app";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import TaskDetailSheet from "./TaskDetailSheet.vue";
import {
  MY_BASE_TASKS, isBaseTaskRunning, loadMyBaseTasks, type BaseTaskRow,
} from "@/data/baseTasks";

const loading = shallowRef(false);
const errorMsg = shallowRef("");

async function reload(): Promise<void> {
  loading.value = true;
  errorMsg.value = "";
  try {
    await loadMyBaseTasks();
  } catch (e) {
    errorMsg.value = e instanceof Error && e.message !== "" ? e.message : "加载失败";
  }
  loading.value = false;
}

// 后台切回/登录切换强拉 (onShow; 首启由 onMounted 兜一次防 onShow 早于 ready)
onShow(() => {
  void reload();
});

const rows = computed(() => MY_BASE_TASKS);

function statusClass(row: BaseTaskRow): string {
  if (isBaseTaskRunning(row)) return "mt__tag--warn";
  if (row.status === 2) return "mt__tag--up";
  return "mt__tag--mute";
}

// 行点击 = 只读详情 (当月已点结量随行); 填报走卡片「去填报」直达今日填报页
const sheetTaskId = shallowRef("");
const sheetRunning = shallowRef(false);
const showDetail = shallowRef(false);

function openDetail(row: BaseTaskRow): void {
  sheetTaskId.value = row.id;
  sheetRunning.value = isBaseTaskRunning(row);
  showDetail.value = true;
}

function goFill(): void {
  uni.navigateTo({ url: "/pages/base-daily/base-daily" });
}
</script>

<template>
  <view class="mt-page">
    <ListScreen
      :loading="loading"
      :error="errorMsg"
      :empty="rows.length === 0"
      empty-text="还没有基地任务"
      empty-hint="项目负责人在项目详情里下发任务后, 你会出现在这里"
      :shown="rows.length"
      :total="rows.length"
      @retry="reload"
    >
      <BizCard
        v-for="r in rows"
        :key="r.id"
        class="mt__card"
        @click="openDetail(r)"
      >
        <view class="mt__head">
          <text class="mt__title">{{ r.title }}</text>
          <text class="mt__tag" :class="statusClass(r)">{{ r.statusText }}</text>
        </view>
        <view class="mt__meta">
          <text class="mt__meta-item">{{ r.projectName }}</text>
          <text class="mt__meta-item">{{ r.baseName }}</text>
        </view>
        <view class="mt__foot">
          <text class="mt__meta-item">负责人 {{ r.leaderName || "—" }}</text>
          <text
            v-if="isBaseTaskRunning(r)"
            class="mt__link"
            @click.stop="goFill"
          >去填报 →</text>
        </view>
      </BizCard>
    </ListScreen>

    <TaskDetailSheet
      v-model:show="showDetail"
      :task-id="sheetTaskId"
      :running="sheetRunning"
      @fill="goFill"
    />
  </view>
</template>

<style scoped>
.mt-page {
  min-height: 100vh;
  padding: var(--oa-space-page);
}

.mt__card {
  margin-bottom: 20rpx;
}

.mt__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.mt__title {
  flex: 1;
  margin-right: 16rpx;
  font-size: 28rpx;
  font-weight: 500;
  color: var(--oa-color-text);
}

.mt__tag {
  padding: 4rpx 16rpx;
  border-radius: var(--oa-radius-pill);
  font-size: 22rpx;
}

.mt__tag--warn {
  color: var(--oa-color-warn);
  background-color: var(--oa-color-warn-soft);
}

.mt__tag--up {
  color: var(--oa-color-up);
  background-color: var(--oa-color-up-soft);
}

.mt__tag--mute {
  color: var(--oa-color-text-secondary);
  background-color: var(--oa-color-line);
}

.mt__meta {
  display: flex;
  gap: 24rpx;
  margin-top: 12rpx;
}

.mt__meta-item {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.mt__foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 12rpx;
}

.mt__link {
  font-size: 24rpx;
  color: var(--oa-color-accent);
}
</style>
