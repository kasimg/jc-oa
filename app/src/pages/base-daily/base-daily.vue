<script setup lang="ts">
// 今日填报 (基地任务, V238 定案 20③改版) — 参与中任务全量纵向一起填, 一次保存:
// 默认今天, 可切日期补填 (≤今天, 服务端同天覆盖语义不变); dirty 检查 (没改不发,
// 服务端值不变也不落痕); 串行逐条提交 (服务端无批量口), 首败即停——已成功项记下现值
// 不再重发, 重试 = 再点保存; 失败原因带任务名上屏。在册成员自填 (empId 空 = 自己,
// 后端当事人闸); 我的行经会话反查员工 id 选取 (attendance/self 读口, 未绑定 = 无预填)。
// 表单页禁 FAB (红线 B7): 主按钮固定底部全宽。
import { computed, ref, shallowRef } from "vue";
import { onLoad } from "@dcloudio/uni-app";
import BizButton from "@/components/BizButton.vue";
import EmptyState from "@/components/EmptyState.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { dateText, displayOrDash } from "@/biz/format";
import { pickMyRow, qtyDirty, qtyNum } from "@/biz/baseDaily";
import { baseDailyQtyIssue } from "@/biz/validators";
import { fetchMyEmployeeId } from "@/data/attendance";
import {
  MY_BASE_TASKS,
  fetchBaseTaskDailies,
  isBaseTaskRunning,
  loadMyBaseTasks,
  submitBaseDaily,
  type BaseTaskRow,
} from "@/data/baseTasks";
import { showFailure, showHint, submitWithToast } from "@/data/feedback";

/** 单任务填报条目 (loaded = 该日服务端现值; input = 输入值; 数值等值 = 未改动) */
interface FillItem {
  task: BaseTaskRow;
  loaded: string;
  input: string;
}

const loading = shallowRef(false);
const loadErr = shallowRef("");
const ready = shallowRef(false);
const saving = shallowRef(false);

/** 填报日期 (默认今天; ≤ 今天可补填, 未来日期服务端也拒) */
const dateTs = shallowRef(Date.now());
/** 我的员工 id (会话反查; 未绑定员工档案 = null → 无预填无覆盖提示) */
const myEmpId = shallowRef<string | null>(null);
/** 各任务填报条目 (整体重建; 输入框 v-model 直写 item.input 走深代理) */
const items = ref<FillItem[]>([]);

const dateStr = computed(() => dateText(dateTs.value));
const maxTodayTs = computed(() => {
  const d = new Date();
  d.setHours(23, 59, 59, 999);
  return d.getTime();
});
const dirtyCount = computed(() => items.value.filter((it) => qtyDirty(it.input, it.loaded)).length);

onLoad(() => {
  void reload();
});

async function reload(): Promise<void> {
  loading.value = true;
  loadErr.value = "";
  try {
    await loadMyBaseTasks();
    const empId = await fetchMyEmployeeId();
    myEmpId.value = empId == null ? null : String(empId);
    await loadDateRows();
  } catch (e) {
    loadErr.value = e instanceof Error && e.message !== "" ? e.message : "加载失败";
  }
  ready.value = true;
  loading.value = false;
}

/** 重建填报条目: 参与中任务 × 选中日期我的现值 (预填/覆盖提示) */
async function loadDateRows(): Promise<void> {
  const tasks = MY_BASE_TASKS.filter(isBaseTaskRunning);
  const ym = dateStr.value.slice(0, 7);
  const rowsList = await Promise.all(tasks.map((t) => fetchBaseTaskDailies(t.id, ym)));
  items.value = tasks.map((task, i) => {
    const mine = pickMyRow(rowsList[i] ?? [], myEmpId.value, dateStr.value);
    const loaded = mine == null ? "" : mine.qty;
    return { task, loaded, input: loaded };
  });
}

/** 换日期重读该日现值 (未保存的输入随切换丢弃; 服务端数据不受影响) */
async function onDateChange(): Promise<void> {
  try {
    await loadDateRows();
  } catch (e) {
    showFailure(e, "读取日报失败");
  }
}

