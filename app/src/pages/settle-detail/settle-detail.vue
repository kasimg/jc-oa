<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad, onPullDownRefresh, onShow, onUnload } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizButton from "@/components/BizButton.vue";
import BizFab, { type FabAction } from "@/components/BizFab.vue";
import EmptyState from "@/components/EmptyState.vue";
import KvRow from "@/components/KvRow.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaHeroCard from "@/components/OaHeroCard.vue";
import OaSheet from "@/components/OaSheet.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import StatusPill from "@/components/StatusPill.vue";
import TimelineList from "@/components/TimelineList.vue";
import { applyStateIndexOf, applyStateTone, lineTotalOf, totalOf } from "@/biz/settle";
import { decFixed, decText } from "@/biz/decimal";
import { APPLY_STATES, SETTLE_CHAIN_NODES } from "@/biz/state-texts.gen";
import { displayOrDash } from "@/biz/format";
import { rejectNoteIssue } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { DATA_CHANGED_EVENT } from "@/data/push";
import { actionLabel, useSettleStore, type ApplyLine, type ApplyRow } from "@/data/settle";
import { useSessionStore } from "@/data/session";

const store = useSettleStore();
const session = useSessionStore();

const id = shallowRef("");
const row = shallowRef<ApplyRow | null>(null);
const loadError = shallowRef("");
const rejecting = shallowRef(false);
const showReject = shallowRef(false);
const rejectNote = shallowRef("");
const showConfirm = shallowRef(false);
const confirmAction = shallowRef("");
const confirming = shallowRef(false);

/** 审批节点名（步骤 node 号 → 节点名）：从生成物审批链派生（node 号 = 链上 value，发起节点 0 不在步骤里显示名）。 */
const NODE_LABELS: Record<number, string> = Object.fromEntries(
  SETTLE_CHAIN_NODES.filter((n) => n.value > 0).map((n) => [n.value, n.node]),
);

const stateIndex = computed(() => (row.value == null ? 0 : applyStateIndexOf(row.value.state)));

const total = computed(() => (row.value == null ? 0 : totalOf(row.value.lines)));

/** 详情页动作口径：按状态+权限点出按钮（行级商务资格闸在服务端，不合法会被拦并提示）。 */
const actions = computed<string[]>(() => {
  const r = row.value;
  if (r == null) return [];
  if (r.state === APPLY_STATES.draft) return session.hasPoint("settle.apply") ? ["draft-submit"] : [];
  if (r.state === APPLY_STATES.returned) return session.hasPoint("settle.apply") ? ["resubmit"] : [];
  if (r.state === APPLY_STATES.biz || r.state === APPLY_STATES.gm || r.state === APPLY_STATES.fin) {
    const list: string[] = [];
    const point =
      r.state === APPLY_STATES.biz ? "settle.bizApprove" : r.state === APPLY_STATES.gm ? "settle.approve" : "settle.finApprove";
    if (session.hasPoint(point)) list.push("pass");
    if (session.hasPoint("settle.reject")) list.push("reject");
    return list;
  }
  if (r.state === APPLY_STATES.sup) {
    return session.hasPoint("settle.apply") ? ["withdraw"] : [];
  }
  return [];
});

/** 悬浮动作（红线 B7）：详情页动作全部右下角 FAB；成对时通过在主位（最下），驳回描边警示。 */
const fabMain = computed<FabAction[]>(() => {
  const list = actions.value;
  if (list.length === 0) return [];
  if (list.includes("pass"))
    return [
      ...(list.includes("reject")
        ? [{ key: "reject", icon: "close", text: "驳回", variant: "danger-plain" as const }]
        : []),
      { key: "pass", icon: "check", text: "通过" },
    ];
  if (list.includes("draft-submit")) return [{ key: "draft-submit", icon: "arrow-up", text: "提交" }];
  if (list.includes("resubmit")) return [{ key: "resubmit", icon: "refresh", text: "重提" }];
  return [{ key: "withdraw", icon: "arrow-left", text: "撤回", variant: "plain" as const }];
});

function onFab(key: string): void {
  runAction(key);
}

const stepItems = computed(() =>
  row.value == null
    ? []
    : row.value.steps.map((s) => ({
        title: `${NODE_LABELS[s.node] ?? `节点${s.node}`} · ${s.who !== "" ? s.who : s.acct}`,
        time: s.at,
        detail: s.note !== "" ? `意见：${s.note}` : undefined,
        state: s.ok ? ("done" as const) : ("plain" as const),
      })),
);

async function load(force = false): Promise<void> {
  loadError.value = "";
  try {
    // 先吃全量轨（待办/推送深链）；找不到再拉新读口（结算列表 mine 行）——
    // 新口失败不阻断旧源已命中的行，滚动发布期也能开旧单。
    await store.fetchApplies(force);
    let found = store.findApply(id.value);
    if (found == null) {
      await store.fetchMyApplies(force);
      found = store.findApply(id.value);
    }
    if (found == null) throw new Error("单据不存在或不在你的可见范围");
    row.value = found;
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  }
}

onLoad((query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
});

onShow(() => {
  if (id.value !== "") void load(true);
});

// 推送到达=单据可能被别的端推进,前台页立即强拉(后台收不到推送,切回由 onShow 兜底)
uni.$on(DATA_CHANGED_EVENT, () => void load(true));
onUnload(() => uni.$off(DATA_CHANGED_EVENT));

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

function runAction(action: string): void {
  const r = row.value;
  if (r == null) return;
  if (action === "reject") {
    rejectNote.value = "";
    showReject.value = true;
    return;
  }
  confirmAction.value = action;
  showConfirm.value = true;
}

