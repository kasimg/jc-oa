<script setup lang="ts">
import { computed, shallowRef } from "vue";
import { onLoad, onPullDownRefresh, onShow } from "@dcloudio/uni-app";

import AmountText from "@/components/AmountText.vue";
import BizCard from "@/components/BizCard.vue";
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
import {
  CUSTOM_CONTROL_ATTACH,
  LEAVE_FORM_TYPE,
  OUTING_FORM_TYPE,
  OVERTIME_FORM_TYPE,
  TRIP_FORM_TYPE,
  ctrlTypeId,
  detailActionsOf,
  rejectCommentIssue,
  undoReasonIssue,
  type ApprovalDetailAction,
  type ApprovalViewRole,
} from "@/biz/approval";
import { attendanceDurationText, isServerDurationFormType, leaveDurationText } from "@/biz/approvalDuration";
import { displayOrDash } from "@/biz/format";
import {
  APPROVAL_STATES,
  attachSize,
  dateRangeText,
  isCcStep,
  linesCellText,
  parseLinesBlocks,
  statusTone,
  useApprovalStore,
  type ApprovalDetail,
} from "@/data/approval";
import { previewFile } from "@/data/files";
import { showHint, submitWithToast } from "@/data/feedback";

/** 审批详情页（审批线刀2）—— 只读渲染镜像 web ApprovalDetailDrawer 只读区；动作区（切片3）
 *  镜像其 canReview/canUndo 判定：视角由打开来源带（approvals 列表 tab 传 role，深链只读），
 *  通过/驳回 = 审批人视角、撤销/催办 = 发起人视角，动作集四个不多不少（biz.detailActionsOf）；
 *  越权/终局/已审后撤销等细闸不前端拦，后端 APR-1xxx 拒因原句经 submitWithToast 上屏。 */
const store = useApprovalStore();

const id = shallowRef("");
const role = shallowRef<ApprovalViewRole>("readonly");
const detail = shallowRef<ApprovalDetail | null>(null);
const loadError = shallowRef("");

const form = computed(() => detail.value?.form ?? null);

/** 明细回显块（自定义型 form.ext.lines 服务端权威快照；脏形状折空不出段） */
const linesBlocks = computed(() =>
  form.value == null ? [] : parseLinesBlocks(form.value.ext),
);

/** 审批轨迹（seq 升序；抄送行灰显不出动作徽标，意见空退动作词） */
const stepItems = computed(() =>
  detail.value == null
    ? []
    : detail.value.steps.map((s) => ({
        title: `${s.approverName === "" ? "—" : s.approverName}${isCcStep(s) ? " · 抄送" : ""}`,
        time: s.actedAt,
        detail: s.comment !== "" ? `意见：${s.comment}` : s.actionText,
        state: s.action !== null && !isCcStep(s) ? ("done" as const) : ("plain" as const),
      })),
);

/** 抄送人显名名册（候选台账由 store.loadCandidates 预拉；失败清空 → 显名折「用户 #id」不炸） */
const nameOf = (uid: string): string => store.candidates.find((c) => c.id === uid)?.name ?? `用户 #${uid}`;

async function load(): Promise<void> {
  if (id.value === "") return;
  loadError.value = "";
  try {
    detail.value = await store.fetchDetail(id.value);
  } catch (e) {
    detail.value = null;
    loadError.value = e instanceof Error ? e.message : "加载失败";
  }
}

onLoad((query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
  const r = typeof query?.role === "string" ? query.role : "";
  role.value = r === "review" || r === "mine" ? r : "readonly";
  // 名册照 web 抽屉「每次打开重拉」口径折 app「进页拉一次」：抄送人显名消费
  void store.loadCandidates();
});

onShow(() => {
  void load();
});

onPullDownRefresh(() => {
  load().finally(() => uni.stopPullDownRefresh());
});

function openAttach(path: string): void {
  previewFile(path);
}

