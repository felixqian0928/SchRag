<template>
  <el-container class="layout">
    <el-aside width="236px" class="aside">
      <div class="brand">
        <div class="brand-mark">媒</div>
        <div class="brand-text">
          <div class="brand-title">校园媒体协作</div>
          <div class="brand-sub">多模态 RAG 智慧协作</div>
        </div>
      </div>
      <div class="menu-caption">工作空间</div>
      <el-menu :default-active="activeMenu" router class="menu">
        <el-menu-item index="/">
          <el-icon><DataBoard /></el-icon>
          <span>工作台</span>
        </el-menu-item>
        <el-menu-item index="/activities">
          <el-icon><Files /></el-icon>
          <span>活动管理</span>
        </el-menu-item>
        <el-menu-item index="/my-nodes">
          <el-icon><List /></el-icon>
          <span>我的工作节点</span>
        </el-menu-item>
        <el-menu-item index="/my-materials">
          <el-icon><Upload /></el-icon>
          <span>我的提交</span>
        </el-menu-item>
        <el-menu-item index="/library">
          <el-icon><PictureRounded /></el-icon>
          <span>正式素材库</span>
        </el-menu-item>
        <el-menu-item v-if="store.canManage" index="/review">
          <el-icon><Checked /></el-icon>
          <span>审批中心</span>
        </el-menu-item>
        <el-menu-item index="/articles">
          <el-icon><EditPen /></el-icon>
          <span>宣传稿</span>
        </el-menu-item>
        <el-menu-item index="/notifications">
          <el-icon><Bell /></el-icon>
          <span>通知中心</span>
          <el-badge v-if="store.unread > 0" is-dot class="menu-badge" />
        </el-menu-item>
        <el-menu-item index="/profile">
          <el-icon><User /></el-icon>
          <span>个人档案</span>
        </el-menu-item>
        <el-menu-item v-if="store.canManage" index="/members">
          <el-icon><UserFilled /></el-icon>
          <span>组织与成员</span>
        </el-menu-item>
      </el-menu>
      <div class="aside-foot">
        <span class="aside-dot" />
        素材需审批入库 · AI 仅提供建议
      </div>
    </el-aside>

    <el-container class="right">
      <el-header class="header" :class="{ 'is-scrolled': scrolled }">
        <div class="header-left">
          <el-tag v-if="store.user" :type="roleType[store.user.role] as any" effect="light" round>
            {{ roleText[store.user.role] }}
          </el-tag>
          <el-tag v-if="store.canManage && !store.isOwner" type="warning" effect="light" round>管理员</el-tag>
          <span class="header-hint">活动建项 · 素材协同 · 审批留痕</span>
        </div>
        <div class="header-right">
          <el-tooltip v-if="store.isStudent" :content="store.user?.workStatus === 'OFF'
            ? '当前为「不工作」状态，指派时显示为灰色'
            : '当前为「工作」状态，默认空闲，有冲突任务时显示忙碌'">
            <el-switch v-model="workStatus" active-value="WORKING" inactive-value="OFF"
              active-text="工作" inactive-text="不工作" inline-prompt class="work-switch"
              @change="toggleWorkStatus" />
          </el-tooltip>
          <el-tooltip content="通知中心">
            <el-badge :value="store.unread" :hidden="store.unread === 0" :max="99">
              <el-button circle :icon="Bell" class="icon-btn" @click="router.push('/notifications')" />
            </el-badge>
          </el-tooltip>
          <div class="divider-v" />
          <el-dropdown @command="onCommand">
            <span class="user-chip">
              <el-avatar :size="30" :src="avatarUrl(store.user?.id, store.user?.avatarPath)">
                {{ store.displayName?.slice(0, 1) }}
              </el-avatar>
              <span class="user-name">{{ store.displayName }}</span>
              <el-icon class="user-caret"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="profile">个人档案</el-dropdown-item>
                <el-dropdown-item command="account">账号：{{ store.user?.username }}</el-dropdown-item>
                <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>
      <el-main class="main" @scroll.passive="onMainScroll">
        <FloatingDecor variant="app" />
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>

    <el-dialog append-to-body v-model="profileDialog" title="完善个人档案" width="720px" :close-on-click-modal="false">
      <div class="muted" style="margin-bottom: 14px; line-height: 1.7">
        你已加入组织。填写档案后系统会把技能与意向提炼成标签，老师指派活动时可以看到并优先考虑合适的同学。
      </div>
      <ProfileForm @saved="onProfileSaved" />
    </el-dialog>
  </el-container>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Bell } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store/user'
