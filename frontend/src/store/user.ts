import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi, notificationApi } from '../api'
import type { UserVO } from '../api/types'

const TOKEN_KEY = 'campus_token'

export const useUserStore = defineStore('user', () => {
  const token = ref<string>(localStorage.getItem(TOKEN_KEY) || '')
  const user = ref<UserVO | null>(null)
  const unread = ref(0)
  const loading = ref(false)

  const canManage = computed(() => user.value?.role === 'OWNER' || user.value?.admin === true)
  const isTeacher = computed(() => user.value?.role === 'OWNER' || user.value?.role === 'TEACHER')
  const isOwner = computed(() => user.value?.role === 'OWNER')
  const isStudent = computed(() => user.value?.role === 'STUDENT')
  const displayName = computed(() => user.value?.realName || '')

  async function login(username: string, password: string) {
    loading.value = true
    try {
      const res = await authApi.login(username, password)
      token.value = res.token
      user.value = res.user
      localStorage.setItem(TOKEN_KEY, res.token)
      await refreshUnread()
    } finally {
      loading.value = false
    }
  }

  async function fetchMe() {
    if (!token.value) return
    const res = await authApi.me()
    user.value = res.user
    unread.value = res.unread
  }

  async function refreshUnread() {
    if (!token.value) return
    try {
      const res = await notificationApi.unreadCount()
      unread.value = res.count
    } catch {
      // 忽略角标刷新失败，不阻塞主流程
    }
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      // 注销接口失败也要清掉本地状态，避免用户卡在已登录界面
    }
    token.value = ''
    user.value = null
    unread.value = 0
    localStorage.removeItem(TOKEN_KEY)
  }

  return {
    token, user, unread, loading, canManage, isOwner, isTeacher, isStudent, displayName,
    login, fetchMe, refreshUnread, logout
  }
})
