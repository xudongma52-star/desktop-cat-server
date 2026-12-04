import { apiRequest } from './http'

export interface OrganizationSource {
  recordId: number; title: string; recordType: string; version: number; characters: number; needsOrganization: boolean
}
export interface OrganizationTask {
  taskId: string; mode: 'LOCAL' | 'SERVER'; recordType: string; topic: string
  status: 'WAITING_LOCAL' | 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
  targetId: number | null; targetVersion: number | null; error: string | null; createdAt: string
}
export interface OrganizationDetail {
  task: OrganizationTask; sources: { recordId: number; version: number }[]; resultIds: number[]; instruction: string
  usage: { model?: string; inputTokens?: number; outputTokens?: number }
}
export const organizationStatus: Record<OrganizationTask['status'], string> = {
  WAITING_LOCAL: '等待本机 Codex', QUEUED: '排队中', RUNNING: '豆包整理中',
  COMPLETED: '已完成', FAILED: '失败', CANCELLED: '已取消',
}
export const activeOrganization = (task: OrganizationTask) => ['WAITING_LOCAL', 'QUEUED', 'RUNNING'].includes(task.status)
export function listOrganizationSources(recordType = '') {
  return apiRequest<OrganizationSource[]>(`/api/wiki/organization/sources?recordType=${encodeURIComponent(recordType)}`)
}
export function listOrganizationTasks() { return apiRequest<OrganizationDetail[]>('/api/wiki/organization/tasks') }
export function createOrganization(input: { mode: 'LOCAL' | 'SERVER'; recordType: string; topic: string; sourceIds: number[]; targetId?: number }) {
  return apiRequest<OrganizationDetail>('/api/wiki/organization/tasks', { method: 'POST', body: JSON.stringify(input) })
}
export function cancelOrganization(id: string) {
  return apiRequest<OrganizationDetail>(`/api/wiki/organization/tasks/${id}/cancel`, { method: 'POST' })
}
