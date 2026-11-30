import { api } from './http'
import type {
  ArticleVersionVO,
  ActivityVO, AiDraft, AiPolish, AiSearchHit, AiTagSuggestion, AiTaskLog, ArticleVO,
  AssignmentPlanVO, CandidateVO, DashboardVO, InviteVO, JoinApplicationVO, MaterialVO,
  MemberProfileVO, NodeVO, NodeWorkerVO, NotificationVO, ReviewVO, UserVO, VersionVO
} from './types'

export const authApi = {
  login: (username: string, password: string) =>
    api.post<{ token: string; user: UserVO }>('/auth/login', { username, password }),
  register: (form: FormData) => api.upload<UserVO>('/auth/register', form),
  me: () => api.get<{ user: UserVO; unread: number }>('/auth/me'),
  logout: () => api.post<{ blacklisted: boolean; message: string }>('/auth/logout')
}

export const userApi = {
  list: (params?: { role?: string; keyword?: string }) => api.get<UserVO[]>('/users', params),
  changeRole: (id: number, role: string) => api.patch<UserVO>(`/users/${id}/role`, { role }),
  changeAdmin: (id: number, admin: boolean) => api.patch<UserVO>(`/users/${id}/admin`, { admin })
}

export const profileApi = {
  me: () => api.get<MemberProfileVO>('/profile/me'),
  detail: (userId: number) => api.get<MemberProfileVO>(`/profile/${userId}`),
  members: (keyword?: string) => api.get<MemberProfileVO[]>('/profile/members', { keyword }),
  save: (data: {
    gender?: string; studentNo?: string; college?: string; major?: string; className?: string
    specialties?: string
    workIntents?: string[]; dailyHours?: number; availableFrom?: string; availableTo?: string
    workExperience?: string; skills?: Array<{ name: string; proficiency: number }>
  }) => api.put<MemberProfileVO>('/profile', data),
  setWorkStatus: (workStatus: 'WORKING' | 'OFF') =>
    api.patch<UserVO>('/profile/work-status', { workStatus }),
  uploadAvatar: (form: FormData) => api.upload<UserVO>('/profile/avatar', form)
}

export const orgApi = {
  invite: () => api.get<InviteVO>('/org/invite'),
  rotateInvite: (inviteCode?: string) => api.put<InviteVO>('/org/invite', { inviteCode }),
  apply: (inviteCode: string, remark?: string) =>
    api.post<JoinApplicationVO>('/org/apply', { inviteCode, remark }),
  myApplication: () => api.get<JoinApplicationVO | null>('/org/application/mine'),
  applications: (status?: string) => api.get<JoinApplicationVO[]>('/org/applications', { status }),
  review: (id: number, result: 'APPROVED' | 'REJECTED', reason?: string) =>
    api.post<JoinApplicationVO>(`/org/applications/${id}/review`, { result, reason })
}

export const activityApi = {
  list: (params?: { status?: string; keyword?: string }) => api.get<ActivityVO[]>('/activities', params),
  detail: (id: number) => api.get<ActivityVO>(`/activities/${id}`),
  create: (data: { title: string; description?: string; startTime?: string; location?: string }) =>
    api.post<ActivityVO>('/activities', data),
  update: (id: number, data: { title: string; description?: string; startTime?: string; location?: string }) =>
    api.put<ActivityVO>(`/activities/${id}`, data),
  archive: (id: number) => api.post<ActivityVO>(`/activities/${id}/archive`),
  nodes: (id: number) => api.get<NodeVO[]>(`/activities/${id}/nodes`),
  createNode: (id: number, data: {
    name: string; type: string; assigneeId: number
    startTime?: string; endTime?: string; remark?: string
  }) => api.post<NodeVO>(`/activities/${id}/nodes`, data),
  materials: (id: number, params?: Record<string, unknown>) =>
    api.get<MaterialVO[]>(`/activities/${id}/materials`, params),
  articles: (id: number, params?: Record<string, unknown>) =>
    api.get<ArticleVO[]>(`/activities/${id}/articles`, params),
  referenceMaterials: (id: number, limit = 20) =>
    api.get<Array<{ id: number; title: string; fileType: string; description?: string; tags: string[] }>>(
      `/activities/${id}/reference-materials`, { limit })
}

