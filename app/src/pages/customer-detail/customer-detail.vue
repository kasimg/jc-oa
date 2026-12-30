<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad, onPullDownRefresh, onShow, onUnload } from "@dcloudio/uni-app";

import BizFab, { type FabAction } from "@/components/BizFab.vue";
import EmptyState from "@/components/EmptyState.vue";
import KvRow from "@/components/KvRow.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaHeroCard from "@/components/OaHeroCard.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import StatusPill from "@/components/StatusPill.vue";
import { displayOrDash, nameText } from "@/biz/format";
import { CUSTOMER_STATES } from "@/biz/state-texts.gen";
import { customerStatusTone, type CustomerStatus } from "@/biz/states";
import { submitWithToast } from "@/data/feedback";
import { DATA_CHANGED_EVENT } from "@/data/push";
import { useCustomerStore, type Customer } from "@/data/customers";
import { useSessionStore } from "@/data/session";

const store = useCustomerStore();
const session = useSessionStore();

const id = shallowRef("");
const row = shallowRef<Customer | null>(null);
const loadError = shallowRef("");

const showStatus = shallowRef(false);
const statusLoading = shallowRef(false);

const canEdit = computed(() => session.hasPoint("customer.edit"));
const canCreateProject = computed(() => session.hasPoint("project.create"));
const displayName = computed(() => {
  const r = row.value;
  if (r == null) return "";
  return r.short !== "" && r.short !== r.name ? r.short : r.name;
});
const industryText = computed(() => (row.value?.industry ?? []).join(" / "));
const statusNext = computed<CustomerStatus>(() =>
  row.value?.status === CUSTOMER_STATES.active ? CUSTOMER_STATES.disabled : CUSTOMER_STATES.active,
);
/** 这次切换是不是停用：FAB 图标/按钮动词/弹窗措辞与危险款都随它。 */
const toDisable = computed(() => statusNext.value === CUSTOMER_STATES.disabled);

const canToggleStatus = computed(() => row.value != null);

/** 悬浮动作（红线 B7）：主 2 颗直出=添加项目+查看项目（本页两条跨域捷径），编辑/停用收「…」。 */
const fabMain = computed<FabAction[]>(() => {
  if (row.value == null) return [];
  const list: FabAction[] = [{ key: "view-projects", icon: "view", text: "查看项目", variant: "plain" }];
  if (canCreateProject.value) list.push({ key: "add-project", icon: "add", text: "添加项目" });
  return list;
});

const fabMore = computed<FabAction[]>(() => {
  if (row.value == null) return [];
  const list: FabAction[] = [];
  if (canEdit.value) list.push({ key: "edit", icon: "edit", text: "编辑", variant: "plain" });
  if (canToggleStatus.value)
    list.push({
      key: "status",
      icon: toDisable.value ? "close" : "check",
      text: toDisable.value ? "停用" : "启用",
      variant: toDisable.value ? "danger-plain" : "primary",
    });
  return list;
});

function onFab(key: string): void {
  if (key === "edit") openEdit();
  else if (key === "status") showStatus.value = true;
  else if (key === "add-project")
    uni.navigateTo({ url: `/pages/project-form/project-form?customer=${encodeURIComponent(id.value)}` });
  else if (key === "view-projects")
    uni.navigateTo({ url: `/pages/projects/projects?cust=${encodeURIComponent(id.value)}` });
}

