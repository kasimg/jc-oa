<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import DictChipPicker from "@/components/DictChipPicker.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import {
  CUSTOMER_LOCK_FALLBACK_REASON,
  CUSTOMER_LOCK_GUIDE_TEXT,
  aggregateMissing,
  bizOwnersForCustomer,
  contactsForCustomer,
  customerUnlinkConsequence,
  needsCustomerUnlinkConfirm,
  projBaseMissing,
  projNameIssue,
  type CustomerUnlinkDoc,
} from "@/biz/validators";
import { toOptions } from "@/biz/options";
import { dateText } from "@/biz/format";
import { showFailure, showHint, submitWithToast } from "@/data/feedback";
import { useCustomerStore } from "@/data/customers";
import { DICT_CODES, useDictStore } from "@/data/dict";
import { useDirectoryStore } from "@/data/directory";
import { useProjectStore, type ProjectDraft } from "@/data/projects";
import { useSessionStore } from "@/data/session";

const store = useProjectStore();
const customers = useCustomerStore();
const directory = useDirectoryStore();
const dict = useDictStore();
const session = useSessionStore();

const id = shallowRef("");
const ready = shallowRef(false);
const saving = shallowRef(false);

const name = shallowRef("");
/** 打开时的项目名快照：BR-PRO-9 阻断只复查改动过的名字（存量脏项目改别字段不卡死，server PRJ-0036 同口径）。 */
const origName = shallowRef("");
const customer = shallowRef("");
/** 所属客户锁定态与可见原因/新建指引 (服务端下发; 锁定后禁用换客户, 仍可改基础信息)。 */
const customerLocked = shallowRef(false);
const customerLockReasons = shallowRef<string[]>([]);
const customerChangeGuide = shallowRef("");
const customerFallbackLabel = shallowRef("");
const origCustomer = shallowRef("");
const customerChangeHasLinks = shallowRef(false);
const customerChangeUnlinks = shallowRef<CustomerUnlinkDoc[]>([]);
const showUnlinkConfirm = shallowRef(false);
let unlinkConfirmed = false;
/** 客户对接人 id 集 (换客户清空, 可从新客户目录重选; 缺目录时保留原值显示) */
const customerContacts = shallowRef<string[]>([]);
const contactFallback = shallowRef<{ id: string; name: string }[]>([]);
const pms = shallowRef<string[]>([]);
const bizOwners = shallowRef<string[]>([]);
const startedTs = shallowRef(Date.now());
/** 结束时间：可空（完结后补录），所以拆成「是否设置 + 日期模型」两格，不拿 null 喂日期选择器。 */
const hasDeadline = shallowRef(false);
const deadlineModel = shallowRef(Date.now());
const accuracyText = shallowRef("");
const insidersText = shallowRef("0");
const stages = shallowRef<string[]>([]);
const tags = shallowRef<string[]>([]);

const isNew = computed(() => id.value === "");
const canEdit = computed(() => (isNew.value ? session.hasPoint("project.create") : session.hasPoint("project.stages")));

const customerOptions = computed(() => {
  const opts = customers.rows.map((c) => ({ label: c.short !== "" ? c.short : c.name, value: c.id }));
  // 缺客户目录时保留原客户显示 (值/名称从项目行兜底, 不清空原值)
  if (customer.value !== "" && !opts.some((o) => o.value === customer.value)) {
    opts.unshift({ label: customerFallbackLabel.value || customer.value, value: customer.value });
  }
  return opts;
});
const lockReasonsText = computed(() =>
  customerLockReasons.value.join("、") || CUSTOMER_LOCK_FALLBACK_REASON,
);
const unlinkConsequence = computed(() => customerUnlinkConsequence(customerChangeUnlinks.value));
function needsUnlinkConfirm(): boolean {
  return !isNew.value && needsCustomerUnlinkConfirm(
    origCustomer.value, customer.value, customerChangeHasLinks.value, customerChangeUnlinks.value,
  );
}
const lockGuideText = computed(() => customerChangeGuide.value || CUSTOMER_LOCK_GUIDE_TEXT);
const pmOptions = computed(() => toOptions([...new Set([...directory.displayNames(), ...pms.value])]));
/** 客户对接人候选 = 当前所属客户名下的对接人 (缺客户目录时兜底项目原对接人) */
const contactOptions = computed(() => {
  const cur = customers.find(customer.value);
  const contacts = contactsForCustomer(cur ? cur.contacts : null, contactFallback.value);
  return contacts.map((c) => ({ label: c.name, value: c.id }));
});
/** 商务负责人候选 = 所属客户的商务负责人（0924-01 口径）；编辑态原值保留防悄悄摘人。 */
const bizOptions = computed(() => {
  const cur = customers.find(customer.value);
  const pool = [...(cur?.bizOwners ?? []), ...bizOwners.value];
  return toOptions([...new Set(pool)].sort((a, b) => a.localeCompare(b, "zh")));
});
const stageOptions = computed(() => dict.labels(DICT_CODES.acceptStage));
const tagOptions = computed(() => dict.labels(DICT_CODES.tagProject));
const canAddDict = computed(() => session.hasAnyPoint(["dict.add", "dict"]));
/** 项目名撞客户信息（BR-PRO-9，升级为阻断，server PRJ-0036 同闸）：与 web 逐字同文案；名字一字未改放行。 */
const nameIssue = computed(() => projNameIssue(name.value, origName.value, customers.rows));
const minTs = new Date(2020, 0, 1).getTime();
const maxTs = new Date(2035, 0, 1).getTime();

