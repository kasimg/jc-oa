<script setup lang="ts">
// 系统管理 · 环节计价页签 (第 10 签; 环节计价配置大改刀②): 三块维护 ——
// 客户环节字典 (名 + 执行环节集合) / 因子池 (标识·文案·值域字典·状态) / 组合模板库 (名 + 因子组合)。
// 数据读 data/pricingConfig 的 reactive 台账 PRICING_CONFIG (写后快照换水原地见新, D4①);
// 打开即拉 (D4②): loadPricingConfig 静默, 失败旧数据留原地 —— 不写 length 守卫。
// 写反馈唯一出口 submitWithToast (A10); 删除走 ConfirmBox 二次确认 (遮罩不挂关闭 F1)。
// 列表 OaTable (禁手写 table) / 单值 OaSelect / 多选 MultiSelect (禁原生 select)。
// 权限点复用字典管理点 dict (与字典页签同口径: 模板层不判, 写入口按 hasPoint 显隐)。
import { computed, onMounted, shallowRef } from 'vue'
import { Plus } from 'lucide-vue-next'
import ConfirmBox from '@/components/ConfirmBox.vue'
import OaTable from '@/components/OaTable.vue'
import type { OaCol, OaRowAct } from '@/components/OaTable.vue'
import SysPricingStageDrawer from '@/components/SysPricingStageDrawer.vue'
import SysPricingFactorDrawer from '@/components/SysPricingFactorDrawer.vue'
import SysPricingComboDrawer from '@/components/SysPricingComboDrawer.vue'
import {
  PRICING_CONFIG,
  deleteComboTemplate,
  deleteCustomerStage,
  deleteFactor,
  loadPricingConfig,
  type PricingComboTemplate,
  type PricingCustomerStage,
  type PricingFactor,
} from '@/data/pricingConfig'
import { findDictRow } from '@/data/system'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

const auth = useAuthStore()
/** 写入口闸 (维护/删除/新增) 全挂字典管理点 dict —— 配置面后端写端点同挂该点 */
const canWrite = computed(() => auth.hasPoint(PT['dict']))

onMounted(() => {
  // 消费点打开即拉 (D4②): 静默换水, 失败旧数据留原地兜底
  void loadPricingConfig().catch(() => {})
})

// ──── 客户环节字典 ────
const stagePage = shallowRef(1)
const stagePageSize = shallowRef(20)
const stageEdit = shallowRef<PricingCustomerStage | null>(null)
const stageOpen = shallowRef(false)
const stageActs = (): OaRowAct[] => (canWrite.value
  ? [{ k: 'edit', t: '维护', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }]
  : [])
const stageCols: OaCol<PricingCustomerStage>[] = [
  { key: 'name', title: '客户环节', strong: true, filterType: 'text' },
  { key: 'stages', title: '执行环节', filterType: 'multi', filterValues: (r) => r.stages },
  { key: 'acts', title: '操作', width: 'w-[96px]', type: 'actions', acts: stageActs },
]
function openStageNew(): void {
  stageEdit.value = null
  stageOpen.value = true
}
function onStageAct(row: PricingCustomerStage, key: string): void {
  if (key === 'edit') {
    stageEdit.value = row
    stageOpen.value = true
  } else if (key === 'del') {
    askDel(
      `删除客户环节「${row.name}」`,
      '删除后不可恢复；该客户环节若已被项目引用，删除会被后端拒绝（PRJ-0042）。',
      `已删除客户环节「${row.name}」`,
      () => deleteCustomerStage(row.id),
    )
  }
}

// ──── 因子池 ────
const factorPage = shallowRef(1)
const factorPageSize = shallowRef(20)
const factorEdit = shallowRef<PricingFactor | null>(null)
const factorOpen = shallowRef(false)
const factorActs = (row: PricingFactor): OaRowAct[] => (canWrite.value && !row.locked
  ? [{ k: 'edit', t: '维护', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }]
  : [])
