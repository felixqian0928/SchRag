<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">工作台</h2>
        <div class="page-subtitle">
          {{ store.displayName }}，待办与素材概览
        </div>
      </div>
      <el-button v-if="store.canManage" type="primary" @click="router.push('/activities')">管理活动</el-button>
    </div>

    <el-row :gutter="14">
      <el-col :span="6">
        <div class="card-block stat">
          <div class="stat-value">{{ summary.activities }}</div>
          <div class="stat-label">进行中活动</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="card-block stat">
          <div class="stat-value">{{ summary.approvedMaterials }}</div>
          <div class="stat-label">已入库素材</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="card-block stat">
          <div class="stat-value">{{ summary.pendingMaterials + summary.pendingArticles }}</div>
          <div class="stat-label">待审批（素材 + 稿件）</div>
        </div>
      </el-col>
      <el-col :span="6">
        <div class="card-block stat">
          <div class="stat-value">{{ summary.myNodes }}</div>
          <div class="stat-label">我负责的未完成节点</div>
        </div>
      </el-col>
    </el-row>

    <div class="card-block">
      <div class="flex-between" style="margin-bottom: 12px">
        <b>我负责的工作节点</b>
        <el-button text type="primary" @click="router.push('/my-nodes')">去提交素材</el-button>
      </div>
      <el-table :data="nodes" size="small" empty-text="暂无指派给你的节点">
        <el-table-column prop="activityTitle" label="活动" min-width="180" />
        <el-table-column prop="name" label="节点" min-width="150" />
        <el-table-column label="类型" width="120">
          <template #default="{ row }">{{ nodeTypeText[row.type] || row.type }}</template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="nodeStatusType[row.status] as any">{{ nodeStatusText[row.status] }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="materialCount" label="已提素材" width="100" />
        <el-table-column label="操作" width="120">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="router.push(`/activities/${row.activityId}`)">
              查看活动
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div v-if="store.canManage" class="card-block">
      <div class="flex-between" style="margin-bottom: 12px">
        <b>待我审批</b>
        <el-button text type="primary" @click="router.push('/review')">进入审批中心</el-button>
      </div>
      <el-empty v-if="pendingMaterials.length === 0 && pendingArticles.length === 0" description="暂无待审批内容" :image-size="70" />
      <template v-else>
        <div v-for="item in pendingMaterials.slice(0, 5)" :key="`m-${item.id}`" class="pending-row">
          <el-tag size="small" type="warning">素材</el-tag>
          <span class="pending-title">{{ item.title }}</span>
          <span class="muted">{{ item.activityTitle }} · {{ item.uploaderName }}</span>
          <el-button text type="primary" size="small" @click="router.push('/review')">去审批</el-button>
        </div>
        <div v-for="item in pendingArticles.slice(0, 5)" :key="`a-${item.id}`" class="pending-row">
          <el-tag size="small" type="warning">稿件</el-tag>
          <span class="pending-title">{{ item.title }}</span>
          <span class="muted">{{ item.activityTitle }} · {{ item.authorName }}</span>
          <el-button text type="primary" size="small" @click="router.push('/review')">去审批</el-button>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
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
.stat {
  text-align: center;
  padding: 22px 12px;
}

.stat-value {
  font-size: 28px;
  font-weight: 700;
  color: #2d70f5;
}

.stat-label {
  color: #909399;
  font-size: 13px;
  margin-top: 6px;
}

.pending-row {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 0;
  border-bottom: 1px dashed #ebeef5;
}

.pending-title {
  font-weight: 600;
  font-size: 13px;
}
</style>
