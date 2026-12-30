<script setup lang="ts">
// 供应商主档编辑抽屉 — 自 src/views/supplier/index.vue 抽出为独立组件 (F139)：
// 门户首页「材料到期」点一项要**就地**打开它（不再跳去资料页），与详情页共用同一份表单；
// SRC 对应物 web/src/components/SupplierForm.vue 本就是独立 Drawer。
// forSupplier=false = 商务直改（直接生效+留痕）；true = 提交变更申请（供应商发起 → 我方确认）。
import { computed, nextTick, ref } from 'vue'
import { Download, Eye, FileText, Info, Save, Send, X } from 'lucide-vue-next'
import Drawer from '@/components/Drawer.vue'
import OaSelect from '@/components/OaSelect.vue'
import SupplierOcrFillButton from '@/components/SupplierOcrFillButton.vue'
import SupplierAgreementFields from '@/components/SupplierAgreementFields.vue'
import SupplierAccountFields from '@/components/SupplierAccountFields.vue'
import { useFormDirty } from '@/composables/useFormDirty'
import { toast } from '@/stores/toast'
import { uploadAttach } from '@/data/attach'
import { isSupplierFieldHidden } from '@/data/supStore'
import type { OcrDocType, OcrExtractResult, UploadMeta } from '@/biz/attach'
import { normalizeDigits } from '@/biz/validators'
import { MAX_FILE_MB } from '@/utils/file'
import {
  BOOL_KEYS,
  DATE_KEYS,
  FIELD_LABELS,
  FORM_ROWS,
  ID_TYPE_OPTIONS,
  NUM_KEYS,
  SUP_API_ON,
  SUP_FILE_GROUPS,
  SUP_SECTIONS,
  draftErrs,
  fieldShown,
  idCardBackShown,
  clearSupplierDraft,
  loadSupplierDraft,
  saveSupplier,
  saveSupplierDraft,
  submitChangeReq,
  supCatOptions,
  type DraftErr,
  type SupEditDraft,
  type SupFieldRow,
  type SupFileKey,
  type SupSection,
  type Supplier,
  type SupplierAgreement,
  type SupplierAccount,
  type SupplierContact,
  type SupplierFile,
} from '@/data/suppliers'
import { fetchSupplierDraft } from '@/data/supplierDraft'
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';
import { fileSizeOfKb } from '@/utils/format'
import { downloadLink, previewLink } from '@/biz/preview'

const props = defineProps<{ s: Supplier, forSupplier?: boolean }>()
const emit = defineEmits<{ close: [], saved: [] }>()
const isSupplier = !!props.forSupplier

const draft = ref<Record<string, string>>({})
const draftContacts = ref<SupplierContact[]>([])
const draftAgreements = ref<SupplierAgreement[]>([])
const draftAccounts = ref<SupplierAccount[]>([])
// 下拉换装 OaSelect (2026-11-05 全仓统一刀): 固定词面全部关搜索; type/cat/taxRate/idType 头部
// 空值槽词面照原「（未填）」(可选回空串, 校验判据不动), bool 档值域仍是 'true'/'false' 词面串
const boolOpts = [
  { v: 'true', t: '是' },
  { v: 'false', t: '否' },
]
const supTypeOpts = [{ v: '', t: '（未填）' }, { v: '企业', t: '企业' }, { v: '个人', t: '个人' }]
// 团队分类走字典 teamCat (字典页加项即生效); 现档值不在字典里时由 supCatOptions 兜底补进选项
const supCatOpts = computed(() => supCatOptions(draft.value.cat))
const taxRateOpts = [
  { v: '', t: '（未填）' },
  { v: '13%', t: '13%' },
  { v: '9%', t: '9%' },
  { v: '6%', t: '6%' },
  { v: '3%', t: '3%' },
  { v: '1%', t: '1%' },
]
const idTypeOpts = [{ v: '', t: '（未填）' }, ...ID_TYPE_OPTIONS.map((t) => ({ v: t, t }))]
// 联系人对接角色固定三档; 选「主对接人」联动 main 照原 @change 口径挂 update 事件
const contactRoleOpts = ['主对接人', '备用对接人', '普通联系人']
function onContactRole(c: SupplierContact, v: string): void {
  c.main = v === '主对接人'
}
/**
 * 六组附件草稿 (F104)。打开抽屉时按现档整组拷一份，提交时**六组全带** ——
 * 后端 rewriteFiles 是「整组删了重写」，缺一个键就是抹掉那一组，不是「这组不改动」。
 */
