<template>
  <div class="venue-list-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>球馆列表</span>
          <div class="header-actions">
            <el-button @click="importVisible = true">导入 Excel</el-button>
            <el-button type="primary" @click="openCreate">新增球馆</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="filters" @submit.prevent="handleFilterChange">
        <el-form-item label="状态">
          <el-select v-model="filterStatus" style="width: 120px" @change="handleFilterChange">
            <el-option label="已发布" :value="1" />
            <el-option label="隐藏" :value="0" />
            <el-option label="全部在库" :value="-1" />
          </el-select>
        </el-form-item>
        <el-form-item label="城市">
          <el-select
            v-model="filterCity"
            placeholder="全部城市"
            clearable
            filterable
            allow-create
            default-first-option
            style="width: 160px"
            @change="handleFilterChange"
          >
            <el-option v-for="city in cityOptions" :key="city" :label="city" :value="city" />
          </el-select>
        </el-form-item>
        <el-form-item label="坐标">
          <el-select v-model="filterGeo" style="width: 120px" @change="handleFilterChange">
            <el-option label="全部坐标" value="" />
            <el-option label="有坐标" value="located" />
            <el-option label="无坐标" value="unlocated" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input
            v-model="filterKeyword"
            placeholder="球馆名 / 地址 / 区域 / #ID"
            clearable
            style="width: 240px"
            @clear="handleFilterChange"
            @keyup.enter="handleFilterChange"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" @click="handleFilterChange">查询</el-button>
          <el-button @click="handleReset">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="venueList" stripe border v-loading="loading">
        <el-table-column prop="id" label="ID" width="90" />
        <el-table-column prop="name" label="球馆名称" min-width="160" show-overflow-tooltip />
        <el-table-column prop="city" label="城市" width="100" />
        <el-table-column prop="district" label="区域" width="100" />
        <el-table-column prop="address" label="详细地址" min-width="180" show-overflow-tooltip />
        <el-table-column prop="table_count" label="球桌数" width="80" align="center" />
        <el-table-column prop="status" label="状态" width="150">
          <template #default="{ row }">
            <el-tag :type="getVenueStatusType(row.status)">
              {{ getVenueStatusLabel(row.status) }}
            </el-tag>
            <el-tag v-if="row.geo_status !== 1" type="warning" class="no-location-tag">无坐标</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="created_at" label="录入时间" width="170">
          <template #default="{ row }">{{ formatLocalDateTime(row.created_at) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="showDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[10, 20, 50]"
          layout="total, sizes, prev, pager, next"
          @size-change="handleSizeChange"
          @current-change="handlePageChange"
        />
      </div>
    </el-card>

    <venue-detail-dialog
      v-model="detailVisible"
      :venue="currentVenue"
      @edit="openEdit"
    />

    <venue-edit-dialog
      v-model="editVisible"
      :venue="editingVenue"
      @saved="handleEditSaved"
    />

    <venue-import-dialog
      v-model="importVisible"
      @imported="showLatestByStatus"
    />
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getVenueCities, getVenueList, type Venue, type VenueGeoFilter } from '@/api/venue'
import { formatLocalDateTime } from '@/utils/datetime'
import {
  buildVenueListQueryParams,
  getVenueStatusLabel,
  getVenueStatusType,
  parseVenueListRouteQuery
} from '@/utils/venue-form'
import VenueDetailDialog from './detail-dialog.vue'
import VenueEditDialog from './edit-dialog.vue'
import VenueImportDialog from './import-dialog.vue'

const route = useRoute()
const router = useRouter()
const loading = ref(false)
const venueList = ref<Venue[]>([])
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const filterStatus = ref(1)
const filterCity = ref('')
const filterGeo = ref<VenueGeoFilter>('')
const filterKeyword = ref('')
const cityOptions = ref<string[]>([])

const detailVisible = ref(false)
const currentVenue = ref<Venue | null>(null)
const editVisible = ref(false)
const editingVenue = ref<Venue | null>(null)
const importVisible = ref(false)

const loadCities = async () => {
  try {
    const res = await getVenueCities()
    if (res.success) cityOptions.value = res.list
  } catch {
    // 城市下拉为辅助筛选项，失败时仍支持直接输入城市名筛选
  }
}

const fetchVenueList = async () => {
  loading.value = true
  try {
    const res = await getVenueList(
      buildVenueListQueryParams({
        page: page.value,
        pageSize: pageSize.value,
        scope: 'catalog',
        status: filterStatus.value,
        city: filterCity.value,
        keyword: filterKeyword.value,
        geoFilter: filterGeo.value
      })
    )
    if (res.success) {
      venueList.value = res.list
      total.value = res.total
    }
  } catch {
    // 请求层已统一弹出错误提示
  } finally {
    loading.value = false
  }
}

const handleFilterChange = () => {
  page.value = 1
  fetchVenueList()
}

const applyRouteQuery = () => {
  const parsed = parseVenueListRouteQuery(route.query)
  filterStatus.value = parsed.status
  filterKeyword.value = parsed.keyword
  page.value = 1
}

const handleReset = () => {
  filterStatus.value = 1
  filterCity.value = ''
  filterGeo.value = ''
  filterKeyword.value = ''
  page.value = 1
  if (Object.keys(route.query).length > 0) {
    void router.replace({ path: '/venues/list' })
    return
  }
  fetchVenueList()
}

const handleSizeChange = (val: number) => {
  pageSize.value = val
  page.value = 1
  fetchVenueList()
}

const handlePageChange = (val: number) => {
  page.value = val
  fetchVenueList()
}

const showDetail = (venue: Venue) => {
  currentVenue.value = venue
  detailVisible.value = true
}

const openCreate = () => {
  editingVenue.value = null
  editVisible.value = true
}

const openEdit = (venue: Venue) => {
  editingVenue.value = venue
  editVisible.value = true
}

const showLatestByStatus = (status: number) => {
  filterStatus.value = status === 0 || status === 1 ? status : 1
  filterCity.value = ''
  filterGeo.value = ''
  filterKeyword.value = ''
  page.value = 1
  fetchVenueList()
}

const handleEditSaved = (payload: { created: boolean; status: number }) => {
  if (payload.created) {
    showLatestByStatus(payload.status)
    return
  }
  fetchVenueList()
}

watch(
  () => [route.query.keyword, route.query.status],
  () => {
    applyRouteQuery()
    fetchVenueList()
  }
)

onMounted(() => {
  applyRouteQuery()
  void loadCities()
  fetchVenueList()
})
</script>

<style scoped lang="scss">
.venue-list-page {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.header-actions {
  display: flex;
  gap: 12px;

  .el-button + .el-button {
    margin-left: 0;
  }
}

.filters {
  margin-bottom: 4px;
}

.pagination {
  margin-top: 20px;
  display: flex;
  justify-content: flex-end;
}

.no-location-tag {
  margin-left: 6px;
}
</style>
