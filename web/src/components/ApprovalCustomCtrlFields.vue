<script setup lang="ts">
// 发起表单通用控件动态区 (刀3; 多实例刀: 同型多实例各出一行; 控件排序刀: 单序列表混排):
// 一条循环按启用清单原序渲染 (单行/多行/数字/日期/假期类型/字典单选/项目/公司账户/
// 明细容器 + 说明文字灰底块), 说明文字不再恒排尾部 —— 设计器怎么排发起页就怎么出,
// 多实例各自出一块。填写提示 = placeholder (hint 优先, 缺提示按必填/选填出「必填/可留空」,
// 选择类出「请选择」), 必填出星 (前置闸在 data 层 buildCustomCtrlsPayload,
// 后端 APR-1099 兜底)。v5 金额控件并入本区 (走 number 输入行, 值由父级落单据顶层 amount 列);
// 附件走整单附件区 (段 B 控件驱动: 模板配了 attach 才出, 父级渲染), 本组件不重复出。
// 条件维刀: 假期类型控件 (池挂或绑 leave 组件注入) 出字典下拉, 值 = 假种码;
// 段 B: dictPick 选项 = 绑定字典类型启用项 (存选项文本), project/coAccount/base 候选吃
// projects/coaccts/base 台账 (值 = JSON {id,name} 文本快照, 服务端权威重写名),
// lines 委托 ApprovalLinesField 行式录入 (值 = rows JSON 串进 ctrlValues)。
import { computed, onMounted } from 'vue'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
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
  /** 该型启用控件清单 (照设计器排序, 元素 = 控件实例 id; 父级已折存量口径, 绑 leave 组件已头部插假期类型) */
  controls: string[]
  /** 控件设置 (键 = 实例 id; 服务端归一形状, 缺键已折默认) */
  meta: Record<string, ApprovalCtrlMeta>
  /** 填写值 (键 = 实例 id; 父级 reactive 单源, 经 change 事件回写) */
  values: Record<string, string>
}>()
const emit = defineEmits<{ change: [key: string, value: string] }>()

/** 值控件行 (启用清单按类型过滤说明/附件后按序, 同型多实例各出一行; 各型选项
 *  预挂, 模板零内联派生; v5 金额控件也走此行渲染) */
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
      // 假期类型/字典单选下拉: 必填 = 不加空槽走 placeholder (选后不可回空同义);
      // 非必填 = 空值槽可回空。dictPick 选项 = 绑定字典类型启用项 (存选项文本)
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
      // 业务实体控件回显: 值 = JSON {id,name}, 选中态取 id
      picked: type === 'project' || type === 'coAccount' || type === 'base'
        ? (parseEntityValue(props.values[key] ?? '')?.id ?? '')
        : '',
      // 明细子控件配置 (lines 容器行)
      children: m?.children ?? [],
    }
  }))

/** 单序渲染条目 (判别联合: 输入行带 rows 行体 / 说明块带正文) */
type CtrlItem =
  | { kind: 'input'; key: string; row: (typeof rows.value)[number] }
  | { kind: 'note'; key: string; text: string }

/** 单序渲染列表 (控件排序刀): 按启用清单原序混排输入行与说明块 —— 输入行 = rows 里同 key
 *  那条, 说明块 = note 且 content 非空 (空内容不该出现 —— 服务端保存闸已拦, 跳过防御) */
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

/** 假种/系统字典即拉 (静默; dictPick 选项吃 findDictRow → DICT_ROWS, 审批页无系统域读轨) */
onMounted(() => {
  void loadLeaveTypes().catch(() => {})
  void syncSystemFromApi().catch(() => {})
})

function onInput(key: string, e: Event): void {
  emit('change', key, (e.target as HTMLInputElement).value)
}

/** 下拉控件 (假期类型/字典单选/业务实体): 值改经 update:model-value 直传。
 *  业务实体 (project/coAccount/base) 选中拼 JSON {id,name} 进 ctrlValues (名称快照随单) */
function onSelectChange(key: string, type: string, v: string): void {
  if (type === 'project' || type === 'coAccount' || type === 'base') {
    const label = rows.value.find((r) => r.key === key)?.opts.find((o) => o.v === v)?.t ?? ''
    emit('change', key, v ? entityValueJson(v, label) : '')
    return
  }
  emit('change', key, v)
}
</script>

<template>
  <template
    v-for="it in items"
    :key="it.key"
  >
    <div
      v-if="it.kind === 'note'"
      class="rounded-[8px] border border-line bg-panel-2/60 px-3 py-2 text-[12.5px] text-ink-2"
    >
      {{ it.text }}
    </div>
    <div v-else>
      <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">{{ it.row.name }}<span
        v-if="it.row.required"
        class="text-down"
      >*</span></label>
      <OaTextarea
        v-if="it.row.type === 'textarea'"
        :model-value="values[it.row.key] ?? ''"
        :maxlength="it.row.max"
        :placeholder="ctrlPlaceholder(it.row.hint, it.row.required)"
        @update:model-value="emit('change', it.row.key, $event)"
      />
      <OaSelect
        v-else-if="it.row.type === 'leaveType' || it.row.type === 'dictPick'
          || it.row.type === 'project' || it.row.type === 'coAccount' || it.row.type === 'base'"
        :model-value="it.row.picked || (values[it.row.key] ?? '')"
        class="w-full"
        size="md"
        :options="it.row.opts"
        :placeholder="it.row.hint || '请选择'"
        @update:model-value="onSelectChange(it.row.key, it.row.type, $event)"
      />
      <ApprovalLinesField
        v-else-if="it.row.type === 'lines'"
        :name="it.row.name"
        :children="it.row.children"
        :value="values[it.row.key] ?? ''"
        @change="(v: string) => emit('change', it.row.key, v)"
      />
      <OaDateField
        v-else-if="it.row.type === 'date'"
        :model-value="values[it.row.key] ?? ''"
        class="inp h-9 w-full text-[13px]"
        @update:model-value="emit('change', it.row.key, $event)"
      />
      <input
        v-else
        :value="values[it.row.key] ?? ''"
        class="inp h-9 w-full text-[13px]"
        :type="it.row.type === 'number' || it.row.type === 'amount' ? 'number' : 'text'"
        :step="it.row.type === 'amount' ? '0.01' : it.row.type === 'number' ? 'any' : undefined"
        :min="it.row.type === 'amount' ? '0' : undefined"
        :maxlength="it.row.type === 'text' ? it.row.max : undefined"
        :placeholder="ctrlPlaceholder(it.row.hint, it.row.required)"
        @input="onInput(it.row.key, $event)"
      >
    </div>
  </template>
</template>