const draftFiles = ref<Record<SupFileKey, SupplierFile[]>>({} as Record<SupFileKey, SupplierFile[]>)
const { isDirty, refill } = useFormDirty(
  () => ({ draft: draft.value, contacts: draftContacts.value, accounts: draftAccounts.value, agreements: draftAgreements.value, files: draftFiles.value }),
  true,
)

function seedFiles(s: Supplier): Record<SupFileKey, SupplierFile[]> {
  const out = {} as Record<SupFileKey, SupplierFile[]>
  for (const g of SUP_FILE_GROUPS) out[g.k] = s[g.k].map((f) => ({ ...f }))
  return out
}

/**
 * 选文件即上传 (L11 接真): 真实体走 /file/upload (biz=supplier) 拿落盘 path, 六组随提交进
 * change-submit 快照、商务确认后落 sup_file.path; 失败走 toast 当堂可重选, 不落无 path 的假行。
 * mock 轨 uploadAttach 不发请求、path 空串, 与接真前的旧语义一致。
 * size 按 KB 上送：后端 SupplierProfileRequest.FileItem 注明「size 为 KB」，落库 ×1024、读回 ÷1024，
 * 资质附件页签拿到的数与抽屉里是同一个。
 */
/** 多文件顺序传进度 (FX8): 空串=闲, '2/5'=正在传第 2 个, 六组按钮共用一枚(同一时刻只在一组里传) */
const upProg = ref('')
async function pickSupFile(k: SupFileKey, ev: Event): Promise<void> {
  const input = ev.target as HTMLInputElement
  const picked = [...(input.files ?? [])]
  input.value = '' // 允许连着选同一个文件
  for (const [i, f] of picked.entries()) {
    upProg.value = `${i + 1}/${picked.length}`
    try {
      const meta = await uploadAttach(SUP_API_ON, 'supplier', f)
      draftFiles.value[k].push({ name: meta.name || f.name, size: Math.round(meta.size / 1024), path: meta.path })
    } catch (e) {
      toast(e instanceof Error ? e.message : `「${f.name}」上传失败，请重试`, 'err')
    }
  }
  upProg.value = ''
}

// —— 识别填表 (2026-10-30 OCR 刀; 同日分区重构把按钮下放到营业执照/法人信息两区) ——
// 每枚按钮 = 选图 → 上传挂附件组 → 识别 → 回填高亮, 与「添加附件」互不强制 (OCR 可选);
// 商务直改与供应商侧两形态都给 —— 直改形态提交不带附件组, 识别图会留在盘上成无主件
// (与「上传后又移除」同类, 已容忍的现状); mock 轨 (SUP_API_ON=false) 无后端识别口, 按钮整条摘掉。
/** OCR 按钮 × 附件组 × 分区的静态接线 (docType 与后端 OcrConstants 逐字一致) */
const OCR_BUTTONS: { type: OcrDocType, label: string, group: SupFileKey }[] = [
  { type: 'business-license', label: '识别营业执照', group: 'licenseFiles' },
  { type: 'legal-id-front', label: '识别法人身份证·人像面', group: 'legalIdFrontFiles' },
  { type: 'legal-id-back', label: '识别法人身份证·国徽面', group: 'legalIdBackFiles' },
]
/** 区内要亮的 OCR 按钮: 团队类型没选整条不亮 —— 回填目标列随类型分支, 空档识别值会落进隐藏列
 *  (2026-10-30 补刀); 国徽面随证件类型显隐, 与背面附件格同判 */
function secOcr(sec: SupSection): typeof OCR_BUTTONS {
  if (!(draft.value.type ?? '')) return []
  return OCR_BUTTONS.filter((b) =>
    sec.ocr?.includes(b.type) && (b.type !== 'legal-id-back' || idCardBackShown(draft.value.idType ?? '')),
  )
}
/** 区内真正渲染的标量行: 分区键 ∩ 当前团队类型显隐 ∩ 后端字段 ACL 未隐藏 */
function secRows(sec: SupSection): SupFieldRow[] {
  const keys = new Set(sec.keys)
  return FORM_ROWS.filter((f) => keys.has(String(f.k)) && fieldShown(f, draft.value.type ?? '') && !isSupplierFieldHidden(String(f.k)))
}

/** 区内附件组元数据 (仅供应商形态渲染) */
function secFiles(sec: SupSection): typeof SUP_FILE_GROUPS {
  const keys = new Set(sec.files ?? [])
  return SUP_FILE_GROUPS.filter((g) => keys.has(g.k))
}

