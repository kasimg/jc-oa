<script setup lang="ts">
import { computed, ref, shallowRef, watch } from "vue";
import { onLoad } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import FilterChips from "@/components/FilterChips.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { currentMonth, draftLinesTotal, monthOptions } from "@/biz/settle";
import { moneyFormat } from "@/biz/money";
import { PROJECT_STATES, WAYS } from "@/biz/state-texts.gen";
import {
  autoAmount,
  comboLabel,
  comboRefPrice,
  partyComboPool,
  type Party,
  type ProjectPricingSource,
} from "@/biz/pricing";
import { toOptions, type Option } from "@/biz/options";
import { settleApplyIssue } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { useCustomerStore } from "@/data/customers";
import { DICT_CODES, useDictStore } from "@/data/dict";
import { useProjectStore } from "@/data/projects";
import { blankLine, linesToBody, useSettleStore } from "@/data/settle";
import { useSupplierStore } from "@/data/suppliers";

const store = useSettleStore();
const projects = useProjectStore();
const suppliers = useSupplierStore();
const customers = useCustomerStore();
const dict = useDictStore();

const proj = shallowRef("");
const sup = shallowRef("");
const month = shallowRef(currentMonth());
const payMonth = shallowRef(currentMonth());
const payer = shallowRef("");
const way = shallowRef(WAYS[2]!);
const note = shallowRef("");
const saving = shallowRef(false);

/** 奖惩方向（奖+/罚−）：手机数字键盘无负号键，符号由方向落库时决定（linesToBody）。 */
const BONUS_DIRS = [
  { label: "奖（+）", value: "1" },
  { label: "罚（−）", value: "-1" },
];

/* 明细行走深 ref：行内 v-model 直写属性，浅容器感知不到会让「选了不显示」（与日报表单同源修复） */
const lines = ref([blankLine()]);

const monthList = monthOptions();
const payerOptions = shallowRef<Option[]>([]);
/** 所选项目的供应商绑定（parties，fetchOne 详情才有；组合池与供应商收窄共用）。 */
const parties = shallowRef<Party[]>([]);
/** 所选项目详情快照 (状态确认 / 商务负责人闸 / 项目执行参考价回退) */
const projDetail = shallowRef<(ProjectPricingSource & { state?: string; name?: string; bizOwner?: string; bizOwners?: string[] }) | null>(null);
const hasBizOwner = computed(() => {
  const p = projDetail.value;
  if (!p) return true;
  const list = p.bizOwners ?? [];
  return list.some((n) => String(n).trim() !== "") || String(p.bizOwner ?? "").trim() !== "";
});
const supNoAcct = computed(() => {
  if (!sup.value) return false;
  return parties.value.find((p) => p.sup === sup.value)?.supAccount === false;
});
function isTerminalProjState(state?: string): boolean {
  return state === PROJECT_STATES.done || state === PROJECT_STATES.paid;
}
/** 终态项目二次确认弹窗状态 (OaDialog 收口, 红线 B3) */
const termDialog = ref({ show: false, content: "", pendingId: "", prevId: "" });

const projOptions = computed(() => projects.rows.map((p) => ({ label: p.name, value: p.id })));
/** 供应商 = 项目绑定 parties ∩ 启用档案（对齐 web 可发起档收窄；材料过期不预滤，server STL-0022 兜底）。 */
const supOptions = computed(() => {
  const enabled = new Set(suppliers.enabled().map((s) => s.id));
  const names = new Map(suppliers.rows.map((s) => [s.id, s.name]));
  return parties.value
    .filter((p) => p.sup != null && p.sup !== "" && enabled.has(p.sup))
    .map((p) => ({ label: names.get(p.sup!) ?? p.sup!, value: p.sup! }));
});
/** 组合池 = 所选供应商在该项目的计价条目（BR-STL-9：类型/单位只能来自计价配置；
 *  comboId 优先区分组合行，缺键回退旧三键 type|unit|stage）。 */
