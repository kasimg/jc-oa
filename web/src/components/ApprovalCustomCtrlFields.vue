<script setup lang="ts">
// 发起表单通用控件动态区 (工单 03 迁至 ADR 0025 预设 1: 彻底脱离凭证栅格，统一使用 OaFormField 上方标签):
// 一条循环按启用清单原序渲染 (单行/多行/数字/日期/假期类型/字典单选/项目/公司账户/
// 明细容器 + 说明文字灰底块), 说明文字不恒排尾部 —— 设计器怎么排发起页就怎么出。
import { computed, onMounted } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaNumberField from '@/components/OaNumberField.vue'
import OaChoiceField from '@/components/OaChoiceField.vue'
import ApprovalLinesField from '@/components/ApprovalLinesField.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { findDictRow, syncSystemFromApi } from '@/data/system'
import { projOptionText } from '@/biz/proj'
import {
  APPROVAL_BASE_CANDIDATES, APPROVAL_CO_ACCOUNT_CANDIDATES, APPROVAL_PROJECT_CANDIDATES,
} from '@/data/approval'
import {
  CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_NOTE, ctrlInstanceName, ctrlPlaceholder, ctrlTypeId, ctrlTypeOf, ctrlValueMax,
  entityValueJson, parseEntityValue, type ApprovalCtrlMeta,
} from '@/data/approval'
import { leaveTypeOptions, loadLeaveTypes } from '@/data/leave'

const props = defineProps<{
  /** 该型启用控件清单 (照设计器排序, 元素 = 控件实例 id) */
  controls: string[]
  /** 控件设置 (键 = 实例 id; 服务端归一形状, 缺键已折默认) */
  meta: Record<string, ApprovalCtrlMeta>
  /** 填写值 (键 = 实例 id; 父级 reactive 单源, 经 change 事件回写) */
  values: Record<string, string>
  /** @deprecated 保留向后兼容; ADR 0025 起统一使用 OaFormField 上方标签渲染 */
  voucher?: boolean
  /** 单元格校验报错映射 (键 = 控件实例 id) */
  errors?: Record<string, string>
}>()
const emit = defineEmits<{ change: [key: string, value: string] }>()

const rows = computed(() => props.controls
  .filter((k) => ctrlTypeId(k) !== CUSTOM_CONTROL_NOTE && ctrlTypeId(k) !== CUSTOM_CONTROL_ATTACH)
  .map((key) => {
    const m = props.meta[key]
    const type = ctrlTypeOf(key)
    const required = m?.required ?? false
    const hint = m?.hint ?? ''
    return {
      key,
      type,
      name: m?.name || ctrlInstanceName(key),
      required,
      hint,
      max: ctrlValueMax(key),
      opts: type === 'leaveType'
        ? [
            ...(required ? [] : [{ v: '', t: hint || '请选择假期类型' }]),
            ...leaveTypeOptions().map((t) => ({ v: String(t.code), t: t.label })),
          ]
        : type === 'dictPick'
          ? [
              ...(required ? [] : [{ v: '', t: hint || '请选择' }]),
              ...(findDictRow(m?.dictType ?? '')?.values ?? []).map((v) => ({ v, t: v })),
            ]
          : type === 'project'
            ? APPROVAL_PROJECT_CANDIDATES.map((p) => ({ v: p.id, t: projOptionText(p) }))
            : type === 'coAccount'
              ? APPROVAL_CO_ACCOUNT_CANDIDATES.map((a) => ({ v: a.id, t: a.name }))
              : type === 'base'
                ? APPROVAL_BASE_CANDIDATES.map((b) => ({ v: b.id, t: b.name }))
                : [],
      picked: type === 'project' || type === 'coAccount' || type === 'base'
        ? (parseEntityValue(props.values[key] ?? '')?.id ?? '')
        : '',
      children: m?.children ?? [],
    }
  }))

type CtrlItem =
  | { kind: 'input'; key: string; row: (typeof rows.value)[number] }
  | { kind: 'note'; key: string; text: string }

const items = computed<CtrlItem[]>(() => {
  const out: CtrlItem[] = []
  for (const key of props.controls) {
    const row = rows.value.find((r) => r.key === key)
    if (row) {
      out.push({ kind: 'input', key, row })
      continue
    }
    if (ctrlTypeId(key) !== CUSTOM_CONTROL_NOTE) continue
    const text = props.meta[key]?.content ?? ''
    if (text) out.push({ kind: 'note', key, text })
  }
  return out
})

onMounted(() => {
  void loadLeaveTypes().catch(() => {})
  void syncSystemFromApi().catch(() => {})
})

function onInput(key: string, e: Event): void {
  emit('change', key, (e.target as HTMLInputElement).value)
}

function onSelectChange(key: string, type: string, v: string): void {
  if (type === 'project' || type === 'coAccount' || type === 'base') {
    const label = rows.value.find((r) => r.key === key)?.opts.find((o) => o.v === v)?.t ?? ''
    emit('change', key, v ? entityValueJson(v, label) : '')
    return
  }
  emit('change', key, v)
}

