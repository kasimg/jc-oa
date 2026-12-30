import js from "@eslint/js";
import pluginVue from "eslint-plugin-vue";
import globals from "globals";
import tseslint from "typescript-eslint";

export default tseslint.config(
  // unpackage/nativeResources/.hbuilderx 是旧 uni-app x 时代可能残留的 ignored 目录，merge 不删未跟踪文件
  { ignores: ["dist/**", "node_modules/**", "uniCloud-alipay/**", "unpackage/**", "nativeResources/**", ".hbuilderx/**"] },
  js.configs.recommended,
  ...tseslint.configs.recommended,
  ...pluginVue.configs["flat/essential"],
  {
    languageOptions: {
      globals: {
        ...globals.browser,
        ...globals.node,
        uni: "readonly",
        getCurrentPages: "readonly",
        getApp: "readonly",
      },
    },
  },
  {
    files: ["**/*.vue"],
    languageOptions: {
      parserOptions: {
        parser: tseslint.parser,
        sourceType: "module",
      },
    },
  },
  {
    rules: {
      // uni-app 页面文件名即路由（login/workbench），单词名是惯例
      "vue/multi-word-component-names": "off",
      "no-console": "error",
      "@typescript-eslint/no-explicit-any": "error",
    },
  },
);