/** 明细行内附件（按列取该 attach 实例子键数组；形状不识别折空） */
function rowAttaches(row: Record<string, unknown>, col: string): { name: string; path: string }[] {
  const v = row[col];
  if (!Array.isArray(v)) return [];
  const out: { name: string; path: string }[] = [];
  for (const a of v) {
    if (a && typeof a === "object" && !Array.isArray(a)) {
      const o = a as Record<string, unknown>;
      if (typeof o.name === "string" && typeof o.path === "string") out.push({ name: o.name, path: o.path });
    }
  }
  return out;
}

// ──── 动作区（切片3）：FAB 收口（红线 B7 详情动作竖排；成对规格与 ApprovalPair 同源） ────

const actions = computed<ApprovalDetailAction[]>(() =>
  form.value == null ? [] : detailActionsOf(role.value, form.value.status === APPROVAL_STATES.running),
);

/** 主动作 ≤2 颗直出（通过/驳回成对：驳回 danger-plain 在上、通过 primary 主位；发起人侧催办/撤销） */
const fabMain = computed<FabAction[]>(() => {
  const a = actions.value;
  if (a.includes("approve")) {
    return [
      ...(a.includes("reject")
        ? [{ key: "reject", icon: "close", text: "驳回", variant: "danger-plain" as const }]
        : []),
      { key: "approve", icon: "check", text: "通过" },
    ];
  }
  if (a.includes("undo")) {
    return [
      ...(a.includes("urge")
        ? [{ key: "urge", icon: "notification", text: "催办", variant: "plain" as const }]
        : []),
      { key: "undo", icon: "arrow-left", text: "撤销", variant: "danger-plain" as const },
    ];
  }
  return [];
});

/** 确认即调（通过/催办，web 同意无意见直调、催办列表行直调的 app 详情收口） */
const showConfirm = shallowRef(false);
const confirmAction = shallowRef<ApprovalDetailAction | "">("");
const confirming = shallowRef(false);

const confirmTitle = computed(() => (confirmAction.value === "approve" ? "通过" : "催办"));
const confirmContent = computed(() =>
  confirmAction.value === "approve" ? "通过后审批链继续流转，确定？" : "提醒当前节点审批人尽快处理，确定？",
);

/** 驳回（意见必填，biz.rejectCommentIssue 预拦；APR-1050 后端双钉第二道） */
const showReject = shallowRef(false);
const rejectComment = shallowRef("");
const rejecting = shallowRef(false);

/** 撤销（原因可空 ≤50 字，biz.undoReasonIssue 预拦；仅发起人+未审前，APR-1040/1041 兜底） */
const showUndo = shallowRef(false);
const undoReason = shallowRef("");
const undoing = shallowRef(false);

function runAction(key: string): void {
  if (form.value == null) return;
  if (key === "reject") {
    rejectComment.value = "";
    showReject.value = true;
    return;
  }
  if (key === "undo") {
    undoReason.value = "";
    showUndo.value = true;
    return;
  }
  confirmAction.value = key === "approve" || key === "urge" ? key : "";
  showConfirm.value = true;
}

async function doConfirm(): Promise<void> {
  const f = form.value;
  const action = confirmAction.value;
  if (f == null || action === "") return;
  try {
    confirming.value = true;
    await submitWithToast(
      action === "approve" ? "已同意，审批链继续流转" : "已催办，当前审批人会收到站内提醒",
      async () => {
        if (action === "approve") await store.approve(f.id, "");
        else await store.urge(f.id);
        if (action === "approve") await load(); // 催办不改单据状态（web 同口径不刷）
      },
    );
    showConfirm.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    confirming.value = false;
  }
}