/** 整行铺满两列的字段: 名称与两个地址 (地址串长, 半列放不下) */
const FULL_SPANS = new Set(['name', 'regAddr', 'addrDetail'])

/** 识别回执挂进对应附件组 (size 元数据按抽屉口径转 KB; 口径见 pickSupFile 注释) */
function attachOcrFile(group: SupFileKey, meta: UploadMeta): void {
  draftFiles.value[group].push({ name: meta.name, size: Math.round(meta.size / 1024), path: meta.path })
}

/** 回填高亮键集 (识别是显式动作, 非空建议值直接覆盖草稿; 提交/重开抽屉自然重置) */
const ocrKeys = ref<Set<string>>(new Set())

/** 识别结果收尾: 只认表单声明的键, 非空才覆盖; 成功/缺口 toast 在这里弹 (域文案不出组件)。
 *  键随显隐分支镜像: 解析器只回法人列键, 个人档可见的是 idNo/idExp, 照写法人键会落进隐藏列
 *  (个人档没有「法人姓名」格, legal 不回填; 缺口提示同路过镜像)。
 *  三条联动回填: ① 执照「住所」整串 → 详细地址同值 (共识 Q1: 两框各自可改, 重跑以新识别为准);
 *  ② 识别出证件号 (镜像后含 idNo) → 证件类型自动置「身份证」, 免得选着护照却被按身份证校验卡住。 */
function onOcrDone(out: OcrExtractResult): void {
  const known = new Set(FORM_ROWS.map((r) => String(r.k)))
  const person = (draft.value.type ?? '') !== '企业'
  const keyOf = (k: string): string =>
    person ? (k === 'legalIdNo' ? 'idNo' : k === 'legalIdExp' ? 'idExp' : k) : k
  const applied: string[] = []
  for (const [k, v] of Object.entries(out.fields)) {
    if (person && k === 'legal') continue
    const key = keyOf(k)
    if (isSupplierFieldHidden(key)) continue
    if (known.has(key) && v !== '') {
      draft.value[key] = v
      applied.push(key)
    }
  }
  if (applied.includes('regAddr')) {
    draft.value.addrDetail = draft.value.regAddr ?? ''
    applied.push('addrDetail')
  }
  if (applied.some((k) => k === 'legalIdNo' || k === 'idNo') && draft.value.idType !== '身份证') {
    draft.value.idType = '身份证'
    applied.push('idType')
  }
  ocrKeys.value = new Set(applied)
  const missNames = out.missing
    .filter((k) => !(person && k === 'legal'))
    .filter((k) => !isSupplierFieldHidden(keyOf(k)))
    .map((k) => FIELD_LABELS[keyOf(k)] ?? keyOf(k))
  if (!applied.length) {
    toast('没认出可回填的字段，换张更清晰的图或直接手填', 'warn')
  } else if (missNames.length) {
    toast(`已识别回填 ${applied.length} 项；没认出来的请手填：${missNames.join('、')}`, 'warn')
  } else {
    toast(`已识别回填 ${applied.length} 项，请逐项核对后提交`, 'ok')
  }
}

function seedAccounts(list: SupplierAccount[]): SupplierAccount[] {
  if (!list.length) {
    return [{ bank: '', bankNo: '', acct: '', holder: '', def: true, remark: '' }]
  }
  const copy = list.map((a) => ({
    ...(a.id ? { id: a.id } : {}),
    bank: a.bank,
    bankNo: a.bankNo,
    acct: a.acct,
    holder: a.holder,
    def: !!a.def,
    remark: a.remark ?? '',
    ...(a.boundBills?.length ? { boundBills: [...a.boundBills] } : {}),
  }))
  if (!copy.some((a) => a.def) && copy[0]) copy[0].def = true
  return copy
}

