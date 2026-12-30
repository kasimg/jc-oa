<script setup lang="ts">
// 明细行式录入器 (控件化刀1 段 B; ApprovalCustomCtrlFields 的 lines 容器渲染件):
// 行对象子键 = 子控件实例 id (text / text#2; 同型可多列, 类型分派按 # 前段), 值单源 = 父级
// ctrlValues 的 rows JSON 串 (经 change 回写, 提交时 buildCustomCtrlsPayload 拆进 ext.lines)。
// 行内必填/数字/日期格式前置闸在 data 层载荷拼装, 后端 APR-1099 兜底; 金额列合计就地
// 展示 (提交后服务端权威重算落 amount 列)。行内附件 = attach 类实例子键数组自持, 不进整单
// 附件区 (详情按行回显)。刀5 领用明细行接 asset 子格 (台账候选下拉) + 新行数量默认 1。
import { computed, ref, watch } from 'vue'
import { Plus, Trash2 } from 'lucide-vue-next'
import OaSelect from '@/components/OaSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import type { AttachFile } from '@/biz/attach'
import { appParam } from '@/data/appParams'
import { findDictRow } from '@/data/system'
import { ASSET_ITEMS } from '@/data/assets'
import { statusOf } from '@/data/assetDerived'
import { ASSET_STATES } from '@/biz/state-texts.gen'
import {
  APPROVAL_API_ON,
  CUSTOM_CONTROL_AMOUNT, CUSTOM_CONTROL_ASSET, CUSTOM_CONTROL_ATTACH, CUSTOM_CONTROL_DATE,
  CUSTOM_CONTROL_DICT_PICK, CUSTOM_CONTROL_NUMBER, ctrlDefaultName, ctrlTypeId, linesAmountOf,
  parseLinesRows,
  type ApprovalCtrlChild, type LinesRow,
} from '@/data/approval'

const props = defineProps<{
  /** 明细控件名 (行操作区的无障碍词面) */
  name: string
  /** 子控件配置 (列头照存储序; 设计器 children 服务端归一形状) */
  children: ApprovalCtrlChild[]
  /** 行数据 (rows JSON 串; 父级 ctrlValues 单源, 经 change 回写) */
  value: string
}>()
const emit = defineEmits<{ change: [value: string] }>()

const rows = ref<LinesRow[]>([])

/** 新行初值 (刀5: number 子键 = 数量语义, 默认 1 —— 资产领用拍板; 其余子键空。
 *  多列刀: 类型按实例 id # 前段判, 数量列仍单例裸键) */
function newRow(): LinesRow {
  const row: LinesRow = {}
  if (props.children.some((c) => ctrlTypeId(c.t) === CUSTOM_CONTROL_NUMBER)) {
    row[CUSTOM_CONTROL_NUMBER] = '1'
  }
  return row
}

// 外部值回灌 (重提预填/切型清空); 自身 emit 的回写值与本地一致时跳过, 防重建丢焦点
watch(() => props.value, (v) => {
  if (v === JSON.stringify(rows.value)) return
  const parsed = parseLinesRows(v)
  rows.value = parsed && parsed.length ? parsed.map((r) => ({ ...r })) : [newRow()]
}, { immediate: true })

function sync(): void {
  emit('change', JSON.stringify(rows.value))
}

function setCell(row: LinesRow, t: string, v: unknown): void {
  row[t] = v
  sync()
}

function addRow(): void {
  rows.value.push(newRow())
  sync()
}

function removeRow(index: number): void {
  if (rows.value.length <= 1) return
  rows.value.splice(index, 1)
  sync()
}

/** 行内金额列合计展示 (提交后服务端权威重算) */
const sum = computed(() => linesAmountOf(JSON.stringify(rows.value)))

/** 资产子格候选 (刀5: 台账 live 行按领用型 allowedFrom = 「闲置」收紧, 谓词照服务端
 *  AssetKindEnum 同表; 值 = assetCode 一物一码, 存在性交后端回写闸) */
const assetCellOpts = computed(() =>
  ASSET_ITEMS
    .filter((a) => statusOf(a) === ASSET_STATES.idle)
    .map((a) => ({ v: a.id, t: a.id + ' · ' + a.name })))