const comboPool = computed(() =>
  partyComboPool(parties.value.find((p) => p.sup === sup.value)?.items ?? [], projDetail.value),
);

/** 该行的选项 = 池子减其他行已选（一行一组合，对齐 web 全量展开不重行）。 */
function comboOptionsFor(index: number): Option[] {
  const used = new Set(lines.value.filter((l, i) => i !== index && l.combo !== "").map((l) => l.combo));
  return comboPool.value
    .filter((c) => !used.has(c.key))
    .map((c) => ({ label: comboLabel(c), value: c.key }));
}

/** 单价自动带出：优先供应商当期区间价 → 次选项目执行参考价 → 留空手填（ADR 0011）；null = 价未定不写 0。 */
function refPriceOf(comboKey: string): number | null {
  const item = comboPool.value.find((c) => c.key === comboKey)?.item;
  if (!item) return null;
  return comboRefPrice(projDetail.value, item, month.value);
}
function applyPrice(line: { combo: string; price: string; priceTouched: boolean }): void {
  if (line.priceTouched) return;
  const ap = refPriceOf(line.combo);
  line.price = ap == null ? "" : String(ap);
}

/** 金额自动回写：数量×单价（保留完整精度，入账时单次取分）；手填过（amountManual）永不覆盖。 */
function applyAmount(line: { qty: string; price: string; amount: string; amountManual: boolean }): void {
  if (!line.amountManual) line.amount = autoAmount(line.qty, line.price);
}

function onCombo(index: number, key: string): void {
  const line = lines.value[index]!;
  line.combo = key;
  line.priceTouched = false;
  applyPrice(line);
  applyAmount(line);
}

function onQty(index: number, v: string): void {
  const line = lines.value[index]!;
  line.qty = v;
  applyAmount(line);
}

function onPrice(index: number, v: string): void {
  const line = lines.value[index]!;
  line.price = v;
  line.priceTouched = true;
  applyAmount(line);
}

function onAmount(index: number, v: string): void {
  const line = lines.value[index]!;
  line.amount = v;
  // 清空手填金额 = 取消手动覆盖，恢复按数量×单价自动重算
  line.amountManual = v.trim() !== "";
  if (!line.amountManual) applyAmount(line);
}

async function loadProjDetail(v: string): Promise<void> {
  proj.value = v;
  try {
    const row = await projects.fetchOne(v);
    projDetail.value = row as typeof projDetail.value;
    parties.value = (row.parties ?? []) as Party[];
  } catch {
    // 详情拉不到 = 组合池空，保存前有校验兜底
  }
}

async function onProj(v: string): Promise<void> {
  const prev = proj.value;
  if (v === "") {
    proj.value = "";
    sup.value = "";
    parties.value = [];
    projDetail.value = null;
    lines.value = [blankLine()];
    return;
  }
  const summary = projects.rows.find((p) => p.id === v);
  if (summary && isTerminalProjState(summary.state)) {
    termDialog.value = {
      show: true,
      content: `项目「${summary.name ?? ""}」（${summary.state ?? ""}）已处于终态，确认继续发起新的结算申请（如尾款补结）吗？`,
      pendingId: v,
      prevId: prev,
    };
    return;
  }
  sup.value = "";
  parties.value = [];
  projDetail.value = null;
  lines.value = [blankLine()];
  await loadProjDetail(v);
}

async function onConfirmTerminalProj(): Promise<void> {
  const next = termDialog.value.pendingId;
  termDialog.value = { show: false, content: "", pendingId: "", prevId: "" };
  if (next) {
    sup.value = "";
    parties.value = [];
    projDetail.value = null;
    lines.value = [blankLine()];
    await loadProjDetail(next);
  }
}

function onTermDialogShow(open: boolean): void {
  if (!open && termDialog.value.show) {
    termDialog.value = { show: false, content: "", pendingId: "", prevId: "" };
  }
}

function onSup(v: string): void {
  sup.value = v;
  lines.value = [blankLine()];
}

