<script setup lang="ts">
// 任务详情弹层 (「我的任务」只读查看, V238 定案 20③「我的任务转查看入口」):
// 任务概览 (计价组合/预估/保底) + 本月我的 (已报合计/量结状态) + 各月量结记录。
// 数据 = task-view (量结随行) + task-dailies 本月我的行; 只读无写动作。
// 域专用件落页面目录私有 (红线 A7)。
import { computed, shallowRef, watch } from "vue";
import BizButton from "@/components/BizButton.vue";
import KvRow from "@/components/KvRow.vue";
import OaSheet from "@/components/OaSheet.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { fetchMyEmployeeId } from "@/data/attendance";
import { fetchBaseTaskDailies, fetchBaseTaskDetail, type BaseTaskDetail } from "@/data/baseTasks";
import { myOverQty, settleOf, sumMyQty } from "@/biz/baseDaily";

const props = defineProps<{ show: boolean; taskId: string; running: boolean }>();
const emit = defineEmits<{ "update:show": [value: boolean]; fill: [] }>();

const loading = shallowRef(false);
const loadErr = shallowRef("");
const detail = shallowRef<BaseTaskDetail | null>(null);
/** 我的员工 id (会话反查; 未绑定员工档案 = null → 已报合计/我的超量按 0 展示) */
const myEmpId = shallowRef<string | null>(null);
/** 本月已报合计 (null = 未取到, 展示 —) */
const monthQty = shallowRef<number | null>(null);

const ymNow = computed(() => {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
});
const monthSettle = computed(() => (detail.value == null ? null : settleOf(detail.value.settles, ymNow.value)));

watch(
  () => props.show,
  (show) => {
    if (show) void reload();
  },
);

async function reload(): Promise<void> {
  loading.value = true;
  loadErr.value = "";
  detail.value = null;
  monthQty.value = null;
  try {
    const [d, empId, rows] = await Promise.all([
      fetchBaseTaskDetail(props.taskId),
      fetchMyEmployeeId(),
      fetchBaseTaskDailies(props.taskId, ymNow.value),
    ]);
    detail.value = d;
    myEmpId.value = empId == null ? null : String(empId);
    monthQty.value = sumMyQty(rows, myEmpId.value);
  } catch (e) {
    loadErr.value = e instanceof Error && e.message !== "" ? e.message : "加载失败";
  }
  loading.value = false;
}

function onShowChange(v: boolean): void {
  emit("update:show", v);
}

function close(): void {
  emit("update:show", false);
}

function onFill(): void {
  close();
  emit("fill");
}
</script>

<template>
  <OaSheet
    :show="props.show"
    :title="detail == null ? '任务详情' : detail.task.title"
    tall
    @update:show="onShowChange"
  >
    <view
      v-if="loadErr !== ''"
      class="ts__error"
    >
      <text class="ts__error-text">{{ loadErr }}</text>
      <BizButton
        variant="plain"
        size="small"
        @click="reload"
      >
        重试
      </BizButton>
    </view>
    <view
      v-else-if="loading"
      class="ts__loading"
    >
      <text>加载中…</text>
    </view>
    <template v-else-if="detail != null">
      <view class="ts__group">
        <KvRow
          label="项目"
          :value="detail.task.projectName"
        />
        <KvRow
          label="基地"
          :value="detail.task.baseName"
        />
        <KvRow
          label="负责人"
          :value="detail.task.leaderName"
        />
        <KvRow
          label="计价组合"
          :value="detail.task.comboText"
        />
        <KvRow
          label="预估量"
          :value="detail.task.estQty"
        />
        <KvRow
          label="保底量/日"
          :value="detail.task.floorQty === '' ? '0（全量计件）' : detail.task.floorQty"
        />
        <KvRow
          v-if="detail.task.remark !== ''"
          label="备注"
          :value="detail.task.remark"
        />
      </view>

      <SectionHeader title="本月我的" />
      <view class="ts__group">
        <KvRow
          label="已报合计"
          :value="monthQty == null ? '—' : String(monthQty)"
        />
        <KvRow
          label="量结状态"
          :value="monthSettle == null ? '未点结（可继续填报）' : '已点结'"
        />
        <template v-if="monthSettle != null">
          <KvRow
            label="超量合计"
            :value="monthSettle.overTotal"
          />
          <KvRow
            label="我的超量"
            :value="String(myOverQty(monthSettle, myEmpId))"
          />
          <KvRow
            label="点结人"
            :value="monthSettle.settledName"
          />
          <KvRow
            label="点结时间"
            :value="monthSettle.settledAt"
          />
        </template>
      </view>

      <SectionHeader title="量结记录" />
      <view
        v-if="detail.settles.length === 0"
        class="ts__empty"
      >
        <text>暂无量结记录</text>
      </view>
      <view
        v-for="s in detail.settles"
        :key="s.id"
        class="ts__settle"
      >
        <view class="ts__settle-head">
          <text class="ts__settle-ym">{{ s.ym }}</text>
          <text
            v-if="s.ym === ymNow"
            class="ts__settle-cur"
          >本月</text>
        </view>
        <view class="ts__settle-meta">
          <text>超量合计 {{ s.overTotal }} · 我的 {{ myOverQty(s, myEmpId) }}</text>
        </view>
        <view class="ts__settle-meta">
          <text>{{ s.settledName === "" ? "—" : s.settledName }} 点结 · {{ s.settledAt === "" ? "—" : s.settledAt }}</text>
        </view>
      </view>
    </template>
    <template #footer>
      <BizButton
        v-if="props.running"
        block
        @click="onFill"
      >
        去填报
      </BizButton>
      <BizButton
        v-else
        variant="plain"
        block
        @click="close"
      >
        关闭
      </BizButton>
    </template>
  </OaSheet>
</template>

<style scoped>
.ts__error {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16rpx;
  padding: 60rpx 0;
}

.ts__error-text {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
  text-align: center;
}

.ts__loading {
  padding: 60rpx 0;
  text-align: center;
  font-size: 26rpx;
  color: var(--oa-color-text-disabled);
}

.ts__group {
  display: flex;
  flex-direction: column;
}

.ts__empty {
  padding: 24rpx 0;
  text-align: center;
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.ts__settle {
  margin-bottom: 16rpx;
  padding: 20rpx 24rpx;
  border-radius: var(--oa-radius-tile);
  background-color: var(--oa-tint-neutral);
}

.ts__settle-head {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.ts__settle-ym {
  font-size: 28rpx;
  font-weight: 500;
  color: var(--oa-color-text);
}

.ts__settle-cur {
  padding: 2rpx 16rpx;
  border-radius: var(--oa-radius-pill);
  font-size: 22rpx;
  color: var(--oa-color-primary-deep);
  background-color: var(--oa-tint-primary);
}

.ts__settle-meta {
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>
