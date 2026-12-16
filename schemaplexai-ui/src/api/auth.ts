import request from './request'
import { setToken, setRefreshToken, setTenantId } from '@/utils/token'
import type { UserInfo, Tenant } from '@/types'

export interface LoginPayload {
  username: string
  password: string
  tenantId: string
}

export interface LoginResult {
  accessToken: string
  refreshToken: string
  tokenType: string
}

export function login(payload: LoginPayload) {
  return request.post<LoginResult>('/auth/login', payload)
}

export function refreshToken(refreshToken: string) {
  return request.post<LoginResult>('/auth/refresh', { refreshToken })
}

export function logout() {
  return request.post<void>('/auth/logout')
}

export function getCurrentUser(): Promise<UserInfo> {
  return request.get<UserInfo>('/system/users/current')
}

interface TenantPage {
  records?: Tenant[]
}

export async function getTenantList(): Promise<Tenant[]> {
  const result = await request.get<Tenant[] | TenantPage>('/system/tenants')
  return Array.isArray(result) ? result : result?.records ?? []
}

export function saveAuth(result: LoginResult, tenantId: string) {
  setToken(result.accessToken)
  setRefreshToken(result.refreshToken)
  setTenantId(tenantId)
}