/** 换结算周期：非手改单价按新月重取价，非手填金额随之重算（web retimeRows 同义）。 */
watch(month, () => {
  for (const line of lines.value) {
    applyPrice(line);
    applyAmount(line);
  }
});

const total = computed(() => draftLinesTotal(lines.value));

onLoad(async (query) => {
  try {
    await Promise.all([projects.fetch(false), suppliers.fetch(false), customers.fetch(false), dict.fetch()]);
    payerOptions.value = toOptions(dict.labels(DICT_CODES.payer));
  } catch {
    // 候选拉不齐不拦表单，保存前有校验
  }
  if (typeof query?.proj === "string" && query.proj !== "") {
    await onProj(query.proj);
  }
});

function addLine(): void {
  lines.value = [...lines.value, blankLine()];
}

function removeLine(index: number): void {
  lines.value = lines.value.filter((_, i) => i !== index);
}

function validate(requirePayer: boolean): string {
  if (proj.value !== "" && !hasBizOwner.value) {
    return "该项目尚未指定商务负责人，请先在项目详情补充后再发起结算";
  }
  return settleApplyIssue({
    proj: proj.value,
    sup: sup.value,
    month: month.value,
    payMonth: payMonth.value,
    requirePayer,
    payer: payer.value,
    lines: lines.value,
    allowedCombos: comboPool.value,
    supNoAcct: supNoAcct.value,
  });
}

