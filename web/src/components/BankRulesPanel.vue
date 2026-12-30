<script setup lang="ts">
// 解析规则页签 + 编辑弹窗 (2026-10-14 自 views/bank/index.vue 抽出, A4 巨页拆分): 规则 CRUD 自包含。
// 2026-11-18 刀4: ListPane 化 —— 手拼搜索进筛选签 (值袋桥接, 过滤 computed 零改动), 手写「共 N 条」
// 计数删 (归分页条单源), 卡头标题删 (页签 label 单源); 卡头「新增规则」经 defineExpose 把手进
// /bank 页头 #tab-actions (开窗逻辑留本面板不经 emit)。编辑弹窗 (Drawer) 不动。
import { computed, reactive, ref, shallowRef } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import ListPane from '@/components/ListPane.vue'
import OaSelect from '@/components/OaSelect.vue'
import type { OaCol } from '@/components/OaTable.vue'
import { BANK_ACCOUNTS, PARSE_RULES, saveRule, toggleRule, type ParseRule } from '@/data/banks'
import { useFormDirty } from '@/composables/useFormDirty'
import { useTableHeaderFilter } from '@/composables/useTableHeaderFilter'
import { submitWithToast } from '@/stores/toast'
import { useAuthStore } from '@/stores/auth'
import { PT } from '@/permPoints'

// P2 按钮闸 (刀5-F3): 新增/编辑=rule-save、启停=rule-toggle, 同挂 bank.rule (seed 树点同名)
const auth = useAuthStore()

const ruleModal = ref(false)
const ruleErr = ref('')
const ruleNameInp = ref<HTMLInputElement | null>(null)
const ruleAcctInp = ref<InstanceType<typeof OaSelect> | null>(null)
const ruleForm = reactive<Omit<ParseRule, 'id'> & { id?: string }>({ name: '', format: 'xls', account: '', headerRows: 0, enabled: true })
const { isDirty } = useFormDirty(ruleForm, ruleModal)
// 格式固定三档关搜索; 适用账户候选随台账活 (reactive), 空值走 placeholder (原 disabled option 同语义)
const formatOpts = ['csv', 'xls', 'xlsx']
const accountOpts = computed(() => BANK_ACCOUNTS.map((a) => ({ v: a.name, t: a.name })))
function openRuleNew(): void {
  Object.assign(ruleForm, { id: undefined, name: '', format: 'xls', account: '', headerRows: 0, enabled: true })
  ruleErr.value = ''
  ruleModal.value = true
}
/** 面板动作把手 (卡头退役, 刀4): 「新增规则」钮住 /bank 页头 #tab-actions, 开窗逻辑留本面板直调不经 emit */
export interface BankRulesHandle { openRuleNew(): void }
defineExpose<BankRulesHandle>({ openRuleNew })
function openRuleEdit(r: ParseRule): void {
  Object.assign(ruleForm, JSON.parse(JSON.stringify(r)))
  ruleErr.value = ''
  ruleModal.value = true
}
async function saveRuleForm(): Promise<void> {
  // 必填落字段旁红字, 写失败走 toast
  const badName = !ruleForm.name.trim()
  const badAcct = !ruleForm.account
  ruleErr.value = badName ? 'name' : badAcct ? 'account' : ''
  if (ruleErr.value) {
    ;(badName ? ruleNameInp : ruleAcctInp).value?.focus()
    return
  }
  if (await submitWithToast(() => saveRule({ ...ruleForm }), '已保存解析规则')) ruleModal.value = false
}
async function toggleRuleRow(id: string): Promise<void> {
  // 启停有行内徽标即时回显, 成功刻意静默 (okMsg 空串), 失败照样响
  await submitWithToast(() => toggleRule(id), '')
}

const ruleQ = ref('')
const baseRules = computed(() => {
  const k = ruleQ.value.trim()
  return PARSE_RULES.filter((r) => !k || (r.name + r.account).includes(k))
})
const rulePage = shallowRef(1)
const rulePageSize = shallowRef(20)

// —— 列表 (ADR 0018 表头合并排序筛选): 行「编辑/停用/启用」收编 actions ——
function onRuleAct(r: ParseRule, k: string): void {
  if (k === 'edit') openRuleEdit(r)
  else if (k === 'toggle') void toggleRuleRow(r.id)
}

