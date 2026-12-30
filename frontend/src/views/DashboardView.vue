<template>
  <div class="page dashboard-page">
    <section class="hero">
      <div class="hero-main">
        <div class="hero-eyebrow">
          <el-icon><Sunny /></el-icon>
          {{ dateLabel }} · 校园媒体中心
        </div>
        <h1 class="hero-title">{{ greeting }}，{{ store.displayName }}</h1>
        <p class="hero-desc">
          {{ heroSummary }}
        </p>
        <div class="hero-actions">
          <el-button type="primary" size="large" @click="router.push('/my-nodes')">
            <el-icon style="margin-right: 6px"><List /></el-icon>查看我的工作节点
          </el-button>
          <el-button size="large" @click="router.push('/library')">
            <el-icon style="margin-right: 6px"><PictureRounded /></el-icon>进入素材库
          </el-button>
        </div>
      </div>
      <div class="hero-side">
        <el-button size="large" @click="router.push('/my-materials')">
          <el-icon><Upload /></el-icon>提交素材
        </el-button>
        <el-button size="large" @click="router.push('/articles')">
          <el-icon><EditPen /></el-icon>写宣传稿
        </el-button>
        <el-button v-if="store.canManage" size="large" @click="router.push('/activities')">
          <el-icon><Files /></el-icon>管理活动
        </el-button>
      </div>
    </section>

    <div class="stat-grid">
      <div v-for="(item, index) in stats" :key="item.label" v-reveal="index * 70" class="stat-card">
        <div class="stat-ico" :class="item.tone">
          <el-icon><component :is="item.icon" /></el-icon>
        </div>
        <div>
          <div class="stat-value"><AnimatedNumber :value="item.value" /></div>
          <div class="stat-label">{{ item.label }}</div>
        </div>
      </div>
    </div>

    <div v-reveal="60" class="card-block stretch-card nodes-card">
      <div class="section-head">
        <div class="section-title">我负责的工作节点</div>
        <el-button text type="primary" @click="router.push('/my-nodes')">全部节点</el-button>
      </div>
      <el-table :data="nodes" height="100%" size="default" empty-text="暂无指派给你的节点">
        <el-table-column prop="activityTitle" label="活动" min-width="180" />
        <el-table-column prop="name" label="节点" min-width="150" />
        <el-table-column label="类型" width="120">
          <template #default="{ row }">
            <span class="muted">{{ nodeTypeText[row.type] || row.type }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="110">
          <template #default="{ row }">
            <el-tag size="small" :type="nodeStatusType[row.status] as any">{{ nodeStatusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="materialCount" label="已提素材" width="100" align="center" />
        <el-table-column label="操作" width="120" align="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="router.push(`/activities/${row.activityId}`)">
              查看活动
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div v-if="store.canManage" v-reveal="60" class="card-block stretch-card">
      <div class="section-head">
        <div class="section-title">待我审批</div>
        <el-button text type="primary" @click="router.push('/review')">进入审批中心</el-button>
      </div>
      <el-empty v-if="pendingMaterials.length === 0 && pendingArticles.length === 0" description="暂无待审批内容"
        :image-size="70" />
      <template v-else>
        <div v-for="(item, index) in pendingMaterials.slice(0, 5)" :key="`m-${item.id}`" v-reveal="index * 50"
          class="list-row">
          <el-tag size="small" type="warning" effect="light">素材</el-tag>
          <span class="list-title">{{ item.title }}</span>
          <span class="list-meta">{{ item.activityTitle }} · {{ item.uploaderName }}</span>
          <el-button text type="primary" size="small" style="margin-left: auto" @click="router.push('/review')">
            去审批
          </el-button>
        </div>
        <div v-for="(item, index) in pendingArticles.slice(0, 5)" :key="`a-${item.id}`" v-reveal="index * 50"
          class="list-row">
          <el-tag size="small" type="warning" effect="light">稿件</el-tag>
          <span class="list-title">{{ item.title }}</span>
          <span class="list-meta">{{ item.activityTitle }} · {{ item.authorName }}</span>
          <el-button text type="primary" size="small" style="margin-left: auto" @click="router.push('/review')">
            去审批
          </el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, markRaw, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  Checked, DataBoard, EditPen, Files, List, PictureRounded, Sunny, Upload
} from '@element-plus/icons-vue'
import AnimatedNumber from '../components/AnimatedNumber.vue'
import { useUserStore } from '../store/user'
import { articleApi, dashboardApi, materialApi, nodeApi } from '../api'
import type { ArticleVO, DashboardVO, MaterialVO, NodeVO } from '../api/types'
import { nodeStatusText, nodeStatusType, nodeTypeText } from '../utils/labels'

const router = useRouter()
const store = useUserStore()

const summary = reactive<DashboardVO>({
  activities: 0,
  pendingMaterials: 0,
  pendingArticles: 0,
  myNodes: 0,
  approvedMaterials: 0,
  unreadNotifications: 0
})
const nodes = ref<NodeVO[]>([])
const pendingMaterials = ref<MaterialVO[]>([])
const pendingArticles = ref<ArticleVO[]>([])

const weekdays = ['周日', '周一', '周二', '周三', '周四', '周五', '周六']

const now = new Date()
const dateLabel = `${now.getMonth() + 1} 月 ${now.getDate()} 日 ${weekdays[now.getDay()]}`
const greeting = computed(() => {
  const hour = now.getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const stats = computed(() => [
  { label: '进行中活动', value: summary.activities, icon: markRaw(DataBoard), tone: '' },
  { label: '已入库素材', value: summary.approvedMaterials, icon: markRaw(PictureRounded), tone: 'tone-ok' },
  {
    label: '待审批（素材 + 稿件）',
    value: summary.pendingMaterials + summary.pendingArticles,
    icon: markRaw(Checked),
    tone: 'tone-warn'
  },
  { label: '我负责的未完成节点', value: summary.myNodes, icon: markRaw(List), tone: 'tone-violet' }
])

const heroSummary = computed(() => {
  const pending = summary.pendingMaterials + summary.pendingArticles
  const parts: string[] = []
  if (store.canManage && pending > 0) parts.push(`有 ${pending} 项内容等待审批`)
  if (summary.myNodes > 0) parts.push(`${summary.myNodes} 个工作节点待完成`)
  if (store.unread > 0) parts.push(`${store.unread} 条未读通知`)
  if (parts.length === 0) return '当前没有待处理的紧急事项，可以从素材库或宣传稿开始新的工作。'
  return `${parts.join('，')}。素材需审批通过才会进入正式素材库，AI 只提供建议。`
})

onMounted(async () => {
  const [dashboard, myNodes] = await Promise.all([dashboardApi.summary(), nodeApi.mine()])
  Object.assign(summary, dashboard)
  nodes.value = myNodes.filter((node) => node.status !== 'DONE')
  if (store.canManage) {
    const [materials, articles] = await Promise.all([materialApi.pending(), articleApi.pending()])
    pendingMaterials.value = materials
    pendingArticles.value = articles
  }
})
</script>

<style scoped>
.dashboard-page {
  display: flex;
  flex-direction: column;
  min-height: calc(100vh - 64px);
}

.stretch-card {
  flex: 1 1 auto;
  display: flex;
  flex-direction: column;
  min-height: 0;
}

.stretch-card > .el-table {
  flex: 1 1 auto;
  margin-top: 4px;
}
</style>
