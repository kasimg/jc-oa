// 供应商域·抽屉校验单源 (刀D2 自 data/suppliers.ts 拆出, 纯搬移零行为变化)
// 覆盖: 标量必填段 (SRC biz/supplierEdit.js checkSupplier 逐段, collect-all) + 联系人段 + 收款账户段 +
//   数字口径与格式段 (乙2/乙3, SupplierFormatGuard 同口径) + draftErrs/draftError/draftErrAt 出口。
// 台账住 supStore (draftErrs 现档比对单向消费), 字段词表住 supFields; 判据单源 @/biz/validators。
import { SUPPLIER_STATES } from '@/biz/state-texts.gen';
import { isAcctNo, isBankNo, isEmail, isIdCard18, isNonNegInt, isPhone, isUscc, isVatRate } from '@/biz/validators'
import { SUPPLIERS, isSupplierFieldHidden } from './supStore'
import { BOOL_KEYS, FIELD_LABELS, FORM_ROWS, fieldShown, isAgreementComplete } from './supFields'
import type { SupEditDraft, Supplier, SupplierAccount, SupplierContact } from './suppliers'

/**
 * 手机号：11 位、1 开头、第二位 3-9，归一剥空白/全角空格/连字符 —— 判据单源在 `@/biz/validators`
 * isPhone (T1, 与后端 SupplierFormatGuard 同一条正则)。供应商联系人比客户联系电话严 ——
 * 只收手机号, 座机与 400 不行 (门户登录账号是 s00xx, 已与手机号解绑, 见后端 SupContactEntity)。
 */

const sval = (v: unknown): string => String(v ?? '').trim()

/**
 * 邀约空名那句 (F107)。措辞单源在这一格: SRC `SupplierInvite.vue:36` 就是「供应商名称必填」,
 * 弹窗的红字、数据层的 throw、用例的断言三处都取这一句 —— 原来视图里写「请填写供应商名称」、
 * 数据层写同一句近似话，改一处另一处还在，等于同一件事有两个说法。
 */
export const INVITE_NAME_MSG = '供应商名称必填'

/**
 * 标量必填 (SRC biz/supplierEdit.js checkSupplier 逐段)：名称 → 查重 → 逐字段必填 → 两把去重钥匙。
 *
 * 「必填」对**新建、首填(待供应商完善壳档)**和**把已有值清空**较真 (SRC 原注释)：历史主档本来就缺几项，
 * 一律拦住的结果是供应商想改个电话，先被一个跟他无关的空字段挡在门外 —— 所以清空才报「原来有值，
 * 不能清空」，空着从来没人填过的字段放行；首填不算历史档，它就是补全建档，必填全较真。
 */
/** 标量必填段 (SRC biz/supplierEdit.js checkSupplier 逐段) collect-all：名称 → 查重 → 逐字段必填 → 两把去重钥匙，
 *  全部并行收集 —— 抽屉一次点亮所有空错格，不再「改一个错、提交一次、再撞下一个」。 */
function checkScalars(scalars: Record<string, string>, exist: Supplier | undefined, all: Supplier[]): DraftErr[] {
  const errs: DraftErr[] = []
  const others = all.filter((x) => !exist || x.id !== exist.id)
  if (!sval(scalars.name)) errs.push({ msg: INVITE_NAME_MSG, k: 'name' })
  else if (others.some((x) => sval(x.name) === sval(scalars.name))) errs.push({ msg: '这家供应商已经在系统里了', k: 'name' })
  const firstFill = !!exist && exist.status === SUPPLIER_STATES.pending
  for (const f of FORM_ROWS) {
    if (!f.req || f.k === 'name' || !fieldShown(f, scalars.type ?? '') || BOOL_KEYS.has(f.k as string) || isSupplierFieldHidden(String(f.k))) continue
    if (sval(scalars[f.k as string])) continue
    const had = !!exist && sval(exist[f.k] as string) !== ''
    if (!exist || firstFill) errs.push({ msg: `${f.label}必填`, k: f.k })
    else if (had) errs.push({ msg: `${f.label}原来有值，不能清空`, k: f.k })
  }
  if (scalars.type === '企业') {
    if (!isSupplierFieldHidden('usci')) {
      const hit = others.find((x) => sval(x.usci) && sval(x.usci) === sval(scalars.usci))
      if (hit) errs.push({ msg: `统一社会信用代码「${sval(scalars.usci)}」已被「${hit.name}」占用`, k: 'usci' })
    }
  } else if (!isSupplierFieldHidden('idNo')) {
    const hit = others.find((x) => sval(x.idNo) && sval(x.idNo) === sval(scalars.idNo))
    if (hit) errs.push({ msg: `法人证件号码已被「${hit.name}」占用`, k: 'idNo' })
  }
  return errs
}

