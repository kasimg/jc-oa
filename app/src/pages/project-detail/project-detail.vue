<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad, onPullDownRefresh, onShow, onUnload } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizButton from "@/components/BizButton.vue";
import BizCard from "@/components/BizCard.vue";
import BizFab, { type FabAction } from "@/components/BizFab.vue";
import ChainSteps from "@/components/ChainSteps.vue";
import EmptyState from "@/components/EmptyState.vue";
import KvRow from "@/components/KvRow.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaHeroCard from "@/components/OaHeroCard.vue";
import OaSheet from "@/components/OaSheet.vue";
import StatusPill from "@/components/StatusPill.vue";
import TimelineList from "@/components/TimelineList.vue";
import { displayOrDash, nameList, nameText } from "@/biz/format";
import { comboText, priceText, qtyText, rangesText, type Party, type PricingLine } from "@/biz/pricing";
import { PROJECT_STATES } from "@/biz/state-texts.gen";
import { canAdvanceEdge, nextState, projChainSteps, projStateTone, recycleTimesThisMonth } from "@/biz/states";
import { recycleReasonIssue, terminateReasonIssue } from "@/biz/validators";
import { applyStateIndexOf, applyStateTone, currentMonth, totalOf } from "@/biz/settle";
import { showHint, submitWithToast } from "@/data/feedback";
import { DATA_CHANGED_EVENT } from "@/data/push";
import { useProjectStore, type DailyEntry, type ProjRow } from "@/data/projects";
import { useSettleStore } from "@/data/settle";
import { useSessionStore } from "@/data/session";
import { useSupplierStore } from "@/data/suppliers";

const store = useProjectStore();
const settle = useSettleStore();
const session = useSessionStore();
const suppliers = useSupplierStore();

const id = shallowRef("");
const row = shallowRef<ProjRow | null>(null);
const loadError = shallowRef("");
const tab = shallowRef(0);

const showTerminate = shallowRef(false);
const terminateReason = shallowRef("");
const terminating = shallowRef(false);
const showAdvance = shallowRef(false);
const advanceNote = shallowRef("");
const advancing = shallowRef(false);
const showRecycle = shallowRef(false);
const recycleReason = shallowRef("");
const recycling = shallowRef(false);

const isTerminated = computed(() => row.value?.state === PROJECT_STATES.done);
const chain = computed(() => (row.value == null || isTerminated.value ? [] : projChainSteps(row.value.state)));
const nextLabel = computed(() => (row.value == null ? "" : nextState(row.value.state)));
const canAdvance = computed(() => row.value != null && canAdvanceEdge(row.value.state, session.hasPoint));
const canTerminate = computed(() => !isTerminated.value && session.hasPoint("status.exec"));
const canRecycle = computed(
  () => row.value?.state === PROJECT_STATES.paid && session.hasPoint("status.recycle"),
);
const recycleTimes = computed(
  () => (row.value == null ? 0 : recycleTimesThisMonth(row.value.logs ?? [], currentMonth())),
);
const canEditBase = computed(() => session.hasPoint("project.stages"));
const canDaily = computed(() => session.hasPoint("project.daily"));
const canSettleApply = computed(() => session.hasPoint("settle.apply"));
const settleRows = computed(() => (row.value == null ? [] : settle.applies.filter((a) => a.proj === row.value?.id)));

const pmNames = computed(() => (row.value == null ? [] : nameList(row.value.pms, row.value.pm)));
const bizNames = computed(() => (row.value == null ? [] : nameList(row.value.bizOwners)));
const custLabel = computed(() => {
  const r = row.value;
  if (r == null) return "";
  return r.customerShort ?? r.customerName ?? "";
});
const dailyRows = computed(() => [...(row.value?.daily ?? [])].sort((a, b) => b.date.localeCompare(a.date)));
const logItems = computed(() =>
  (row.value?.logs ?? []).map((l) => ({ title: `${l.act} · ${l.who}`, time: l.at, detail: l.detail })),
);