onLoad(async (query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
  try {
    await Promise.all([customers.fetch(false), directory.fetch(), dict.fetch()]);
  } catch {
    // 候选拉不齐不拦表单，保存前有校验
  }
  if (!isNew.value) {
    try {
      // 详情以单行端点为准 (列表行不带换客户解除关联提示与完整字段)
      const row = await store.fetchOne(id.value);
      fill(row);
    } catch (e) {
      showFailure(e, "项目加载失败");
      setTimeout(() => uni.navigateBack(), 600);
      return;
    }
  } else if (typeof query?.customer === "string" && query.customer !== "") {
    // 客户详情「添加项目」捷径带客户 id 进来：预填所属客户（客户档里找不到就放空让人手选）
    if (customers.find(query.customer) != null) customer.value = query.customer;
  }
  ready.value = true;
});

function fill(row: {
  name: string;
  customer: string;
  customerName?: string;
  customerShort?: string;
  customerContacts?: { id: string; name: string }[];
  customerLocked?: boolean;
  customerLockReasons?: string[];
  customerChangeGuide?: string;
  customerChangeHasLinks?: boolean;
  customerChangeUnlinks?: CustomerUnlinkDoc[];
  pms: string[];
  pm: string;
  bizOwners: string[];
  started: string;
  deadline: string;
  accuracy: number | "";
  insiders: number;
  stages: string[];
  tags: string[];
}): void {
  name.value = row.name;
  origName.value = row.name;
  customer.value = row.customer;
  origCustomer.value = row.customer;
  customerFallbackLabel.value = row.customerName || row.customerShort || row.customer || "";
  contactFallback.value = [...(row.customerContacts ?? [])];
  const cur = customers.find(row.customer);
  const rowContacts = row.customerContacts ?? [];
  customerContacts.value = cur
    ? rowContacts.filter((c) => cur.contacts.some((x) => x.id === c.id)).map((c) => c.id)
    : rowContacts.map((c) => c.id);
  customerLocked.value = row.customerLocked === true;
  customerLockReasons.value = [...(row.customerLockReasons ?? [])];
  customerChangeGuide.value = row.customerChangeGuide ?? "";
  customerChangeHasLinks.value = row.customerChangeHasLinks === true;
  customerChangeUnlinks.value = [...(row.customerChangeUnlinks ?? [])];
  pms.value = nameListSafe(row.pms, row.pm);
  bizOwners.value = [...row.bizOwners];
  startedTs.value = row.started === "" ? Date.now() : new Date(row.started).getTime() || Date.now();
  hasDeadline.value = row.deadline !== "";
  deadlineModel.value = row.deadline === "" ? Date.now() : new Date(row.deadline).getTime() || Date.now();
  accuracyText.value = row.accuracy === "" ? "" : String(row.accuracy);
  insidersText.value = String(row.insiders);
  stages.value = [...row.stages];
  tags.value = [...row.tags];
}

function nameListSafe(arr: string[], one: string): string[] {
  const list = arr.filter((n) => n.trim() !== "");
  return list.length > 0 ? list : one.trim() !== "" ? [one] : [];
}

/** 换客户后商务负责人与客户对齐（服务端校验「必须是所属客户的子集」，前端先裁掉越界值）。
 *  缺客户目录 (cur 缺档) 时只保留原值不清人员；换客户保存时服务端会清空未回传的旧对接人。 */
function onCustomerChange(value: string): void {
  if (customerLocked.value || value === customer.value) return;
  customer.value = value;
  customerContacts.value = [];
  unlinkConfirmed = false;
  const cur = customers.find(value);
  bizOwners.value = bizOwnersForCustomer(bizOwners.value, cur ? cur.bizOwners : null);
}

async function save(): Promise<void> {
  const cur = customers.find(customer.value);
  const draft: ProjectDraft = {
    name: name.value,
    customer: customer.value,
    ...(cur
      ? { customerContacts: customerContacts.value.filter((id) => cur.contacts.some((c) => c.id === id)) }
      : {}),
    pms: pms.value,
    bizOwners: bizOwners.value,
    started: dateText(startedTs.value),
    deadline: hasDeadline.value ? dateText(deadlineModel.value) : "",
    accuracy: accuracyText.value.trim() === "" ? "" : Number(accuracyText.value),
    insiders: Number(insidersText.value) || 0,
    stages: stages.value,
    tags: tags.value,
  };
  const missing = aggregateMissing(projBaseMissing(draft));
  if (missing !== "") {
    showHint(missing);
    return;
  }
  if (nameIssue.value !== "") {
    showHint(nameIssue.value);
    return;
  }
  if (!unlinkConfirmed && needsUnlinkConfirm()) {
    showUnlinkConfirm.value = true;
    return;
  }
  try {
    saving.value = true;
    await submitWithToast(isNew.value ? "已创建" : "已保存", () =>
      isNew.value ? store.create(draft) : store.update(id.value, draft),
    );
    uni.navigateBack();
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
    unlinkConfirmed = false;
  }
}