/** 联系人段 (SRC checkContacts)：≥2 · 姓名手机号都要填 · 手机号 11 位 · 邮箱格式 · 不可重复 · 主对接人恰一位。
 *  行级键 `contacts.<i>.phone|email` 让红字点名单行; 后三段是全行共同前提（空号不比重复、门槛不齐不数主对接人），
 *  前段红则后段不再重复报 —— collect-all 只对「互不遮蔽」的错并排点。 */
function checkContactRows(list: SupplierContact[] | undefined): DraftErr[] {
  const cs = list || []
  if (cs.length < 2) return [{ msg: '至少需要 2 位联系人', k: 'contacts' }]
  if (cs.some((c) => !sval(c.name) || !sval(c.phone))) return [{ msg: '每位联系人的姓名与手机号都要填', k: 'contacts' }]
  const errs: DraftErr[] = []
  for (const [i, c] of cs.entries()) {
    if (!isPhone(c.phone)) errs.push({ msg: `联系人「${sval(c.name)}」的手机号要填 11 位手机号`, k: `contacts.${i}.phone` })
    if (sval(c.email) && !isEmail(c.email)) errs.push({ msg: `联系人「${sval(c.name)}」的邮箱格式不对，要形如 name@company.com`, k: `contacts.${i}.email` })
  }
  if (errs.length) return errs
  const phones = cs.map((c) => sval(c.phone))
  if (new Set(phones).size !== phones.length) return [{ msg: '联系人手机号不能重复', k: 'contacts' }]
  const mains = cs.filter((c) => c.role === '主对接人').length
  if (mains !== 1) return [{ msg: mains ? `主对接人只能有一位，现在有 ${mains} 位` : '请指定一位主对接人', k: 'contacts' }]
  return []
}

/** 多收款账户数量与提示单源（SupplierAccountFields 与校验共享） */
export const SUP_ACCOUNT_MAX = 20
export const SUP_ACCOUNT_MIN_MSG = '至少需要保留 1 个收款账户'
export const SUP_ACCOUNT_MAX_MSG = `每家供应商最多维护 ${SUP_ACCOUNT_MAX} 个收款账户`

/** 多收款账户校验 (一对多): 1~20 个、四项必填、行号 12 位、账号 9~25 位、备注 ≤200 字、
 *  列表内账号不可重复、有且仅 1 个默认账户。 */
function checkAccountRows(list: SupplierAccount[] | undefined): DraftErr[] {
  const rows = list ?? []
  if (!rows.length) return [{ msg: SUP_ACCOUNT_MIN_MSG, k: 'accounts' }]
  if (rows.length > SUP_ACCOUNT_MAX) return [{ msg: SUP_ACCOUNT_MAX_MSG, k: 'accounts' }]
  const errs: DraftErr[] = []
  const seen = new Set<string>()
  let defaults = 0
  for (const [i, a] of rows.entries()) {
    const bank = sval(a.bank)
    const bankNo = sval(a.bankNo)
    const acct = sval(a.acct)
    const holder = sval(a.holder)
    const remark = sval(a.remark)
    if (!bank) errs.push({ msg: `账户 ${i + 1} 的收款银行必填`, k: `accounts.${i}.bank` })
    if (!bankNo) errs.push({ msg: `账户 ${i + 1} 的银行行号必填`, k: `accounts.${i}.bankNo` })
    else if (!isBankNo(bankNo)) errs.push({ msg: '银行行号要填 12 位数字（开户行回单上那串）', k: `accounts.${i}.bankNo` })
    if (!acct) errs.push({ msg: `账户 ${i + 1} 的收款人账号必填`, k: `accounts.${i}.acct` })
    else if (!isAcctNo(acct)) errs.push({ msg: '收款人账号要填 9~25 位数字（照开户行账号逐位抄）', k: `accounts.${i}.acct` })
    else {
      const norm = acct.replace(/\s+/g, '')
      if (seen.has(norm)) errs.push({ msg: `收款人账号 ${acct} 在列表中重复`, k: `accounts.${i}.acct` })
      seen.add(norm)
    }
    if (!holder) errs.push({ msg: `账户 ${i + 1} 的开户名必填`, k: `accounts.${i}.holder` })
    if (remark.length > 200) errs.push({ msg: '备注最多 200 字', k: `accounts.${i}.remark` })
    if (a.def) defaults++
  }
  if (defaults !== 1) errs.push({ msg: '请有且仅指定 1 个默认收款账户', k: 'accounts' })
  return errs
}

/**
 * 数字口径格式段 (乙2) + 乙3 格式扩段 (SupplierFormatGuard 同口径): 只卡格式不碰必填，
 * **空值一律放行**给必填段。collect-all：全段落空一起报。
 * '%' 后缀是读侧直出形态 (pctText / vatText)，先剥再验，与抽屉控件的去 % 回显同一口径；
 * 存量小数回显照旧，再提交时在这里被拦下取整。'—' 是 mock 的空值占位 (writeField 同款)，
 * 按空值放行 —— 跨域回写 (settle 协议号回写走 saveSupplier) 不被无关的脏展示值挡在门外。
 */
