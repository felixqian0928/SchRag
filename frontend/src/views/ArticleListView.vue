<template>
  <div class="page">
    <div class="page-header">
      <div>
        <h2 class="page-title">宣传稿</h2>
        <div class="page-subtitle">基于已入库素材做 RAG 辅助撰稿，稿件走与素材相同的审批状态机</div>
      </div>
      <el-button type="primary" @click="openCreate">新建稿件</el-button>
    </div>

    <div v-reveal class="card-block">
      <div class="filter-bar">
        <el-select v-model="activityId" placeholder="按活动筛选" clearable style="width: 200px" @change="load">
          <el-option v-for="item in activities" :key="item.id" :label="item.title" :value="item.id" />
        </el-select>
        <el-select v-model="status" placeholder="状态" clearable style="width: 140px" @change="load">
          <el-option label="草稿" value="DRAFT" />
          <el-option label="待审核" value="PENDING" />
          <el-option label="已通过" value="APPROVED" />
          <el-option label="已驳回" value="REJECTED" />
        </el-select>
        <el-checkbox v-model="mine" label="只看我写的" @change="load" />
        <el-button @click="load">查询</el-button>
      </div>

      <el-table v-loading="loading" :data="articles" empty-text="暂无稿件">
        <el-table-column prop="title" label="标题" min-width="220">
          <template #default="{ row }">
            <el-link type="primary" @click="router.push(`/articles/${row.id}/edit`)">{{ row.title }}</el-link>
          </template>
        </el-table-column>
        <el-table-column prop="activityTitle" label="活动" min-width="150" />
        <el-table-column prop="authorName" label="撰写人" width="130" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag size="small" :type="articleStatusType[row.status] as any">{{ articleStatusText[row.status] }}</el-tag>
            <el-tag v-if="row.selfReviewed" size="small" type="info" style="margin-left: 4px">自审</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="currentVersion" label="版本" width="70" />
        <el-table-column label="驳回理由" min-width="160">
          <template #default="{ row }">
            <span v-if="row.lastReviewReason" style="color: #f56c6c">{{ row.lastReviewReason }}</span>
            <span v-else class="muted">-</span>
          </template>
        </el-table-column>
        <el-table-column prop="updatedAt" label="更新时间" width="170" />
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button text type="primary" size="small" @click="router.push(`/articles/${row.id}/edit`)">
              {{ row.authorId === store.user?.id ? '编辑' : '查看' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog append-to-body v-model="dialogVisible" title="新建宣传稿" width="520px">
      <el-form label-width="90px">
        <el-form-item label="所属活动" required>
          <el-select v-model="form.activityId" filterable style="width: 100%" placeholder="选择活动">
            <el-option v-for="item in creatableActivities" :key="item.id" :label="item.title" :value="item.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="稿件标题" required>
          <el-input v-model="form.title" placeholder="例如：十佳歌手大赛圆满落幕" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="create">创建并进入编辑</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { activityApi, articleApi, nodeApi } from '../api'
import type { ActivityVO, ArticleVO, NodeVO } from '../api/types'
import { articleStatusText, articleStatusType } from '../utils/labels'
import { useUserStore } from '../store/user'

const router = useRouter()
const route = useRoute()
const store = useUserStore()

const activities = ref<ActivityVO[]>([])
const articles = ref<ArticleVO[]>([])
const loading = ref(false)
const activityId = ref<number | undefined>(
  route.query.activityId ? Number(route.query.activityId) : undefined
)
const status = ref('')
const mine = ref(false)

const dialogVisible = ref(false)
const creating = ref(false)
const form = reactive({ activityId: undefined as number | undefined, title: '' })

/** 我是一个被指派到的节点对应的活动集合（主负责人 + 工作队伍都算） */
const myNodes = ref<NodeVO[]>([])
const myActivityIds = computed(() => new Set(myNodes.value.map((node) => node.activityId)))

/**
 * 新建稿件时可选的活动：老师/管理员不限；学生只能选自己参与过工作节点的活动，
 * 与后端「只有老师或该活动的节点负责人可以撰写宣传稿」的规则保持一致。
 */
const creatableActivities = computed(() =>
  store.canManage
    ? activities.value
    : activities.value.filter((activity) => myActivityIds.value.has(activity.id))
)

async function load() {
  loading.value = true
  try {
    articles.value = await articleApi.list({
      activityId: activityId.value || undefined,
      status: status.value || undefined,
      mine: mine.value
    })
  } finally {
    loading.value = false
  }
}

function openCreate() {
  if (!creatableActivities.value.length) {
    ElMessage.warning('你还没有被指派到任何活动的工作节点，暂时无法新建稿件，请联系老师派工')
    return
  }
  const preferred = activityId.value
  form.activityId = creatableActivities.value.some((item) => item.id === preferred) ? preferred : undefined
  form.title = ''
  dialogVisible.value = true
}

async function create() {
  if (!form.activityId) {
    ElMessage.warning('请选择活动')
    return
  }
  if (!form.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  creating.value = true
  try {
    const article = await articleApi.create({ activityId: form.activityId, title: form.title.trim(), content: '' })
    dialogVisible.value = false
    router.push(`/articles/${article.id}/edit`)
  } finally {
    creating.value = false
  }
}

onMounted(async () => {
  const [activityList, nodes] = await Promise.all([
    activityApi.list(),
    store.canManage ? Promise.resolve([] as NodeVO[]) : nodeApi.mine().catch(() => [] as NodeVO[])
  ])
  activities.value = activityList
  myNodes.value = nodes
  await load()
})
</script>
