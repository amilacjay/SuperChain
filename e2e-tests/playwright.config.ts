import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir:  './tests',
  timeout:  60_000,
  retries:  1,
  reporter: [['html'], ['list']],

  use: {
    baseURL: process.env.BASE_URL || 'http://localhost:8080',
    extraHTTPHeaders: {
      'Content-Type':  'application/json',
      'Authorization': `Bearer ${process.env.TEST_JWT_TOKEN ?? ''}`,
    },
    ignoreHTTPSErrors: true,
  },

  globalSetup: './global-setup.ts',
});