async function doReject(): Promise<void> {
  const issue = rejectCommentIssue(rejectComment.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  const f = form.value;
  if (f == null) return;
  try {
    rejecting.value = true;
    await submitWithToast("已驳回，单据终局", async () => {
      await store.reject(f.id, rejectComment.value);
      await load();
    });
    showReject.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    rejecting.value = false;
  }
}

async function doUndo(): Promise<void> {
  const issue = undoReasonIssue(undoReason.value);
  if (issue !== "") {
    showHint(issue);
    return;
  }
  const f = form.value;
  if (f == null) return;
  try {
    undoing.value = true;
    await submitWithToast("已撤销，单据终局", async () => {
      await store.undo(f.id, undoReason.value);
      await load();
    });
    showUndo.value = false;
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    undoing.value = false;
  }
}
</script>

<template>
  <view class="ad">
    <wd-loading v-if="detail == null && loadError === ''" class="ad__loading" />
    <EmptyState
      v-else-if="loadError !== ''"
      text="审批详情加载失败"
      :hint="loadError"
      action-text="重试"
      @action="() => load()"
    />
    <template v-else-if="form != null">
      <OaHeroCard scheme="ink">
        <view class="ad__hero-head">
          <text class="ad__title">{{ form.formTypeText === "" ? "审批单" : form.formTypeText }}</text>
          <StatusPill :text="form.statusText" :tone="statusTone(form.status)" reverse />
        </view>
        <view v-if="form.amount !== null" class="ad__hero-amount">
          <AmountText :value="form.amount" size="lg" />
          <text class="ad__code">{{ form.id }}</text>
        </view>
        <text class="ad__sub">
          {{ form.applicantName === "" ? "—" : form.applicantName }} · {{ dateRangeText(form) }}
        </text>
      </OaHeroCard>

      <SectionHeader title="基本信息" />
      <BizCard class="ad__panel">
        <KvRow label="发起人" :value="displayOrDash(form.applicantName)" />
        <KvRow label="日期" :value="dateRangeText(form)" />
        <KvRow
          v-if="form.formType === OVERTIME_FORM_TYPE && form.startTime !== ''"
          label="加班时段"
          :value="`${form.startTime} ~ ${form.endTime === '' ? '—' : form.endTime}`"
        />
        <KvRow
          v-if="form.formType === OVERTIME_FORM_TYPE"
          label="加班时长"
          :value="attendanceDurationText(form.formType, form.ext)"
        />
        <KvRow
          v-if="form.formType === OUTING_FORM_TYPE || form.formType === TRIP_FORM_TYPE"
          label="外出时长"
          :value="attendanceDurationText(form.formType, form.ext)"
        />
        <KvRow
          v-if="form.formType === LEAVE_FORM_TYPE"
          label="请假时长"
          :value="leaveDurationText(form.ext, form.durationHours)"
        />
        <KvRow
          v-if="form.durationHours !== null && !isServerDurationFormType(form.formType)"
          label="时长"
          :value="`${form.durationHours} 小时`"
        />
        <KvRow label="申请事由" :value="displayOrDash(form.reason)" />
        <KvRow
          v-if="form.ccUserIds.length > 0"
          label="抄送人"
          :value="form.ccUserIds.map(nameOf).join('、')"
        />
        <KvRow v-if="form.undoReason !== ''" label="撤销原因" :value="form.undoReason" />
        <KvRow label="提交时间" :value="displayOrDash(form.createdAt)" />
      </BizCard>

      <SectionHeader title="审批轨迹" />
      <BizCard class="ad__panel">
        <TimelineList v-if="stepItems.length > 0" :items="stepItems" />
        <text v-else class="ad__empty">还没有流转记录</text>
      </BizCard>

      <SectionHeader title="附件" />
      <BizCard class="ad__panel">
        <template v-if="form.attachments.length > 0">
          <FileChip
            v-for="a in form.attachments"
            :key="a.id"
            :name="a.name"
            :meta="attachSize(a.size)"
            @tap="() => openAttach(a.path)"
          />
        </template>
        <text v-else class="ad__empty">没有附件</text>
      </BizCard>

      <template v-for="block in linesBlocks" :key="block.k">
        <SectionHeader :title="`${block.n}（${block.rows.length} 行）`" />
        <BizCard class="ad__panel">
          <view class="ad__lines-head">
            <text v-for="c in block.cols" :key="c.t" class="ad__lines-name">{{ c.n === "" ? c.t : c.n }}</text>
          </view>
          <view v-for="(row, i) in block.rows" :key="i" class="ad__line">
            <view v-for="c in block.cols" :key="c.t" class="ad__line-cell">
              <template v-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_ATTACH">
                <view v-if="rowAttaches(row, c.t).length > 0" class="ad__line-attach">
                  <text
                    v-for="a in rowAttaches(row, c.t)"
                    :key="a.path"
                    class="ad__attach-link"
                    @click="openAttach(a.path)"
                  >{{ a.name }}</text>
                </view>
                <text v-else>—</text>
              </template>
              <text v-else>{{ linesCellText(row, c.t) }}</text>
            </view>
          </view>
        </BizCard>
      </template>

      <BizFab v-if="actions.length > 0" :main="fabMain" @act="runAction" />
    </template>

    <!-- 驳回：意见必填（web reject 前置预拦同句；驳回即终局） -->
    <OaSheet v-model:show="showReject" title="驳回审批">
      <text class="ad__sheet-hint">驳回后单据终局，发起人会收到通知。</text>
      <wd-textarea v-model="rejectComment" placeholder="驳回意见（必填）" :maxlength="500" />
      <template #footer>
        <BizButton variant="plain" block class="ad__sheet-btn" @click="showReject = false">取消</BizButton>
        <BizButton variant="danger" block class="ad__sheet-btn" :loading="rejecting" @click="doReject">
          确认驳回
        </BizButton>
      </template>
    </OaSheet>

    <!-- 撤销：原因可空至多 50 字（仅发起人视角可达；APR-1041 已审后撤销由后端拦） -->
    <OaSheet v-model:show="showUndo" title="撤销本单">
      <text class="ad__sheet-hint">撤销后单据终局，不可恢复。</text>
      <wd-input v-model="undoReason" placeholder="撤销原因（可空，至多 50 字）" :maxlength="50" />
      <template #footer>
        <BizButton variant="plain" block class="ad__sheet-btn" @click="showUndo = false">取消</BizButton>
        <BizButton variant="danger" block class="ad__sheet-btn" :loading="undoing" @click="doUndo">
          确认撤销
        </BizButton>
      </template>
    </OaSheet>

    <!-- 通过/催办：确认即调（web 同意无意见直调、催办行钮直调同形态） -->
    <OaDialog
      v-model:show="showConfirm"
      :title="confirmTitle"
      :content="confirmContent"
      confirm-text="确认"
      :loading="confirming"
      @confirm="doConfirm"
    />
  </view>
</template>

<style scoped>
.ad {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  /* 底部留白兜底右下角 FAB（settle-detail 同款口径） */
  padding-bottom: calc(180rpx + env(safe-area-inset-bottom));
}

.ad__loading {
  margin-top: 20vh;
}

.ad__hero-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16rpx;
}