// —— 计价只读 tab（数据原样透传自 server ProjectRowView；ap/ar 无权时被 fieldAcl 整键删 → undefined →「——」）——
const pricingRows = computed<PricingLine[]>(() => (row.value?.pricing ?? []) as PricingLine[]);
const partyRows = computed<Party[]>(() =>
  ((row.value?.parties ?? []) as Party[]).filter((p) => (p.items ?? []).length > 0),
);
/** 任一价键被字段权限整键删 → 页面出现「——」，补图例免得被读成「价未定」 */
const priceHidden = computed(
  () =>
    pricingRows.value.some((l) => l.ar === undefined) ||
    partyRows.value.some((p) => (p.items ?? []).some((i) => i.ap === undefined)),
);

function supplierName(sup?: string): string {
  const id0 = sup ?? "";
  if (id0 === "") return "—";
  const found = suppliers.rows.find((s) => s.id === id0);
  return found ? found.name : id0;
}

async function load(): Promise<void> {
  loadError.value = "";
  try {
    row.value = await store.fetchOne(id.value);
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : "加载失败";
  }
}

/** 主数据+辅数据(结算列表/供应商名)一次拉齐:onShow/下拉/推送刷新都走这条。 */
async function refreshAll(): Promise<void> {
  await Promise.all([
    load(),
    settle.fetchApplies(true).catch(() => {
      // 结算列表拉不到不拦详情页
    }),
    suppliers.fetch(true).catch(() => {
      // 供应商名查不到就显示档案编号，不拦详情页
    }),
  ]);
}

onLoad((query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
});

onShow(() => {
  if (id.value !== "") void refreshAll();
});

// 推送到达=项目/结算数据可能被别的端推进,前台页立即强拉(后台收不到推送,切回由 onShow 兜底)
uni.$on(DATA_CHANGED_EVENT, () => void refreshAll());
onUnload(() => uni.$off(DATA_CHANGED_EVENT));

onPullDownRefresh(() => {
  refreshAll().finally(() => uni.stopPullDownRefresh());
});

function openEdit(): void {
  uni.navigateTo({ url: `/pages/project-form/project-form?id=${encodeURIComponent(id.value)}` });
}

/** 悬浮动作（红线 B7）：推进+编辑直出，终止收「…」；日报/结算以页内按钮为主入口、「…」留快捷入口。 */
const fabMain = computed<FabAction[]>(() => {
  if (row.value == null) return [];
  const list: FabAction[] = [];
  if (canEditBase.value) list.push({ key: "edit", icon: "edit", text: "编辑", variant: "plain" });
  if (canRecycle.value) list.push({ key: "recycle", icon: "refresh", text: "回到执行" });
  if (canAdvance.value) list.push({ key: "advance", icon: "arrow-right", text: "推进" });
  return list;
});

const fabMore = computed<FabAction[]>(() => {
  if (row.value == null) return [];
  const list: FabAction[] = [];
  if (canTerminate.value) list.push({ key: "terminate", icon: "close", text: "终止", variant: "danger-plain" });
  if (canDaily.value) list.push({ key: "daily", icon: "add", text: "日报" });
  if (canSettleApply.value) list.push({ key: "settle", icon: "transfer", text: "结算" });
  return list;
});

function onFab(key: string): void {
  if (key === "edit") openEdit();
  else if (key === "advance") askAdvance();
  else if (key === "recycle") askRecycle();
  else if (key === "terminate") askTerminate();
  else if (key === "daily") openDaily();
  else if (key === "settle") openSettleApply();
}

function askAdvance(): void {
  advanceNote.value = "";
  showAdvance.value = true;
}

async function doAdvance(): Promise<void> {
  try {
    advancing.value = true;
    await submitWithToast("已推进", async () => {
      await store.advance(id.value, advanceNote.value);
      await load();
    });
    showAdvance.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    advancing.value = false;
  }
}

function askRecycle(): void {
  recycleReason.value = "";
  showRecycle.value = true;
}

