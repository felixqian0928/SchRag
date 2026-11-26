import { createRouter, createWebHistory } from 'vue-router'
import { useUserStore } from '../store/user'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', name: 'login', component: () => import('../views/LoginView.vue'), meta: { public: true } },
    {
      path: '/',
      component: () => import('../views/LayoutView.vue'),
      children: [
        { path: '', name: 'dashboard', component: () => import('../views/DashboardView.vue') },
        { path: 'activities', name: 'activities', component: () => import('../views/ActivityListView.vue') },
        { path: 'activities/:id', name: 'activity-detail', component: () => import('../views/ActivityDetailView.vue') },
        { path: 'my-nodes', name: 'my-nodes', component: () => import('../views/MyNodesView.vue') },
        { path: 'my-materials', name: 'my-materials', component: () => import('../views/MyMaterialsView.vue') },
        { path: 'library', name: 'library', component: () => import('../views/MaterialLibraryView.vue') },
        {
          path: 'review', name: 'review', component: () => import('../views/ReviewCenterView.vue'),
          meta: { requiresManage: true }
        },
        { path: 'articles', name: 'articles', component: () => import('../views/ArticleListView.vue') },
        { path: 'articles/:id/edit', name: 'article-edit', component: () => import('../views/ArticleEditorView.vue') },
        { path: 'notifications', name: 'notifications', component: () => import('../views/NotificationView.vue') },
        { path: 'profile', name: 'profile', component: () => import('../views/ProfileView.vue') },
        {
          path: 'members', name: 'members', component: () => import('../views/MemberManageView.vue'),
          meta: { requiresManage: true }
        },
        {
          path: 'users', name: 'users', component: () => import('../views/UserManageView.vue'),
          meta: { requiresOwner: true }
        }
      ]
    },
    {
      path: '/join', name: 'join', component: () => import('../views/JoinOrgView.vue'),
      meta: { requiresAuth: true }
    },
    { path: '/:pathMatch(.*)*', redirect: '/' }
  ]
})

router.beforeEach(async (to) => {
  if (to.meta.public) return true
  const store = useUserStore()
  if (!store.token) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  if (!store.user) {
    try {
      await store.fetchMe()
    } catch {
      store.logout()
      return { path: '/login' }
    }
  }
  // 未正式加入组织的学生只能停留在加入页
  if (store.isStudent && store.user?.joinStatus !== 'ACTIVE' && to.name !== 'join') {
    return { path: '/join' }
  }
  if (to.name === 'join' && store.user?.joinStatus === 'ACTIVE') {
    return { path: '/' }
  }
  if (to.meta.requiresOwner && !store.isOwner) {
    return { path: '/' }
  }
  if (to.meta.requiresManage && !store.canManage) {
    return { path: '/' }
  }
  return true
})

export default router