/** 值域字典列: 字典中文名 + 码值 (字典台账现读; 码值查无则原样显码) */
const dictText = (code: string): string => {
  const row = findDictRow(code)
  return row ? `${row.name}（${code}）` : code
}
const factorCols: OaCol<PricingFactor>[] = [
  { key: 'code', title: '因子标识', width: 'w-[150px]', filterType: 'text', tdClass: 'font-mono text-ink-2' },
  { key: 'label', title: '因子文案', strong: true, filterType: 'text' },
  { key: 'dictType', title: '值域字典', filterType: 'enum', text: (r) => dictText(r.dictType) },
  { key: 'active', title: '状态', width: 'w-[80px]', type: 'badge', filterType: 'enum', text: (r) => (r.active ? '启用' : '停用'), tone: (r) => (r.active ? 'teal' : 'plain') },
  { key: 'acts', title: '操作', width: 'w-[96px]', type: 'actions', acts: factorActs },
]
function openFactorNew(): void {
  factorEdit.value = null
  factorOpen.value = true
}
function onFactorAct(row: PricingFactor, key: string): void {
  if (row.locked) return
  if (key === 'edit') {
    factorEdit.value = row
    factorOpen.value = true
  } else if (key === 'del') {
    askDel(
      `删除因子「${row.label}」`,
      '删除后不可恢复；该因子若被组合模板引用，删除会被后端拒绝（PRJ-0048）。',
      `已删除因子「${row.label}」`,
      () => deleteFactor(row.id),
    )
  }
}

// ──── 组合模板库 ────
const comboPage = shallowRef(1)
const comboPageSize = shallowRef(20)
const comboEdit = shallowRef<PricingComboTemplate | null>(null)
const comboOpen = shallowRef(false)
const comboActs = (row: PricingComboTemplate): OaRowAct[] => (canWrite.value && !row.locked
  ? [{ k: 'edit', t: '维护', icon: 'pencil' }, { k: 'del', t: '删除', icon: 'trash', danger: true }]
  : [])
/** 因子 code → 文案 (因子池现读; 已删因子的旧行原样显码) */
const factorText = (code: string): string => PRICING_CONFIG.factors.find((f) => f.code === code)?.label ?? code
const comboCols: OaCol<PricingComboTemplate>[] = [
  { key: 'name', title: '模板名称', strong: true, filterType: 'text' },
  { key: 'factorCodes', title: '因子组合', filterType: 'multi', filterValues: (r) => r.factorCodes.map(factorText) },
  { key: 'acts', title: '操作', width: 'w-[96px]', type: 'actions', acts: comboActs },
]
function openComboNew(): void {
  comboEdit.value = null
  comboOpen.value = true
}
function onComboAct(row: PricingComboTemplate, key: string): void {
  if (row.locked) return
  if (key === 'edit') {
    comboEdit.value = row
    comboOpen.value = true
  } else if (key === 'del') {
    askDel(
      `删除组合模板「${row.name}」`,
      '删除后不可恢复；该模板若被项目一级明细引用，删除会被后端拒绝（PRJ-0049）。',
      `已删除组合模板「${row.name}」`,
      () => deleteComboTemplate(row.id),
    )
  }
}

// ──── 三块共用的删除二次确认 (ConfirmBox 单源, 照 PayrollMonthlyPanel 四键形态) ────
interface DelTarget {
  title: string
  consequence: string
  okMsg: string
  run: () => Promise<void>
}
const delTarget = shallowRef<DelTarget | null>(null)
const delBusy = shallowRef(false)
function askDel(title: string, consequence: string, okMsg: string, run: () => Promise<void>): void {
  delTarget.value = { title, consequence, okMsg, run }
}
async function confirmDel(): Promise<void> {
  const target = delTarget.value
  if (!target || delBusy.value) return
  delBusy.value = true
  if (await submitWithToast(() => target.run(), target.okMsg)) delTarget.value = null
  delBusy.value = false
}
</script>

