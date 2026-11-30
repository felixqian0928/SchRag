<template>
  <el-container class="layout">
    <el-aside width="216px" class="aside">
      <div class="brand">
        <div class="brand-title">校园媒体协作</div>
        <div class="brand-sub">多模态 RAG 智慧协作</div>
      </div>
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
    </el-aside>

    <el-container>
      <el-header class="header">
        <div class="header-left">
          <el-tag v-if="store.user" :type="roleType[store.user.role] as any" effect="plain">
            {{ roleText[store.user.role] }}
          </el-tag>
          <el-tag v-if="store.canManage && !store.isOwner" type="warning" effect="dark">管理员</el-tag>
          <span class="muted">素材必须审批通过才进正式素材库，AI 只提供建议</span>
        </div>
        <div class="header-right">
          <el-tooltip v-if="store.isStudent" :content="store.user?.workStatus === 'OFF'
            ? '当前为「不工作」状态，指派时显示为灰色'
            : '当前为「工作」状态，默认空闲，有冲突任务时显示忙碌'">
            <el-switch v-model="workStatus" active-value="WORKING" inactive-value="OFF"
              active-text="工作" inactive-text="不工作" inline-prompt
              style="--el-switch-on-color: #67c23a" @change="toggleWorkStatus" />
          </el-tooltip>
          <el-tooltip content="通知中心">
            <el-badge :value="store.unread" :hidden="store.unread === 0" :max="99">
              <el-button circle :icon="Bell" @click="router.push('/notifications')" />
            </el-badge>
          </el-tooltip>
          <el-dropdown @command="onCommand">
            <span class="user-chip">
              <el-avatar :size="28" :src="avatarUrl(store.user?.id, store.user?.avatarPath)">
                {{ store.displayName?.slice(0, 1) }}
              </el-avatar>
              {{ store.displayName }}
              <el-icon><ArrowDown /></el-icon>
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
      <el-main class="main">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>

    <el-dialog v-model="profileDialog" title="完善个人档案" width="720px" :close-on-click-modal="false">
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

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const workStatus = ref<'WORKING' | 'OFF'>('WORKING')
const profileDialog = ref(false)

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
}

.aside {
  background: #1f2d3d;
  color: #fff;
  display: flex;
  flex-direction: column;
}

.brand {
  padding: 18px 20px 14px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.brand-title {
  font-size: 17px;
  font-weight: 700;
  color: #fff;
}

.brand-sub {
  font-size: 12px;
  color: #8b9bb4;
  margin-top: 4px;
}

.menu {
  border-right: none;
  background: transparent;
  flex: 1;
}

.menu :deep(.el-menu-item) {
  color: #c0c9d6;
}

.menu :deep(.el-menu-item.is-active) {
  color: #fff;
  background: #2d70f5;
}

.menu :deep(.el-menu-item:hover) {
  background: rgba(255, 255, 255, 0.08);
  color: #fff;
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
}

.header {
  background: #fff;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid #ebeef5;
  height: 58px;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 18px;
}

.user-chip {
  cursor: pointer;
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.main {
  background: #f4f6f9;
  padding: 0;
  overflow-y: auto;
}
</style>
