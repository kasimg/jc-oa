// 供应商 OCR 刀字段钉 (2026-10-30): legalIdExp 四处单源同步 —— Supplier 形状 / 空档构造 /
// 日期控件键 / 中文标签 / 资质表单行 (企业可见、非必填); 识别入口在分区里的接线形状
// (同日分区重构: 按钮从顶部工具条下放到营业执照/法人信息两区, 上传与识别互不强制)。
import { readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it, vi } from 'vitest'

vi.hoisted(() => vi.stubEnv('VITE_API_DOMAINS', 'mock'))
import { DATE_KEYS, FIELD_LABELS, FORM_ROWS, QUAL_ROWS, SUP_FILE_GROUPS, SUP_SECTIONS } from '@/data/suppliers'

const drawerSrc = readFileSync(join(__dirname, '../src/components/SupplierChangeDrawer.vue'), 'utf8')
const seed = JSON.parse(readFileSync(join(__dirname, '../src/data/suppliers.seed.json'), 'utf8')) as Array<Record<string, unknown>>

describe('legalIdExp 字段单源', () => {
  it('资质行: 企业可见、非必填 (可空列), 位置紧跟法人证件号码', () => {
    const row = QUAL_ROWS.find((r) => r.k === 'legalIdExp')
    expect(row).toBeDefined()
    expect(row!.only).toBe('corp')
    expect(row!.req).toBeFalsy()
    const noIdx = QUAL_ROWS.findIndex((r) => r.k === 'legalIdNo')
    expect(QUAL_ROWS.findIndex((r) => r.k === 'legalIdExp')).toBe(noIdx + 1)
    expect(FORM_ROWS).toContain(row)
  })

  it('日期控件键与中文标签同步 (2026-10-30 并轨: 冠「法人证件」)', () => {
    expect(DATE_KEYS.has('legalIdExp')).toBe(true)
    expect(FIELD_LABELS.legalIdExp).toBe('法人证件有效期')
  })

  it('seed 12 档全带键 (缺省空串), 空档构造同步', () => {
    expect(seed).toHaveLength(12)
    for (const row of seed) expect(row).toHaveProperty('legalIdExp')
    const src = readFileSync(join(__dirname, '../src/data/suppliers.ts'), 'utf8')
    expect(src).toContain("legalIdNo: '', legalIdExp: ''")
  })

  it('seed 企业档 legalIdExp 有值 (材料行企业档改吃这一列, mock 轨不吃未维护假象)', () => {
    for (const row of seed.filter((r) => r.type === '企业' && r.idExp)) {
      expect(row.legalIdExp, `${row.id} 企业档 legalIdExp 应与 idExp 同值`).toBe(row.idExp)
    }
  })
})

describe('分区接线 (2026-10-30 分区重构)', () => {
  it('营业执照区: 附件 + 识别按钮同区, 字段含注册地址与详细地址', () => {
    const sec = SUP_SECTIONS.find((s) => s.title === '营业执照')
    expect(sec?.files).toEqual(['licenseFiles'])
    expect(sec?.ocr).toEqual(['business-license'])
    for (const k of ['usci', 'capital', 'foundedAt', 'regAddr', 'addrDetail', 'licenseExp']) {
      expect(sec?.keys, `营业执照区缺 ${k}`).toContain(k)
    }
  })

  it('法人信息区: 正反面附件 + 两枚识别按钮同区, 字段两套证件键都在 (渲染时按类型过滤)', () => {
    const sec = SUP_SECTIONS.find((s) => s.title === '法人信息')
    expect(sec?.files).toEqual(['legalIdFrontFiles', 'legalIdBackFiles'])
    expect(sec?.ocr).toEqual(['legal-id-front', 'legal-id-back'])
    for (const k of ['legal', 'idType', 'legalIdNo', 'legalIdExp', 'idNo', 'idExp']) {
      expect(sec?.keys, `法人信息区缺 ${k}`).toContain(k)
    }
  })

  it('附件组全量有归属: 每组恰好挂进一个分区, 不重不漏', () => {
    const placed = SUP_SECTIONS.flatMap((s) => s.files ?? [])
    expect(placed.sort()).toEqual(SUP_FILE_GROUPS.map((g) => g.k).sort())
    expect(new Set(placed).size).toBe(placed.length)
  })

  it('抽屉接线: 按钮下放各区 (OCR_BUTTONS 三入口×附件组), mock 轨整条摘掉, 工具条已删', () => {
    expect(drawerSrc).toContain('const OCR_BUTTONS')
    for (const group of ['licenseFiles', 'legalIdFrontFiles', 'legalIdBackFiles']) {
      expect(drawerSrc, `OCR_BUTTONS 缺附件组 ${group}`).toContain(`group: '${group}'`)
    }
    expect(drawerSrc).toContain('v-if="SUP_API_ON && secOcr(sec).length"')
    expect(drawerSrc).toContain('attachOcrFile(b.group, f)')
    expect(drawerSrc).toContain('onOcrDone')
    // 顶部集中工具条退役: 不再有「拍照识别填表」横条, 也没有静态 doc-type 字面量按钮
    expect(drawerSrc).not.toContain('拍照识别填表')
    expect(drawerSrc).not.toContain('doc-type="business-license"')
  })

  it('回填联动: 执照住所 → 详细地址同值; 识别出证件号 (镜像后含 idNo) → 类型自动置身份证', () => {
    expect(drawerSrc).toContain("applied.includes('regAddr')")
    expect(drawerSrc).toContain('draft.value.addrDetail = draft.value.regAddr')
    expect(drawerSrc).toContain("applied.some((k) => k === 'legalIdNo' || k === 'idNo')")
    expect(drawerSrc).toContain("draft.value.idType = '身份证'")
  })

  it('类型闸门 (2026-10-30 补刀): 团队类型没选不亮识别按钮 —— 空档识别值会落进隐藏列', () => {
    expect(drawerSrc).toContain("if (!(draft.value.type ?? '')) return []")
  })

  it('个人档镜像回填: legalIdNo→idNo / legalIdExp→idExp, 法人姓名不回填 (缺口提示同路镜像)', () => {
    expect(drawerSrc).toContain("k === 'legalIdNo' ? 'idNo' : k === 'legalIdExp' ? 'idExp' : k")
    expect(drawerSrc).toContain("if (person && k === 'legal') continue")
    expect(drawerSrc).toContain(".filter((k) => !(person && k === 'legal'))")
  })
})
