import { defineConfig, devices } from '@playwright/test'

const crossLayerGatewayUrl = process.env.E2E_CROSS_LAYER_GATEWAY_URL || 'http://localhost:8080'
const crossLayerTenantId = process.env.E2E_CROSS_LAYER_TENANT_ID || '910001'

export default defineConfig({
  testDir: './e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: process.env.CI ? 1 : undefined,
  reporter: 'line',
  use: {
    baseURL: 'http://localhost:3000',
    trace: 'on-first-retry',
    screenshot: 'only-on-failure',
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
  ],
  webServer: {
    command: 'npm run dev',
    url: 'http://localhost:3000',
    reuseExistingServer: !process.env.CI,
    timeout: 120 * 1000,
    // Only the gated cross-layer spec talks to the gateway directly; default runs
    // keep .env.development unchanged so existing specs are unaffected.
    env: process.env.E2E_CROSS_LAYER === '1'
      ? {
          ...(process.env as Record<string, string>),
          VITE_API_BASE_URL: crossLayerGatewayUrl,
          VITE_DEFAULT_TENANT_ID: crossLayerTenantId,
        }
      : undefined,
  },
})
