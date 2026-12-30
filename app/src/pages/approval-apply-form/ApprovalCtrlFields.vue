<script setup lang="ts">
import { computed, reactive, ref, shallowRef, watch } from "vue";

import BizButton from "@/components/BizButton.vue";
import OaPicker from "@/components/OaPicker.vue";
import type { Option } from "@/biz/options";
import { dateText, parseDateText } from "@/biz/format";
import {
  ATTACH_MAX,
  CUSTOM_CONTROL_AMOUNT,
  CUSTOM_CONTROL_ATTACH,
  CUSTOM_CONTROL_DATE,
  CUSTOM_CONTROL_DICT_PICK,
  CUSTOM_CONTROL_LEAVE_TYPE,
  CUSTOM_CONTROL_LINES,
  CUSTOM_CONTROL_NOTE,
  CUSTOM_CONTROL_NUMBER,
  CUSTOM_CONTROL_PROJECT,
  CUSTOM_CONTROL_CO_ACCOUNT,
  CUSTOM_CONTROL_TEXT,
  CUSTOM_CONTROL_TEXTAREA,
  LEAVE_TYPE_FALLBACKS,
  attachRoomPicks,
  attachSize,
  ctrlInstanceName,
  ctrlLinesSum,
  ctrlTypeOf,
  ctrlTypeId,
  ctrlValueMax,
  entityValueJson,
  parseEntityValue,
  parseLinesRows,
  toApprovalAttach,
  type ApprovalAttachFile,
  type ApprovalCtrlChild,
  type ApprovalCtrlMeta,
} from "@/biz/approval";
import { showFailure, showHint } from "@/data/feedback";
import { useDictStore } from "@/data/dict";
import { pickApprovalImages } from "@/data/approval";
import { previewFile, uploadApprovalFile } from "@/data/files";

/**
 * 发起表单·自定义型动态控件区（页面私有件，镜像 web ApprovalCustomCtrlFields +
 * ApprovalLinesField 的 app 形态）：按启用清单渲染值控件（单行/多行/数字/日期/假期类型/
 * 字典单选/项目/公司账户/明细容器），说明文字出灰底块；金额走整单金额栏、附件走整单
 * 附件区（父级渲染），本件不重复出。值经 change 回写父级 ctrlValues 单源。
 * member/dept 无选项源照 web 走文本输入；project/coAccount 候选由父级传入（窄端点）。
 */
const props = defineProps<{
  controls: string[];
  meta: Record<string, ApprovalCtrlMeta>;
  values: Record<string, string>;
  projectOptions: Option[];
  coAccountOptions: Option[];
}>();
const emit = defineEmits<{ change: [key: string, value: string] }>();

const dict = useDictStore();

/** 日期选择边界（与 project-form 同档） */
const minTs = new Date(2020, 0, 1).getTime();
const maxTs = new Date(2035, 0, 1).getTime();

/** 值控件行（启用清单滤金额/说明/附件后按序；同型多实例各出一行，选项预挂模板零内联派生） */
const rows = computed(() =>
  props.controls
    .filter(
      (k) =>
        ctrlTypeId(k) !== CUSTOM_CONTROL_AMOUNT &&
        ctrlTypeId(k) !== CUSTOM_CONTROL_NOTE &&
        ctrlTypeId(k) !== CUSTOM_CONTROL_ATTACH,
    )
    .map((key) => {
      const m = props.meta[key];
      const type = ctrlTypeOf(key);
      const required = m?.required ?? false;
      const hint = m?.hint ?? "";
      const opts =
        type === CUSTOM_CONTROL_LEAVE_TYPE
          ? [
              ...(required ? [] : [{ label: hint || "请选择假期类型", value: "" }]),
              ...LEAVE_TYPE_FALLBACKS.map((t) => ({ label: t.label, value: String(t.code) })),
            ]
          : type === CUSTOM_CONTROL_DICT_PICK
            ? [
                ...(required ? [] : [{ label: hint || "请选择", value: "" }]),
                ...dict.labels(m?.dictType ?? "").map((v) => ({ label: v, value: v })),
              ]
            : type === CUSTOM_CONTROL_PROJECT
              ? props.projectOptions
              : type === CUSTOM_CONTROL_CO_ACCOUNT
                ? props.coAccountOptions
                : [];
      return {
        key,
        type,
        name: m?.name || ctrlInstanceName(key),
        required,
        hint,
        max: ctrlValueMax(key),
        opts,
        // 业务实体控件回显：值 = JSON {id,name}，选中态取 id
        picked:
          type === CUSTOM_CONTROL_PROJECT || type === CUSTOM_CONTROL_CO_ACCOUNT
            ? (parseEntityValue(props.values[key] ?? "")?.id ?? "")
            : "",
        children: m?.children ?? [],
      };
    }),
);