async function load(force = false): Promise<void> {
  loadError.value = "";
  try {
    await store.fetch(force);
    const found = store.find(id.value);
    if (found == null) throw new Error("客户不存在或已删除");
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

// 推送到达=客户数据可能被别的端改过,前台页立即强拉(后台收不到推送,切回由 onShow 兜底)
uni.$on(DATA_CHANGED_EVENT, () => void load(true));
onUnload(() => uni.$off(DATA_CHANGED_EVENT));

onPullDownRefresh(() => {
  load(true).finally(() => uni.stopPullDownRefresh());
});

function openEdit(): void {
  uni.navigateTo({ url: `/pages/customer-edit/customer-edit?id=${encodeURIComponent(id.value)}` });
}

async function doToggleStatus(): Promise<void> {
  try {
    statusLoading.value = true;
    await submitWithToast(toDisable.value ? "已停用" : "已启用", async () => {
      await store.setStatus(id.value, statusNext.value);
      await load(true);
    });
    showStatus.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    statusLoading.value = false;
  }
}
</script>

<template>
  <view class="cd">
    <wd-loading v-if="row == null && loadError === ''" class="cd__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="客户加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load(true)"
    />
    <template v-else-if="row != null">
      <OaHeroCard scheme="teal">
        <view class="cd__hero-head">
          <text class="cd__name">{{ displayName }}</text>
          <StatusPill :text="row.status" :tone="customerStatusTone(row.status)" reverse />
        </view>
        <text v-if="displayName !== row.name" class="cd__sub">{{ row.name }}</text>
        <text class="cd__sub">{{ row.code }}{{ industryText === "" ? "" : ` · ${industryText}` }}</text>
      </OaHeroCard>

      <SectionHeader title="基本信息" />
      <view class="cd__panel">
        <KvRow label="客户代号" :value="row.code" />
        <KvRow label="客户全称" :value="row.name" />
        <KvRow label="客户简称" :value="displayOrDash(row.short)" />
        <KvRow label="行业" :value="displayOrDash(industryText)" />
        <KvRow label="商务负责人" :value="nameText(row.bizOwners)" />
        <KvRow label="联系人" :value="displayOrDash(row.contact)" />
        <KvRow label="联系电话" :value="displayOrDash(row.phone)" />
        <KvRow label="创建时间" :value="displayOrDash(row.createdAt)" />
      </view>

      <SectionHeader title="开票信息" />
      <view v-if="row.invoices.length === 0" class="cd__panel">
        <text class="cd__empty">还没有开票信息，编辑里「加一条」可补</text>
      </view>
      <template v-else>
        <view v-for="(inv, i) in row.invoices" :key="i" class="cd__panel cd__inv">
          <text class="cd__inv-title">第 {{ i + 1 }} 条</text>
          <KvRow label="发票抬头" :value="displayOrDash(inv.title)" />
          <KvRow label="纳税人识别号" :value="displayOrDash(inv.taxNo)" />
          <KvRow label="开票电话" :value="displayOrDash(inv.tel)" />
          <KvRow label="开户行" :value="displayOrDash(inv.bank)" />
          <KvRow label="银行账号" :value="displayOrDash(inv.acct)" />
          <KvRow label="开票地址" :value="displayOrDash(inv.addr)" />
          <KvRow label="邮寄地址" :value="displayOrDash(inv.mail)" />
        </view>
      </template>

      <SectionHeader title="备注" />
      <view class="cd__panel cd__panel--last">
        <text class="cd__note">{{ row.note !== "" ? row.note : "—" }}</text>
      </view>

      <BizFab :main="fabMain" :more="fabMore" @act="onFab" />

      <OaDialog
        v-model:show="showStatus"
        :title="toDisable ? '停用客户' : '启用客户'"
        :content="
          toDisable
            ? '停用后不再出现在可选列表，已挂项目不受影响。确定停用？'
            : '确定恢复该客户为启用？'
        "
        :confirm-text="toDisable ? '确认停用' : '确认启用'"
        :danger="toDisable"
        :loading="statusLoading"
        @confirm="doToggleStatus"
      />
    </template>
  </view>
</template>

<style scoped>
.cd {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  /* 底部留出悬浮钮空间，末段内容不被 FAB 遮挡 */
  padding-bottom: calc(180rpx + env(safe-area-inset-bottom));
}

.cd__loading {
  margin-top: 20vh;
}

.cd__hero-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.cd__name {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.cd__sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-on-hero-dim);
}

.cd__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.cd__inv {
  margin-bottom: 20rpx;
  padding-top: 16rpx;
}

.cd__inv-title {
  display: block;
  padding: 8rpx 0 4rpx;
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.cd__panel--last {
  margin-bottom: 40rpx;
}

.cd__empty,
.cd__note {
  display: block;
  padding: 16rpx 0;
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}
</style>