<template>
  <div class="mt-4 space-y-4">
    <div class="card">
      <div class="flex items-start justify-between px-[18px] pb-3 pt-4">
        <div>
          <div class="text-[15px] font-bold">
            客户环节字典
          </div>
          <div class="mt-0.5 text-[12px] text-ink-3">
            客户环节 = 名称 + 执行环节集合（执行环节取「验收环节」字典）
          </div>
        </div>
        <button
          v-if="canWrite"
          class="btn sm"
          @click="openStageNew"
        >
          <Plus class="h-4 w-4" /> 新增客户环节
        </button>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="stagePage"
          v-model:page-size="stagePageSize"
          header-filter
          :cols="stageCols"
          :rows="PRICING_CONFIG.customerStages"
          :row-key="(r: PricingCustomerStage) => r.id"
          empty-text="还没有客户环节"
          @act="onStageAct"
        >
          <template #cell-stages="{ row }">
            <div class="flex flex-wrap gap-1.5">
              <span
                v-for="s in row.stages"
                :key="`${row.id}-${s}`"
                class="tag-chip"
              >{{ s }}</span>
              <span
                v-if="!row.stages.length"
                class="text-ink-3"
              >—</span>
            </div>
          </template>
        </OaTable>
      </div>
    </div>

    <div class="card">
      <div class="flex items-start justify-between px-[18px] pb-3 pt-4">
        <div>
          <div class="text-[15px] font-bold">
            因子池
          </div>
          <div class="mt-0.5 text-[12px] text-ink-3">
            因子 = 计价维度；标识稳定不可改，值域取全局字典
          </div>
        </div>
        <button
          v-if="canWrite"
          class="btn sm"
          @click="openFactorNew"
        >
          <Plus class="h-4 w-4" /> 新增因子
        </button>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="factorPage"
          v-model:page-size="factorPageSize"
          header-filter
          :cols="factorCols"
          :rows="PRICING_CONFIG.factors"
          :row-key="(r: PricingFactor) => r.id"
          empty-text="还没有因子"
          @act="onFactorAct"
        />
      </div>
    </div>

    <div class="card">
      <div class="flex items-start justify-between px-[18px] pb-3 pt-4">
        <div>
          <div class="text-[15px] font-bold">
            组合模板库
          </div>
          <div class="mt-0.5 text-[12px] text-ink-3">
            模板 = 若干因子的组合定义（不含取值）
          </div>
        </div>
        <button
          v-if="canWrite"
          class="btn sm"
          @click="openComboNew"
        >
          <Plus class="h-4 w-4" /> 新增组合模板
        </button>
      </div>
      <div class="border-t border-line">
        <OaTable
          v-model:page="comboPage"
          v-model:page-size="comboPageSize"
          header-filter
          :cols="comboCols"
          :rows="PRICING_CONFIG.templates"
          :row-key="(r: PricingComboTemplate) => r.id"
          empty-text="还没有组合模板"
          @act="onComboAct"
        >
          <template #cell-factorCodes="{ row }">
            <div class="flex flex-wrap gap-1.5">
              <span
                v-for="c in row.factorCodes"
                :key="`${row.id}-${c}`"
                class="tag-chip"
              >{{ factorText(c) }}</span>
              <span
                v-if="!row.factorCodes.length"
                class="text-ink-3"
              >—</span>
            </div>
          </template>
        </OaTable>
      </div>
    </div>

    <SysPricingStageDrawer
      v-model:open="stageOpen"
      :row="stageEdit"
    />

    <SysPricingFactorDrawer
      v-model:open="factorOpen"
      :row="factorEdit"
    />

    <SysPricingComboDrawer
      v-model:open="comboOpen"
      :row="comboEdit"
    />

    <ConfirmBox
      v-if="delTarget"
      :title="delTarget.title"
      :consequence="delTarget.consequence"
      ok-text="确认删除"
      :busy="delBusy"
      @close="delTarget = null"
      @ok="confirmDel"
    />
  </div>
</template>