async function confirmUnlinkSave(): Promise<void> {
  showUnlinkConfirm.value = false;
  unlinkConfirmed = true;
  await save();
}
</script>

<template>
  <view class="pf">
    <template v-if="ready">
      <SectionHeader title="基础信息" />
      <view class="pf__panel">
        <wd-input v-model="name" label="项目名称" placeholder="不得体现客户信息" required :disabled="!canEdit" clearable />
        <text v-if="nameIssue !== ''" class="pf__warn">{{ nameIssue }}</text>
        <OaPicker
          :model-value="customer"
          label="所属客户"
          placeholder="选择客户"
          required
          :columns="customerOptions"
          :disabled="!canEdit || customerLocked"
          @update:model-value="(v: string | string[]) => onCustomerChange(v as string)"
        />
        <view v-if="customerLocked" class="pf__note">
          <text class="pf__note-text">所属客户已锁定：{{ lockReasonsText }}。{{ lockGuideText }}</text>
        </view>
        <OaPicker
          v-model="customerContacts"
          label="客户对接人"
          placeholder="从所属客户的对接人里选"
          type="checkbox"
          :columns="contactOptions"
          :disabled="!canEdit"
        />
        <OaPicker
          v-model="pms"
          label="项目负责人"
          placeholder="可多选"
          type="checkbox"
          required
          :columns="pmOptions"
          :disabled="!canEdit"
        />
        <OaPicker
          v-model="bizOwners"
          label="商务负责人"
          placeholder="从所属客户的商务负责人里选"
          type="checkbox"
          required
          :columns="bizOptions"
          :disabled="!canEdit"
        />
        <wd-datetime-picker
          v-model="startedTs"
          type="date"
          label="开始时间"
          required
          :min-date="minTs"
          :max-date="maxTs"
          :disabled="!canEdit"
        />
        <view class="pf__switch">
          <text class="pf__switch-label">设置结束时间</text>
          <wd-switch v-model="hasDeadline" :disabled="!canEdit" />
        </view>
        <wd-datetime-picker
          v-if="hasDeadline"
          v-model="deadlineModel"
          type="date"
          label="结束时间"
          :min-date="minTs"
          :max-date="maxTs"
          :disabled="!canEdit"
        />
        <wd-input v-model="accuracyText" type="digit" label="要求准确率%" placeholder="选填，仅商务维护" :disabled="!canEdit" />
        <wd-input v-model="insidersText" type="number" label="内部成员数" placeholder="0" :disabled="!canEdit" />
      </view>

      <SectionHeader title="验收环节与标签" />
      <view class="pf__panel">
        <DictChipPicker
          v-model="stages"
          label="验收环节"
          placeholder="还没有可选环节，点「+ 新增」就地加"
          ordered
          :options="stageOptions"
          :disabled="!canEdit"
          :can-add="canAddDict"
          :dict-code="DICT_CODES.acceptStage"
        />
        <DictChipPicker
          v-model="tags"
          label="项目标签"
          placeholder="还没有可选标签，点「+ 新增」就地加"
          :options="tagOptions"
          :disabled="!canEdit"
          :can-add="canAddDict"
          :dict-code="DICT_CODES.tagProject"
        />
      </view>

      <view v-if="canEdit" class="pf__bottom">
        <BizButton block :loading="saving" @click="save">
          {{ isNew ? "创建项目" : "保存" }}
        </BizButton>
      </view>
      <view v-else class="pf__note">
        <text class="pf__note-text">没有「项目维护」权限，当前为只读</text>
      </view>
      <OaDialog
        v-model:show="showUnlinkConfirm"
        title="更换所属客户将解除原有单据关联"
        :content="unlinkConsequence"
        confirm-text="确认更换并保存"
        cancel-text="取消"
        @confirm="confirmUnlinkSave"
      />
    </template>
  </view>
</template>

<style scoped>
.pf {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 180rpx;
}

.pf__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.pf__warn {
  display: block;
  padding: 0 8rpx 16rpx;
  font-size: 22rpx;
  color: var(--oa-color-danger);
}

.pf__switch {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 24rpx 0;
}

.pf__switch-label {
  font-size: 28rpx;
  color: var(--oa-color-text);
}

.pf__note {
  margin-top: 24rpx;
  padding: 20rpx 28rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-tint-primary);
}

.pf__note-text {
  font-size: 24rpx;
  color: var(--oa-color-primary);
}

.pf__bottom {
  position: fixed;
  left: 0;
  right: 0;
  bottom: 0;
  padding: 20rpx var(--oa-space-page) calc(20rpx + env(safe-area-inset-bottom));
  background-color: var(--oa-color-surface);
  border-top: 2rpx solid var(--oa-color-line);
}
</style>
