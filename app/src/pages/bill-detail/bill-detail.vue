<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad, onPullDownRefresh, onShow, onUnload } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizButton from "@/components/BizButton.vue";
import BizFab, { type FabAction } from "@/components/BizFab.vue";
import EmptyState from "@/components/EmptyState.vue";
import FileChip from "@/components/FileChip.vue";
import KvRow from "@/components/KvRow.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaHeroCard from "@/components/OaHeroCard.vue";
import OaSheet from "@/components/OaSheet.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import StatusPill from "@/components/StatusPill.vue";
import TimelineList from "@/components/TimelineList.vue";
import { billStateTone, billUnpaidOf } from "@/biz/settle";
import { BILL_KEYS } from "@/biz/state-texts.gen";
import { displayOrDash, moneyText } from "@/biz/format";
import { previewFile } from "@/data/files";
import { submitWithToast } from "@/data/feedback";
import { DATA_CHANGED_EVENT } from "@/data/push";
import { useSettleStore, type BillFile, type BillRow } from "@/data/settle";
import { useSessionStore } from "@/data/session";

const store = useSettleStore();
const session = useSessionStore();

const id = shallowRef("");
const row = shallowRef<BillRow | null>(null);
const loadError = shallowRef("");

// 弹层组：审批/确认/付款结果/重付/备注
const sheet = shallowRef<"" | "approve" | "confirm" | "result" | "repay" | "paynote">("");
const pass = shallowRef(true);
const note = shallowRef("");
const saving = shallowRef(false);
const showPaidConfirm = shallowRef(false);
const paying = shallowRef(false);

const canApprove = computed(() => session.hasPoint("settle.finApprove"));
const canConfirm = computed(() => session.hasPoint("bill.confirm"));
const canPay = computed(() => session.hasPoint("settle.pay"));
const canNote = computed(() => session.hasPoint("bill.note"));

const state = computed(() => row.value?.state ?? "");

/** 悬浮动作（红线 B7）：主动作 ≤2 颗直出，打款备注（独立流水备注，任意状态可改）收进「…」。 */
const fabMain = computed<FabAction[]>(() => {
  if (state.value === BILL_KEYS.fin && canApprove.value)
    return [
      { key: "approve", icon: "check", text: "通过" },
      { key: "reject", icon: "close", text: "退回", variant: "danger-plain" },
    ];
  if (state.value === BILL_KEYS.confirm && canConfirm.value)
    return [
      { key: "confirm", icon: "check", text: "确认" },
      { key: "confirm-reject", icon: "close", text: "驳回", variant: "danger-plain" },
    ];
  if (state.value === BILL_KEYS.pay && canPay.value)
    return [
      { key: "mark-paid", icon: "check", text: "付款" },
      { key: "mark-fail", icon: "close", text: "失败", variant: "danger" },
    ];
  if (state.value === BILL_KEYS.fail && canPay.value)
    return [
      { key: "repay", icon: "refresh", text: "重付" },
      { key: "mark-ok", icon: "check", text: "补标", variant: "plain" },
    ];
  return [];
});
const fabMore = computed<FabAction[]>(() =>
  canNote.value ? [{ key: "paynote", icon: "edit", text: "备注", variant: "plain" }] : [],
);

function onFab(key: string): void {
  if (key === "approve") askApprove(true);
  else if (key === "reject") askApprove(false);
  else if (key === "confirm") askConfirm(true);
  else if (key === "confirm-reject") askConfirm(false);
  else if (key === "mark-paid") markPaid();
  else if (key === "mark-fail") askResult(false);
  else if (key === "repay") askRepay();
  else if (key === "mark-ok") askResult(true);
  else if (key === "paynote") askPaynote();
}

const splitText = computed(() => {
  const b = row.value;
  if (b == null) return "—";
  if (b.mid > 0 && b.end > 0) return `月中 ${moneyText(b.mid)} + 月末 ${moneyText(b.end)}`;
  if (b.mid > 0) return `月中全付 ${moneyText(b.mid)}`;
  return `月末全付 ${moneyText(b.end)}`;
});

const logItems = computed(() =>
  row.value == null
    ? []
    : row.value.logs.map((l) => ({
        title: `${l.act} · ${l.who}`,
        time: l.at,
        detail: l.detail,
        state: "plain" as const,
      })),
);

