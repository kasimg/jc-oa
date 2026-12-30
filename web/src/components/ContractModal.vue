<script setup lang="ts">
// 新建/编辑客户合同弹窗 — 自 /contracts 页抽出为公共组件 (F01): 客户详情「客户合同」卡复用,
// lockCustomerId 传入时客户下拉锁定 disabled (原站详情内新建合同弹窗形态, 客户不可改)。
// 表单状态/校验/保存全在组件内: 写走 saveContract (双轨, 失败抛异常经 submitWithToast 门面响), 成功 emit('saved')。
// 本仓「合同额须 > 0」为有意偏离 (原站允许框架协议填 0), 维持不自改。
// F129 (2026-09-30) 照 SRC ContractForm 收口: 节点五输入 +触发条件、删「已登记回款」手填 (已收以 AR 为准,
// 数据形状 got 保留由 AR/详情侧消费)、挂项目恒按所选客户过滤+已挂他处显编号、附件 hint 照 SRC+上限 10、
// 成功 toast「合同已建/已保存」、负责人候选通讯录原序 (keep 兜历史值)、编辑标题「编辑 · {合同名}」。
import { computed, reactive, ref, watch } from 'vue'
import { Plus, Save, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import AttachPicker from '@/components/AttachPicker.vue'
import MultiSelect from '@/components/MultiSelect.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import type { AttachFile } from '@/biz/attach'
import { custOptionText } from '@/biz/customers'
import { termAmountFromPct, termPctFromAmount } from '@/biz/contracts'
import { moneyDiff, moneySub, moneySum } from '@/biz/money'
import {
  CONTRACTS, CONTRACT_KINDS, type Contract, type ContractDraft, type ContractTerm,
  saveContract,
} from '@/data/contracts'
import { CUSTOMERS, CUSTOMERS_API_ON } from '@/data/customers'
import { PROJECTS } from '@/data/projects'
import { submitWithToast } from '@/stores/toast'
import { fileUrl } from '@/utils/file'
import { money, sessionName, todayText } from '@/utils/format'
import { ensurePersonBoot, PERSON_ARCHIVE } from '@/data/personSource'

const props = defineProps<{
  open: boolean
  /** 编辑态传入合同行, 新建传 null */
  editing: Contract | null
  /** 从客户详情进入时锁定客户: 传客户 id, 客户字段 disabled */
  lockCustomerId?: string
}>()

const emit = defineEmits<{ close: [], saved: [] }>()

const editingId = ref('')
/** 电子合同本地形状 = 附件七键 + 合同下载直链 url (url 只在合同 JSONB 里存活, 七键在表单内活) */
type ContractFileDraft = AttachFile & { url?: string }
type ContractForm = Omit<ContractDraft, 'files'> & { files: ContractFileDraft[] }
const form = reactive<ContractForm>(emptyForm())
const { isDirty } = useFormDirty(form, () => props.open)
/** 客户选项 (通用单选下拉 OaSelect): 空值槽 = 请选择, 标签照原 select 词面 简称（客户编码） */
const custOptions = computed(() => [
  { v: '', t: '请选择' },
  ...CUSTOMERS.map((cu) => ({ v: cu.id, t: custOptionText(cu) })),
])

/** 合同类型 (2026-11-05 统一刀换装): CONTRACT_KINDS 只读元组摊成可变 {v,t} 数组, 词面与顺序照原 select */
const kindOpts = CONTRACT_KINDS.map((k) => ({ v: k, t: k }))

/** id 必须显式清空: openEdit 会把行 id 灌进 form, Object.assign 不会删键 —— 缺这行「新建」会静默改成编辑上一行 */
function emptyForm(): ContractForm {
  return {
    id: '',
    no: '', name: '', kind: '单项合同', amount: '', taxRate: '6',
    from: '', to: '', signedOn: todayText(), owner: sessionName(),
    customer: props.lockCustomerId ?? '', note: '', terms: [], files: [], projectIds: [],
    endedOn: '', endedWhy: '',
  }
}

/** 商务负责人候选 = personSource 档案域在册员工 (数据源单源刀: 项目成员/负责人按显示名挂人,
 *  吃全量在册子集); keep 兜住历史行里已不在册的名字 (种子档 沈枭雄/白慧娟/会话默认名) ——
 *  编辑一次把人清掉等于改历史归属 */
const ownerOptions = computed(() => {
  const pool = [...new Set(PERSON_ARCHIVE.map((r) => r.empName).filter(Boolean))]
  return form.owner && !pool.includes(form.owner) ? [form.owner, ...pool] : pool
})

watch(() => props.open, (v) => {
  if (!v) return
  // 人员候选换水 (数据源单源刀): 弹窗打开即拉, 静默兜底 (D4②)
  void ensurePersonBoot().catch(() => undefined)
  if (props.editing) {
    const src = JSON.parse(JSON.stringify(props.editing)) as Contract
    Object.assign(form, {
      ...src,
      // 合同 JSONB 只有 {name,size,url}: 打开时补齐七键 (url 保留), 保存边界再映射回去
      files: src.files.map((f, i) => ({
        id: f.url || `ct-${i}`, name: f.name, size: f.size, type: '', at: '', by: '', path: '', url: f.url,
      })),
    })
    editingId.value = props.editing.id
    // 比例是工作值(不落库), 打开编辑时按 计划/合同额 现算一份回显
    form.terms.forEach((t) => { t.pct = termPctFromAmount(t.plan, form.amount) })
  } else {
    Object.assign(form, emptyForm())
    editingId.value = ''
  }
})

/** 保存: 数据层按域开关分流 (实 API 整单覆盖 / 显式 mock 本地 mutate), 失败经门面必响, 成功回显照 SRC toast */
async function save(): Promise<void> {
  const okMsg = editingId.value ? '已保存' : '合同已建'
  // 保存边界映射回合同 JSONB 三键: id/at/by 是前端行键与盖章, 不落库
  const files = form.files.map((f) => ({ name: f.name, size: f.size, url: f.url ?? fileUrl(f.path) }))
  if (await submitWithToast(() => saveContract({ ...form, files, no: form.no.trim(), amount: toAmt(form.amount) }), okMsg)) emit('saved')
}

function addTerm(): void {
  form.terms.push({ node: '', due: '', plan: '', got: '0', pct: '', cond: '' })
}

/* 比例与金额是同一件事的两种写法: 改哪边就把另一边按合同额算出来 ——
   两边都让人手填一定会出现「30% / 40000」这种自己跟自己对不上的行,
   而节点合计是 AR 与开票的依据, 对不上的那一刻就说不清按哪个数收款 (口径见 biz/contracts)。 */
function onPct(t: ContractTerm): void {
  const v = termAmountFromPct(t.pct ?? '', form.amount)
  if (v !== '') t.plan = v
  else if (String(t.pct ?? '').trim() === '') t.plan = '' // 比例清空 → 计划跟着清空, 不留算出来的旧值
  // 合同额还没填: 算不出来, 原样保留人填的计划
}

function onPlan(t: ContractTerm): void {
  const v = termPctFromAmount(t.plan, form.amount)
  if (v !== '') t.pct = v
  else if (String(t.plan).trim() === '') t.pct = ''
}

/** 改合同额: 按比例填过的节点跟着走, 不然改完总额下面几行还是旧数 */
function onAmountChange(ev: Event): void {
  form.amount = toAmt((ev.target as HTMLInputElement).value)
  form.terms.forEach((t) => { if (String(t.pct ?? '').trim() !== '') onPct(t) })
}

const raw = (ev: Event): string => (ev.target as HTMLInputElement).value

/** 计划输入: 空白留白 (表示「还没定」), 其余折成数字串 */
function onPlanInput(t: ContractTerm, ev: Event): void {
  const v = raw(ev)
  t.plan = v.trim() === '' ? '' : toAmt(v)
  onPlan(t)
}

function onPctInput(t: ContractTerm, ev: Event): void {
  t.pct = raw(ev)
  onPct(t)
}

/** 节点合计与合同额的差额: 当场说出来但不拦 (分期签补充协议时确实会不一致) */
const termSum = computed(() => moneySum(form.terms.map((t) => t.plan)))
const termDiff = computed(() => Number(moneyDiff(moneySub(termSum.value, form.amount), 0)))
const pctText = (n: string | number): string => {
  const v = termPctFromAmount(n, form.amount)
  return v === '' ? '' : `（占合同额 ${v}%）`
}

/** 挂项目只列这份合同的客户名下的项目 (F129 照 SRC ContractForm projOpts): 挂了别家客户的项目,
 *  合同额算在 A 客户、项目收支记在 B 客户, 两张看板对不上 —— 客户没选时一个都不列, 先选客户 */
const projOptions = computed(() =>
  form.customer ? PROJECTS.filter((p) => p.customer === form.customer) : [],
)

/** 挂项目候选: 已被他合同占用的项灰显不可选, 词面带占用合同编号 */
const projPickOpts = computed(() => projOptions.value.map((p) => {
  const taken = projTaken(p.id)
  return {
    v: p.id,
    t: `${p.id} · ${p.name}${taken ? `（已挂在 ${taken.no} 下）` : ''}`,
    disabled: !!taken && !form.projectIds.includes(p.id),
  }
}))

/** 这个项目已经挂在别的合同下了吗 —— 返回占用合同 (显示编号), 一个项目只能挂一份合同 */
function projTaken(pid: string): Contract | undefined {
  return CONTRACTS.find((c) => c.id !== editingId.value && c.projectIds.includes(pid))
}

/** 换客户: 把不属于新客户的已挂项目摘掉 (SRC idsAfterCustChange 同语义; 已删项目的 id 留得住, 兜脏数据) */
watch(() => form.customer, (cust) => {
  if (!cust) return
  form.projectIds = form.projectIds.filter((pid) => {
    const p = PROJECTS.find((x) => x.id === pid)
    return !p || p.customer === cust
  })
})

function toAmt(v: string): string {
  const n = Number(v)
  return Number.isFinite(n) ? String(n) : '0'
}
</script>

<template>
  <Drawer
    :open="open"
    :title="editingId ? `编辑 · ${form.name}` : '新建客户合同'"
    :dirty="isDirty"
    @close="emit('close')"
  >
    <div class="pt-4">
      <div class="mt-5 grid grid-cols-2 gap-x-6 gap-y-4">
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">合同编号<span class="text-down">*</span></label>
          <input
            v-model="form.no"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">合同名称<span class="text-down">*</span></label>
          <input
            v-model="form.name"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">客户<span class="text-down">*</span></label>
          <OaSelect
            v-model="form.customer"
            class="w-full"
            size="md"
            :disabled="!!lockCustomerId"
            :options="custOptions"
            placeholder="请选择"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">类型<span class="text-down">*</span></label>
          <!-- 类型固定档关搜索, 词面照 CONTRACT_KINDS 原序 -->
          <OaSelect
            v-model="form.kind"
            class="w-full"
            size="md"
            :options="kindOpts"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">合同额（元）<span class="text-down">*</span></label>
          <input
            :value="form.amount"
            type="number"
            class="inp h-9 w-full text-[13px]"
            @change="onAmountChange"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">税率（%）</label>
          <input
            v-model="form.taxRate"
            type="number"
            min="0"
            max="100"
            class="inp h-9 w-full text-[13px]"
          >
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">签约日</label>
          <OaDateField
            v-model="form.signedOn"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">履约起</label>
          <OaDateField
            v-model="form.from"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">履约止</label>
          <OaDateField
            v-model="form.to"
            class="h-9 w-full text-[13px]"
          />
        </div>
        <div>
          <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">商务负责人</label>
          <!-- 负责人候选来自通讯录 (keep 兜历史值), 开搜索; 词面照原 select 纯名字 -->
          <OaSelect
            v-model="form.owner"
            class="w-full"
            size="md"
            :options="ownerOptions"
          />
        </div>
      </div>

      <div class="mt-6">
        <div class="text-[13px] font-bold text-ink">
          收款节点
        </div>
        <div class="mt-3 space-y-2">
          <div
            v-for="(t, i) in form.terms"
            :key="i"
            class="flex items-center gap-2"
          >
            <input
              v-model="t.node"
              placeholder="节点名称，如 预付款"
              class="inp h-9 iw-m text-[12.5px]"
            >
            <input
              :value="t.pct"
              type="number"
              placeholder="比例%"
              class="inp h-9 iw-s text-[12.5px]"
              @change="onPctInput(t, $event)"
            >
            <input
              :value="t.plan"
              type="number"
              placeholder="金额"
              class="inp h-9 iw-s text-[12.5px]"
              @change="onPlanInput(t, $event)"
            >
            <OaDateField
              v-model="t.due"
              class="h-9 iw-m text-[12.5px]"
            />
            <input
              v-model="t.cond"
              placeholder="触发条件，如 验收通过后 30 天"
              class="inp h-9 iw-m text-[12.5px]"
            >
            <button
              v-oa-tip="'删掉这个节点'"
              class="icon-btn shrink-0"
              @click="form.terms.splice(i, 1)"
            >
              <X class="h-4 w-4" />
            </button>
          </div>
        </div>
        <button
          class="btn sm mt-2"
          @click="addTerm"
        >
          <Plus class="h-3.5 w-3.5" /> 加一个节点
        </button>
        <!-- 差额当场说出来但不拦: 分期签补充协议时确实会不一致 -->
        <div
          v-if="form.terms.length"
          class="mt-2 text-[11.5px] leading-[1.7] text-ink-3"
        >
          <template v-if="Math.abs(termDiff) < 0.01">
            节点合计 <b class="text-ink">{{ money(termSum) }}</b> 元{{ pctText(termSum) }} —— 与合同额一致
          </template>
          <template v-else>
            节点合计 <b class="text-ink">{{ money(termSum) }}</b> 元{{ pctText(termSum) }}，与合同额<b class="text-down">差 {{ money(termDiff) }} 元{{ pctText(termDiff) }}</b>
          </template>
        </div>
      </div>

      <div class="mt-6">
        <div class="text-[13px] font-bold text-ink">
          挂项目
        </div>
        <MultiSelect
          v-model="form.projectIds"
          class="mt-2 w-full"
          :options="projPickOpts"
          placeholder="打字搜索项目"
          :empty-text="form.customer ? '这个客户名下还没有项目' : '尚未选择客户'"
        />
      </div>

      <div class="mt-6">
        <AttachPicker
          v-model="form.files"
          :api-on="CUSTOMERS_API_ON"
          biz="contract"
          :limit="10"
          label="电子合同"
        />
      </div>

      <div class="mt-6">
        <label class="mb-1.5 block text-[12.5px] font-semibold text-ink">备注</label>
        <OaTextarea
          v-model="form.note"
        />
      </div>
    </div>

    <template #footer>
      <div class="flex justify-end gap-2">
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          @click="save"
        >
          <Save class="h-3.5 w-3.5" /> 保存
        </button>
      </div>
    </template>
  </Drawer>
</template>