/** 草稿整份回填 (draft 优先于主档种子): 标量叠在种子上, 联系人 / 账户 / 附件组整组替换 —— 附件引用原样带回 = 已传的件不丢 */
function applyDraft(seed: Record<string, string>, saved: SupEditDraft): void {
  draft.value = { ...seed, ...saved.scalars }
  draftContacts.value = saved.contacts.map((c) => ({ ...c }))
  if (isSupplier && Array.isArray(saved.agreements)) {
    const current = props.s.agreements ?? []
    const rows = saved.agreements.map((a) => {
      const original = current.find((r) => r.id === a.id)
      if (!original?.boundBills?.length) return { ...a }
      return { ...a, agreementNo: original.agreementNo, signedOn: original.signedOn || a.signedOn }
    })
    draftAgreements.value = [...rows, ...current.filter((a) => a.boundBills?.length && !rows.some((r) => r.id === a.id)).map((a) => ({ ...a }))]
  }
  if (saved.accounts.length) {
    // 保留现档最新的 boundBills 占用状态（防草稿旧快照丢失锁定态）
    const boundById = new Map(props.s.accounts.filter((x) => x.id).map((x) => [x.id!, x.boundBills]))
    draftAccounts.value = seedAccounts(saved.accounts).map((a) => {
      const latestBound = a.id ? boundById.get(a.id) : undefined
      return latestBound?.length ? { ...a, boundBills: [...latestBound] } : a
    })
  }
  for (const g of SUP_FILE_GROUPS) {
    const list = saved.files?.[g.k]
    if (list) draftFiles.value[g.k] = list.map((f) => ({ ...f }))
  }
  toast('已恢复未提交的草稿')
}

// 挂载即按现档种草稿（原 openEdit 的种子段）：组件由父级 v-if 控制，出现即已填好
{
  const s = props.s
  const d: Record<string, string> = {}
  for (const row of FORM_ROWS) {
    const raw = s[row.k]
    // revShare 读侧直出带 % (pctText)，number 控件吃纯数字串 —— 种子时剥掉，提交走 parsePct 同一解析
    d[row.k as string] = typeof raw === 'boolean'
      ? String(raw)
      : row.k === 'revShare' ? String(raw ?? '').replace(/%$/, '') : String(raw ?? '')
  }
  draft.value = d
  // 至少两位 —— 建档时就把两行摆出来，不让人以为填一位就够了 (SRC SupplierForm.vue:59-63)
  const cs = s.contacts.map((c) => ({ ...c, role: c.role || (c.main ? '主对接人' : '普通联系人') }))
  while (cs.length < 2) cs.push({ name: '', title: '', phone: '', email: '', wechat: '', role: cs.length ? '备用对接人' : '主对接人', main: cs.length === 0 })
  draftContacts.value = cs
  draftAgreements.value = (s.agreements ?? []).map((a) => ({ ...a }))
  draftAccounts.value = seedAccounts(s.accounts)
  draftFiles.value = seedFiles(s)
  // 丙4: 有未提交草稿则整份回填（draft 优先于主档种子）—— 本地 (localStorage) 优先
  const saved = loadSupplierDraft(s.id)
  if (saved) {
    applyDraft(d, saved)
  } else if (isSupplier) {
    // B6b (2026-11-07): 本地没有 (换设备 / 清缓存) 再向服务端副本要 —— 读口只认供应商会话自己的档,
    // 商务直改形态不发; 回来之前人已动过表单就不覆盖 (挂载到返回之间的输入以人为准)
    const seeded = JSON.stringify(buildDraft(s))
    void fetchSupplierDraft(s.id).then((remote) => {
      if (remote && JSON.stringify(buildDraft(s)) === seeded) refill(() => applyDraft(d, remote))
    })
  }
}

/**
 * 抽屉里那段警示分两支 (SRC SupplierForm.vue:128-131)：第一次填要说清「确认之前这家不进候选、
 * 不能被加进项目、不参与结算」——这是甲方拿它当闸门的依据；后续变更只说「不会立即生效」。
 */
const isFirstFill = computed(() => isSupplier && props.s.status === SUPPLIER_STATES.pending)

/** 表单收拢成数据层入参: supplier 形态带联系人/唯一账户编辑值, admin 形态带现档原值(不改动) */
function buildDraft(s: Supplier): SupEditDraft {
  return {
    scalars: { ...draft.value },
    contacts: isSupplier ? draftContacts.value : s.contacts,
    ...(isSupplier ? {
      agreements: draftAgreements.value.map((a) => ({
        id: a.id,
        agreementNo: a.agreementNo.trim(),
        signedOn: a.signedOn,
        remark: (a.remark ?? '').trim(),
        def: a.def,
      })),
    } : {}),
    accounts: isSupplier
      ? draftAccounts.value.map((a) => ({
          ...(a.id ? { id: a.id } : {}),
          bank: a.bank.trim(),
          // 粘贴容错: 行号/账号出口洗净全角数字与不可见字符, 校验与上送同一份值
          bankNo: normalizeDigits(a.bankNo),
          acct: normalizeDigits(a.acct),
          holder: a.holder.trim(),
          def: !!a.def,
          remark: (a.remark ?? '').trim(),
        }))
      : s.accounts,
    // 附件只随门户那条路走：后端 /save 的快照不列六组（传了也忽略），只有 /change-submit 会整组重写并出 diff
    ...(isSupplier ? { files: { ...draftFiles.value } } : {}),
  }
}