const confirmContent = computed(() => {
  const tips: Record<string, string> = {
    pass: "通过后流向下一节点，确定？",
    "draft-submit": "提交进入审批链，明细锁定。确定？",
    resubmit: "重新提交后全链重走。确定？",
    withdraw: "撤回后回到草稿。确定？",
  };
  return tips[confirmAction.value] ?? "确定执行该操作？";
});

async function doConfirm(): Promise<void> {
  const r = row.value;
  const action = confirmAction.value;
  if (r == null || action === "") return;
  try {
    confirming.value = true;
    await submitWithToast(`已${actionLabel(action)}`, async () => {
      if (action === "pass") await store.pass(r.id);
      else if (action === "draft-submit") await store.draftSubmit(r.id);
      else if (action === "resubmit") await store.resubmit(r.id);
      else if (action === "withdraw") await store.withdraw(r.id);
      await load(true);
    });
    showConfirm.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    confirming.value = false;
  }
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
      await store.reject(id.value, rejectNote.value);
      await load(true);
    });
    showReject.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    rejecting.value = false;
  }
}

function lineName(l: ApplyLine): string {
  return l.stage !== "" ? `${l.type} · ${l.unit} · ${l.stage}` : `${l.type} · ${l.unit}`;
}

function amountText(l: ApplyLine): string {
  return decFixed(lineTotalOf(l), 2);
}

function qtyText(l: ApplyLine): string {
  return l.qty == null ? "—" : decText(l.qty);
}

function priceText(l: ApplyLine): string {
  return l.price === "" || l.price == null ? "待定价" : decText(l.price);
}

function bonusText(l: ApplyLine): string {
  return decFixed(l.bonus == null || l.bonus === "" ? 0 : l.bonus, 2);
}
</script>

<template>
  <view class="sd">
    <wd-loading v-if="row == null && loadError === ''" class="sd__loading" />
    <EmptyState v-else-if="loadError !== ''" text="结算申请加载失败" :hint="loadError" action-text="重试" @action="() => load(true)" />
    <template v-else-if="row != null">
      <OaHeroCard scheme="ink">
        <view class="sd__hero-head">
          <text class="sd__title">{{ row.supplierName === "" ? row.sup : row.supplierName }}</text>
          <StatusPill :text="row.state" :tone="applyStateTone(stateIndex)" reverse />
        </view>
        <view class="sd__hero-amount">
          <AmountText :value="total" size="lg" />
          <text class="sd__code">{{ row.id }} · v{{ row.ver }}</text>
        </view>
        <text class="sd__sub">{{ row.proj }} · 周期 {{ row.month }} · 付款 {{ row.payMonth }}</text>
      </OaHeroCard>

      <SectionHeader title="申请信息" />
      <view class="sd__panel">
        <KvRow label="发起人" :value="displayOrDash(row.pm)" />
        <KvRow label="发起时间" :value="displayOrDash(row.at)" />
        <KvRow label="打款公司" :value="displayOrDash(row.payer)" />
        <KvRow label="付款方式" :value="displayOrDash(row.way)" />
        <KvRow label="备注" :value="displayOrDash(row.note)" />
      </view>

      <SectionHeader title="计价明细" />
      <view class="sd__panel">
        <view v-for="(l, i) in row.lines" :key="i" class="sd__line">
          <view class="sd__line-head">
            <text class="sd__line-name">{{ lineName(l) }}</text>
            <text class="sd__line-amount">¥{{ amountText(l) }}</text>
          </view>
          <text class="sd__line-meta">数量 {{ qtyText(l) }} · 单价 {{ priceText(l) }} · 系数 {{ l.coef }}% · 奖惩 {{ bonusText(l) }}</text>
        </view>
      </view>

      <SectionHeader title="流转记录" />
      <view class="sd__panel sd__panel--last">
        <TimelineList v-if="stepItems.length > 0" :items="stepItems" />
        <text v-else class="sd__empty">还没有流转记录</text>
      </view>

      <BizFab v-if="row != null" :main="fabMain" @act="onFab" />

      <OaSheet v-model:show="showReject" :title="`驳回 ${row.id}`">
        <text class="sd__sheet-hint">驳回后整单回到发起人。</text>
        <wd-textarea v-model="rejectNote" placeholder="驳回意见（必填）" :maxlength="500" />
        <template #footer>
          <BizButton variant="plain" block class="sd__sheet-btn" @click="showReject = false">取消</BizButton>
          <BizButton variant="danger" block class="sd__sheet-btn" :loading="rejecting" @click="doReject">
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
    </template>
  </view>
</template>

<style scoped>
.sd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  /* 底部留出悬浮钮空间，末段内容不被 FAB 遮挡 */
  padding-bottom: calc(180rpx + env(safe-area-inset-bottom));
}

.sd__loading {
  margin-top: 20vh;
}

.sd__hero-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.sd__title {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sd__hero-amount {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 12rpx;
}

.sd__hero-amount :deep(.amount) {
  color: var(--oa-color-on-primary);
}

.sd__code {
  font-size: 22rpx;
  color: var(--oa-on-hero-faint);
}

.sd__sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-on-hero-dim);
}

.sd__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.sd__panel--last {
  padding: 20rpx 28rpx 28rpx;
  margin-bottom: 40rpx;
}

.sd__empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.sd__line {
  padding: 20rpx 0;
}

.sd__line + .sd__line {
  border-top: 2rpx solid var(--oa-color-line);
}

.sd__line-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16rpx;
}

.sd__line-name {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.sd__line-amount {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  font-variant-numeric: tabular-nums;
}

.sd__line-meta {
  display: block;
  margin-top: 6rpx;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.sd__sheet-hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.sd__sheet-btn {
  flex: 1;
}
</style>
