<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import ApprovalPair from "@/components/ApprovalPair.vue";
import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import ListScreen from "@/components/ListScreen.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaSheet from "@/components/OaSheet.vue";
import StatusPill from "@/components/StatusPill.vue";
import { actionLabel, useSettleStore, type MyTask } from "@/data/settle";
import { applyStateTone } from "@/biz/settle";
import { useSorting, type SortField } from "@/biz/sort";
import { rejectNoteIssue } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { syncTodoBadge } from "@/data/messages";
import { DATA_CHANGED_EVENT } from "@/data/push";

const store = useSettleStore();

const tab = shallowRef<"pending" | "mine">("pending");
const loadError = shallowRef("");
const firstLoading = shallowRef(true);

const tabOptions = computed(() => [
  { label: "待我处理", value: "pending", count: store.pending.length },
  { label: "我发起的", value: "mine", count: store.mine.length },
]);
const rows = computed(() => (tab.value === "pending" ? store.pending : store.mine));

/** 排序口径：默认按创建时间倒序（新单置顶）；两桶共用同一排序状态。 */
const SORT_FIELDS: SortField<MyTask>[] = [
  { key: "at", label: "创建时间", get: (t) => t.at },
  { key: "amount", label: "结算金额", get: (t) => t.amount },
  { key: "period", label: "结算周期", get: (t) => t.period },
];
const { state: sort, sorted: sortedRows } = useSorting(() => rows.value, SORT_FIELDS, { key: "at", desc: true });

async function load(force: boolean): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchMyTasks(force);
    syncTodoBadge(store.pending.length);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  } finally {
    firstLoading.value = false;
  }
}

onShow(() => {
  // 每次回到待办都重取：写动作可能发生在别的页（结算列表/详情），这里以服务端为准。
  void load(true);
});

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

// 推送到达=单据可能被推进,待办页立即重取(tabBar 页常驻,订阅即终身,无需解绑)
uni.$on(DATA_CHANGED_EVENT, () => void load(true));

function openDetail(code: string): void {
  uni.navigateTo({ url: `/pages/settle-detail/settle-detail?id=${encodeURIComponent(code)}` });
}

/** 成对动作（pass+reject 同现）走 ApprovalPair 胶囊款；其余单动作小钮（pass 单独出现仍保持主色实底）。 */
const paired = (t: MyTask): boolean => t.actions.includes("pass") && t.actions.includes("reject");
const singles = (t: MyTask): string[] => t.actions.filter((a) => !paired(t) || (a !== "pass" && a !== "reject"));
const singleVariant = (action: string): "primary" | "plain" | "danger-plain" =>
  action === "pass" ? "primary" : action === "reject" ? "danger-plain" : "plain";

/** 通过类动作（pass/draft-submit/resubmit/withdraw）弹确认后执行；reject 另开意见弹层。 */
function runAction(task: MyTask, action: string): void {
  if (action === "reject") {
    openReject(task.code);
    return;
  }
  confirmTask.value = task;
  confirmAction.value = action;
  showConfirm.value = true;
}

const confirmContent = computed(() => {
  const tips: Record<string, string> = {
    pass: "通过后流向下一节点，确定？",
    "draft-submit": "提交草稿进入审批链，提交后明细锁定。确定？",
    resubmit: "重新提交后全链重走。确定？",
    withdraw: "撤回后回到草稿，可继续修改。确定？",
  };
  return tips[confirmAction.value] ?? "确定执行该操作？";
});

const confirmTask = shallowRef<MyTask | null>(null);
const confirmAction = shallowRef("");
const showConfirm = shallowRef(false);
const confirming = shallowRef(false);

async function doConfirm(): Promise<void> {
  // 钦定样板 (仓根模板映射表引用): app 写动作消费形态照此 —— submitWithToast + 空 catch 注释 + finally 清 busy
  const t = confirmTask.value;
  const action = confirmAction.value;
  if (t == null || action === "") return;
  try {
    confirming.value = true;
    await submitWithToast(`已${actionLabel(action)}`, () => act(t.code, action));
    showConfirm.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    confirming.value = false;
  }
}