/** 日期控件的时间戳桥接（wd-datetime-picker 吃 ts；值单源仍是父级 ctrlValues 的 yyyy-MM-dd） */
const dateTs = reactive<Record<string, number>>({});

function dateOf(key: string): number {
  if (dateTs[key] == null) dateTs[key] = parseDateText(props.values[key] ?? "") ?? Date.now();
  return dateTs[key];
}

function onDate(key: string, ts: number | string): void {
  const n = typeof ts === "number" ? ts : Number(ts);
  if (!Number.isFinite(n)) return;
  dateTs[key] = n;
  emit("change", key, dateText(n));
}

/** 下拉控件（假期类型/字典单选）：值直传。业务实体选中拼 JSON {id,name} 快照随单 */
function onSelect(key: string, type: string, v: string | string[]): void {
  const one = Array.isArray(v) ? v[0] ?? "" : v;
  if (type === CUSTOM_CONTROL_PROJECT || type === CUSTOM_CONTROL_CO_ACCOUNT) {
    const label = rows.value.find((r) => r.key === key)?.opts.find((o) => o.value === one)?.label ?? "";
    emit("change", key, one !== "" ? entityValueJson(one, label) : "");
    return;
  }
  emit("change", key, one);
}

// ──── lines 明细容器（行式录入，值 = rows JSON 串进 ctrlValues） ────

interface LinesState {
  key: string;
  name: string;
  children: ApprovalCtrlChild[];
  rows: Record<string, unknown>[];
  sum: string;
}

const linesStates = ref<LinesState[]>([]);
const uploading = shallowRef(false);

function rebuildLines(): void {
  linesStates.value = props.controls
    .filter((k) => ctrlTypeId(k) === CUSTOM_CONTROL_LINES)
    .map((key) => {
      // 切型后 values 已清（parsed = null）→ 复位一行空行（照 web watch 回灌同式，旧型行不残留）
      const parsed = parseLinesRows(props.values[key]);
      const rows = parsed && parsed.length > 0 ? parsed.map((r) => ({ ...r })) : [{}];
      return {
        key,
        name: props.meta[key]?.name || ctrlInstanceName(key),
        children: props.meta[key]?.children ?? [],
        rows,
        sum: ctrlLinesSum(JSON.stringify(rows)),
      };
    });
}

/**
 * 单序渲染项（镜像 web ApprovalCustomCtrlFields 单序列表）：说明文字 / 值控件 / 明细块按
 * controls 序混排，消除「说明文字恒最后」。明细项引用 linesStates 原元素（保编辑态同一引用），
 * 不在这里重建行数据。
 */
type CtrlItem =
  | { kind: "note"; key: string; text: string }
  | { kind: "lines"; key: string; state: LinesState }
  | {
      kind: "input";
      key: string;
      type: string;
      name: string;
      required: boolean;
      hint: string;
      max: number;
      opts: Option[];
      picked: string;
      children: ApprovalCtrlChild[];
    };

const items = computed<CtrlItem[]>(() => {
  const inputByKey = new Map(rows.value.map((r) => [r.key, r]));
  const linesByKey = new Map(linesStates.value.map((s) => [s.key, s]));
  const out: CtrlItem[] = [];
  for (const key of props.controls) {
    const t = ctrlTypeId(key);
    if (t === CUSTOM_CONTROL_NOTE) {
      const text = props.meta[key]?.content ?? "";
      if (text !== "") out.push({ kind: "note", key, text });
    } else if (t === CUSTOM_CONTROL_LINES) {
      const state = linesByKey.get(key);
      if (state) out.push({ kind: "lines", key, state });
    } else if (t !== CUSTOM_CONTROL_AMOUNT && t !== CUSTOM_CONTROL_ATTACH) {
      const input = inputByKey.get(key);
      if (input) out.push({ kind: "input", ...input });
    }
  }
  return out;
});

// 外部值回灌（切型清空）；自身 emit 的回写值与本地一致时跳过，防重建丢焦点
watch(
  () => props.controls,
  () => {
    Object.keys(dateTs).forEach((k) => delete dateTs[k]); // 旧型日期 ts 残留不带入新清单
    rebuildLines();
  },
  { immediate: true },
);

function syncLine(state: LinesState): void {
  state.sum = ctrlLinesSum(JSON.stringify(state.rows));
  emit("change", state.key, JSON.stringify(state.rows));
}

function setCell(state: LinesState, row: Record<string, unknown>, t: string, v: unknown): void {
  row[t] = v;
  syncLine(state);
}

function addRow(state: LinesState): void {
  state.rows.push({});
  syncLine(state);
}

function removeRow(state: LinesState, index: number): void {
  if (state.rows.length <= 1) return;
  state.rows.splice(index, 1);
  syncLine(state);
}

