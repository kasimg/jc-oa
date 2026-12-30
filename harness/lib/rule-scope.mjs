export function isNonDoc(scope, file) {
  if (!file.startsWith(`${scope}/`)) {
    return false;
  }
  if (file.endsWith(".md") || file.startsWith(`${scope}/docs/`)) {
    return false;
  }
  // 作用域根的隐藏文件/目录（IDE 生成的 .classpath/.settings 等）不算代码改动；.agents 是门禁脚本，照旧算
  const top = file.slice(scope.length + 1).split("/")[0];
  return !(top.startsWith(".") && top !== ".agents");
}

export function isAppCode(scope, file) {
  if (!isNonDoc(scope, file)) {
    return false;
  }
  // 作用域根的 .gitignore/.gitleaks.toml 等元文件只影响快检，不该触发真 PG 集成测试与前端 build
  if (file.slice(file.lastIndexOf("/") + 1).startsWith(".")) {
    return false;
  }
  // 门禁脚本本身只验 fast：改 verify.sh / .agents 脚本不该跑真 PG 集成测试与前端 build
  return !file.includes("/.agents/") && !file.endsWith("/verify.sh");
}

export function scopeTouched(rule, paths) {
  if (rule.scope === "root") {
    if (!Array.isArray(rule.triggerPaths)) {
      return true;
    }
    return paths.some((file) =>
      rule.triggerPaths.some((prefix) => file === prefix || file.startsWith(`${prefix}/`)),
    );
  }
  const files = paths.filter((file) => file.startsWith(`${rule.scope}/`));
  if (files.length === 0) {
    return false;
  }
  if (rule.tier === "full") {
    return files.some((file) => isAppCode(rule.scope, file));
  }
  return files.some((file) => isNonDoc(rule.scope, file));
}

export function dropCompositeCovered(selected) {
  const compositeScopes = new Set(
    selected.filter((rule) => rule.composite === true).map((rule) => rule.scope),
  );
  return selected.filter((rule) => !(rule.composite !== true && rule.tier === "fast" && compositeScopes.has(rule.scope)));
}
