<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from "vue";

import BizButton from "@/components/BizButton.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import type { Option } from "@/biz/options";
import { aggregateMissing, workReportMissing } from "@/biz/validators";
import { showFailure, showHint, submitWithToast } from "@/data/feedback";
import { previewFile } from "@/data/files";
import {
  WORK_REPORT_ATTACH_MAX,
  fetchReportCandidates,
  fetchReportToday,
  pickReportImages,
  saveReportReceiverCfg,
  submitWorkReport,
  uploadOneReportImage,
  type ReceiverRef,
  type ReportToday,
  type WorkReportRow,
} from "@/data/report";

/** 工作汇报填报页 (V203, 仿企微) — 只能交当前开放周期 (端点不收日期, 服务端解析),
 *  已交 = 覆盖模式 (预填当期内容); 汇报对象记住配置, 空表单默认带出, 提交成功后静默回存。
 *  顶部状态行显示「窗口当前开着的那一篇 + 状态 + 截止时间」(服务端 windowState/dueDateText 单源;
 *  顺延时仍显示被顺延的那一篇与它的截止日)。附件 app 端只收拍照/相册图片 (无通用文件选择, 文档附件走 web —— data 层划界注释)。 */

const ready = shallowRef(false);
const loadError = shallowRef("");
const saving = shallowRef(false);
const uploading = shallowRef(false);

const ctx = shallowRef<ReportToday | null>(null);
const today = shallowRef("");
const plan = shallowRef("");
const others = shallowRef("");
const attaches = ref<{ name: string; size: number; type: string; path: string }[]>([]);
/* OaPicker checkbox 出参 string | string[]（radio/checkbox 同容器），归一成 id 列表再消费 */
const receiverIds = ref<string | string[]>([]);
const receiverIdList = computed<string[]>(() => {
  const raw = receiverIds.value;
  return (Array.isArray(raw) ? raw : [raw]).filter((x) => x !== "");
});
const candidates = shallowRef<ReceiverRef[]>([]);

const receiverOptions = computed<Option[]>(() => candidates.value.map((c) => ({ label: c.name, value: c.id })));
const receiverNames = computed(() =>
  receiverIdList.value.map((id) => candidates.value.find((c) => c.id === id)?.name ?? id),
);
const submitted = computed(() => ctx.value?.submitted ?? false);
const receiverCfgStale = computed(() => ctx.value?.receiverCfgStale === true);
const submitText = computed(() => (submitted.value ? "覆盖提交" : "提交"));
/** 状态行 (V287 日报结算口径): 窗口当前开着的那一篇 + 状态 + 截止时间, 服务端单源 */
const windowStateText = computed(() => ctx.value?.windowState || "工作汇报");
const dueText = computed(() => {
  const c = ctx.value;
  if (c == null) return "—";
  return c.windowState === "非应交日" ? "今天不需要提交" : `当篇 ${c.dueDateText}`;
});
const deadlineLine = computed(() => {
  const c = ctx.value;
  if (c == null || c.deadlineText === "" || c.windowState === "非应交日") return "";
  return `${c.windowState} · 截至 ${c.deadlineText}`;
});

/** 已交 = 预填当期内容 (覆盖模式); 空表单 = 预填记住的默认汇报对象 */
function prefill(data: ReportToday): void {
  ctx.value = data;
  const row: WorkReportRow | null = data.row;
  if (row != null) {
    today.value = row.today;
    plan.value = row.plan;
    others.value = row.others;
    attaches.value = row.attachments.map((a) => ({ ...a }));
    receiverIds.value = row.receivers.map((r) => r.id);
  } else if (receiverIds.value.length === 0) {
    // 失效默认不吃: 按候选名单滤 (服务端已剔除失效项, 双保险)
    const valid = new Set(candidates.value.map((c) => c.id));
    receiverIds.value = data.receiverCfg.map((r) => r.id).filter((id) => valid.has(id));
  }
}

onMounted(async () => {
  try {
    const [data, cands] = await Promise.all([fetchReportToday(), fetchReportCandidates()]);
    candidates.value = cands;
    prefill(data);
    ready.value = true;
  } catch (e) {
    loadError.value = e instanceof Error && e.message !== "" ? e.message : "加载失败";
    ready.value = true;
  }
});

function addAttaches(): void {
  void (async () => {
    if (uploading.value || attaches.value.length >= WORK_REPORT_ATTACH_MAX) return;
    try {
      const paths = await pickReportImages();
      const room = WORK_REPORT_ATTACH_MAX - attaches.value.length;
      uploading.value = true;
      for (const p of paths.slice(0, Math.max(room, 0))) {
        try {
          const meta = await uploadOneReportImage(p);
          attaches.value = [...attaches.value, { name: meta.name, size: meta.size, type: meta.type, path: meta.path }];
        } catch (e) {
          showFailure(e, "上传失败");
        }
      }
    } catch {
      // 用户取消选择不提示
    } finally {
      uploading.value = false;
    }
  })();
}

function removeAttach(path: string): void {
  attaches.value = attaches.value.filter((a) => a.path !== path);
}