export const nodeApi = {
  mine: () => api.get<NodeVO[]>('/nodes/mine'),
  detail: (id: number) => api.get<NodeVO>(`/nodes/${id}`),
  update: (id: number, data: {
    name?: string; type?: string; assigneeId?: number
    startTime?: string; endTime?: string; remark?: string
  }) => api.put<NodeVO>(`/nodes/${id}`, data),
  updateStatus: (id: number, status: string) => api.patch<NodeVO>(`/nodes/${id}/status`, { status }),
  remove: (id: number) => api.del<void>(`/nodes/${id}`),
  candidates: (id: number, params?: { start?: string; end?: string }) =>
    api.get<AssignmentPlanVO>(`/nodes/${id}/candidates`, params),
  workers: (id: number) => api.get<NodeWorkerVO[]>(`/nodes/${id}/workers`),
  addWorker: (id: number, data: {
    userId: number; force?: boolean; startTime?: string; endTime?: string
  }) => api.post<NodeWorkerVO>(`/nodes/${id}/workers`, data),
  removeWorker: (id: number, userId: number) => api.del<void>(`/nodes/${id}/workers/${userId}`)
}

export const materialApi = {
  library: (params?: Record<string, unknown>) => api.get<MaterialVO[]>('/materials/library', params),
  mine: (params?: Record<string, unknown>) => api.get<MaterialVO[]>('/materials/mine', params),
  pending: () => api.get<MaterialVO[]>('/materials/pending'),
  detail: (id: number) => api.get<MaterialVO>(`/materials/${id}`),
  versions: (id: number) => api.get<VersionVO[]>(`/materials/${id}/versions`),
  reviews: (id: number) => api.get<ReviewVO[]>(`/materials/${id}/reviews`),
  submit: (form: FormData) => api.upload<MaterialVO[]>('/materials', form),
  submitForReview: (id: number) => api.post<MaterialVO>(`/materials/${id}/submit`),
  resubmit: (id: number, form: FormData) => api.upload<MaterialVO>(`/materials/${id}/resubmit`, form),
  review: (id: number, result: 'APPROVED' | 'REJECTED', reason?: string) =>
    api.post<MaterialVO>(`/materials/${id}/review`, { result, reason }),
  addTag: (id: number, tagName: string) => api.post<MaterialVO[]>(`/materials/${id}/tags`,
    { tagName, source: 'MANUAL' }),
  removeTag: (id: number, tagName: string) =>
    api.del<MaterialVO[]>(`/materials/${id}/tags/${encodeURIComponent(tagName)}`),
  remove: (id: number) => api.del<MaterialVO>(`/materials/${id}`)
}

export const articleApi = {
  list: (params?: Record<string, unknown>) => api.get<ArticleVO[]>('/articles', params),
  pending: () => api.get<ArticleVO[]>('/articles/pending'),
  detail: (id: number) => api.get<ArticleVO>(`/articles/${id}`),
  versions: (id: number) => api.get<ArticleVersionVO[]>(`/articles/${id}/versions`),
  deleteVersion: (id: number, versionNo: number) =>
    api.del<void>(`/articles/${id}/versions/${versionNo}`),
  create: (data: { activityId: number; title: string; content?: string }) =>
    api.post<ArticleVO>('/articles', data),
  save: (id: number, data: { title?: string; content?: string; changeNote?: string }) =>
    api.put<ArticleVO>(`/articles/${id}`, data),
  submit: (id: number, data: { title?: string; content?: string; changeNote?: string }) =>
    api.post<ArticleVO>(`/articles/${id}/submit`, data),
  review: (id: number, result: 'APPROVED' | 'REJECTED', reason?: string) =>
    api.post<ArticleVO>(`/articles/${id}/review`, { result, reason })
}

export const notificationApi = {
  list: (unreadOnly = false) => api.get<NotificationVO[]>('/notifications', { unreadOnly }),
  unreadCount: () => api.get<{ count: number }>('/notifications/unread-count'),
  markRead: (id: number) => api.post<void>(`/notifications/${id}/read`),
  markAllRead: () => api.post<void>('/notifications/read-all')
}

export const aiApi = {
  suggestTags: (materialId: number) => api.post<AiTagSuggestion>(`/ai/materials/${materialId}/tags`),
  search: (params: {
    query: string
    activityId?: number
    bizType?: string
    fileType?: string
    tag?: string
    from?: string
    to?: string
    topK?: number
  }) => api.get<AiSearchHit[]>('/ai/search', { ...params }),
  draft: (data: { activityId: number; keywords?: string; tone?: string }) =>
    api.post<AiDraft>('/ai/articles/draft', data),
  polish: (content: string, instruction?: string) =>
    api.post<AiPolish>('/ai/articles/polish', { content, instruction }),
  tasks: (params?: { materialId?: number; limit?: number }) => api.get<AiTaskLog[]>('/ai/tasks', params)
}

export const dashboardApi = {
  summary: () => api.get<DashboardVO>('/dashboard')
}

export type { CandidateVO }
