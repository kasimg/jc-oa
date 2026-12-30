<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { aggregateMissing, customerMissing, invoiceIssues } from "@/biz/validators";
import { toOptions } from "@/biz/options";
import { CUSTOMER_STATES } from "@/biz/state-texts.gen";
import type { CustomerStatus } from "@/biz/states";
import { showHint, submitWithToast } from "@/data/feedback";
import { emptyInvoice, useCustomerStore, type CustInvoice, type Customer } from "@/data/customers";
import { DICT_CODES, useDictStore } from "@/data/dict";
import { useDirectoryStore } from "@/data/directory";
import { useSessionStore } from "@/data/session";

const store = useCustomerStore();
const dict = useDictStore();
const directory = useDirectoryStore();
const session = useSessionStore();

const id = shallowRef("");
const ready = shallowRef(false);
const saving = shallowRef(false);

const name = shallowRef("");
const code = shallowRef("");
const short = shallowRef("");
const note = shallowRef("");
const industry = shallowRef<string[]>([]);
const bizOwners = shallowRef<string[]>([]);
const status = shallowRef<CustomerStatus>(CUSTOMER_STATES.active);
const invoices = shallowRef<CustInvoice[]>([emptyInvoice()]);
/** 打开时的开票行快照：成组/格式校验只复查改动过的行（存量脏行不该卡死备注编辑，web/server 同口径）。 */
const origInvoices = shallowRef<CustInvoice[]>([]);

const isNew = computed(() => id.value === "");
const canEdit = computed(() => session.hasPoint("customer.edit"));
const industryOptions = computed(() => toOptions(dict.labels(DICT_CODES.industry)));
const ownerOptions = computed(() => toOptions([...new Set([...directory.displayNames(), ...bizOwners.value])]));

onLoad(async (query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
  try {
    await Promise.all([store.fetch(false), dict.fetch(), directory.fetch()]);
  } catch {
    // 候选拉不齐不拦表单：行业/负责人选项允许为空，主档行下面单独找
  }
  if (!isNew.value) {
    const row = store.find(id.value);
    if (row == null) {
      showHint("客户不存在或已删除");
      setTimeout(() => uni.navigateBack(), 600);
      return;
    }
    fill(row);
  }
  ready.value = true;
});

function fill(row: Customer): void {
  name.value = row.name;
  code.value = row.code;
  short.value = row.short !== "" && row.short !== row.name ? row.short : "";
  note.value = row.note;
  industry.value = [...row.industry];
  bizOwners.value = [...row.bizOwners];
  status.value = row.status;
  invoices.value = row.invoices.length > 0 ? row.invoices.map((i) => ({ ...i })) : [emptyInvoice()];
  origInvoices.value = invoices.value.map((i) => ({ ...i }));
}

function addInvoice(): void {
  invoices.value = [...invoices.value, emptyInvoice()];
}

function removeInvoice(index: number): void {
  invoices.value = invoices.value.filter((_, i) => i !== index);
}

async function save(): Promise<void> {
  // 校验口径与 web CustomerDrawer 逐条同步：基础缺失聚合成句；开票成组+格式走 invoiceIssues（改动行口径）。
  const missing = customerMissing({ name: name.value, code: code.value, bizOwners: bizOwners.value });
  const message =
    missing.length > 0
      ? aggregateMissing(missing)
      : invoiceIssues(invoices.value, isNew.value ? null : origInvoices.value);
  if (message !== "") {
    showHint(message);
    return;
  }
  try {
    saving.value = true;
    const saved = await submitWithToast("已保存", () =>
      store.save({
        id: id.value,
        name: name.value,
        code: code.value,
        short: short.value,
        industry: industry.value,
        bizOwners: bizOwners.value,
        status: status.value,
        note: note.value,
        invoices: invoices.value,
      }),
    );
    if (isNew.value) {
      // 新建后落到详情页（展示态），编辑态保存则原路返回详情；跳转必须用保存返回的真 id（新增时页面 id 恒空串）
      uni.redirectTo({ url: `/pages/customer-detail/customer-detail?id=${encodeURIComponent(saved.id)}` });
    } else {
      uni.navigateBack();
    }
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="ce">
    <template v-if="ready">
      <SectionHeader title="基本信息" />
      <view class="ce__panel">
        <wd-input v-model="name" label="客户名称" placeholder="工商全称" required :maxlength="200" :disabled="!canEdit" clearable />
        <wd-input v-model="code" label="客户代号" placeholder="全局唯一，如 K1" required :maxlength="50" :disabled="!canEdit" clearable />
        <wd-input v-model="short" label="客户简称" placeholder="不填默认用客户名称" :disabled="!canEdit" clearable />
        <OaPicker
          v-model="industry"
          label="行业"
          placeholder="可多选"
          type="checkbox"
          :columns="industryOptions"
          :disabled="!canEdit"
        />
        <OaPicker
          v-model="bizOwners"
          label="商务负责人"
          placeholder="可多选"
          type="checkbox"
          required
          :columns="ownerOptions"
          :disabled="!canEdit"
        />
        <wd-textarea v-model="note" label="备注" placeholder="选填" :disabled="!canEdit" :maxlength="500" />
      </view>

      <SectionHeader title="开票信息">
        <BizButton v-if="canEdit" variant="plain" size="small" @click="addInvoice">加一条</BizButton>
      </SectionHeader>
      <view v-for="(inv, idx) in invoices" :key="idx" class="ce__panel ce__inv">
        <view class="ce__inv-head">
          <text class="ce__inv-title">第 {{ idx + 1 }} 条</text>
          <BizButton
            v-if="canEdit && invoices.length > 1"
            variant="danger-plain"
            size="small"
            @click="removeInvoice(idx)"
          >
            删除
          </BizButton>
        </view>
        <wd-input v-model="inv.title" label="发票抬头" placeholder="与营业执照一致" :disabled="!canEdit" />
        <wd-input v-model="inv.taxNo" label="纳税人识别号" placeholder="统一社会信用代码" :disabled="!canEdit" />
        <wd-input v-model="inv.tel" type="number" label="开票电话" placeholder="选填" :maxlength="20" :disabled="!canEdit" />
        <wd-input v-model="inv.bank" label="开户行" placeholder="选填" :disabled="!canEdit" />
        <wd-input v-model="inv.acct" type="number" label="银行账号" placeholder="选填" :maxlength="25" :disabled="!canEdit" />
        <wd-input v-model="inv.addr" label="开票地址" placeholder="选填" :disabled="!canEdit" />
        <wd-input v-model="inv.mail" label="邮寄地址" placeholder="纸质发票寄送，选填" :disabled="!canEdit" />
      </view>

      <view class="ce__bottom">
        <BizButton v-if="canEdit" block class="ce__bottom-btn" :loading="saving" @click="save">保存</BizButton>
      </view>
      <view v-if="!canEdit" class="ce__ro">
        <text class="ce__ro-text">没有「客户维护」权限，当前为只读</text>
      </view>
    </template>
  </view>
</template>

<style scoped>
.ce {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 200rpx;
}

.ce__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.ce__inv {
  margin-bottom: 20rpx;
}

.ce__inv-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20rpx 0 4rpx;
}

.ce__inv-title {
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.ce__bottom {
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

.ce__bottom-btn {
  flex: 1;
}

.ce__ro {
  padding: 24rpx 0;
  text-align: center;
}

.ce__ro-text {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}
</style>