async function submit(): Promise<void> {
  const missing = aggregateMissing(workReportMissing({ today: today.value, receiverCount: receiverIdList.value.length }));
  if (missing !== "") {
    showHint(missing);
    return;
  }
  try {
    saving.value = true;
    await submitWithToast(submitted.value ? "工作汇报已更新" : "工作汇报已提交", () =>
      submitWorkReport({
        today: today.value,
        plan: plan.value,
        others: others.value,
        attachments: attaches.value.map((a) => ({ ...a })),
        receiverIds: receiverIdList.value,
      }),
    );
    // 配置记忆是便利性写入：失败静默，不打断主回执
    void saveReportReceiverCfg(receiverIdList.value).catch(() => {});
    setTimeout(() => uni.navigateBack(), 400);
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}
</script>

<template>
  <view class="wr">
    <template v-if="ready">
      <view v-if="loadError !== ''" class="wr__err">
        <text class="wr__err-text">{{ loadError }}</text>
      </view>
      <template v-else>
        <view class="wr__ctx">
          <text class="wr__ctx-label">{{ windowStateText }}</text>
          <text class="wr__ctx-range">{{ dueText }}</text>
          <view v-if="deadlineLine !== ''" class="wr__ctx-chip"><text class="wr__ctx-chip-text">{{ deadlineLine }}</text></view>
        </view>

        <SectionHeader title="今日工作" />
        <view class="wr__panel">
          <wd-textarea v-model="today" placeholder="今天做了什么（必填）" :maxlength="2000" />
        </view>

        <SectionHeader title="明日计划" />
        <view class="wr__panel">
          <wd-textarea v-model="plan" placeholder="明天打算做什么（选填）" :maxlength="2000" />
        </view>

        <SectionHeader title="其他事项" />
        <view class="wr__panel">
          <wd-textarea v-model="others" placeholder="需要协调 / 求助的事项（选填）" :maxlength="2000" />
        </view>

        <SectionHeader title="附件" />
        <view class="wr__panel wr__attach">
          <view v-for="a in attaches" :key="a.path" class="wr__file">
            <text class="wr__file-name">{{ a.name }}</text>
            <text class="wr__file-pv" @click="previewFile(a.path)">预览</text>
            <text class="wr__file-x" @click="removeAttach(a.path)">移除</text>
          </view>
          <BizButton
            variant="plain"
            size="small"
            :disabled="uploading || attaches.length >= WORK_REPORT_ATTACH_MAX"
            @click="addAttaches"
          >
            {{ uploading ? "上传中…" : (attaches.length >= WORK_REPORT_ATTACH_MAX ? "附件已满" : "拍照 / 相册添加") }}
          </BizButton>
        </view>

        <SectionHeader title="汇报给" />
        <view class="wr__panel">
          <view v-if="receiverCfgStale" class="wr__stale">
            <text class="wr__stale-text">默认汇报对象已失效并已移除，请重新选择</text>
          </view>
          <OaPicker
            v-model="receiverIds"
            type="checkbox"
            label="汇报对象"
            required
            placeholder="选同事（可多选，提交后记住名单）"
            :columns="receiverOptions"
          />
          <view v-if="receiverNames.length > 0" class="wr__picked">
            <text class="wr__picked-text">已选：{{ receiverNames.join("、") }}</text>
          </view>
        </view>

        <view class="wr__bottom">
          <BizButton block class="wr__bottom-btn" :loading="saving" @click="submit">
            {{ submitText }}
          </BizButton>
        </view>
        <view class="wr__pad" />
      </template>
    </template>
  </view>
</template>

<style scoped>
.wr {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 200rpx;
}

.wr__err {
  padding: 48rpx 24rpx;
  text-align: center;
}

.wr__err-text {
  font-size: 26rpx;
  color: var(--oa-color-text-secondary);
}

.wr__ctx {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12rpx;
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  padding: 20rpx 24rpx;
  margin-bottom: 8rpx;
}

.wr__ctx-label {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.wr__ctx-range {
  font-size: 26rpx;
  font-weight: 600;
  color: var(--oa-color-text);
}

.wr__ctx-chip {
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-success);
  padding: 4rpx 16rpx;
}

.wr__ctx-chip-text {
  font-size: 22rpx;
  color: var(--oa-color-success);
}

.wr__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  padding: 8rpx 24rpx 24rpx;
}

.wr__attach {
  display: flex;
  flex-direction: column;
  gap: 12rpx;
  align-items: flex-start;
}

.wr__file {
  display: flex;
  align-items: center;
  gap: 16rpx;
  width: 100%;
}

.wr__file-name {
  flex: 1;
  min-width: 0;
  font-size: 25rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.wr__file-pv {
  font-size: 24rpx;
  color: var(--oa-color-primary);
}

.wr__file-x {
  font-size: 24rpx;
  color: var(--oa-color-danger);
}

.wr__picked {
  padding-top: 8rpx;
}

.wr__stale {
  border-radius: var(--oa-radius-pill);
  background-color: var(--oa-tint-danger);
  padding: 8rpx 16rpx;
  margin-bottom: 12rpx;
}

.wr__stale-text {
  font-size: 24rpx;
  color: var(--oa-color-danger-deep);
}

.wr__picked-text {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.wr__bottom {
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

.wr__bottom-btn {
  flex: 1;
}

.wr__pad {
  height: 200rpx;
}
</style>
