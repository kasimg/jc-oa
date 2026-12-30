/** 制度文档行模型：分类兜底与附件数文案单源（视图不拼字面量）。 */

/** 分类词面：空分类兜底「未分类」。 */
export function docCatText(cat: string): string {
  const c = cat.trim();
  return c === "" ? "未分类" : c;
}

/** 附件数词面：无附件 / 1 个附件 / N 个附件。 */
export function docFilesText(files: unknown[] | null | undefined): string {
  const n = Array.isArray(files) ? files.length : 0;
  if (n === 0) return "无附件";
  return `${n} 个附件`;
}