const saving = ref(false)
/** 提交拦截的红字落点 (T1 完全体): 出错字段键 → 文案, 提交一次全亮; 键语义见数据层 DraftErr
 *  (标量=字段名 / 行级=contacts.0.phone 式 / 段级=contacts·accounts 落段标题下)。 */
const errMap = ref<Record<string, string>>({})
/** 输入冒泡清扫: 事件目标往上找最近的 [data-errkey], 只摘自己那一格的红字 (不再「改任意字段清全部」) */
function sweepErr(ev: Event): void {
  const box = ev.target instanceof HTMLElement ? ev.target.closest('[data-errkey]') : null
  const k = box?.getAttribute('data-errkey')
  if (k && errMap.value[k] !== undefined) {
    const next = { ...errMap.value }
    delete next[k]
    errMap.value = next
  }
}
/** 滚动+聚焦首个有落点的错字段 (scrollIntoView smooth 居中, kbfiles data 属性先例同款) —— 关闭 T1
 *  挂账「滚动外字段聚焦落点未自动验证」。select/radio 组与段级红字没有单一可聚焦控件, 降级只滚动。 */
function revealFirstErr(errs: DraftErr[]): void {
  for (const e of errs) {
    const el = document.querySelector(`[data-errkey="${CSS.escape(e.k)}"]`)
    if (!el) continue
    el.scrollIntoView({ behavior: 'smooth', block: 'center' })
    const focusable = el.matches('input, select, textarea') ? el : el.querySelector('input, select, textarea')
    if (focusable instanceof HTMLElement) focusable.focus({ preventScroll: true })
    return
  }
}

async function saveEdit(): Promise<void> {
  const s = props.s
  if (saving.value) return
  // 校验单源在数据层 (SRC biz/supplierEdit.js 三段)：视图这一遍只为把错误落在抽屉里，
  // 写函数内部还会再查一遍兜住绕过 UI 的调用。T1 完全体: 红字一次全亮 + toast 报首条 + 滚动聚焦首错
  const errs = draftErrs(s.id, buildDraft(s), isSupplier)
  if (errs.length) {
    errMap.value = Object.fromEntries(errs.map((e) => [e.k, e.msg]))
    const first = errs[0] ?? { k: '', msg: '' }
    toast(errs.length > 1 ? `共 ${errs.length} 处：${first.msg}` : first.msg, 'err')
    void nextTick(() => revealFirstErr(errs))
    return
  }
  saving.value = true
  try {
    if (isSupplier) await submitChangeReq(s.id, buildDraft(s))
    else await saveSupplier(s.id, buildDraft(s))
    // 丙4: 提交生效即清草稿 (后端同事务清 draft_payload; 本地这份不删就会下次打开拿旧草稿盖新档)
    clearSupplierDraft(s.id)
    // AP2: 供应商侧提交成功要有回音；商务直改照旧静默关抽屉（主站惯例，不加提示）
    if (isSupplier) toast('已提交，等待我方确认')
    emit('saved')
    emit('close')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    saving.value = false
  }
}

/**
 * 保存草稿 (丙4): 不走任何校验 —— 草稿的意义就是没填完的东西也有处落 (后端 draft-save 同口径跳闸)。
 * 两形态 (供应商/商务直改) 都可存; 附件引用原样带上 = 已传的件不丢。
 */
const draftSaving = ref(false)
async function saveDraft(): Promise<void> {
  if (draftSaving.value) return
  draftSaving.value = true
  try {
    await saveSupplierDraft(props.s.id, buildDraft(props.s))
    toast('草稿已保存，下次打开自动恢复')
  } catch (e) {
    toast(e instanceof Error ? e.message : String(e), 'err')
  } finally {
    draftSaving.value = false
  }
}

function addContact(): void {
  draftContacts.value.push({ name: '', title: '', phone: '', email: '', wechat: '', role: '普通联系人', main: false })
}

/** 移除到只剩 2 位时不给移 (SRC delContact：弹一句而不是一直把按钮disabled掉 —— 让人知道上限在哪) */
function delContact(i: number): void {
  if (draftContacts.value.length <= 2) {
    toast('至少保留 2 位联系人', 'err')
    return
  }
  draftContacts.value.splice(i, 1)
}