.ad__title {
  font-size: 34rpx;
  font-weight: 600;
  color: var(--oa-color-on-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ad__hero-amount {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-top: 12rpx;
}

.ad__hero-amount :deep(.amount) {
  color: var(--oa-color-on-primary);
}

.ad__code {
  font-size: 22rpx;
  color: var(--oa-on-hero-faint);
}

.ad__sub {
  display: block;
  margin-top: 8rpx;
  font-size: 24rpx;
  color: var(--oa-on-hero-dim);
}

.ad__panel {
  display: flex;
  flex-direction: column;
}

.ad__empty {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.ad__lines-head {
  display: flex;
  gap: 16rpx;
  padding: 12rpx 0;
}

.ad__lines-name {
  flex: 1;
  font-size: 24rpx;
  font-weight: 600;
  color: var(--oa-color-text-secondary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ad__line {
  display: flex;
  gap: 16rpx;
  padding: 12rpx 0;
}

.ad__line + .ad__line {
  border-top: 2rpx solid var(--oa-color-line);
}

.ad__line-cell {
  flex: 1;
  min-width: 0;
  font-size: 24rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ad__line-attach {
  display: flex;
  flex-wrap: wrap;
  gap: 12rpx;
  white-space: normal;
}

.ad__attach-link {
  color: var(--oa-color-primary);
}

.ad__sheet-hint {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}

.ad__sheet-btn {
  flex: 1;
}
</style>
