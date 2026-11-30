import axios, { type AxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

const http = axios.create({
  baseURL: '/api',
  timeout: 120000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('campus_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body.code === 'number') {
      if (body.code === 0) {
        return body.data
      }
      ElMessage.error(body.message || '请求失败')
      return Promise.reject(new Error(body.message || '请求失败'))
    }
    return body
  },
  (error) => {
    const status = error?.response?.status
    const message = error?.response?.data?.message || error.message || '网络异常'
    if (status === 401) {
      localStorage.removeItem('campus_token')
      if (!location.pathname.startsWith('/login')) {
        location.href = '/login'
      }
      ElMessage.error('登录状态已失效，请重新登录')
    } else {
      ElMessage.error(message)
    }
    return Promise.reject(error)
  }
)

export const api = {
  get<T>(url: string, params?: Record<string, unknown>): Promise<T> {
    return http.get(url, { params }) as unknown as Promise<T>
  },
  post<T>(url: string, data?: unknown, config?: AxiosRequestConfig): Promise<T> {
    return http.post(url, data, config) as unknown as Promise<T>
  },
  put<T>(url: string, data?: unknown): Promise<T> {
    return http.put(url, data) as unknown as Promise<T>
  },
  patch<T>(url: string, data?: unknown): Promise<T> {
    return http.patch(url, data) as unknown as Promise<T>
  },
  del<T>(url: string): Promise<T> {
    return http.delete(url) as unknown as Promise<T>
  },
  upload<T>(url: string, form: FormData): Promise<T> {
    return http.post(url, form, { headers: { 'Content-Type': 'multipart/form-data' } }) as unknown as Promise<T>
  }
}

export function fileUrl(materialId: number): string {
  const token = localStorage.getItem('campus_token') || ''
  return `/api/files/material/${materialId}?token=${encodeURIComponent(token)}`
}

export function versionFileUrl(materialId: number, versionNo: number): string {
  const token = localStorage.getItem('campus_token') || ''
  return `/api/files/material/${materialId}/version/${versionNo}?token=${encodeURIComponent(token)}`
}

export function avatarUrl(userId?: number, avatarPath?: string): string {
  if (!userId) return ''
  const token = localStorage.getItem('campus_token') || ''
  // 带上文件名做版本号：换头像后 URL 变化，浏览器不会继续用旧缓存
  const version = avatarPath ? avatarPath.split('/').pop() : ''
  const suffix = version ? `&v=${encodeURIComponent(version)}` : ''
  return `/api/files/avatar/${userId}?token=${encodeURIComponent(token)}${suffix}`
}

export function downloadUrl(materialId: number): string {
  const token = localStorage.getItem('campus_token') || ''
  return `/api/files/material/${materialId}?download=true&token=${encodeURIComponent(token)}`
}

export function thumbnailUrl(materialId: number): string {
  const token = localStorage.getItem('campus_token') || ''
  return `/api/files/material/${materialId}/thumbnail?token=${encodeURIComponent(token)}`
}