/** 草稿附件口径与主档一致 = KB (pickSupFile 已把本地 File.size ÷1024 归一), 大小展示走 utils/format 的 fileSizeOfKb 单源 */
</script>

<template>
  <!-- Z4: 自绘壳收编通用 Drawer —— 异体头(16px+border-b+px-6)照 Z3 suppliers 口径统一进壳 20px 系,
       面板级滚动随壳原生不造内滚层 -->
  <Drawer
    :open="true"
    size="sm"
    :title="isSupplier ? (isFirstFill ? '完善供应商信息' : '提交信息变更申请') : '编辑主档（商务直改）'"
    :dirty="isDirty"
    :busy="saving || draftSaving"
    @close="emit('close')"
  >
    <!-- 原 px-6 py-5: px 随壳 px-8, 顶距 pt-5 照 Z3 suppliers 口径保留, 底距随壳 pb-6 -->
    <div
      class="pt-5"
      @input="sweepErr"
      @change="sweepErr"
    >
      <!-- 首填警示 (F104, SRC SupplierForm.vue:128-131)：两支按「是不是第一次填」分，措辞照抄 ——
             「不进候选 / 不可入项目 / 不参与结算」是甲方拿这条状态当闸门的依据，不是装饰文案 -->
      <div
        v-if="isSupplier"
        class="mb-4 flex gap-[10px] rounded-[10px] bg-accent-soft px-4 py-3 text-[12.5px] leading-[1.7] text-ink-2"
      >
        <Info class="mt-[3px] h-4 w-4 shrink-0 text-accent" />
        <div>
          单个不超过 {{ MAX_FILE_MB }}MB · 支持 pdf / jpg / png
        </div>
      </div>
      <!-- 分区渲染 (2026-10-30 分区重构): SUP_SECTIONS 单源, 首区无上边线。有附件的区域附件与
           OCR 同区、上传与识别互不强制 (OCR 可选); 联系人/收款账户两 bespoke 区在下方手写 -->
      <div
        v-for="(sec, si) in SUP_SECTIONS"
        :key="sec.title"
        :class="si === 0 ? '' : 'mt-6 border-t border-line pt-4'"
      >
        <div class="text-[13.5px] font-bold">
          {{ sec.title }}
        </div>
        <!-- 区内 OCR 按钮: 商务直改与供应商侧两形态都给; mock 轨无后端识别口整条摘掉;
             国徽面入口随证件类型显隐 (idCardBackShown, 与背面附件格同判) -->
        <div
          v-if="SUP_API_ON && secOcr(sec).length"
          class="mt-2 flex flex-wrap items-center gap-2"
        >
          <SupplierOcrFillButton
            v-for="b in secOcr(sec)"
            :key="b.type"
            :doc-type="b.type"
            :label="b.label"
            @attached="(f) => attachOcrFile(b.group, f)"
            @done="onOcrDone"
          />
        </div>
        <div
          v-if="secRows(sec).length"
          class="mt-2.5 grid gap-x-4 gap-y-3.5 sm:grid-cols-2"
        >
          <template
            v-for="f in secRows(sec)"
            :key="f.k"
          >
            <div
              :class="FULL_SPANS.has(String(f.k)) ? 'sm:col-span-2' : ''"
              :data-errkey="String(f.k)"
            >
              <label class="text-[12px] font-semibold text-ink-2">
                {{ f.label }}<template v-if="f.unit">（{{ f.unit }}）</template>
                <span
                  v-if="f.req"
                  class="text-down"
                >*</span>
              </label>
              <!-- 是/否两档, 值域 'true'/'false' 词面串与 draft 存储同型 -->
              <OaSelect
                v-if="BOOL_KEYS.has(String(f.k))"
                v-model="draft[String(f.k)]"
                class="mt-1 w-full"
                size="sm"
                :options="boolOpts"
              />
              <OaSelect
                v-else-if="f.k === 'type'"
                v-model="draft.type"
                class="mt-1 w-full"
                size="sm"
                :options="supTypeOpts"
              />
              <OaSelect
                v-else-if="f.k === 'cat'"
                v-model="draft.cat"
                class="mt-1 w-full"
                size="sm"
                :options="supCatOpts"
              />
              <!-- 乙2: 税点五选 (DB CHECK V9 同款)。value 存读侧直出的 "6%" 形态 ——
                   存量回显零漂；后端 parseVat 兼容带 % 串，落库仍是 SMALLINT 整数 -->
              <OaSelect
                v-else-if="f.k === 'taxRate'"
                v-model="draft.taxRate"
                class="mt-1 w-full"
                size="sm"
                :options="taxRateOpts"
              />
              <!-- 丙2: 法人证件类型五项写死 (不进字典), 存中文 label 与 DB 文本同口径; OCR 回填高亮照搬 -->
              <OaSelect
                v-else-if="f.k === 'idType'"
                v-model="draft.idType"
                :class="ocrKeys.has('idType') ? 'ring-1 ring-accent' : ''"
                class="mt-1 w-full"
                size="sm"
                :options="idTypeOpts"
              />
              <!-- 乙2: 占比整数 0~100、非必填 (空提交按 0 计)，回显剥 % 由挂载种子负责 -->
              <input
                v-else-if="f.k === 'revShare'"
                v-model="draft.revShare"
                type="number"
                min="0"
                max="100"
                step="1"
                class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
              >
              <input
                v-else
                v-model="draft[String(f.k)]"
                :class="[ocrKeys.has(String(f.k)) ? 'ring-1 ring-accent' : '', 'inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]']"
                :type="NUM_KEYS.has(String(f.k)) ? 'number' : DATE_KEYS.has(String(f.k)) ? 'date' : 'text'"
                :min="NUM_KEYS.has(String(f.k)) ? 0 : undefined"
                :step="NUM_KEYS.has(String(f.k)) ? 1 : undefined"
                :maxlength="f.k === 'legalIdNo' ? 18 : undefined"
              >
              <!-- 提交拦截的字段旁红字 (与 toast 并行, 改本格即清, 见 sweepErr) -->
              <div
                v-if="errMap[String(f.k)]"
                class="mt-1 text-[11.5px] leading-[1.6] text-down"
              >
                {{ errMap[String(f.k)] }}
              </div>
            </div>
          </template>
        </div>
        <!-- 区内附件 (仅供应商形态; 商务直改不带附件编辑, OCR 按钮不受此限) -->
        <template v-if="isSupplier">
          <div
            v-for="g in secFiles(sec)"
            v-show="g.k !== 'legalIdBackFiles' || idCardBackShown(draft.idType ?? '')"
            :key="g.k"
            class="mt-3"
          >
            <label class="text-[12px] font-semibold text-ink-2">
              {{ g.label }}
              <span
                v-if="g.req"
                class="text-down"
              >*</span>
            </label>
            <div class="mt-1.5 rounded-[10px] border border-line bg-panel-2/60 px-3.5 py-3">
              <label
                class="btn sm shrink-0 cursor-pointer"
                :class="upProg ? 'pointer-events-none opacity-60' : ''"
              >
                {{ upProg ? `上传中 ${upProg}…` : '添加附件' }}
                <input
                  type="file"
                  class="hidden"
                  accept=".pdf,.jpg,.jpeg,.png"
                  multiple
                  @change="pickSupFile(g.k, $event)"
                >
              </label>
              <div
                v-if="draftFiles[g.k].length"
                class="mt-2.5 flex flex-col gap-1.5"
              >
                <div
                  v-for="(f, i) in draftFiles[g.k]"
                  :key="i"
                  class="flex items-center gap-2 rounded-[8px] border border-line bg-panel px-2.5 py-1.5 text-[12px]"
                >
                  <FileText class="h-[13px] w-[13px] shrink-0 text-ink-3" />
                  <span class="min-w-0 flex-1 truncate">{{ f.name }}</span>
                  <span class="shrink-0 text-ink-3">{{ fileSizeOfKb(f.size) }}</span>
                  <a
                    v-if="previewLink(f)"
                    class="btn sm shrink-0"
                    :href="previewLink(f)"
                    target="_blank"
                    rel="noopener"
                  >
                    <Eye class="h-[13px] w-[13px]" /> 预览
                  </a>
                  <a
                    v-if="downloadLink(f)"
                    class="btn sm shrink-0"
                    :href="downloadLink(f)"
                    target="_blank"
                    rel="noopener"
                  >
                    <Download class="h-[13px] w-[13px]" /> 下载
                  </a>
                  <button
                    class="shrink-0 text-ink-3 hover:text-down"
                    @click="draftFiles[g.k].splice(i, 1)"
                  >
                    <X class="h-[14px] w-[14px]" />
                  </button>
                </div>
              </div>
            </div>
          </div>
        </template>
      </div>

      <!-- 供应商侧: 联系人(≥2, 每人一个账号) + 唯一收款账户 (原「负责人」语义由联系人承接) -->
      <template v-if="isSupplier">
        <div
          class="mt-6 border-t border-line pt-4"
          data-errkey="contacts"
        >
          <div class="text-[13.5px] font-bold">
            联系人
          </div>
          <!-- 段级红字 (≥2 位 / 重复手机号 / 主对接人数): 落段标题下, 只定位不聚焦 -->
          <div
            v-if="errMap['contacts']"
            class="mt-1 text-[11.5px] leading-[1.6] text-down"
          >
            {{ errMap['contacts'] }}
          </div>
          <div
            v-for="(c, i) in draftContacts"
            :key="i"
            class="mt-2.5 rounded-[10px] border border-line px-3 py-2.5"
          >
            <div class="flex items-center gap-2">
              <b class="text-[12px]">联系人 {{ i + 1 }}</b>
              <span class="flex-1" />
              <button
                class="btn sm danger"
                @click="delContact(i)"
              >
                移除
              </button>
            </div>
            <div class="mt-1.5 grid gap-x-3 gap-y-2.5 sm:grid-cols-2">
              <div>
                <label class="text-[12px] font-semibold text-ink-2">
                  姓名 <span class="text-down">*</span>
                </label>
                <input
                  v-model="c.name"
                  class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
                >
              </div>
              <div>
                <label class="text-[12px] font-semibold text-ink-2">职务</label>
                <input
                  v-model="c.title"
                  class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
                >
              </div>
              <div :data-errkey="`contacts.${i}.phone`">
                <label class="text-[12px] font-semibold text-ink-2">
                  手机号 <span class="text-down">*</span>
                </label>
                <input
                  v-model="c.phone"
                  class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
                >
                <!-- 行级红字: 改本格即清 (sweepErr 命中最近的 data-errkey) -->
                <div
                  v-if="errMap[`contacts.${i}.phone`]"
                  class="mt-1 text-[11.5px] leading-[1.6] text-down"
                >
                  {{ errMap[`contacts.${i}.phone`] }}
                </div>
              </div>
              <div :data-errkey="`contacts.${i}.email`">
                <label class="text-[12px] font-semibold text-ink-2">邮箱</label>
                <input
                  v-model="c.email"
                  class="inp mt-1 h-8 w-full rounded-[9px] px-2.5 text-[12.5px]"
                >
                <div
                  v-if="errMap[`contacts.${i}.email`]"
                  class="mt-1 text-[11.5px] leading-[1.6] text-down"
                >
                  {{ errMap[`contacts.${i}.email`] }}
                </div>
              </div>
              <div>
                <label class="text-[12px] font-semibold text-ink-2">
                  对接角色 <span class="text-down">*</span>
                </label>
                <OaSelect
                  v-model="c.role"
                  class="mt-1 w-full"
                  size="sm"
                  :options="contactRoleOpts"
                  @update:model-value="onContactRole(c, $event)"
                />
              </div>
            </div>
          </div>
          <button
            class="btn sm mt-2"
            @click="addContact"
          >
            再加一位联系人
          </button>
        </div>

        <!-- 收款账户区: 巨页续拆 2026-11-01 抽出 SupplierAccountFields (对象整体 defineModel 双向,
             errMap 整体传; sweepErr 靠原生 DOM 冒泡跨组件边界仍达父页容器) -->
        <SupplierAgreementFields
          v-model="draftAgreements"
          :original="s.agreements ?? []"
          :error="errMap.agreements"
        />
        <SupplierAccountFields
          v-model="draftAccounts"
          :err-map="errMap"
        />
      </template>
    </div>
    <template #footer>
      <div class="flex items-center justify-end gap-2">
        <!-- 丙4: 保存草稿两形态都可用 —— 不校验不关抽屉, 没填完的也有处落 -->
        <button
          class="btn"
          :disabled="draftSaving"
          @click="saveDraft"
        >
          <Save class="h-3.5 w-3.5" /> {{ draftSaving ? '保存中…' : '保存草稿' }}
        </button>
        <button
          class="btn"
          @click="emit('close')"
        >
          <X class="h-3.5 w-3.5" /> 取消
        </button>
        <button
          class="btn primary"
          :disabled="saving"
          @click="saveEdit"
        >
          <Send class="h-3.5 w-3.5" /> {{ saving ? '提交中…' : (isSupplier ? (isFirstFill ? '提交待我方确认' : '提交变更申请') : '保存并留痕') }}
        </button>
      </div>
    </template>
  </Drawer>
</template>