import { roleText, roleType } from '../utils/labels'
import { avatarUrl } from '../api/http'
import { profileApi } from '../api'
import ProfileForm from '../components/ProfileForm.vue'
import FloatingDecor from '../components/FloatingDecor.vue'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const workStatus = ref<'WORKING' | 'OFF'>('WORKING')
const profileDialog = ref(false)
const scrolled = ref(false)

function onMainScroll(event: Event) {
  scrolled.value = (event.target as HTMLElement).scrollTop > 6
}

const activeMenu = computed(() => {
  if (route.path.startsWith('/activities')) return '/activities'
  if (route.path.startsWith('/articles')) return '/articles'
  return route.path
})

let timer: number | undefined

onMounted(async () => {
  if (!store.user) {
    await store.fetchMe()
  }
  workStatus.value = store.user?.workStatus === 'OFF' ? 'OFF' : 'WORKING'
  await store.refreshUnread()
  timer = window.setInterval(() => store.refreshUnread(), 30000)
  // 新加入的学生：档案没完善就弹窗提醒
  if (store.isStudent && store.user?.joinStatus === 'ACTIVE' && !store.user.profileCompleted) {
    profileDialog.value = true
  }
})

onUnmounted(() => {
  if (timer) window.clearInterval(timer)
})

watch(() => route.path, () => store.refreshUnread())

async function toggleWorkStatus(value: string | number | boolean) {
  try {
    const next = value === 'OFF' ? 'OFF' : 'WORKING'
    const user = await profileApi.setWorkStatus(next)
    if (store.user) store.user.workStatus = user.workStatus
    ElMessage.success(next === 'OFF' ? '已切换为「不工作」，指派列表里会显示为灰色' : '已切换为「工作」，默认空闲')
  } catch {
    workStatus.value = store.user?.workStatus === 'OFF' ? 'OFF' : 'WORKING'
  }
}

function onProfileSaved() {
  profileDialog.value = false
  if (store.user) store.user.profileCompleted = true
  ElMessage.success('档案已保存，之后可以在「个人档案」里继续修改')
}

function onCommand(command: string) {
  if (command === 'logout') {
    store.logout()
    router.replace('/login')
  } else if (command === 'profile') {
    router.push('/profile')
  }
}
</script>

<style scoped>
.layout {
  height: 100vh;
  background: var(--page-bg);
}

/* 侧栏 */
.aside {
  position: relative;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  color: #fff;
  background:
    radial-gradient(120% 40% at 50% 0%, rgba(61, 107, 255, 0.26) 0%, rgba(61, 107, 255, 0) 62%),
    linear-gradient(180deg, var(--sidebar-top) 0%, var(--sidebar-bottom) 100%);
  border-right: 1px solid rgba(255, 255, 255, 0.05);
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 20px 18px 18px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.07);
}

.brand-mark {
  display: grid;
  place-items: center;
  flex: none;
  width: 38px;
  height: 38px;
  border-radius: 11px;
  font-size: 17px;
  font-weight: 700;
  color: #fff;
  background: linear-gradient(140deg, #5c86ff, #2f55e0);
  box-shadow: 0 10px 22px -12px rgba(61, 107, 255, 0.95), inset 0 1px 0 rgba(255, 255, 255, 0.32);
}

.brand-title {
  font-size: 15px;
  font-weight: 620;
  letter-spacing: 0.01em;
  color: #fff;
}

.brand-sub {
  margin-top: 2px;
  font-size: 11.5px;
  color: var(--sidebar-fg-dim);
}

.menu-caption {
  padding: 18px 24px 8px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.08em;
  text-transform: uppercase;
  color: #5f6d84;
}

.menu {
  flex: 1;
  overflow-y: auto;
  padding: 0 10px 10px;
  border-right: none;
  background: transparent;
}

.menu :deep(.el-menu-item) {
  position: relative;
  height: 42px;
  margin-bottom: 2px;
  padding: 0 12px !important;
  border-radius: var(--radius-md);
  font-size: 13.5px;
  font-weight: 500;
  color: var(--sidebar-fg);
  transition:
    background 0.16s ease,
    color 0.16s ease,
    transform 0.3s var(--ease-spring);
}

.menu :deep(.el-menu-item:hover) {
  transform: translateX(2px);
}

.menu :deep(.el-menu-item .el-icon) {
  margin-right: 10px;
  font-size: 17px;
  color: var(--sidebar-fg-dim);
  transition: color 0.16s ease, transform 0.24s cubic-bezier(0.16, 1, 0.3, 1);
}

.menu :deep(.el-menu-item:hover) {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}

.menu :deep(.el-menu-item:hover .el-icon) {
  color: #cdd8ee;
  transform: translateX(2px);
}

.menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: linear-gradient(90deg, rgba(61, 107, 255, 0.34) 0%, rgba(61, 107, 255, 0.12) 100%);
  box-shadow: inset 0 0 0 1px rgba(124, 155, 255, 0.24);
  animation: nav-pop 0.42s var(--ease-spring);
}