async function saveAll(): Promise<void> {
  const dirty = items.value.filter((it) => qtyDirty(it.input, it.loaded));
  for (const it of dirty) {
    const issue = baseDailyQtyIssue(it.task.title, it.input);
    if (issue !== "") {
      showHint(issue);
      return;
    }
  }
  try {
    saving.value = true;
    await submitWithToast("已保存任务日报", async () => {
      for (const it of dirty) {
        try {
          await submitBaseDaily(it.task.id, dateStr.value, qtyNum(it.input));
          it.loaded = it.input;
        } catch (e) {
          throw new Error(
            `「${it.task.title}」${e instanceof Error && e.message !== "" ? e.message : "保存失败"}`,
            { cause: e },
          );
        }
      }
    });
  } catch {
    // 失败原因已由写反馈出口提示 (含任务名); 已成功项现值已记下, 重试 = 再点保存
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="bd">
    <EmptyState
      v-if="loadErr !== ''"
      text="加载失败"
      :hint="loadErr"
      action-text="重试"
      @action="reload"
    />
    <view
      v-else-if="!ready || loading"
      class="bd__loading"
    >
      <text>加载中…</text>
    </view>
    <EmptyState
      v-else-if="items.length === 0"
      text="没有进行中的任务"
      hint="项目负责人下发任务并把您加入后, 在这里一起填报"
    />
    <template v-else>
      <SectionHeader title="填报日期" />
      <view class="bd__panel">
        <wd-datetime-picker
          v-model="dateTs"
          type="date"
          label="日期"
          required
          :max-date="maxTodayTs"
          title="选择日期"
          @confirm="onDateChange"
        />
        <view class="bd__hint">
          <text>默认今天; 可选此前日期补填, 未来日期不可填</text>
        </view>
      </view>

      <SectionHeader :title="`当日工作量 · ${dateStr}`" />
      <view
        v-for="it in items"
        :key="it.task.id"
        class="bd__panel"
      >
        <view class="bd__task-head">
          <text class="bd__task-title">{{ it.task.title }}</text>
          <text
            v-if="it.task.comboText !== ''"
            class="bd__task-combo"
          >{{ it.task.comboText }}</text>
        </view>
        <view class="bd__task-meta">
          <text class="bd__meta-item">预估 {{ displayOrDash(it.task.estQty) }}</text>
          <text class="bd__meta-item">保底 {{ qtyNum(it.task.floorQty) }}/日</text>
        </view>
        <wd-input
          v-model="it.input"
          type="digit"
          label="当日量"
          placeholder="留空按 0 计（停报）"
        />
        <view
          v-if="it.loaded !== '' && qtyDirty(it.input, it.loaded)"
          class="bd__hint bd__hint--warn"
        >
          <text>当天已有日报 {{ it.loaded }}, 保存将覆盖</text>
        </view>
        <view
          v-else-if="it.loaded !== ''"
          class="bd__hint"
        >
          <text>当日已报 {{ it.loaded }}</text>
        </view>
      </view>

      <view class="bd__note">
        <text>只填实际完成的量, 可超可欠, 以实际为准; 非出勤天也可填 (加班情形)</text>
      </view>

      <view class="bd__bottom">
        <BizButton
          block
          class="bd__bottom-btn"
          :loading="saving"
          :disabled="dirtyCount === 0"
          @click="saveAll"
        >
          {{ dirtyCount > 0 ? `保存（${dirtyCount} 项改动）` : "保存日报" }}
        </BizButton>
      </view>
    </template>
  </view>
</template>

<style scoped>
.bd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 200rpx;
}

.bd__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.bd__loading {
  padding: 40vh 0 0;
  text-align: center;
  font-size: 26rpx;
  color: var(--oa-color-text-disabled);
}

.bd__task-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 16rpx;
  padding: 20rpx 0 4rpx;
}

.bd__task-title {
  font-size: 28rpx;
  font-weight: 500;
  color: var(--oa-color-text);
}

.bd__task-combo {
  flex: none;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.bd__task-meta {
  display: flex;
  gap: 24rpx;
  padding-bottom: 8rpx;
}

.bd__meta-item {
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}

.bd__hint {
  padding: 8rpx 0 16rpx;
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.bd__hint--warn {
  color: var(--oa-color-warn);
}

.bd__note {
  margin-top: 20rpx;
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.bd__bottom {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  display: flex;
  gap: 20rpx;
  padding: 20rpx var(--oa-space-page) calc(20rpx + env(safe-area-inset-bottom));
  background-color: var(--oa-color-surface);
  border-top: 2rpx solid var(--oa-color-line);
}

.bd__bottom-btn {
  flex: 1;
}
</style>