function numModelOf(key: string): number | null {
  const raw = props.values[key] ?? ''
  if (raw === '') return null
  const n = Number(raw)
  return Number.isFinite(n) ? n : null
}
function onNumChange(key: string, v: number | null): void {
  emit('change', key, v === null ? '' : String(v))
}

function segOptsFor(opts: { v: string, t: string }[]): { v: string, t: string }[] {
  return opts.filter((o) => o.v !== '')
}
function useSegmented(type: string, opts: { v: string, t: string }[]): boolean {
  if (type !== 'dictPick') return false
  const n = segOptsFor(opts).length
  return n >= 2 && n <= 4
}
function selectIconFor(type: string): 'chevron' | 'search' {
  return (type === 'project' || type === 'coAccount' || type === 'base') ? 'search' : 'chevron'
}
</script>

<template>
  <template
    v-for="it in items"
    :key="it.key"
  >
    <div
      v-if="it.kind === 'note'"
      class="col-span-full rounded-[8px] border border-line bg-page/60 px-3 py-2 text-[12px] text-ink-2"
    >
      {{ it.text }}
    </div>
    <div
      v-else-if="it.row.type === 'lines'"
      class="col-span-full rounded-[8px] border border-line-2 bg-bg p-2.5"
    >
      <div class="mb-1.5 text-[12px] font-bold text-ink">
        {{ it.row.name }}
      </div>
      <ApprovalLinesField
        :name="it.row.name"
        :children="it.row.children"
        :value="values[it.row.key] ?? ''"
        @change="(v: string) => emit('change', it.row.key, v)"
      />
    </div>
    <OaFormField
      v-else-if="it.row.type === 'textarea'"
      :label="it.row.name"
      :required="it.row.required"
      span="full"
      :error="errors?.[it.row.key] ?? ''"
    >
      <OaTextarea
        :model-value="values[it.row.key] ?? ''"
        :maxlength="it.row.max"
        :placeholder="ctrlPlaceholder(it.row.hint, it.row.required)"
        @update:model-value="emit('change', it.row.key, $event)"
      />
    </OaFormField>
    <OaFormField
      v-else-if="it.row.type === 'amount'"
      :label="it.row.name"
      :required="it.row.required"
      :error="errors?.[it.row.key] ?? ''"
    >
      <OaNumberField
        :model-value="numModelOf(it.row.key)"
        prefix="¥"
        :min="0"
        :step="0.01"
        :placeholder="ctrlPlaceholder(it.row.hint, it.row.required)"
        @update:model-value="onNumChange(it.row.key, $event)"
      />
    </OaFormField>
    <OaFormField
      v-else-if="useSegmented(it.row.type, it.row.opts)"
      :label="it.row.name"
      :required="it.row.required"
      :error="errors?.[it.row.key] ?? ''"
    >
      <OaChoiceField
        :model-value="values[it.row.key] ?? ''"
        layout="segmented"
        :options="segOptsFor(it.row.opts)"
        @update:model-value="emit('change', it.row.key, String($event))"
      />
    </OaFormField>
    <OaFormField
      v-else-if="it.row.type === 'leaveType' || it.row.type === 'dictPick'
        || it.row.type === 'project' || it.row.type === 'coAccount' || it.row.type === 'base'"
      :label="it.row.name"
      :required="it.row.required"
      :error="errors?.[it.row.key] ?? ''"
    >
      <OaSelect
        :model-value="it.row.picked || (values[it.row.key] ?? '')"
        class="w-full"
        :icon="selectIconFor(it.row.type)"
        :options="it.row.opts"
        :placeholder="it.row.hint || '请选择'"
        @update:model-value="onSelectChange(it.row.key, it.row.type, $event)"
      />
    </OaFormField>
    <OaFormField
      v-else-if="it.row.type === 'date'"
      :label="it.row.name"
      :required="it.row.required"
      :error="errors?.[it.row.key] ?? ''"
    >
      <OaDateField
        :model-value="values[it.row.key] ?? ''"
        class="w-full"
        @update:model-value="emit('change', it.row.key, $event)"
      />
    </OaFormField>
    <OaFormField
      v-else
      :label="it.row.name"
      :required="it.row.required"
      :error="errors?.[it.row.key] ?? ''"
    >
      <input
        :value="values[it.row.key] ?? ''"
        class="inp w-full"
        :class="it.row.type === 'number' ? 'font-mono tabular-nums' : ''"
        :type="it.row.type === 'number' ? 'number' : 'text'"
        :step="it.row.type === 'number' ? 'any' : undefined"
        :maxlength="it.row.type === 'text' ? it.row.max : undefined"
        :placeholder="ctrlPlaceholder(it.row.hint, it.row.required)"
        @input="onInput(it.row.key, $event)"
      >
    </OaFormField>
  </template>
</template>