async function doRecycle(): Promise<void> {
  const issue = recycleReasonIssue(recycleReason.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  try {
    recycling.value = true;
    await submitWithToast("已回到执行中", async () => {
      await store.recycle(id.value, recycleReason.value);
      await load();
    });
    showRecycle.value = false;
    recycleReason.value = "";
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    recycling.value = false;
  }
}

function askTerminate(): void {
  showTerminate.value = true;
}

async function doTerminate(): Promise<void> {
  const issue = terminateReasonIssue(terminateReason.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  try {
    terminating.value = true;
    await submitWithToast("已终止", async () => {
      await store.terminate(id.value, terminateReason.value);
      await load();
    });
    showTerminate.value = false;
    terminateReason.value = "";
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    terminating.value = false;
  }
}

/** 填日报走独立表单页（原生页栈整页右滑，与新建客户/项目/发起结算同形式）。 */
function openDaily(): void {
  uni.navigateTo({ url: `/pages/daily-form/daily-form?id=${encodeURIComponent(id.value)}` });
}

/** 日报卡入口：带日期进填写页 = 查看/重填当日（同日重填=覆盖，与页头提示同口径）。 */
function openDailyAt(date: string): void {
  uni.navigateTo({
    url: `/pages/daily-form/daily-form?id=${encodeURIComponent(id.value)}&date=${encodeURIComponent(date)}`,
  });
}

function openSettleApply(): void {
  uni.navigateTo({ url: `/pages/settle-apply-form/settle-apply-form?proj=${encodeURIComponent(id.value)}` });
}

function openSettle(sa: string): void {
  uni.navigateTo({ url: `/pages/settle-detail/settle-detail?id=${encodeURIComponent(sa)}` });
}

function qualityText(d: DailyEntry): string {
  return d.quality === "" ? "合格率 —" : `合格率 ${d.quality}%`;
}

function headsText(d: DailyEntry): string {
  const parts = Object.entries(d.heads ?? {})
    .filter(([, v]) => v > 0)
    .map(([k, v]) => `${k} ${v}人`);
  return parts.length > 0 ? `投产：${parts.join(" · ")}` : "";
}
</script>

<template>
  <view class="pd">
    <wd-loading v-if="row == null && loadError === ''" class="pd__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="项目加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load()"
    />
    <template v-else-if="row != null">
      <OaHeroCard>
        <view class="pd__hero-head">
          <text class="pd__name">{{ row.name }}</text>
          <StatusPill :text="row.state" :tone="projStateTone(row.state)" reverse />
        </view>
        <text class="pd__sub">{{ custLabel === "" ? "客户不可见" : custLabel }} · {{ row.id }}</text>
        <ChainSteps v-if="chain.length > 0" :steps="chain" inverse />
      </OaHeroCard>

      <wd-tabs v-model="tab" class="pd__tabs">
        <wd-tab title="概览" />
        <wd-tab title="日报" />
        <wd-tab title="计价" />
        <wd-tab title="结算" />
        <wd-tab title="留痕" />
      </wd-tabs>

      <view v-if="tab === 0" class="pd__panel">
        <BizCard>
          <KvRow label="客户" :value="displayOrDash(custLabel)" />
          <KvRow label="项目负责人" :value="nameText(pmNames)" />
          <KvRow label="商务负责人" :value="nameText(bizNames)" />
          <KvRow label="创建人" :value="displayOrDash(row.createdBy)" />
          <KvRow label="开始时间" :value="displayOrDash(row.started)" />
          <KvRow label="结束时间" :value="row.deadline === '' ? '未定' : row.deadline" />
          <KvRow label="要求准确率" :value="row.accuracy === '' ? '—' : `${row.accuracy}%`" />
          <KvRow label="内部成员数" :value="String(row.insiders)" />
          <KvRow label="验收环节" :value="row.stages.length > 0 ? row.stages.join(' → ') : '未配置'" />
          <KvRow label="项目标签" :value="row.tags.length > 0 ? row.tags.join('、') : '—'" />
          <KvRow label="创建时间" :value="displayOrDash(row.createdAt)" />
        </BizCard>
      </view>

      <view v-else-if="tab === 1" class="pd__panel">
        <view class="pd__daily-head">
          <BizButton v-if="canDaily" size="small" @click="openDaily">填写日报</BizButton>
        </view>
        <EmptyState v-if="dailyRows.length === 0" text="还没有日报" hint="现场产量在「填写日报」里记，一天一条" />
        <view v-else class="pd__daily-list">
          <BizCard v-for="d in dailyRows" :key="d.date" hover class="pd__card" @click="openDailyAt(d.date)">
            <view class="pd__daily-head-row">
              <text class="pd__daily-date">{{ d.date }}</text>
              <text class="pd__daily-quality">{{ qualityText(d) }}</text>
            </view>
            <view v-for="item in d.items" :key="`${item.type}-${item.unit}`" class="pd__daily-item">
              <text class="pd__daily-type">{{ item.type }} · {{ item.unit }}</text>
              <text class="pd__daily-qty">{{ item.qty }}</text>
            </view>
            <text v-if="headsText(d) !== ''" class="pd__daily-extra">{{ headsText(d) }}</text>
            <text v-if="d.remark != null && d.remark !== ''" class="pd__daily-extra">备注：{{ d.remark }}</text>
            <text class="pd__daily-by">填报：{{ d.by }}</text>
          </BizCard>
        </view>
      </view>

      <view v-else-if="tab === 2" class="pd__panel">
        <EmptyState
          v-if="pricingRows.length === 0"
          text="这个项目还没配计价"
          hint="客户侧计价行是发起结算的前置（未配价结算会被拒），先在网页端「计价配置」里维护"
        />
        <template v-else>
          <text v-if="priceHidden" class="pd__price-legend">
            「——」= 当前账号无权查看该项价格；「价未定」= 还没定价
          </text>
          <BizCard v-for="(l, i) in pricingRows" :key="`pl-${i}`" class="pd__price-card">
            <view class="pd__price-head-row">
              <text class="pd__price-combo">{{ comboText(l) }}</text>
              <text class="pd__price-price">{{ priceText(l.ar) }}</text>
            </view>
            <text class="pd__price-meta">
              预估 {{ qtyText(l.est) }} · 完成 {{ qtyText(l.done) }}{{ l.people ? ` · 人数 ${l.people}` : "" }}
            </text>
          </BizCard>

          <template v-if="partyRows.length > 0">
            <BizCard v-for="p in partyRows" :key="`pt-${p.sup}`" class="pd__price-card">
              <text class="pd__price-combo">{{ supplierName(p.sup) }}</text>
              <view v-for="(item, j) in p.items" :key="j" class="pd__price-sub">
                <view class="pd__price-head-row">
                  <text class="pd__price-meta">{{ comboText(item) }}</text>
                  <text class="pd__price-price">{{ priceText(item.ap) }}</text>
                </view>
                <text class="pd__price-meta">完成 {{ qtyText(item.done) }} · {{ rangesText(item.ranges) }}</text>
              </view>
            </BizCard>
          </template>
        </template>
      </view>

      <view v-else-if="tab === 3" class="pd__panel">
        <view class="pd__daily-head">
          <BizButton v-if="canSettleApply" size="small" @click="openSettleApply">发起结算</BizButton>
        </view>
        <EmptyState
          v-if="settleRows.length === 0"
          text="这个项目还没有结算申请"
          hint="按月对供应商的产量结一次账；发起后全程可在 App 跟进"
        />
        <view v-else class="pd__daily-list">
          <!-- 排版对齐结算管理列表页（红线 B8 同一种卡）：头=供应商名+状态，中=周期·付款，底=金额+单号·发起人 -->
          <BizCard v-for="a in settleRows" :key="`${a.id}-${a.ver}`" hover class="pd__card" @click="openSettle(a.id)">
            <view class="pd__daily-head-row">
              <text class="pd__settle-name">{{ a.supplierName === "" ? a.sup : a.supplierName }}</text>
              <StatusPill :text="a.state" :tone="applyStateTone(applyStateIndexOf(a.state))" />
            </view>
            <text class="pd__settle-meta">周期 {{ a.month }} · 付款 {{ a.payMonth }}</text>
            <view class="pd__amount-row">
              <AmountText :value="totalOf(a.lines)" />
              <text class="pd__daily-extra">{{ a.id }} · {{ a.pm }}</text>
            </view>
          </BizCard>
        </view>
      </view>

      <view v-else class="pd__panel">
        <BizCard>
          <TimelineList :items="logItems" />
        </BizCard>
      </view>

      <BizFab :main="fabMain" :more="fabMore" @act="onFab" />

      <!-- 逆流转弹层 (已收款 → 执行中): 原因必填; 同月重复只提示不拦 -->
      <OaSheet v-model:show="showRecycle" title="回到执行中：已收款 → 执行中">
        <text class="pd__sheet-hint">回到执行中后开启新一轮执行，历史记录保留。</text>
        <text v-if="recycleTimes > 0" class="pd__sheet-hint">
          本项目本月已回到执行中 {{ recycleTimes }} 次，确认继续？
        </text>
        <wd-textarea v-model="recycleReason" placeholder="回到原因（必填，例如：本月结算完成，下月继续执行）" :maxlength="500" />
        <template #footer>
          <BizButton variant="plain" block class="pd__sheet-btn" @click="showRecycle = false">取消</BizButton>
          <BizButton block class="pd__sheet-btn" :loading="recycling" @click="doRecycle">
            确认回到执行中
          </BizButton>
        </template>
      </OaSheet>

      <!-- 终止弹层 -->
      <OaSheet v-model:show="showTerminate" title="终止项目">
        <text class="pd__sheet-hint">终止为终态不可逆。</text>
        <wd-textarea v-model="terminateReason" placeholder="终止原因（必填）" :maxlength="500" />
        <template #footer>
          <BizButton variant="plain" block class="pd__sheet-btn" @click="showTerminate = false">取消</BizButton>
          <BizButton variant="danger" block class="pd__sheet-btn" :loading="terminating" @click="doTerminate">
            确认终止
          </BizButton>
        </template>
      </OaSheet>

      <!-- 推进确认 -->
      <OaDialog
        v-model:show="showAdvance"
        :title="`推进到「${nextLabel}」`"
        content="推进后按角色矩阵留痕，可在留痕页回查。确定推进？"
        confirm-text="确认推进"
        :loading="advancing"
        @confirm="doAdvance"
      >
        <wd-textarea v-model="advanceNote" placeholder="推进备注（选填）" :maxlength="500" />
      </OaDialog>
    </template>
  </view>
</template>

<style scoped>
.pd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  /* 底部留出悬浮钮空间，末段内容不被 FAB 遮挡 */
  padding-bottom: calc(180rpx + env(safe-area-inset-bottom));
}

.pd__loading {
  margin-top: 20vh;
}

.pd__hero-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.pd__name {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pd__sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-on-hero-dim);
}