/** 行内附件（attach 子键数组自持，七键与整单附件同构；上限按子控件 maxFiles 配置） */
function pickLineAttach(state: LinesState, row: Record<string, unknown>, child: ApprovalCtrlChild): void {
  if (uploading.value) return;
  const max = child.maxFiles ?? ATTACH_MAX;
  void (async () => {
    try {
      const paths = await pickApprovalImages(max);
      const cur = Array.isArray(row[child.t]) ? (row[child.t] as ApprovalAttachFile[]) : [];
      const picked = attachRoomPicks(cur.length, paths, max);
      if (picked.length < paths.length) showHint(`该格至多 ${max} 个附件，已按剩余额度截断`);
      uploading.value = true;
      for (const p of picked) {
        try {
          const meta = await uploadApprovalFile(p);
          const next = [...(Array.isArray(row[child.t]) ? (row[child.t] as ApprovalAttachFile[]) : []), toApprovalAttach(meta)];
          setCell(state, row, child.t, next);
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

function removeLineAttach(state: LinesState, row: Record<string, unknown>, child: ApprovalCtrlChild, id: string): void {
  const cur = Array.isArray(row[child.t]) ? (row[child.t] as ApprovalAttachFile[]) : [];
  setCell(state, row, child.t, cur.filter((a) => a.id !== id));
}

function lineAttachOf(row: Record<string, unknown>, t: string): ApprovalAttachFile[] {
  return Array.isArray(row[t]) ? (row[t] as ApprovalAttachFile[]) : [];
}

/** 行内 dictPick 选项（绑定字典类型启用项；必填 = 无空槽） */
function lineDictOpts(child: ApprovalCtrlChild): Option[] {
  return [
    ...(child.required ? [] : [{ label: "请选择", value: "" }]),
    ...dict.labels(child.dictType ?? "").map((v) => ({ label: v, value: v })),
  ];
}

function cellOf(row: Record<string, unknown>, t: string): string {
  return typeof row[t] === "string" ? (row[t] as string) : "";
}
</script>

<template>
  <view class="acf">
    <template v-for="it in items" :key="it.key">
      <view v-if="it.kind === 'note'" class="acf__note">
        <text class="acf__note-text">{{ it.text }}</text>
      </view>

      <!-- lines 明细容器：行卡竖排（窄屏形态），行操作与合计收在卡头卡尾 -->
      <view v-else-if="it.kind === 'lines'" class="acf__lines">
        <view v-for="(lineRow, i) in it.state.rows" :key="i" class="acf__lrow">
          <view class="acf__lhead">
            <text class="acf__lname">{{ it.state.name }} · 第 {{ i + 1 }} 行</text>
            <BizButton
              v-if="it.state.rows.length > 1"
              variant="danger-plain"
              size="small"
              @click="removeRow(it.state, i)"
            >
              删行
            </BizButton>
          </view>
          <view v-for="child in it.state.children" :key="child.t" class="acf__lcell">
            <OaPicker
              v-if="child.t === CUSTOM_CONTROL_DICT_PICK"
              :model-value="cellOf(lineRow, child.t)"
              :label="child.name || child.t"
              :required="child.required"
              :columns="lineDictOpts(child)"
              @update:model-value="(v: string | string[]) => setCell(it.state, lineRow, child.t, Array.isArray(v) ? v[0] ?? '' : v)"
            />
            <wd-datetime-picker
              v-else-if="child.t === CUSTOM_CONTROL_DATE"
              :model-value="parseDateText(cellOf(lineRow, child.t)) ?? Date.now()"
              type="date"
              :label="child.name || child.t"
              :required="child.required"
              :min-date="minTs"
              :max-date="maxTs"
              @update:model-value="(v: number | string) => setCell(it.state, lineRow, child.t, dateText(typeof v === 'number' ? v : Number(v)))"
            />
            <view v-else-if="child.t === CUSTOM_CONTROL_ATTACH" class="acf__lattach">
              <text class="acf__lattach-label">{{ child.name || "附件" }}<text v-if="child.required" class="acf__star">*</text></text>
              <view v-for="a in lineAttachOf(lineRow, child.t)" :key="a.id" class="acf__lfile">
                <text class="acf__lfile-name">{{ a.name }}</text>
                <text class="acf__lfile-size">{{ attachSize(a.size) }}</text>
                <text class="acf__lfile-pv" @click="previewFile(a.path)">预览</text>
                <text class="acf__lfile-x" @click="removeLineAttach(it.state, lineRow, child, a.id)">移除</text>
              </view>
              <BizButton
                v-if="lineAttachOf(lineRow, child.t).length < (child.maxFiles ?? ATTACH_MAX)"
                variant="plain"
                size="small"
                :loading="uploading"
                @click="pickLineAttach(it.state, lineRow, child)"
              >
                添加图片
              </BizButton>
            </view>
            <wd-input
              v-else
              :model-value="cellOf(lineRow, child.t)"
              :type="child.t === CUSTOM_CONTROL_NUMBER || child.t === CUSTOM_CONTROL_AMOUNT ? 'digit' : 'text'"
              :label="child.name || child.t"
              :required="child.required"
              :placeholder="child.required ? '必填' : '可留空'"
              @update:model-value="(v: string) => setCell(it.state, lineRow, child.t, v)"
            />
          </view>
        </view>
        <view class="acf__lfoot">
          <BizButton variant="plain" size="small" @click="addRow(it.state)">加一行</BizButton>
          <text v-if="it.state.sum !== ''" class="acf__lsum">合计：{{ it.state.sum }} 元</text>
        </view>
      </view>

      <view v-else>
        <view v-if="it.type === CUSTOM_CONTROL_TEXTAREA" class="acf__ta">
          <!-- 自绘 label 行: 红星与名字强制同行 (库 label 窄宽折行错位, 2026-12-07 用户反馈) -->
          <view class="acf__ta-label">
            <text v-if="it.required" class="acf__star acf__star--pre">*</text>
            <text class="acf__ta-name">{{ it.name }}</text>
          </view>
          <wd-textarea
            :model-value="values[it.key] ?? ''"
            :maxlength="it.max"
            :placeholder="it.hint || (it.required ? '必填' : '可留空')"
            @update:model-value="(v: string) => emit('change', it.key, v)"
          />
        </view>
        <OaPicker
          v-else-if="it.type === CUSTOM_CONTROL_LEAVE_TYPE || it.type === CUSTOM_CONTROL_DICT_PICK || it.type === CUSTOM_CONTROL_PROJECT || it.type === CUSTOM_CONTROL_CO_ACCOUNT"
          :model-value="it.picked !== '' ? it.picked : (values[it.key] ?? '')"
          :label="it.name"
          :required="it.required"
          :placeholder="it.hint || '请选择'"
          :columns="it.opts"
          @update:model-value="(v: string | string[]) => onSelect(it.key, it.type, v)"
        />
        <wd-datetime-picker
          v-else-if="it.type === CUSTOM_CONTROL_DATE"
          :model-value="dateOf(it.key)"
          type="date"
          :label="it.name"
          :required="it.required"
          :min-date="minTs"
          :max-date="maxTs"
          @update:model-value="(v: number | string) => onDate(it.key, v)"
        />
        <wd-input
          v-else
          :model-value="values[it.key] ?? ''"
          :label="it.name"
          :required="it.required"
          marker-side="before"
          :type="it.type === CUSTOM_CONTROL_NUMBER ? 'digit' : 'text'"
          :maxlength="it.type === CUSTOM_CONTROL_TEXT || it.type === CUSTOM_CONTROL_NUMBER ? it.max : undefined"
          :placeholder="it.hint || (it.required ? '必填' : '可留空')"
          @update:model-value="(v: string) => emit('change', it.key, v)"
        />
      </view>
    </template>
  </view>
</template>

<style scoped>
.acf {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.acf__star {
  color: var(--oa-color-danger);
}

.acf__star--pre {
  margin-right: 6rpx;
}

.acf__ta-label {
  display: flex;
  flex-direction: row;
  align-items: center;
  padding: 16rpx 0 8rpx;
}

.acf__ta-name {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.acf__note {
  border-radius: var(--oa-radius-card);
  background-color: var(--oa-tint-neutral);
  padding: 16rpx 24rpx;
}

.acf__note-text {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.acf__lines {
  display: flex;
  flex-direction: column;
  gap: 16rpx;
}

.acf__lrow {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  border-radius: var(--oa-radius-card);
  border: 2rpx solid var(--oa-color-line);
  padding: 8rpx 20rpx 16rpx;
}

.acf__lhead {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 12rpx;
}

.acf__lname {
  font-size: 26rpx;
  font-weight: 500;
  color: var(--oa-color-text-secondary);
}

.acf__lfoot {
  display: flex;
  align-items: center;
  gap: 20rpx;
}

.acf__lsum {
  font-size: 24rpx;
  color: var(--oa-color-text-secondary);
}

.acf__lattach {
  display: flex;
  flex-direction: column;
  gap: 8rpx;
  padding: 12rpx 0;
}

.acf__lattach-label {
  font-size: 26rpx;
  color: var(--oa-color-text);
}

.acf__lfile {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.acf__lfile-name {
  flex: 1;
  min-width: 0;
  font-size: 25rpx;
  color: var(--oa-color-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.acf__lfile-size {
  font-size: 22rpx;
  color: var(--oa-color-text-disabled);
}

.acf__lfile-pv {
  font-size: 24rpx;
  color: var(--oa-color-primary);
}

.acf__lfile-x {
  font-size: 24rpx;
  color: var(--oa-color-danger);
}
</style>
