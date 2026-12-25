import js from '@eslint/js';
import reactHooks from 'eslint-plugin-react-hooks';
import { defineConfig, globalIgnores } from 'eslint/config';
import tseslint from 'typescript-eslint';

const useTokens =
  'Use a design token. Colours and sizes are defined in src/shared/theme/theme.css.';

// Raw colours, and Tailwind values in square brackets such as p-[13px].
const rawStyle = String.raw`/#[0-9a-f]{3,8}\b|\b(rgb|hsl|oklch)a?\(|-\[/i`;

const tokenRules = [
  { selector: `Literal[value=${rawStyle}]`, message: useTokens },
  { selector: `TemplateElement[value.raw=${rawStyle}]`, message: useTokens },
];

export default defineConfig(
  globalIgnores(['dist']),
  js.configs.recommended,
  {
    files: ['**/*.{ts,tsx}'],
    extends: [tseslint.configs.strictTypeChecked, reactHooks.configs.flat.recommended],
    languageOptions: { parserOptions: { projectService: true } },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    rules: {
      'no-restricted-syntax': ['error', ...tokenRules],
    },
  },
  {
    files: ['src/**/*.{ts,tsx}'],
    ignores: ['**/*.test.{ts,tsx}'],
    rules: {
      // Separate from the import rules below, which would replace a second "no-restricted-imports".
      'no-restricted-syntax': [
        'error',
        ...tokenRules,
        {
          selector: String.raw`ImportDeclaration[source.value=/(^|\u002F)test\u002F|\.test$|^(vitest|msw|@testing-library)/]`,
          message: 'Production code does not import test code.',
        },
      ],
    },
  },
  // Direction of imports: app -> features -> shared (docs/ARCHITECTURE.md, section 6).
  {
    files: ['src/shared/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: ['**/features/**', '**/app/**'] }],
    },
  },
  {
    files: ['src/features/**'],
    rules: {
      'no-restricted-imports': [
        'error',
        {
          patterns: [
            { group: ['**/app/**'], message: 'A feature does not know the application around it.' },
            {
              // From features/<name>/<folder>/, "../../" is the folder of all features.
              regex: String.raw`^\.\./\.\./(?!\.\./shared/|\.\./\.\./test/)`,
              message: 'Features do not import one another. Share code through src/shared.',
            },
          ],
        },
      ],
    },
  },
);