async function act(id: string, action: string): Promise<void> {
  if (action === "pass") await store.pass(id);
  else if (action === "draft-submit") await store.draftSubmit(id);
  else if (action === "resubmit") await store.resubmit(id);
  else if (action === "withdraw") await store.withdraw(id);
  await load(true);
}

// —— 驳回弹层（意见必填 STL-0003）——
const showReject = shallowRef(false);
const rejectId = shallowRef("");
const rejectNote = shallowRef("");
const rejecting = shallowRef(false);

function openReject(id: string): void {
  rejectId.value = id;
  rejectNote.value = "";
  showReject.value = true;
}

async function doReject(): Promise<void> {
  const issue = rejectNoteIssue(rejectNote.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  try {
    rejecting.value = true;
    await submitWithToast("已驳回", async () => {
      await store.reject(rejectId.value, rejectNote.value);
      await load(true);
    });
    showReject.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    rejecting.value = false;
  }
}
</script>

<template>
  <view class="todo">
    <ListScreen
      v-model:filter="tab"
      :filters="tabOptions"
      :sorts="SORT_FIELDS"
      v-model:sort="sort"
      :loading="firstLoading && loadError === ''"
      :error="loadError"
      error-title="待办加载失败"
      :empty="rows.length === 0"
      :empty-text="tab === 'pending' ? '没有等你处理的单据' : '还没有发起过结算'"
      :empty-hint="tab === 'pending' ? '审批到你这里时，推送和这个页面都会找到你' : '从工作台「发起结算」或项目详情里发起'"
      @retry="load(true)"
    >
      <BizCard v-for="t in sortedRows" :key="`${t.code}-${t.version}`" hover class="todo__card" @click="openDetail(t.code)">
        <view class="todo__head">
          <text class="todo__name">{{ t.projectName }}</text>
          <view class="todo__pills">
            <text class="todo__type">{{ t.typeText }}</text>
            <StatusPill :text="t.statusText" :tone="applyStateTone(t.status)" />
          </view>
        </view>
        <text class="todo__meta">{{ t.supplierName }} · 周期 {{ t.period }}</text>
        <view class="todo__amount-row">
          <AmountText :value="t.amount" />
          <text class="todo__code">{{ t.code }}</text>
        </view>
        <view v-if="t.actions.length > 0" class="todo__actions" @click.stop>
          <template v-if="paired(t)">
            <ApprovalPair @pass="runAction(t, 'pass')" @reject="runAction(t, 'reject')" />
          </template>
          <BizButton
            v-for="action in singles(t)"
            :key="action"
            size="small"
            :variant="singleVariant(action)"
            class="todo__btn"
            @click="runAction(t, action)"
          >
            {{ actionLabel(action) }}
          </BizButton>
        </view>
      </BizCard>
    </ListScreen>

    <OaSheet v-model:show="showReject" :title="`驳回 ${rejectId}`">
      <text class="todo__sheet-hint">驳回后整单回到发起人。</text>
      <wd-textarea v-model="rejectNote" placeholder="驳回意见（必填）" :maxlength="500" />
      <template #footer>
        <BizButton variant="plain" block class="todo__sheet-btn" @click="showReject = false">取消</BizButton>
        <BizButton variant="danger" block class="todo__sheet-btn" :loading="rejecting" @click="doReject">
          确认驳回
        </BizButton>
      </template>
    </OaSheet>

    <OaDialog
      v-model:show="showConfirm"
      :title="actionLabel(confirmAction)"
      :content="confirmContent"
      confirm-text="确认"
      :loading="confirming"
      @confirm="doConfirm"
    />
  </view>
</template>

<style scoped>
.todo__card {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
}

.todo__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.todo__name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.todo__pills {
  display: flex;
  align-items: center;
  gap: 12rpx;
  flex-shrink: 0;
}

.todo__type {
  padding: 4rpx 16rpx;
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-neutral);
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}

.todo__meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.todo__amount-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.todo__code {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
  font-variant-numeric: tabular-nums;
}

.todo__actions {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  gap: 16rpx;
  margin-top: 8rpx;
}

.todo__sheet-hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.todo__sheet-btn {
  flex: 1;
}
</style>
