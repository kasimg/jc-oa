<script setup lang="ts">
// 建档 / 编辑弹窗 (同表单双形态; 编辑态编号/使用部门(原公司)/类别锁定, 原站「编号贴在机器上改了就对不上」)。
// 2026-11-02 改名只改词面: org 显示词 公司 改 使用部门, dept 显示词 使用部门 改 使用区域; 键/校验/候选源全部不动。
// 2026-10-14 自 views/assets/index.vue 抽出 (A4 巨页拆分): 表单状态与提交自包含, open/editId 由父层控制。
// AS6 (oa-src 2792ce9): 是否租赁+到期时间一个日期框标签跟来源变 (库里 leaseTo/useTo 两键);
// 使用区域 (dept) <input list> + <datalist> 有候选能手打 (候选仍是报销部门名单 REIM_DEPTS, 用户裁「不改逻辑」照留)。
// 编号人工化 (2026-10-20): 新建编号必填手输 (≤32, 服务端判重), 编辑只读 —— 建档后锁定, 错了删了重录;
// AS3 自动发号预览随发号链退役删除。
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { Check, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import DictQuickAdd from '@/components/DictQuickAdd.vue'
import OaDateField from '@/components/OaDateField.vue'
import OaFormField from '@/components/OaFormField.vue'
import OaModalCard from '@/components/OaModalCard.vue'
import OaSelect from '@/components/OaSelect.vue'
import OaTextarea from '@/components/OaTextarea.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import {
  ASSET_ITEMS, ASSET_LEASES, type AssetForm, type AssetLease,
  assetDictRows, deptRows, assetDueKey, assetDueLabel, assetLease, createAsset, updateAsset,
} from '@/data/assets'
import { REIM_DEPTS } from '@/data/reimbursements'
import { PROJECTS } from '@/data/projects'
import { ensureOrgBoot } from '@/data/org'
import { dictChipText } from '@/biz/dict'
import { projOptionText } from '@/biz/proj'
import { todayText } from '@/utils/format'
import { submitWithToast } from '@/stores/toast'

const open = defineModel<boolean>('open', { default: false })
const props = defineProps<{ editId: string }>()

const formErr = ref('')
const secBasicOpen = ref(true)
const secPurchaseOpen = ref(true)
const secPlaceOpen = ref(true)
const codeInp = ref<HTMLInputElement | null>(null)
const nameInp = ref<HTMLInputElement | null>(null)
const orgInp = ref<InstanceType<typeof OaSelect> | null>(null)
const catInp = ref<InstanceType<typeof OaSelect> | null>(null)
const dueInp = ref<HTMLInputElement | null>(null)
// org 缺省 = '' (W2 换 id 面: 写死 'ZGS' 常量退役), 打开抽屉取字典首选项 id (数据里没有写死的行 id)
const EMPTY_FORM: AssetForm = { code: '', org: '', name: '', cat: '', model: '', sn: '', buyOn: todayText(), price: Number.NaN, lease: false, consumable: false, isPublic: false, leaseTo: '', useTo: '', place: '', dept: '', project: '', note: '' }
const form = reactive<AssetForm>({ ...EMPTY_FORM })
const { isDirty } = useFormDirty(form, open)

// org/cat 选项源: org = 组织树部门 (V306 字典 assetOrg 退役, 扁平化 id/name); cat = 字典轨 (CT5)
const orgOpts = computed(() => deptRows())
const catOpts = computed(() => assetDictRows('assetCat'))
/** 下拉选项 (2026-11-05 全仓统一刀换装 OaSelect): org value=部门 id 落库; cat value=行 id */
const orgSelectOpts = computed(() => orgOpts.value.map((o) => ({ v: o.id, t: o.name })))
const catSelectOpts = computed(() => catOpts.value.map((c) => ({ v: c.id, t: dictChipText({ label: c.name, code: c.code }) })))
const leaseOpts = ASSET_LEASES.map((k) => ({ v: k, t: k }))
const consumableOpts = [
  { v: '否', t: '否' },
  { v: '是', t: '是' },
]
const publicOpts = [
  { v: '否', t: '否' },
  { v: '是', t: '是' },
]
/** 使用项目选项 (通用单选下拉 OaSelect): 空值槽 = 公共设备不进项目毛利, 标签照原 select 词面 id · 名称 */
const projOpts = computed(() => [
  { v: '', t: '（公共设备，不进项目毛利）' },
  ...PROJECTS.map((p) => ({ v: p.id, t: projOptionText(p) })),
])
// 使用区域候选: 主数据给了就先挑, 手打一个没有的也收 (AS6 放开手打; keep 兜历史行已撤销值)
const deptPool = computed(() => (form.dept && !REIM_DEPTS.includes(form.dept) ? [form.dept, ...REIM_DEPTS] : [...REIM_DEPTS]))