function checkScalarFormats(scalars: Record<string, string>): DraftErr[] {
  const errs: DraftErr[] = []
  const val = (k: string): string => sval(scalars[k])
  const filled = (k: string): boolean => !!val(k) && val(k) !== '—'
  for (const k of ['capital', 'lastRevenue', 'people']) {
    if (!isSupplierFieldHidden(k) && filled(k) && !isNonNegInt(val(k))) errs.push({ msg: `${FIELD_LABELS[k]}要填不小于 0 的整数`, k })
  }
  const rev = isSupplierFieldHidden('revShare') ? '' : val('revShare').replace(/%$/, '')
  if (rev && rev !== '—' && (!isNonNegInt(rev) || Number(rev) > 100)) {
    errs.push({ msg: `${FIELD_LABELS.revShare}要填 0~100 的整数，留空按 0 计`, k: 'revShare' })
  }
  if (!isSupplierFieldHidden('taxRate') && filled('taxRate') && !isVatRate(val('taxRate'))) {
    errs.push({ msg: `${FIELD_LABELS.taxRate}只能选 13% / 9% / 6% / 3% / 1%`, k: 'taxRate' })
  }
  // 乙3 扩段 (与后端 guard 逐条同判): usci 仅企业、证件号码按类型 —— 类型=身份证(企业档缺省同)
  // 走 18 位校验位, 护照/港澳通/台湾通/其他只按非空放行 (企业 legalIdNo 与个人 idNo 同规)
  if (!isSupplierFieldHidden('usci') && scalars.type === '企业' && filled('usci') && !isUscc(val('usci'))) {
    errs.push({ msg: '统一社会信用代码要填 18 位（照营业执照抄，数字和大写字母）', k: 'usci' })
  }
  if (!isSupplierFieldHidden('legalIdNo') && filled('legalIdNo') && (!scalars.idType || scalars.idType === '身份证') && !isIdCard18(val('legalIdNo'))) {
    errs.push({ msg: '法人证件号码要填 18 位身份证号（证件类型选了「身份证」就按身份证校验）', k: 'legalIdNo' })
  }
  if (!isSupplierFieldHidden('idNo') && scalars.idType === '身份证' && filled('idNo') && !isIdCard18(val('idNo'))) {
    errs.push({ msg: '法人证件号码要填 18 位身份证号（证件类型选了「身份证」就按身份证校验）', k: 'idNo' })
  }
  return errs
}

/** 校验命中 = 文案 + 出错字段键: 标量=字段名, 行级=`contacts.0.phone` 式, 段级=`contacts`/`accounts`
 *  (红字落段标题下, 只定位不聚焦) —— k 不再有空串, 全部红字有处落。 */
export interface DraftErr {
  msg: string
  k: string
}

/**
 * 抽屉校验单源 collect-all (视图提交前 + 两条写函数各查一遍): 返回**有序**全量错误。
 * 顺序照既有链：必填段 → 格式段 → 联系人段 → 收款账户段; `forSupplier` 只决定联系人与收款账户
 * 那两段 —— 商务直改那条路抽屉里不渲染它们 (F104 同条：后端 /save 的快照不列附件、联系人按现档原值带上)。
 * 联系人邮箱/账户格式在供应商段内卡 (商务直改不带这两格, 后端 /save 收到的是现档原值同判)。
 */
export function draftErrs(id: string, d: SupEditDraft, forSupplier: boolean): DraftErr[] {
  const exist = SUPPLIERS.find((s) => s.id === id)
  const errs = [...checkScalars(d.scalars, exist, SUPPLIERS), ...checkScalarFormats(d.scalars)]
  if (forSupplier) {
    errs.push(...checkContactRows(d.contacts))
    for (const a of d.agreements ?? []) {
      const original = a.id && exist?.agreements?.find((row) => row.id === a.id)
      if (original && original.agreementNo === a.agreementNo && original.signedOn === a.signedOn
        && (original.remark ?? '') === a.remark && original.def === a.def) continue
      if (!isAgreementComplete(a)) {
        errs.push({ k: 'agreements', msg: '请填齐框架协议号和签署日期' })
        break
      }
    }
    errs.push(...checkAccountRows(d.accounts))
  }
  return errs
}

/** 供视图在提交前同步查一遍 (与写函数内部同一条规则、同一份文案) */
export function draftError(id: string, d: SupEditDraft, forSupplier: boolean): string {
  return draftErrAt(id, d, forSupplier).msg
}

/** 带首错字段定位的版本 (collect-all 后取 [0], 语义与拆分前完全一致) */
export function draftErrAt(id: string, d: SupEditDraft, forSupplier: boolean): DraftErr {
  return draftErrs(id, d, forSupplier)[0] ?? { msg: '', k: '' }
}
