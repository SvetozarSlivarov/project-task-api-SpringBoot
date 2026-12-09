const eslint = require('@eslint/js');
const tseslint = require('typescript-eslint');
const angular = require('angular-eslint');
module.exports = tseslint.config(
  { ignores: ['dist/**', '.angular/**'] },
  { files: ['src/**/*.ts'], extends: [eslint.configs.recommended, ...tseslint.configs.recommended, ...angular.configs.tsRecommended], processor: angular.processInlineTemplates },
  { files: ['src/**/*.html'], extends: [...angular.configs.templateRecommended, ...angular.configs.templateAccessibility] }
);
