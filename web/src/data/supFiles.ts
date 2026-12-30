// 供应商域·附件组与抽屉分区 (刀D2 自 data/suppliers.ts 拆出, 纯搬移零行为变化)
// 覆盖: 六组附件 (F104) + 法人证件类型五项 (Q4) + 抽屉分区 (2026-10-30 分区重构, 纯视图结构) +
//   附件组 diff 值 (fileNamesOf)。isSupFileKey 导出 (hub 变更确认落库分流消费)。
import type { SupplierFile } from './suppliers'

// —— 六组附件 (F104: SRC components/SupplierForm.vue:148-181 + biz/supplierEdit.js FILE_KEYS) ——

export type SupFileKey = 'bases' | 'licenseFiles' | 'legalIdFrontFiles' | 'legalIdBackFiles' | 'creditFiles' | 'taxFiles' | 'otherFiles'

/**
 * 抽屉里的附件组 (2026-10-30 起由 SUP_SECTIONS 分区挂位: 执照/法人证件/完税/信用/基地/其他
 * 各归各区, 上传与 OCR 同区互不强制)。必填星号逐字照抄; 组旁 hint 已随 2026-11-02 提示文案精简刀摘除,
 * 上传格式与大小限制统一提到抽屉顶部一句。
 * 丙1: 法人身份证拆正/反两格 (sup_file.kind legalIdFront/legalIdBack, V61 存量归正面);
 * 存量变更单 diff 行的历史键 legalIdFiles 不在本表 —— 后端下发行自带 label, 展示走 fallback。
 */
export const SUP_FILE_GROUPS: { k: SupFileKey, label: string, req: boolean }[] = [
  { k: 'bases', label: '基地展示', req: true },
  { k: 'licenseFiles', label: '营业执照', req: true },
  { k: 'legalIdFrontFiles', label: '法人身份证·人像面', req: true },
  { k: 'legalIdBackFiles', label: '法人身份证·国徽面', req: true },
  { k: 'creditFiles', label: '信用报告', req: true },
  { k: 'taxFiles', label: '完税凭证', req: false },
  { k: 'otherFiles', label: '其他证件', req: false },
]

/** 变更单 fields 里的键是不是附件组之一 (确认落库时按它分流) */
export function isSupFileKey(k: string): k is SupFileKey {
  return SUP_FILE_GROUPS.some((g) => g.k === k)
}

/**
 * 法人证件类型五项 (Q4 定稿): 写死前端常量不进字典 (V9 的 id_card_type 字典本就没接线, 不动不删),
 * 存中文 label 与 DB person_id_type VARCHAR 文本同口径; V62 迁移把存量按同一词面归一到这五值。
 */
export const ID_TYPE_OPTIONS = ['身份证', '护照', '港澳居民来往内地通行证', '台湾居民来往大陆通行证', '其他']

/** 法人身份证反面格是否该出现 (丙2 联动): 只认证件类型=身份证; 空值占位与其它四类都只露正面单格 */
export function idCardBackShown(idType: string): boolean {
  return idType === '身份证'
}

/**
 * 抽屉分区 (2026-10-30 分区重构): 有附件的区域附件与 OCR 同区, 上传与识别互不强制 (OCR 可选)。
 * **纯视图结构** —— FORM_ROWS / diff / 上送顺序照旧 (顺序 = 后端 SupplierDiffService.SCALARS),
 * 这里只定摆放; 渲染时区内标量按 fieldShown 过滤 (企业档自动并入法人四件套, 个人档三件套)。
 * 联系人与收款账户两区是 bespoke 交互, 不进本表 (抽屉里手写)。
 */
export interface SupSection {
  title: string
  note?: string
  /** 区内标量键 (渲染时按 FORM_ROWS 元数据 + fieldShown 过滤) */
  keys: string[]
  /** 区内附件组 (仅供应商形态渲染; 商务直改不带附件编辑, OCR 按钮两形态都给) */
  files?: SupFileKey[]
  /** 区内 OCR 按钮的 doc-type (mock 轨 SUP_API_ON=false 整条隐藏) */
  ocr?: string[]
}

export const SUP_SECTIONS: SupSection[] = [
  {
    title: '主体与合作', note: '团队基本情况与合作属性',
    keys: ['name', 'type', 'cat', 'agreementNo', 'agreementSignedOn', 'overseas', 'firstCoop', 'lastRevenue', 'revShare', 'people'],
  },
  {
    title: '营业执照', note: '仅企业团队需要；识别可自动填表，结果只作建议',
    keys: ['usci', 'capital', 'foundedAt', 'regAddr', 'addrDetail', 'licenseExp'],
    files: ['licenseFiles'], ocr: ['business-license'],
  },
  {
    title: '法人信息', note: '证件持有人即法人本人；识别可自动填表，结果只作建议',
    keys: ['legal', 'idType', 'legalIdNo', 'legalIdExp', 'idNo', 'idExp'],
    files: ['legalIdFrontFiles', 'legalIdBackFiles'], ocr: ['legal-id-front', 'legal-id-back'],
  },
  {
    title: '税务开票', keys: ['special', 'taxRate', 'credit'], files: ['taxFiles'],
  },
  {
    title: '信用材料', keys: ['creditExp'], files: ['creditFiles'],
  },
  {
    title: '基地展示', keys: [], files: ['bases'],
  },
  {
    title: '其他材料', keys: [], files: ['otherFiles'],
  },
]

/** 附件组 diff 值 (后端 SupplierDiffService.names + SRC fileNames 同口径): 文件名顿号串, 空组「无」 */
export function fileNamesOf(list: SupplierFile[] | undefined): string {
  const names = (list ?? []).map((f: { name?: string }) => String(f.name ?? '').trim()).filter(Boolean)
  return names.length ? names.join('、') : '无'
}
