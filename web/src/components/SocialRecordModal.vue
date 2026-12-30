<script setup lang="ts">
// 社保公积金缴纳记录登记/编辑弹窗 — 照 coding-write-modal 钦定模板 (Drawer 壳 + data 只抛异常 + submitWithToast 收口)
// 字段面照后端 SocialRecordSaveRequest 实有键 (员工/年月/险种/三金额/状态); 状态只收 1 正常 / 2 欠缴 ——
// 已停缴为 /stop 动作口专属终态 (SOC-1004 从口拒入, SOC-1007 终态拒改, 均以后端原句为准)。
// 三金额留空 = 未传: 新增落 0 / 编辑保留原值 (同薪酬 defaultAmount 口径, 表单副标题说清)。
import { computed, reactive, ref, watch } from 'vue'
import { Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  FUND_KIND_OPTIONS, SOC_FORM_STATUS_OPTIONS, SOC_MONTH_OPTIONS, SOC_YEAR_MAX, SOC_YEAR_MIN,
  findSocialRecord, saveSocialRecord, type SocialRecordForm,
} from '@/data/social'
import { fetchEmployeeOptions, type EmployeeOption } from '@/data/personnel'
import { submitWithToast, toast } from '@/stores/toast'

const props = defineProps<{
  /** 打开时的编辑对象行 id ('' = 新增); 弹窗按 id 回查当前页行 */
  editId: string
}>()
const emit = defineEmits<{ saved: [] }>()
const open = defineModel<boolean>('open', { default: false })
const busy = ref(false)

const now = new Date()
const EMPTY: SocialRecordForm = {
  id: '', employeeId: '', statYear: now.getFullYear(), statMonth: now.getMonth() + 1,
  fundKind: 1, baseAmount: '', companyAmount: '', personalAmount: '', status: 1,
}
const form = reactive<SocialRecordForm>({ ...EMPTY })
const { isDirty } = useFormDirty(form, open)

watch(() => props.editId, (id) => {
  const row = id ? findSocialRecord(id) : null
  if (!row) {
    Object.assign(form, EMPTY)
    return
  }
  Object.assign(form, {
    id: row.id,
    employeeId: row.employeeId,
    statYear: row.statYear,
    statMonth: row.statMonth,
    fundKind: row.fundKind || 1,
    // 原值回显 (编辑留空 = 保留原值, 这里直接把现值填进去让人看得见改得动)
    baseAmount: String(row.baseAmount),
    companyAmount: String(row.companyAmount),
    personalAmount: String(row.personalAmount),
    status: row.status === 3 ? 1 : row.status,
  })
}, { immediate: true })

// 员工下拉候选 (打开弹窗时现拉一次; 失败显式 toast 不静默)
const employeeOptions = ref<EmployeeOption[]>([])
/** 员工单选挂 OaSelect: 空值槽照原占位词面, 其余 值=id/标签=姓名 (H6: 映射走 computed) */
const employeeSelectOptions = computed(() => [
  { v: '', t: '请选择员工' },
  ...employeeOptions.value.map((e) => ({ v: e.id, t: e.name })),
])

// 三下拉换装 OaSelect (2026-11-05 全仓统一刀): 月份/险种/状态 code 是数字 → String 入 / Number 出桥接
// (照 PayrollItemModal 示范); 词面真值仍是 data 层常量
const monthSelectOpts = SOC_MONTH_OPTIONS.map((m) => ({ v: String(m), t: `${m} 月` }))
const fundKindSelectOpts = FUND_KIND_OPTIONS.map((k) => ({ v: String(k.code), t: k.label }))
const statusSelectOpts = SOC_FORM_STATUS_OPTIONS.map((s) => ({ v: String(s.code), t: s.label }))
function onStatMonth(v: string): void { form.statMonth = Number(v) }
function onFundKind(v: string): void { form.fundKind = Number(v) }
function onStatus(v: string): void { form.status = Number(v) }

watch(open, (v) => {
  if (!v) return
  // 再次打开新增窗 = 清掉上一笔未保存成功的残值 (保存失败留窗原地改, 取消后再开是干净表单)
  if (!props.editId) Object.assign(form, EMPTY)
  if (employeeOptions.value.length) return
  fetchEmployeeOptions().then((rows) => {
    employeeOptions.value = rows
  }).catch((e: unknown) => {
    toast(e instanceof Error && e.message ? e.message : '读取员工名单失败，请重试', 'err')
  })
}, { immediate: true })

async function save(): Promise<void> {
  if (busy.value) return
  busy.value = true
  const okMsg = form.id ? '缴纳记录已保存' : '缴纳记录已登记'
  if (await submitWithToast(() => saveSocialRecord({ ...form }), okMsg)) {
    emit('saved')
    open.value = false
  }
  busy.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    size="sm"
    :title="form.id ? '编辑缴纳记录' : '登记缴纳记录'"
    :dirty="isDirty"
    :busy="busy"
    @close="open = false"
  >
    <div class="mt-4 space-y-3.5">
      <div>
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">员工<span class="text-down">*</span></label>
        <OaSelect
          v-model="form.employeeId"
          class="w-full"
          size="md"
          :options="employeeSelectOptions"
        />
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">缴纳年<span class="text-down">*</span></label>
          <input
            v-model.number="form.statYear"
            class="inp h-9 w-full text-[13px]"
            type="number"
            :min="SOC_YEAR_MIN"
            :max="SOC_YEAR_MAX"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">缴纳月<span class="text-down">*</span></label>
          <OaSelect
            class="w-full"
            size="md"
            :options="monthSelectOpts"
            :model-value="String(form.statMonth)"
            @update:model-value="onStatMonth"
          />
        </div>
      </div>
      <div class="grid grid-cols-2 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">险种</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="fundKindSelectOpts"
            :model-value="String(form.fundKind)"
            @update:model-value="onFundKind"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">状态</label>
          <OaSelect
            class="w-full"
            size="md"
            :options="statusSelectOpts"
            :model-value="String(form.status)"
            @update:model-value="onStatus"
          />
        </div>
      </div>
      <div class="grid grid-cols-3 gap-3">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">缴纳基数</label>
          <input
            v-model="form.baseAmount"
            class="inp h-9 w-full text-[13px]"
            inputmode="decimal"
            placeholder="留空 = 0"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">公司部分</label>
          <input
            v-model="form.companyAmount"
            class="inp h-9 w-full text-[13px]"
            inputmode="decimal"
            placeholder="留空 = 0"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">个人部分</label>
          <input
            v-model="form.personalAmount"
            class="inp h-9 w-full text-[13px]"
            inputmode="decimal"
            placeholder="留空 = 0"
          >
        </div>
      </div>
    </div>
    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="open = false"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="busy"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> {{ busy ? '保存中…' : '保存' }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