async function load(force = false): Promise<void> {
  loadError.value = "";
  try {
    await store.fetchBills(force);
    const found = store.findBill(id.value);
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

function codeText(b: BillRow): string {
  return b.ver > 0 ? `${b.id} · v${b.ver}` : b.id;
}

function openFile(file: BillFile): void {
  previewFile(file.path ?? "");
}

function askApprove(nextPass: boolean): void {
  pass.value = nextPass;
  note.value = "";
  sheet.value = "approve";
}

function askConfirm(nextPass: boolean): void {
  pass.value = nextPass;
  note.value = "";
  sheet.value = "confirm";
}

function askResult(ok: boolean): void {
  pass.value = ok;
  note.value = "";
  sheet.value = "result";
}

function askRepay(): void {
  note.value = "";
  sheet.value = "repay";
}

function askPaynote(): void {
  note.value = row.value?.payNote ?? "";
  sheet.value = "paynote";
}

async function submitSheet(): Promise<void> {
  const r = row.value;
  if (r == null) return;
  const kind = sheet.value;
  if (kind === "") return;
  try {
    saving.value = true;
    const okText =
      kind === "approve"
        ? pass.value
          ? "已通过"
          : "已退回"
        : kind === "confirm"
          ? pass.value
            ? "已确认"
            : "已驳回"
          : kind === "result"
            ? pass.value
              ? "已标记支付成功"
              : "已标记支付失败"
            : kind === "repay"
              ? "已转重付"
              : "已保存备注";
    await submitWithToast(okText, async () => {
      if (kind === "approve") await store.billApprove(r.id, pass.value, note.value);
      else if (kind === "confirm") await store.billFinanceConfirm(r.id, pass.value, note.value);
      else if (kind === "result") await store.billMarkResult(r.id, pass.value, note.value);
      else if (kind === "repay") await store.billRepay(r.id, note.value);
      else if (kind === "paynote") await store.billPaynote(r.id, note.value);
      await load(true);
    });
    sheet.value = "";
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}

/** 打款执行：把「待付款」整单标记支付成功（mark-paid 批量口径单行用）。 */
function markPaid(): void {
  showPaidConfirm.value = true;
}

async function doMarkPaid(): Promise<void> {
  const r = row.value;
  if (r == null) return;
  try {
    paying.value = true;
    await submitWithToast("已标记支付成功", async () => {
      await store.markPaid(r.id, "");
      await load(true);
    });
    showPaidConfirm.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    paying.value = false;
  }
}

const sheetOpen = computed({
  get: () => sheet.value !== "",
  set: (v: boolean) => {
    if (!v) sheet.value = "";
  },
});

const sheetTitle = computed(() => {
  switch (sheet.value) {
    case "approve":
      return pass.value ? "财务审批通过" : "退回结算单";
    case "confirm":
      return pass.value ? "确认材料无误" : "驳回材料";
    case "result":
      return pass.value ? "标记支付成功" : "标记支付失败";
    case "repay":
      return "重新付款";
    case "paynote":
      return "打款备注";
    default:
      return "";
  }
});

const sheetHint = computed(() => {
  switch (sheet.value) {
    case "approve":
      return pass.value ? "通过后进入待供应商上传确认。" : "退回后结算单作废，已挂申请释放可重新成单。";
    case "confirm":
      return pass.value ? "确认后进入待付款。" : "驳回后供应商重传材料（轮次+1）。";
    case "result":
      return pass.value ? "以银行回单为准。" : "标记失败后需填写原因重新付款。";
    case "repay":
      return "重新回到待付款。";
    default:
      return "";
  }
});
</script>

<template>
  <view class="bd">
    <wd-loading v-if="row == null && loadError === ''" class="bd__loading" />
    <EmptyState v-else-if="loadError !== ''" text="结算单加载失败" :hint="loadError" action-text="重试" @action="() => load(true)" />
    <template v-else-if="row != null">
      <OaHeroCard scheme="ink">
        <view class="bd__hero-head">
          <text class="bd__title">{{ row.supplierName === "" ? row.sup : row.supplierName }}</text>
          <StatusPill :text="row.state" :tone="billStateTone(state)" reverse />
        </view>
        <view class="bd__hero-amount">
          <AmountText :value="row.amount" size="lg" />
          <text class="bd__code">{{ codeText(row) }}</text>
        </view>
        <text class="bd__sub">{{ row.month }} · 付款 {{ row.payMonth }} · {{ splitText }}</text>
      </OaHeroCard>

      <text v-if="state === BILL_KEYS.rejected && row.rejectNote !== ''" class="bd__warn">驳回原因：{{ row.rejectNote }}</text>

      <SectionHeader title="单据信息" />
      <view class="bd__panel">
        <KvRow label="供应商" :value="displayOrDash(row.supplierName === '' ? row.sup : row.supplierName)" />
        <KvRow label="打款公司" :value="displayOrDash(row.payer)" />
        <KvRow label="收款开户行" :value="displayOrDash(row.bank)" />
        <KvRow label="银行行号" :value="displayOrDash(row.bankNo ?? '')" />
        <KvRow label="收款账号" :value="displayOrDash(row.acct)" />
        <KvRow label="开户名" :value="displayOrDash(row.holder ?? '')" />
        <text
          v-if="row.holder && row.supplierName && row.holder.trim() !== row.supplierName.trim()"
          class="bd__warn"
        >异名收款账户：开户名「{{ row.holder }}」与供应商名称「{{ row.supplierName }}」不一致，打款前请核对</text>
        <KvRow label="结算周期" :value="row.periods.length > 0 ? row.periods.join('、') : displayOrDash(row.month)" />
        <KvRow label="框架协议号" :value="displayOrDash(row.agreementNo)" />
        <KvRow
          label="协议签署日期"
          :value="row.agreementDateSource === 'PROFILE_AT_MIGRATION'
            ? `${row.agreementSignedOn}（档案补录）`
            : displayOrDash(row.agreementSignedOn ?? '')"
        />
        <KvRow label="成单人" :value="displayOrDash(row.genBy)" />
        <KvRow label="成单时间" :value="displayOrDash(row.genAt)" />
        <KvRow
          v-if="(row.paidAmount ?? 0) > 0 || row.state === BILL_KEYS.paying"
          label="已付 / 待付"
          :value="`${moneyText(row.paidAmount ?? 0)} / ${moneyText(billUnpaidOf(row.amount, row.paidAmount))} 元`"
        />
        <KvRow label="成本挂点" :value="row.costAt !== '' ? `${displayOrDash(row.costNode)} · ${row.costAt}` : '未入成本'" />
        <KvRow label="打款备注" :value="displayOrDash(row.payNote)" />
      </view>

      <SectionHeader title="盖章件" />
      <view class="bd__panel">
        <template v-if="row.stampFiles.length > 0">
          <FileChip
            v-for="(f, i) in row.stampFiles"
            :key="`stamp-${i}`"
            :name="f.name"
            :meta="f.at !== '' ? `${f.at} 上传` : undefined"
            @tap="() => openFile(f)"
          />
        </template>
        <text v-else class="bd__empty">供应商还未上传盖章件</text>
      </view>

      <SectionHeader title="发票" />
      <view class="bd__panel bd__panel--last">
        <template v-if="row.invFiles.length > 0">
          <FileChip
            v-for="(f, i) in row.invFiles"
            :key="`inv-${i}`"
            :name="f.name"
            :meta="f.at !== '' ? `${f.at} 上传` : undefined"
            @tap="() => openFile(f)"
          />
        </template>
        <text v-else class="bd__empty">供应商还未上传发票</text>
      </view>

      <SectionHeader title="付款备注留痕" />
      <view class="bd__panel" v-if="row.payNoteLogs.length > 0">
        <TimelineList
          :items="row.payNoteLogs.map((l) => ({ title: `${l.who} 修改备注`, time: l.at, detail: `${l.from || '—'} → ${l.to || '—'}` }))"
        />
      </view>
      <text v-else class="bd__empty bd__empty--gap">暂无备注修改记录</text>

      <SectionHeader title="流转记录" />
      <view class="bd__panel bd__panel--last">
        <TimelineList v-if="logItems.length > 0" :items="logItems" />
        <text v-else class="bd__empty">还没有流转记录</text>
      </view>

      <BizFab v-if="row != null" :main="fabMain" :more="fabMore" @act="onFab" />

      <OaSheet v-model:show="sheetOpen" :title="sheetTitle">
        <text v-if="sheetHint !== ''" class="bd__sheet-hint">{{ sheetHint }}</text>
        <wd-textarea v-model="note" placeholder="意见 / 原因 / 备注" :maxlength="500" />
        <template #footer>
          <BizButton variant="plain" block class="bd__sheet-btn" @click="sheet = ''">取消</BizButton>
          <BizButton :variant="pass ? 'primary' : 'danger'" block class="bd__sheet-btn" :loading="saving" @click="submitSheet">
            确认
          </BizButton>
        </template>
      </OaSheet>

      <OaDialog
        v-model:show="showPaidConfirm"
        title="标记支付成功"
        content="按剩余待付金额一次付清？付清后进入成本核算。分次登记请在主站结算管理操作。"
        confirm-text="确认打款"
        :loading="paying"
        @confirm="doMarkPaid"
      />
    </template>
  </view>
</template>

<style scoped>
.bd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  /* 底部留出悬浮钮空间，末段内容不被 FAB 遮挡 */
  padding-bottom: calc(180rpx + env(safe-area-inset-bottom));
}

.bd__loading {
  margin-top: 20vh;
}

.bd__hero-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.bd__title {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.bd__hero-amount {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 12rpx;
}

.bd__hero-amount :deep(.amount) {
  color: var(--oa-color-on-primary);
}

.bd__code {
  font-size: 22rpx;
  color: var(--oa-on-hero-faint);
}

.bd__sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-on-hero-dim);
}

.bd__warn {
  display: block;
  margin-top: 16rpx;
  padding: 16rpx 24rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-tint-danger);
  color: var(--oa-color-danger);
  font-size: 24rpx;
}

.bd__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.bd__panel--last {
  padding: 20rpx 28rpx 28rpx;
  margin-bottom: 40rpx;
}

.bd__empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.bd__empty--gap {
  display: block;
  padding: 8rpx 4rpx;
}

.bd__sheet-hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.bd__sheet-btn {
  flex: 1;
}
</style>
