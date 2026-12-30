<script setup lang="ts">
import { computed, ref, shallowRef } from "vue";
import { onLoad } from "@dcloudio/uni-app";

import BizButton from "@/components/BizButton.vue";
import OaDialog from "@/components/OaDialog.vue";
import OaPicker from "@/components/OaPicker.vue";
import SectionHeader from "@/components/SectionHeader.vue";
import { dateText, parseDateText } from "@/biz/format";
import type { Option } from "@/biz/options";
import { comboKey, comboLabel, comboSplit, dailyComboPool, type PricingLine } from "@/biz/pricing";
import { aggregateMissing, dailyItemsIssue, dailyMissing } from "@/biz/validators";
import { showHint, submitWithToast } from "@/data/feedback";
import { useProjectStore, type DailyEntry } from "@/data/projects";
import { useSessionStore } from "@/data/session";

const store = useProjectStore();
const session = useSessionStore();

const id = shallowRef("");
const ready = shallowRef(false);
const saving = shallowRef(false);
/** 进入时已有日报的那一天（空 = 新填，无可删）；删除认它，不认日期选择器后来改的值。 */
const loadedDate = shallowRef("");
const showDel = shallowRef(false);
const deleting = shallowRef(false);

const dailyDateTs = shallowRef(Date.now());
const dailyQuality = shallowRef("");
const dailyRemark = shallowRef("");
/* 明细行/投产人力走深 ref：行内 v-model 直写属性，浅容器感知不到会让「选了不显示」（2026-10-28 真机 bug）。
 * 行 = 计价组合（type|unit|stage 内部键，2026-10-29 三键升级）+ 数量：先从项目计价配置里选组合，
 * 选完数量框才解禁。 */
const dailyItems = ref<{ combo: string; qty: string }[]>([{ combo: "", qty: "" }]);
const dailyHeads = ref<Record<string, string>>({});
const maxTodayTs = computed(() => {
  const d = new Date();
  d.setHours(23, 59, 59, 999);
  return d.getTime();
});
/** 组合池 = 当前项目客户侧计价行三键去重；空池 = 项目没配计价（选项空 + 保存点名）。 */
const comboPool = shallowRef<{ type: string; unit: string; stage: string }[]>([]);

/** 该行的选项 = 池子减其他行已选（防重复行）；预填旧行的池外值追加提示项保证回显，保存会被逐行点名拦。 */
function comboOptionsFor(index: number): Option[] {
  const usedElsewhere = new Set(
    dailyItems.value.filter((it, i) => i !== index && it.combo !== "").map((it) => it.combo),
  );
  const rest = comboPool.value
    .filter((c) => !usedElsewhere.has(comboKey(c)))
    .map((c) => ({ label: comboLabel(c), value: comboKey(c) }));
  const cur = dailyItems.value[index]?.combo ?? "";
  if (cur !== "" && !rest.some((o) => o.value === cur)) {
    rest.unshift({ label: `${comboLabel(comboSplit(cur))}（不在项目计价里）`, value: cur });
  }
  return rest;
}

const canDaily = computed(() => session.hasPoint("project.daily"));

/** 带日期进入（项目详情日报卡入口）= 查看/重填当日：当日已有数据就预填，保存仍走覆盖。 */
function prefillDaily(entry: DailyEntry, heads: Record<string, string>): void {
  dailyQuality.value = entry.quality === "" ? "" : String(entry.quality);
  dailyRemark.value = entry.remark ?? "";
  if (entry.items.length > 0) {
    dailyItems.value = entry.items.map((i) => ({
      combo: comboKey({ type: i.type, unit: i.unit, stage: i.stage ?? "" }),
      qty: String(i.qty),
    }));
  }
  for (const [stage, n] of Object.entries(entry.heads ?? {})) {
    if (stage in heads) heads[stage] = String(n);
  }
}

onLoad(async (query) => {
  id.value = typeof query?.id === "string" ? query.id : "";
  const presetDate = typeof query?.date === "string" ? query.date : "";
  try {
    const proj = await store.fetchOne(id.value);
    const heads: Record<string, string> = {};
    for (const stage of proj.stages) heads[stage] = "";
    comboPool.value = dailyComboPool((proj.pricing ?? []) as PricingLine[]);
    if (presetDate !== "") {
      const ts = parseDateText(presetDate);
      if (ts != null) dailyDateTs.value = ts;
      const entry = proj.daily.find((d) => d.date === presetDate);
      if (entry != null) {
        prefillDaily(entry, heads);
        loadedDate.value = presetDate;
      }
    }
    dailyHeads.value = heads;
  } catch {
    showHint("项目不存在或不在你的可见范围");
    setTimeout(() => uni.navigateBack(), 600);
    return;
  }
  ready.value = true;
});

function addDailyItem(): void {
  dailyItems.value = [...dailyItems.value, { combo: "", qty: "" }];
}

function removeDailyItem(index: number): void {
  dailyItems.value = dailyItems.value.filter((_, i) => i !== index);
}

