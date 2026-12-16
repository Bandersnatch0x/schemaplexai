import { test, expect } from '@playwright/test'

test('登录页展示标识与登录表单', async ({ page }) => {
  await page.goto('/login')
  await expect(page.getByTestId('login-page')).toBeVisible()
  await expect(page.getByText('SchemaPlex', { exact: true }).first()).toBeVisible()
  await expect(page.getByTestId('login-username')).toBeVisible()
  await expect(page.getByTestId('login-password')).toBeVisible()
  await expect(page.getByTestId('login-submit')).toBeVisible()
})