const cellInputType = (t: string): string =>
  ctrlTypeId(t) === CUSTOM_CONTROL_NUMBER || ctrlTypeId(t) === CUSTOM_CONTROL_AMOUNT
    ? 'number' : 'text'

/** 行格栏位 (N 列 + 行操作列; grid 而非裸 table —— 数据列表 OaTable 统一刀不射程内的表单编辑器) */
const gridCols = computed(() =>
  `repeat(${Math.max(props.children.length, 1)}, minmax(0, 1fr)) 2rem`)
</script>

<template>
  <div class="rounded-[10px] border border-line">
    <div
      class="grid border-b border-line px-2 py-1.5 text-[11.5px] font-semibold text-ink-3"
      :style="{ gridTemplateColumns: gridCols }"
    >
      <span
        v-for="c in children"
        :key="c.t"
        class="pr-2"
      >{{ c.name || ctrlDefaultName(ctrlTypeId(c.t)) }}<span
        v-if="c.required"
        class="text-down"
      >*</span></span>
      <span />
    </div>
    <div
      v-for="(row, i) in rows"
      :key="i"
      class="grid items-start gap-y-1 border-b border-line/60 px-2 py-1.5 last:border-0"
      :style="{ gridTemplateColumns: gridCols }"
    >
      <div
        v-for="c in children"
        :key="c.t"
        class="pr-2"
      >
        <OaSelect
          v-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_DICT_PICK"
          :model-value="typeof row[c.t] === 'string' ? row[c.t] as string : ''"
          size="sm"
          :options="[
            ...(c.required ? [] : [{ v: '', t: '请选择' }]),
            ...(findDictRow(c.dictType ?? '')?.values ?? []).map((v) => ({ v, t: v })),
          ]"
          @update:model-value="setCell(row, c.t, $event)"
        />
        <!-- 资产子格 (刀5): 台账「闲置」候选, 值 = assetCode; 词面 编号 · 名称 照 ApprovalAssetFields 旧下拉 -->
        <OaSelect
          v-else-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_ASSET"
          :model-value="typeof row[c.t] === 'string' ? row[c.t] as string : ''"
          size="sm"
          :options="[
            ...(c.required ? [] : [{ v: '', t: '（选择资产编号）' }]),
            ...assetCellOpts,
          ]"
          placeholder="（选择资产编号）"
          @update:model-value="setCell(row, c.t, $event)"
        />
        <AttachPicker
          v-else-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_ATTACH"
          :model-value="Array.isArray(row[c.t]) ? (row[c.t] as AttachFile[]) : []"
          :api-on="APPROVAL_API_ON"
          biz="approval"
          :limit="appParam('approval.attachMaxFiles')"
          label="附件"
          @update:model-value="setCell(row, c.t, $event)"
        />
        <OaDateField
          v-else-if="ctrlTypeId(c.t) === CUSTOM_CONTROL_DATE"
          :model-value="typeof row[c.t] === 'string' ? row[c.t] as string : ''"
          class="inp h-8 w-full min-w-[80px] text-[12.5px]"
          @update:model-value="setCell(row, c.t, $event)"
        />
        <input
          v-else
          :value="typeof row[c.t] === 'string' ? row[c.t] : ''"
          class="inp h-8 w-full min-w-[80px] text-[12.5px]"
          :type="cellInputType(c.t)"
          :step="ctrlTypeId(c.t) === CUSTOM_CONTROL_NUMBER
            || ctrlTypeId(c.t) === CUSTOM_CONTROL_AMOUNT ? 'any' : undefined"
          @input="setCell(row, c.t, ($event.target as HTMLInputElement).value)"
        >
      </div>
      <div class="text-right">
        <button
          class="btn xs danger px-1.5"
          :disabled="rows.length <= 1"
          :title="rows.length <= 1 ? '至少保留一行明细' : '删除本行'"
          @click="removeRow(i)"
        >
          <Trash2 class="h-3 w-3" />
        </button>
      </div>
    </div>
    <div class="flex items-center gap-2 border-t border-line px-2 py-1.5">
      <button
        class="btn xs"
        @click="addRow"
      >
        <Plus class="mr-1 h-3 w-3" />添加一行
      </button>
      <span
        v-if="sum"
        class="ml-auto text-[12px] text-ink-2"
      >合计：{{ sum }} 元</span>
    </div>
  </div>
</template>