// 界面上只有**一个**「到期时间」日期框: 标签与落库键跟「是否租赁」走 (AS6, 口径见 data/assets.ts)
const formLease = computed<AssetLease>(() => assetLease(form))
const dueKey = computed(() => assetDueKey(formLease.value))
const dueLabel = computed(() => assetDueLabel(formLease.value))
const due = computed({
  get: () => form[dueKey.value],
  set: (v: string) => { form[dueKey.value] = v },
})

const basicErrCount = computed(() => (['code', 'codeLong', 'name', 'org', 'cat'].includes(formErr.value) ? 1 : 0))
const purchaseErrCount = computed(() => (formErr.value === 'due' ? 1 : 0))
const firstErrText = computed(() => {
  switch (formErr.value) {
    case 'code': return '编号必填'
    case 'codeLong': return '编号不能超过 32 个字符'
    case 'name': return '名称必填'
    case 'org': return '请选择使用部门'
    case 'cat': return '请选择资产类别'
    case 'due': return `${dueLabel.value}必填`
    default: return ''
  }
})

/** 换「是否租赁」时把已填的日期挪到对应键上 —— 不然切一下标签, 刚填的日期就凭空消失了 */
function setLease(v: string): void {
  const from = assetDueKey(formLease.value)
  const to = assetDueKey(v === '租赁' ? '租赁' : '购买')
  if (from !== to) {
    form[to] = form[from]
    form[from] = ''
  }
  form.lease = v === '租赁'
}

/** 是否易耗品 (OaSelect 回传 string 词面): 照原 select @change 的布尔换算 */
function setConsumable(v: string): void {
  form.consumable = v === '是'
}

/** 是否公共 (V330 纯性质标记: 空调/会议室电视等公用设施, 与权限无关) */
function setPublic(v: string): void {
  form.isPublic = v === '是'
}

watch(open, (o) => {
  if (!o) return
  formErr.value = ''
  secBasicOpen.value = true
  secPurchaseOpen.value = true
  secPlaceOpen.value = true
  void ensureOrgBoot().catch(() => {}) // 使用部门候选吃组织树 (真轨页面已 boot, 此处兜底直开弹窗场景)
  const a = props.editId ? ASSET_ITEMS.find((x) => x.id === props.editId) : undefined
  if (a) {
    // 编辑态回填行值原样 (org/cat 现为部门/字典 id, 命中下拉; 未命中存量是中文名/空串, 下拉显示空白 ——
    // 与读兼容同语义, 不炸不洗); org/cat 编辑态可改 (V306 部门改引组织树 + 切片3 后端解锁编辑分支);
    // 编号恒只读显 editId
    Object.assign(form, { code: a.id, org: a.org, name: a.name, cat: a.cat, model: a.model, sn: a.sn, buyOn: a.buyOn, price: a.price, lease: assetLease(a) === '租赁', consumable: a.consumable, isPublic: a.isPublic, leaseTo: a.leaseTo, useTo: a.useTo, place: a.place, dept: a.dept, project: a.project, note: a.note })
  } else {
    Object.assign(form, EMPTY_FORM, { buyOn: todayText(), org: orgOpts.value[0]?.id ?? '' })
  }
})

