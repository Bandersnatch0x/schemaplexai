import { describe, it, expect, vi, beforeEach } from 'vitest'

const mockGet = vi.fn()
const mockPost = vi.fn()

vi.mock('../request', () => ({
  default: {
    get: (...args: unknown[]) => mockGet(...args),
    post: (...args: unknown[]) => mockPost(...args),
  },
}))

vi.mock('@/utils/token', () => ({
  setToken: vi.fn(),
  setRefreshToken: vi.fn(),
  setTenantId: vi.fn(),
}))

import { getTenantList, login } from '../auth'

describe('auth api', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('sends tenantId in the login request body', async () => {
    mockPost.mockResolvedValueOnce({
      accessToken: 'tok',
      refreshToken: 'refresh',
      tokenType: 'Bearer',
    })

    await login({ username: 'alice', password: 'secret', tenantId: '910001' })

    expect(mockPost).toHaveBeenCalledWith('/auth/login', {
      username: 'alice',
      password: 'secret',
      tenantId: '910001',
    })
  })

  it('unwraps paginated tenant responses into an array', async () => {
    const tenants = [{ id: '910001', name: 'Tenant', code: 'T1' }]
    mockGet.mockResolvedValueOnce({ records: tenants, total: 1, current: 1, size: 10 })

    await expect(getTenantList()).resolves.toEqual(tenants)
    expect(mockGet).toHaveBeenCalledWith('/system/tenants')
  })

  it('keeps array tenant responses as-is', async () => {
    const tenants = [{ id: '1', name: 'Tenant', code: 'T1' }]
    mockGet.mockResolvedValueOnce(tenants)

    await expect(getTenantList()).resolves.toEqual(tenants)
  })
})