function dailyMissingCheck(): string {
  return (
    dailyItemsIssue(dailyItems.value) ||
    aggregateMissing(
      dailyMissing({
        date: dateText(dailyDateTs.value),
        quality: dailyQuality.value,
        items: dailyItems.value.map((i) => ({ ...comboSplit(i.combo), qty: i.qty })),
        allowedCombos: comboPool.value,
      }),
    )
  );
}

async function saveDaily(): Promise<void> {
  const missing = dailyMissingCheck();
  if (missing !== "") {
    showHint(missing);
    return;
  }
  try {
    saving.value = true;
    const heads: Record<string, number> = {};
    for (const [stage, v] of Object.entries(dailyHeads.value)) {
      const n = Number(v);
      if (v !== "" && Number.isFinite(n) && n > 0) heads[stage] = n;
    }
    await submitWithToast("已保存日报", () =>
      store.addDaily(id.value, {
        date: dateText(dailyDateTs.value),
        quality: dailyQuality.value.trim() === "" ? "" : Number(dailyQuality.value),
        remark: dailyRemark.value,
        items: dailyItems.value.map((i) => ({ ...comboSplit(i.combo), qty: Number(i.qty) || 0 })),
        heads,
      }),
    );
    uni.navigateBack();
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    saving.value = false;
  }
}

/** 删除本日日报（后端按天物理删 + 留痕）；成功回上一页，与保存同路。 */
async function doDelete(): Promise<void> {
  try {
    deleting.value = true;
    await submitWithToast("已删除日报", () => store.delDaily(id.value, [loadedDate.value]));
    showDel.value = false;
    uni.navigateBack();
  } catch {
    // 失败原因已由写反馈出口提示
  } finally {
    deleting.value = false;
  }
}
</script>

<template>
  <view class="df">
    <template v-if="ready">
      <SectionHeader title="当日汇总" />
      <view class="df__panel">
        <wd-datetime-picker
          v-model="dailyDateTs"
          type="date"
          label="日期"
          required
          :max-date="maxTodayTs"
          title="选择日期"
        />
        <wd-input v-model="dailyQuality" type="digit" label="合格率%" placeholder="选填，0-100" />
        <wd-textarea v-model="dailyRemark" label="备注" placeholder="日报备注（选填）" :maxlength="300" />
      </view>

      <SectionHeader title="产量明细" />
      <view v-for="(item, i) in dailyItems" :key="i" class="df__panel df__line">
        <view class="df__line-head">
          <text class="df__line-title">第 {{ i + 1 }} 行</text>
          <BizButton
            v-if="dailyItems.length > 1"
            variant="danger-plain"
            size="small"
            @click="removeDailyItem(i)"
          >
            删行
          </BizButton>
        </view>
        <OaPicker
          v-model="item.combo"
          label="计价组合"
          required
          placeholder="从项目计价配置里选"
          :columns="comboOptionsFor(i)"
        />
        <wd-input
          v-model="item.qty"
          type="digit"
          label="数量"
          required
          :placeholder="item.combo === '' ? '先选计价组合' : '0'"
          :disabled="item.combo === ''"
        />
      </view>
      <BizButton variant="plain" size="small" class="df__add" @click="addDailyItem">加一行明细</BizButton>

      <template v-if="Object.keys(dailyHeads).length > 0">
        <SectionHeader title="投产人力" />
        <view class="df__panel">
          <wd-input
            v-for="stage in Object.keys(dailyHeads)"
            :key="stage"
            v-model="dailyHeads[stage]"
            type="number"
            :label="stage"
            placeholder="人数"
          />
        </view>
      </template>

      <view v-if="canDaily" class="df__bottom">
        <BizButton
          v-if="loadedDate !== ''"
          variant="danger-plain"
          block
          class="df__bottom-btn"
          @click="showDel = true"
        >
          删除本日
        </BizButton>
        <BizButton block class="df__bottom-btn" :loading="saving" @click="saveDaily">保存日报</BizButton>
      </view>
      <view v-else class="df__ro">
        <text class="df__ro-text">没有「项目日报」权限，当前为只读</text>
      </view>

      <OaDialog
        v-model:show="showDel"
        title="删除日报"
        :content="`将删除 ${loadedDate} 的日报，删除后不可恢复。`"
        confirm-text="确认删除"
        danger
        :loading="deleting"
        @confirm="doDelete"
      />
    </template>
  </view>
</template>

<style scoped>
.df {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
  padding: var(--oa-space-page);
  padding-bottom: 200rpx;
}

.df__panel {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-color-surface);
  box-shadow: var(--oa-shadow-card);
  padding: 8rpx 28rpx;
}

.df__line {
  margin-bottom: 20rpx;
}

.df__line-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 20rpx 0 4rpx;
}

.df__line-title {
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.df__add {
  align-self: flex-start;
  margin-top: 4rpx;
}

.df__bottom {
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

.df__bottom-btn {
  flex: 1;
}

.df__ro {
  padding: 24rpx 0;
  text-align: center;
}

.df__ro-text {
  font-size: 24rpx;
  color: var(--oa-color-text-disabled);
}
</style>
