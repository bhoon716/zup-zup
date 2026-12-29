import { defineConfig, globalIgnores } from "eslint/config";
import nextVitals from "eslint-config-next/core-web-vitals";
import nextTs from "eslint-config-next/typescript";
import boundaries from "eslint-plugin-boundaries";

const eslintConfig = defineConfig([
  ...nextVitals,
  ...nextTs,
  {
    files: ["**/*.{ts,tsx}"],
    rules: { "@typescript-eslint/consistent-type-imports": ["error", { fixStyle: "inline-type-imports" }] },
  },
  {
    files: [
      "src/app/**/*.{ts,tsx}",
      "src/widgets/**/*.{ts,tsx}",
      "src/features/*/{components,ui}/**/*.{ts,tsx}",
    ],
    ignores: ["**/*.test.{ts,tsx}"],
    rules: {
      "no-restricted-imports": [
        "error",
        {
          patterns: [
            {
              group: ["**/*.api", "**/*.api.ts"],
              message: "화면에서는 기능 훅을 사용하고 데이터 타입과 검증 규칙은 API 모듈에서 분리하세요.",
            },
          ],
        },
      ],
    },
  },
  globalIgnores([
    ".next/**",
    "out/**",
    "build/**",
    "playwright-report/**",
    "test-results/**",
    "next-env.d.ts",
  ]),
  {
    plugins: {
      boundaries,
    },
    settings: {
      "boundaries/elements": [
        {
          type: "app",
          pattern: "src/app/**",
        },
        {
          type: "widgets",
          pattern: "src/widgets/**",
        },
        {
          type: "features",
          pattern: "src/features/**",
        },
        {
          type: "entities",
          pattern: "src/entities/**",
        },
        {
          type: "shared",
          pattern: "src/shared/**",
        },
      ],
    },
    rules: {
      "boundaries/dependencies": [
        "error",
        {
          default: "disallow",
          message: "${importKind} from '${dependencyType}' is not allowed in '${fileType}'",
          rules: [
            {
              from: { type: "app" },
              allow: [
                { to: { type: "widgets" } },
                { to: { type: "features" } },
                { to: { type: "entities" } },
                { to: { type: "shared" } },
              ],
            },
            {
              from: { type: "widgets" },
              allow: [{ to: { type: "features" } }, { to: { type: "entities" } }, { to: { type: "shared" } }],
            },
            {
              from: { type: "features" },
              allow: [{ to: { type: "entities" } }, { to: { type: "shared" } }],
            },
            {
              from: { type: "entities" },
              allow: [{ to: { type: "shared" } }],
            },
            {
              from: { type: "shared" },
              allow: [{ to: { type: "shared" } }],
            },
          ],
        },
      ],
    },
  },
]);

export default eslintConfig;