/** 快捷新增回填 (CT4 先例, T3): keyed 落库面是行 id —— added 二参(手填标识)换算新行 id 后选中;
 *  新行无历史引用, 选中无害; 找不到或 id 还没发下来就不动原选择 */
function onCatAdded(_name: string, code?: string): void {
  const hit = catOpts.value.find((c) => c.code === code && c.id)
  if (hit) form.cat = hit.id
}

async function submitForm(): Promise<void> {
  const price = Number(form.price) || 0
  // 校验逐字照 SRC Assets.vue:155,164-165 —— 名称两形态共用, 使用部门(org)/类别/编号校验只在新建态
  // (编辑态锁定; 编号建档后不可改, 后端对编辑分支传 code 也忽略);
  // 编号人工化 (2026-10-20): 新建编号必填、≤32 (列宽同源), 重复由服务端判 (AST-0025 原句折 toast);
  // AS6: 到期时间新建必填、存量编辑不追补 (老资产当初没这一栏, 改个型号不该被卡住)
  // 走查反馈: 校验错误落字段旁红字并自动展开聚焦第一个错字段, 写失败走全局 toast
  const code = form.code.trim()
  const badCode = !props.editId && !code
  const badCodeLong = !props.editId && code.length > 32
  const badName = !form.name.trim()
  const badOrg = !props.editId && !orgOpts.value.some((o) => o.id === form.org)
  const badCat = !props.editId && !catOpts.value.some((c) => c.id === form.cat)
  const badDue = !props.editId && !form[dueKey.value].trim()
  // formErr 存错字段键, 文案在字段旁各写各的
  formErr.value = badCode ? 'code' : badCodeLong ? 'codeLong' : badName ? 'name' : badOrg ? 'org' : badCat ? 'cat' : badDue ? 'due' : ''
  if (formErr.value) {
    if (basicErrCount.value) secBasicOpen.value = true
    if (purchaseErrCount.value) secPurchaseOpen.value = true
    nextTick(() => (badCode || badCodeLong ? codeInp : badName ? nameInp : badOrg ? orgInp : badCat ? catInp : dueInp).value?.focus())
    return
  }
  // 服务端原句 (AST-0001~0006, 编号三闸 0023~0025) 由门面弹出; 成功回执 + 关窗
  // 编辑分支 org/cat: 命中候选 (部门/字典 id) 才回传 (允许改), 未命中存量 (中文名/空串) 回传空串保留库内旧值 (断链修后端同口径)
  const editOrg = orgOpts.value.some((o) => o.id === form.org) ? form.org : ''
  const editCat = catOpts.value.some((c) => c.id === form.cat) ? form.cat : ''
  if (await submitWithToast(() => (props.editId
    ? updateAsset(props.editId, { name: form.name, org: editOrg, cat: editCat, model: form.model, sn: form.sn, buyOn: form.buyOn, price, lease: form.lease, consumable: form.consumable, isPublic: form.isPublic, leaseTo: form.leaseTo, useTo: form.useTo, place: form.place, dept: form.dept, project: form.project, note: form.note })
    : createAsset({ ...form, code, price })), props.editId ? '资产已保存' : '资产已建档')) open.value = false
}
</script>