async function save(draft: boolean): Promise<void> {
  const missing = validate(!draft);
  if (missing !== "") {
    showHint(missing);
    return;
  }
  try {
    saving.value = true;
    await submitWithToast(draft ? "已存草稿" : "已发起", () =>
      store.createApply({
        proj: proj.value,
        sup: sup.value,
        month: month.value,
        payMonth: payMonth.value,
        payer: payer.value,
        way: way.value,
        note: note.value.trim(),
        lines: linesToBody(lines.value, comboPool.value, (key) => {
          const ref = refPriceOf(key);
          return ref == null ? "" : String(ref);
        }),
        asDraft: draft,
      }),
    );
    uni.navigateBack();
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="saf">
    <SectionHeader title="归属" />
    <view class="saf__panel">
      <OaPicker
        :model-value="proj"
        label="项目"
        placeholder="选择项目"
        required
        :columns="projOptions"
        @update:model-value="(v: string | string[]) => onProj(v as string)"
      />
      <OaPicker
        :model-value="sup"
        label="供应商"
        required
        :placeholder="proj === '' ? '先选项目' : supOptions.length === 0 ? '该项目未绑定供应商' : '仅项目绑定的供应商'"
        :columns="supOptions"
        @update:model-value="(v: string | string[]) => onSup(v as string)"
      />
      <wd-picker v-model="month" label="结算周期" required :columns="monthList" />
      <wd-picker v-model="payMonth" label="付款月" required :columns="monthList" />
      <wd-picker v-if="payerOptions.length > 0" v-model="payer" label="打款公司" required :columns="payerOptions" />
      <wd-input v-else v-model="payer" label="打款公司" required placeholder="必填" />
      <wd-picker v-model="way" label="付款方式" required :columns="WAYS" />
      <wd-textarea v-model="note" label="备注" placeholder="选填" :maxlength="500" />
    </view>
    <view v-if="proj !== '' && !hasBizOwner" class="saf__hint saf__hint--err">
      该项目尚未指定商务负责人，请先在项目详情补充后再保存草稿或提交审批。
    </view>
    <view v-if="supNoAcct" class="saf__hint saf__hint--warn">
      该供应商还没开通门户账号（可先存草稿，正式提交审批前须先开通）。
    </view>

    <SectionHeader title="计价明细">
      <text class="saf__total">合计 ¥{{ moneyFormat(total) }}</text>
    </SectionHeader>
    <view v-for="(line, i) in lines" :key="i" class="saf__panel saf__line">
      <view class="saf__line-head">
        <text class="saf__line-title">第 {{ i + 1 }} 行</text>
        <BizButton v-if="lines.length > 1" variant="danger-plain" size="small" @click="removeLine(i)">删行</BizButton>
      </view>
      <OaPicker
        :model-value="line.combo"
        label="计价组合"
        required
        placeholder="从该供应商的计价配置里选"
        :columns="comboOptionsFor(i)"
        @update:model-value="(v: string | string[]) => onCombo(i, v as string)"
      />
      <view class="saf__line-grid">
        <wd-input
          :model-value="line.qty"
          type="digit"
          label="数量"
          required
          :placeholder="line.combo === '' ? '先选计价组合' : '0'"
          :disabled="line.combo === ''"
          @update:model-value="(v: string) => onQty(i, v)"
        />
        <wd-input
          :model-value="line.price"
          type="digit"
          label="单价"
          :placeholder="line.combo === '' ? '先选计价组合' : '价未定可手填'"
          :disabled="line.combo === ''"
          @update:model-value="(v: string) => onPrice(i, v)"
        />
        <text v-if="line.combo !== '' && refPriceOf(line.combo) == null" class="saf__neutral-hint">
          当期无参考价，请手动填写执行结算单价
        </text>
        <wd-input
          :model-value="line.amount"
          type="digit"
          label="金额"
          placeholder="留空按 数量×单价"
          @update:model-value="(v: string) => onAmount(i, v)"
        />
      </view>
      <view class="saf__line-grid">
        <wd-input v-model="line.coef" type="number" label="系数%" placeholder="100" />
        <view class="saf__bonus">
          <wd-input v-model="line.bonus" type="digit" label="奖惩" placeholder="0（正数）" />
          <FilterChips v-model="line.bonusDir" class="saf__bonus-dir" :options="BONUS_DIRS" />
        </view>
        <wd-input v-model="line.note" label="行备注" placeholder="选填" />
      </view>
    </view>
    <BizButton variant="plain" size="small" class="saf__add" @click="addLine">加一行</BizButton>

    <view class="saf__bottom">
      <BizButton variant="plain" block class="saf__bottom-btn" :loading="saving" @click="() => save(true)">存草稿</BizButton>
      <BizButton block class="saf__bottom-btn" :loading="saving" @click="() => save(false)">提交审批</BizButton>
    </view>

    <OaDialog
      :show="termDialog.show"
      title="项目状态确认"
      :content="termDialog.content"
      confirm-text="确认继续"
      cancel-text="取消"
      @update:show="onTermDialogShow"
      @confirm="onConfirmTerminalProj"
    />
  </view>
</template>

<style scoped>
.saf {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 200rpx;
}

.saf__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.saf__total {
  font-size: 24rpx;
  color: var(--oa-color-primary);
  font-variant-numeric: tabular-nums;
}

.saf__line {
  margin-bottom: 20rpx;
}

.saf__line-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20rpx 0 4rpx;
}

.saf__line-title {
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.saf__line-grid {
  display: flex;
  flex-wrap: wrap;
}

.saf__line-grid > * {
  flex: 1 1 46%;
}

.saf__add {
  align-self: flex-start;
  margin-top: 4rpx;
}

.saf__bonus {
  display: flex;
  flex-direction: column;
}

.saf__bonus-dir {
  margin: 0 0 8rpx 24rpx;
}

.saf__bottom {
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

.saf__bottom-btn {
  flex: 1;
}

.saf__hint {
  margin-top: 16rpx;
  padding: 16rpx 24rpx;
  border-radius: var(--oa-radius-card);
  font-size: 24rpx;
  line-height: 1.5;
}

.saf__hint--err {
  color: var(--oa-color-danger);
  background-color: var(--oa-color-surface);
  border: 2rpx solid var(--oa-color-danger);
}

.saf__hint--warn {
  color: var(--oa-color-warning-deep);
  background-color: var(--oa-color-surface);
  border: 2rpx solid var(--oa-color-warning);
}

.saf__neutral-hint {
  flex: 1 1 100%;
  padding: 0 24rpx 8rpx;
  font-size: 22rpx;
  color: var(--oa-color-text-secondary);
}
</style>