@keyframes nav-pop {
  0% {
    transform: scale(0.96);
  }
  55% {
    transform: scale(1.025);
  }
  100% {
    transform: none;
  }
}

.menu :deep(.el-menu-item.is-active .el-icon) {
  color: #a9c1ff;
}

.menu :deep(.el-menu-item.is-active)::before {
  content: '';
  position: absolute;
  left: 0;
  top: 50%;
  width: 3px;
  height: 18px;
  border-radius: 0 3px 3px 0;
  background: linear-gradient(180deg, #8fadff, #3d6bff);
  transform: translateY(-50%);
  box-shadow: 0 0 12px rgba(61, 107, 255, 0.85);
}

.menu-badge {
  margin-left: auto;
  display: inline-flex;
  align-items: center;
  height: 1em;
}

/* is-dot 默认是绝对定位到右上角，父级没有内容高度时会歪到文字下方；
   改成流式元素，交给 flex 垂直居中 */
.menu-badge :deep(.el-badge__content.is-dot) {
  position: static;
  transform: none;
  width: 8px;
  height: 8px;
  padding: 0;
  border: none;
  background: #ff7a6b;
  box-shadow: 0 0 0 3px rgba(255, 122, 107, 0.18);
  animation: dot-pulse 1.8s var(--ease-soft) infinite;
}

@keyframes dot-pulse {
  0%,
  100% {
    scale: 1;
  }
  50% {
    scale: 1.5;
  }
}

.aside-foot {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 14px 20px 16px;
  border-top: 1px solid rgba(255, 255, 255, 0.06);
  font-size: 11.5px;
  line-height: 1.5;
  color: #64718a;
}

.aside-dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #4b9d78;
  box-shadow: 0 0 8px rgba(75, 157, 120, 0.8);
}

/* 右侧 */
.right {
  min-width: 0;
}

.header {
  position: sticky;
  top: 0;
  z-index: 20;
  transition: box-shadow 0.28s ease, background 0.28s ease;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 64px;
  padding: 0 26px;
  background: rgba(255, 255, 255, 0.82);
  border-bottom: 1px solid var(--line-1);
  backdrop-filter: blur(14px) saturate(1.6);
}

/* 内容开始滚动后顶栏加重层级，避免和卡片粘在一起 */
.header.is-scrolled {
  background: rgba(255, 255, 255, 0.94);
  box-shadow: 0 10px 28px -24px rgba(22, 32, 47, 0.85);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.header-hint {
  padding-left: 4px;
  overflow: hidden;
  font-size: 12.5px;
  color: var(--ink-400);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.header-right {
  display: flex;
  flex: none;
  align-items: center;
  gap: 14px;
}

.work-switch {
  --el-switch-on-color: #1fa971;
  --el-switch-off-color: #c3cad8;
  font-size: 12px;
}

.icon-btn {
  color: var(--ink-700);
  border-color: var(--line-1);
  background: #fff;
  transition: color 0.16s ease, border-color 0.16s ease, box-shadow 0.16s ease;
}

.icon-btn:hover {
  color: var(--brand-600);
  border-color: var(--brand-200);
  box-shadow: 0 6px 16px -12px rgba(61, 107, 255, 0.9);
}

.divider-v {
  width: 1px;
  height: 22px;
  background: var(--line-1);
}

.user-chip {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 4px;
  border: 1px solid transparent;
  border-radius: var(--radius-pill);
  font-size: 13.5px;
  cursor: pointer;
  transition: background 0.16s ease, border-color 0.16s ease;
}

.user-chip:hover {
  background: var(--surface-sunken);
  border-color: var(--line-1);
}

.user-name {
  font-weight: 500;
  color: var(--ink-900);
}

.user-caret {
  font-size: 12px;
  color: var(--ink-400);
}

.main {
  min-width: 0;
  padding: 0;
  overflow-y: auto;
  background:
    radial-gradient(70% 50% at 100% 0%, #eef2fc 0%, rgba(238, 242, 252, 0) 55%),
    var(--page-bg);
}

@media (max-width: 1180px) {
  .header-hint {
    display: none;
  }
}

@media (prefers-reduced-motion: reduce) {
  .menu :deep(.el-menu-item),
  .menu :deep(.el-menu-item.is-active),
  .menu :deep(.el-menu-item:hover),
  .menu-badge :deep(.el-badge__content.is-dot),
  .icon-btn,
  .user-chip {
    animation: none !important;
    transition: none !important;
    transform: none !important;
  }
}
</style>