.pd__tabs {
  margin-top: 24rpx;
  background-color: var(--oa-color-surface);
  border-radius: var(--oa-radius-card) var(--oa-radius-card) 0 0;
}

.pd__panel {
  background-color: var(--oa-color-surface);
  border-radius: 0 0 var(--oa-radius-card) var(--oa-radius-card);
  padding: 8rpx 28rpx 28rpx;
}

.pd__daily-head {
  display: flex;
  justify-content: flex-end;
  align-items: center;
  padding: 20rpx 0;
}

.pd__daily-list {
  display: flex;
  flex-direction: column;
  gap: 20rpx;
  padding-bottom: 8rpx;
}

.pd__card {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.pd__daily-head-row {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.pd__daily-date {
  font-size: 28rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.pd__daily-quality {
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}

.pd__daily-item {
  display: flex;
  justify-content: space-between;
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.pd__daily-qty {
  font-variant-numeric: tabular-nums;
  color: var(--oa-color-text);
}

.pd__daily-extra,
.pd__daily-by {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.pd__amount-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

/* 结算卡字号档对齐结算管理列表页（头 30rpx / meta 24rpx） */
.pd__settle-name {
  font-size: 30rpx;
  font-weight: 600;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pd__settle-meta {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.pd__sheet-hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.pd__sheet-btn {
  flex: 1;
}

.pd__price-legend {
  display: block;
  padding: 16rpx 0;
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

/* 计价行卡：容器观感（圆角/阴影/内距）全交 BizCard（红线 B8），这里只管行内排版 */
.pd__price-card {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  margin-bottom: 16rpx;
}

.pd__price-head-row {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  gap: 16rpx;
}

.pd__price-combo {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.pd__price-price {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-primary);
  font-variant-numeric: tabular-nums;
}

.pd__price-sub {
  padding: 12rpx 0 0;
  border-top: 2rpx solid var(--oa-color-line);
  display: flex;
  flex-direction: column;
  gap: 8rpx;
}

.pd__price-meta {
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}
</style>