<template>
  <Drawer
    :open="open"
    module="admin"
    :title="editId ? `编辑 · ${editId}` : '资产建档'"
    :dirty="isDirty"
    @close="open = false"
  >
    <OaModalCard
      v-model:expanded="secBasicOpen"
      title="基本信息"
      :error-count="basicErrCount"
    >
      <div class="grid grid-cols-1 gap-x-5 gap-y-3.5 sm:grid-cols-2">
        <OaFormField
          label="资产编号"
          :required="!editId"
          :error="formErr === 'code' ? '编号必填' : formErr === 'codeLong' ? '编号不能超过 32 个字符' : ''"
        >
          <input
            v-if="editId"
            :value="editId"
            disabled
            class="inp h-9 w-full text-[13px]"
          >
          <input
            v-else
            ref="codeInp"
            v-model="form.code"
            placeholder="自拟编号，如 ZGS-0001"
            class="inp h-9 w-full text-[13px]"
            data-test="asset-code-input"
          >
        </OaFormField>
        <OaFormField
          label="使用部门"
          required
          :error="formErr === 'org' ? '请选择使用部门' : ''"
        >
          <OaSelect
            ref="orgInp"
            v-model="form.org"
            class="w-full"
            size="md"
            :options="orgSelectOpts"
            placeholder="请选择"
          />
        </OaFormField>
        <OaFormField
          label="名称"
          required
          :error="formErr === 'name' ? '名称必填' : ''"
        >
          <input
            ref="nameInp"
            v-model="form.name"
            placeholder="如「MacBook Pro 14 寸」"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="资产类别"
          required
          :error="formErr === 'cat' ? '请选择资产类别' : ''"
        >
          <OaSelect
            ref="catInp"
            v-model="form.cat"
            class="w-full"
            size="md"
            :disabled="!!editId"
            :options="catSelectOpts"
            placeholder="请选择"
          />
          <DictQuickAdd
            v-if="!editId"
            code="assetCat"
            @added="onCatAdded"
          />
        </OaFormField>
        <OaFormField label="型号">
          <input
            v-model="form.model"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="序列号 SN">
          <input
            v-model="form.sn"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secPurchaseOpen"
      title="购置与租期"
      :error-count="purchaseErrCount"
    >
      <div class="grid grid-cols-1 gap-x-5 gap-y-3.5 sm:grid-cols-2">
        <OaFormField label="购入日期">
          <OaDateField
            v-model="form.buyOn"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
        <OaFormField label="价格（元）">
          <input
            v-model.number="form.price"
            type="number"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField
          label="是否租赁"
          required
        >
          <OaSelect
            :model-value="assetLease(form)"
            class="w-full"
            size="md"
            :options="leaseOpts"
            @update:model-value="setLease"
          />
        </OaFormField>
        <OaFormField
          :label="dueLabel"
          :required="!editId"
          :error="formErr === 'due' ? `${dueLabel}必填` : ''"
        >
          <OaDateField
            ref="dueInp"
            v-model="due"
            class="h-9 w-full text-[13px]"
          />
        </OaFormField>
      </div>
    </OaModalCard>

    <OaModalCard
      v-model:expanded="secPlaceOpen"
      title="存放与归属"
    >
      <div class="grid grid-cols-1 gap-x-5 gap-y-3.5 sm:grid-cols-2">
        <OaFormField label="存放地">
          <input
            v-model="form.place"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="使用区域">
          <input
            v-model="form.dept"
            list="asset-dept-pool"
            autocomplete="off"
            placeholder="（不限区域）"
            class="inp h-9 w-full text-[13px]"
          >
        </OaFormField>
        <OaFormField label="使用项目">
          <OaSelect
            v-model="form.project"
            class="w-full"
            size="md"
            :options="projOpts"
            placeholder="（公共设备，不进项目毛利）"
          />
        </OaFormField>
        <OaFormField label="是否易耗品">
          <OaSelect
            class="w-full"
            size="md"
            :options="consumableOpts"
            :model-value="form.consumable ? '是' : '否'"
            data-test="asset-consumable-select"
            @update:model-value="setConsumable"
          />
        </OaFormField>
        <OaFormField label="是否公共">
          <OaSelect
            class="w-full"
            size="md"
            :options="publicOpts"
            :model-value="form.isPublic ? '是' : '否'"
            data-test="asset-public-select"
            @update:model-value="setPublic"
          />
        </OaFormField>
        <OaFormField
          label="备注"
          span="full"
        >
          <OaTextarea v-model="form.note" />
        </OaFormField>
      </div>
    </OaModalCard>

    <datalist id="asset-dept-pool">
      <option
        v-for="d in deptPool"
        :key="d"
        :value="d"
      />
    </datalist>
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
          @click="submitForm"
        >
          <Check class="h-3.5 w-3.5" /> 确定
        </button>
      </div>
    </template>
    <template
      v-if="firstErrText"
      #footer-hint
    >
      <span class="text-down">{{ firstErrText }}</span>
    </template>
  </Drawer>
</template>