const ruleCols: OaCol<ParseRule>[] = [
  { key: 'name', title: '规则名称', strong: true, filterType: 'text', tdClass: 'text-[12.5px]' },
  { key: 'format', title: '格式', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'account', title: '适用账户', filterType: 'enum', tdClass: 'text-[12.5px]' },
  { key: 'headerRows', title: '表头行', num: true, filterType: 'num', filterValue: (r) => r.headerRows, sortValue: (r) => r.headerRows },
  { key: 'state', title: '状态', type: 'badge', filterType: 'enum', text: (r) => (r.enabled ? '启用' : '停用'), tone: (r) => (r.enabled ? 'teal' : 'plain') },
  { key: 'op', title: '操作', width: 'w-[150px]', type: 'actions', acts: (r) => (auth.hasPoint(PT['bank.rule']) ? [{ k: 'edit', t: '编辑', icon: 'pencil' }, { k: 'toggle', t: r.enabled ? '停用' : '启用', icon: r.enabled ? 'lock' : 'play', danger: r.enabled }] : []) },
]

const {
  colFilters,
  sort,
  filteredRows: filteredRules,
  conflictCols,
  facetLoader,
  filterEpoch,
  clearColFilters,
} = useTableHeaderFilter(() => baseRules.value, () => ruleCols, {
  topFilterKey: () => [ruleQ.value, PARSE_RULES.length],
})

function clearRuleFilter(): void {
  ruleQ.value = ''
  clearColFilters()
}
</script>
<template>
  <div class="flex min-h-0 flex-1 flex-col">
    <!-- 一卡两段 (ADR 0018 表头合并排序筛选): 搜索筛选签 + 表格同卡; 编辑弹窗挂卡外 -->
    <ListPane
      v-model:search="ruleQ"
      v-model:col-filters="colFilters"
      v-model:sort="sort"
      v-model:page="rulePage"
      v-model:page-size="rulePageSize"
      header-filter
      search-enabled
      search-placeholder="搜索规则名称 / 适用账户…"
      :cols="ruleCols"
      :rows="filteredRules"
      :facet-loader="facetLoader"
      :conflict-cols="conflictCols"
      :filter-epoch="filterEpoch"
      :row-key="(r: ParseRule) => r.id"
      empty-text="还没有解析规则"
      @act="onRuleAct"
      @reset="clearRuleFilter"
    />

    <!-- ═══ 解析规则弹窗 (K6: 自绘居中壳收编 Drawer, 多字段表单走缺省 md) ═══ -->
    <Drawer
      v-if="ruleModal"
      :open="true"
      :title="ruleForm.id ? '编辑解析规则' : '新增解析规则'"
      :dirty="isDirty"
      @close="ruleModal = false"
    >
      <div class="max-h-full overflow-y-auto">
        <div class="mt-4 space-y-3.5">
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">规则名称<span class="text-down">*</span></label>
            <input
              ref="ruleNameInp"
              v-model="ruleForm.name"
              class="inp h-9 w-full text-[13px]"
            >
            <p
              v-if="ruleErr === 'name'"
              class="mt-1 text-[12px] text-down"
            >
              规则名称必填
            </p>
          </div>
          <div class="grid grid-cols-2 gap-3">
            <div>
              <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">格式</label>
              <OaSelect
                v-model="ruleForm.format"
                class="w-full"
                size="md"
                :options="formatOpts"
              />
            </div>
            <div>
              <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">表头行</label>
              <input
                v-model.number="ruleForm.headerRows"
                type="number"
                class="inp h-9 w-full text-[13px]"
              >
            </div>
          </div>
          <div>
            <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">适用账户<span class="text-down">*</span></label>
            <OaSelect
              ref="ruleAcctInp"
              v-model="ruleForm.account"
              class="w-full"
              size="md"
              :options="accountOpts"
              placeholder="请选择"
            />
            <p
              v-if="ruleErr === 'account'"
              class="mt-1 text-[12px] text-down"
            >
              适用账户必填
            </p>
          </div>
          <label class="flex items-center gap-2 text-[12.5px]">
            <input
              v-model="ruleForm.enabled"
              type="checkbox"
              class="h-4 w-4 accent-accent"
            >
            启用这条规则
          </label>
        </div>
      </div>
      <template #footer>
        <div class="flex justify-end gap-2">
          <button
            class="btn"
            @click="ruleModal = false"
          >
            <X class="h-4 w-4" /> 取消
          </button>
          <button
            class="btn primary"
            @click="saveRuleForm"
          >
            <Save class="h-4 w-4" /> 保存
          </button>
        </div>
      </template>
    </Drawer>
  </div>
</template>
