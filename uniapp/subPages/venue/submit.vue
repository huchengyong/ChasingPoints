<template>
	<view class="submit-page" :class="{ 'dark-mode': isDarkMode }">
		<scroll-view class="submit-scroll" scroll-y>
			<view class="submit-content">
				<view class="page-intro">
					<view class="intro-copy">
						<text class="intro-eyebrow">绑定常玩球馆</text>
						<text class="intro-title">{{ introCopy.title }}</text>
						<text class="intro-desc">{{ introCopy.desc }}</text>
					</view>
				</view>

		<view class="form-section">
			<view class="section-head">
				<text class="section-title">常玩球馆资料</text>
				<text class="section-tip">{{ introCopy.sectionTip }}</text>
			</view>

			<!-- #ifdef MP-WEIXIN -->
			<view class="form-group">
				<view class="label-row">
					<text class="form-label">地图选点</text>
					<text :class="form.location ? 'label-complete' : 'label-optional'">{{ form.location ? '已选点' : '推荐' }}</text>
				</view>
				<view v-if="form.location" class="location-picker">
					<view class="location-copy">
						<text class="location-title">{{ form.location.name || '已选位置' }}</text>
						<text v-if="form.location.address" class="location-subtitle">{{ form.location.address }}</text>
					</view>
					<view class="location-actions">
						<text class="location-action" @tap="handleChooseLocation">重新选择</text>
						<text class="location-action is-muted" @tap="handleClearLocation">清除</text>
					</view>
				</view>
				<view v-else class="form-input form-picker is-placeholder" @tap="handleChooseLocation">
					<text class="picker-value">在地图上选点，自动填充球馆信息</text>
					<text class="picker-arrow">›</text>
				</view>
				<text class="field-hint">{{ locationFieldHint }}</text>
			</view>
			<!-- #endif -->

			<view class="form-group" :class="getFieldClass('name')">
				<view class="label-row">
					<text class="form-label">球馆名称</text>
					<text :class="requiredFieldStatus.name ? 'label-complete' : 'label-required'">{{ requiredFieldStatus.name ? '已完成' : '必填' }}</text>
				</view>
				<input class="form-input" :class="{ 'input-missing': showValidation && !requiredFieldStatus.name }" v-model="form.name" placeholder-style="color: #9A8C67" placeholder="例如：星轨台球俱乐部" maxlength="50" />
				<view class="field-meta">
					<text class="field-hint">建议填写门店常用名称，方便大家识别。</text>
					<text class="field-count">{{ form.name.length }}/50</text>
				</view>
			</view>

			<view class="form-group" :class="getFieldClass('region')">
				<view class="label-row">
					<text class="form-label">地区</text>
					<text :class="requiredFieldStatus.region ? 'label-complete' : 'label-required'">{{ requiredFieldStatus.region ? '已完成' : '必填' }}</text>
				</view>
				<picker
					mode="multiSelector"
					:range="areaColumns"
					range-key="name"
					:value="areaColumnIndexes"
					:disabled="submitting || (areaLoading && !areaReady)"
					@change="handleAreaConfirm"
					@columnchange="handleAreaColumnChange"
				>
					<view class="form-input form-picker" :class="{ 'input-missing': showValidation && !requiredFieldStatus.region, 'is-placeholder': !form.regionText }">
						<text class="picker-value">{{ form.regionText || (areaLoading && !areaReady ? '地区加载中...' : '请选择省 / 市 / 区') }}</text>
						<text class="picker-arrow">›</text>
					</view>
				</picker>
				<text class="field-hint">{{ regionFieldHint }}</text>
			</view>

			<view class="form-group" :class="getFieldClass('address')">
				<view class="label-row">
					<text class="form-label">详细地址</text>
					<text :class="requiredFieldStatus.address ? 'label-complete' : 'label-required'">{{ requiredFieldStatus.address ? '已完成' : '必填' }}</text>
				</view>
				<input class="form-input" :class="{ 'input-missing': showValidation && !requiredFieldStatus.address }" v-model="form.address" placeholder-style="color: #9A8C67" placeholder="请输入门牌号、楼层等详细地址" maxlength="100" />
				<view class="field-meta">
					<text class="field-hint">建议包含楼层或门牌，首次到店更容易找到。</text>
					<text class="field-count">{{ form.address.length }}/100</text>
				</view>
			</view>
		</view>
			</view>
		</scroll-view>

		<view class="submit-bar">
			<view class="submit-copy">
				<text class="submit-title">{{ submitBarCopy.title }}</text>
				<text class="submit-tip">{{ submitBarCopy.tip }}</text>
			</view>
			<view class="submit-btn" :class="{ disabled: submitting, pending: missingRequiredKeys.length > 0 }" @tap="handleSubmit">
				<text>{{ submitting ? '提交中...' : '提交常玩球馆' }}</text>
			</view>
		</view>
	</view>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { createVenue, getVenueAreaOptions, getVenueRegionByLocation } from '@/api/venue.js'
import { usePublicReadStore } from '@/store/publicRead.js'
import { useUserOverviewStore } from '@/store/userOverview.js'
import { useUserStore } from '@/store/user.js'
import { usePageTheme } from '@/utils/page-theme.js'
import { getLocationIfAuthorized } from '@/utils/permission-helper.js'
import {
	buildVenueRegionSelection,
	buildVenueSubmitPayload,
	normalizePickedLocation,
	resolveLocationRegion,
	resolvePickedDetailAddress,
	resolveRegionIndexesByNames,
	resolveVenueSubmitCopy,
	resolveVenueSubmitIntro,
	shouldAutoFillValue
} from '@/utils/venue-submit.js'

const { isDarkMode } = usePageTheme()
const publicReadStore = usePublicReadStore()
const userOverviewStore = useUserOverviewStore()
const userStore = useUserStore()

const getReadIdentity = () => ({
	userId: userStore.userId,
	authGeneration: userStore.authGeneration
})

const createAreaPlaceholderOption = (name = '暂无数据') => ({
	area_id: 0,
	parent_id: 0,
	name,
	disabled: true
})

const areaOptionsCache = new Map()
let areaHydrateToken = 0
let regionFillToken = 0
const autoFilledValues = {
	name: '',
	address: ''
}

const form = ref({
	name: '',
	regionText: '',
	areaIds: [],
	city: '',
	district: '',
	address: '',
	location: null
})

const submitting = ref(false)
const showValidation = ref(false)
const areaLoading = ref(false)
const areaReady = ref(false)
const resolvingLocationRegion = ref(false)
const regionAutoFillSource = ref('')
const areaColumns = ref([
	[createAreaPlaceholderOption('地区加载中...')],
	[createAreaPlaceholderOption('请选择城市')],
	[createAreaPlaceholderOption('请选择区域')]
])
const areaColumnIndexes = ref([0, 0, 0])
const requiredFieldOrder = ['name', 'region', 'address']
const requiredFieldLabelMap = {
	name: '球馆名称',
	region: '地区',
	address: '详细地址'
}
const requiredFieldStatus = computed(() => ({
	name: !!form.value.name.trim(),
	region: !!form.value.regionText.trim(),
	address: !!form.value.address.trim()
}))
const missingRequiredKeys = computed(() => requiredFieldOrder.filter(key => !requiredFieldStatus.value[key]))
const missingRequiredLabels = computed(() => missingRequiredKeys.value.map(key => requiredFieldLabelMap[key]))
const rewardStatus = computed(() => userOverviewStore.favoriteVenueRewardStatus || {})
const introCopy = computed(() => resolveVenueSubmitIntro(rewardStatus.value))
const submitBarCopy = computed(() => resolveVenueSubmitCopy(missingRequiredLabels.value, rewardStatus.value))
const locationFieldHint = computed(() => {
	if (resolvingLocationRegion.value) return '正在识别所选位置的省市区...'
	if (form.value.location) {
		return requiredFieldStatus.value.region
			? '已按地图选点自动填充下方信息，可继续修改。'
			: '已记录地图位置，未能自动匹配地区，请手动选择地区。'
	}
	return '推荐先在地图上选点，将自动填充名称、地区和详细地址。'
})
const regionFieldHint = computed(() => {
	if (regionAutoFillSource.value === 'picked-location') return '已按地图选点自动填写，可点击修改。'
	if (regionAutoFillSource.value === 'current-location') return '已按当前位置自动填写，可点击修改。'
	return '选择省、市、区后，审核和定位都会更准确。'
})

const getFieldClass = (key) => ({
	'is-complete': requiredFieldStatus.value[key],
	'is-missing': showValidation.value && !requiredFieldStatus.value[key]
})

const validate = () => {
	showValidation.value = true
	if (!requiredFieldStatus.value.name) return '请输入球馆名称'
	if (!requiredFieldStatus.value.region) return '请选择地区'
	if (!requiredFieldStatus.value.address) return '请输入详细地址'
	return ''
}

const normalizeAreaOptions = (list, emptyLabel) => {
	if (Array.isArray(list) && list.length > 0) {
		const normalizedList = list
			.map(item => ({
				area_id: Number(item.area_id || 0),
				parent_id: Number(item.parent_id || 0),
				name: typeof item.name === 'string' ? item.name.trim() : ''
			}))
			.filter(item => item.area_id > 0 && item.name)

		if (normalizedList.length > 0) {
			return normalizedList
		}
	}

	return [createAreaPlaceholderOption(emptyLabel)]
}

const clampAreaIndex = (index, options) => {
	if (!Array.isArray(options) || options.length === 0) return 0

	const normalizedIndex = Number(index)
	if (!Number.isInteger(normalizedIndex) || normalizedIndex < 0) {
		return 0
	}

	return Math.min(normalizedIndex, options.length - 1)
}

const fetchAreaOptions = async (parentId = 0) => {
	const cacheKey = String(parentId)
	if (areaOptionsCache.has(cacheKey)) {
		return areaOptionsCache.get(cacheKey)
	}

	const res = await publicReadStore.loadStatic(`areas:${parentId}`, () => getVenueAreaOptions({ parent_id: parentId }))
	const list = normalizeAreaOptions(res?.list, parentId === 0 ? '暂无地区数据' : '暂无下级地区')
	areaOptionsCache.set(cacheKey, list)
	return list
}

const getCurrentAreaPath = (indexes = areaColumnIndexes.value) => indexes
	.map((index, column) => areaColumns.value[column]?.[index])
	.filter(item => item && item.area_id > 0)

const applyAreaSelection = (selection) => {
	form.value.regionText = selection.regionText
	form.value.areaIds = selection.areaIds
	form.value.city = selection.city
	form.value.district = selection.district
}

const hydrateAreaColumns = async (indexes = [0, 0, 0]) => {
	const currentToken = ++areaHydrateToken
	areaLoading.value = true

	try {
		const provinces = await fetchAreaOptions(0)
		const provinceIndex = clampAreaIndex(indexes[0], provinces)
		const province = provinces[provinceIndex]

		const cities = province?.area_id > 0
			? await fetchAreaOptions(province.area_id)
			: [createAreaPlaceholderOption('请选择城市')]
		const cityIndex = clampAreaIndex(indexes[1], cities)
		const city = cities[cityIndex]

		const districts = city?.area_id > 0
			? await fetchAreaOptions(city.area_id)
			: [createAreaPlaceholderOption('请选择区域')]
		const districtIndex = clampAreaIndex(indexes[2], districts)

		if (currentToken !== areaHydrateToken) return

		areaColumns.value = [provinces, cities, districts]
		areaColumnIndexes.value = [provinceIndex, cityIndex, districtIndex]
		areaReady.value = provinces.some(item => item.area_id > 0)
	} catch (error) {
		if (currentToken !== areaHydrateToken) return

		areaReady.value = false
		uni.showToast({ title: '地区数据加载失败', icon: 'none' })
	} finally {
		if (currentToken === areaHydrateToken) {
			areaLoading.value = false
		}
	}
}

const handleAreaColumnChange = async (event) => {
	const nextIndexes = [...areaColumnIndexes.value]
	nextIndexes[event.detail.column] = event.detail.value

	if (event.detail.column === 0) {
		nextIndexes[1] = 0
		nextIndexes[2] = 0
	}
	if (event.detail.column === 1) {
		nextIndexes[2] = 0
	}

	await hydrateAreaColumns(nextIndexes)
}

const handleAreaConfirm = async (event) => {
	++regionFillToken
	resolvingLocationRegion.value = false
	await hydrateAreaColumns(event.detail.value)
	const selection = buildVenueRegionSelection(getCurrentAreaPath())

	if (!selection.city) {
		return uni.showToast({ title: '请选择完整地区', icon: 'none' })
	}

	applyAreaSelection(selection)
	regionAutoFillSource.value = ''

	if (form.value.location && shouldAutoFillValue(form.value.address, autoFilledValues.address)) {
		const regionNames = selection.regionText.split(' ').filter(Boolean)
		const nextAddress = resolvePickedDetailAddress(form.value.location, regionNames).slice(0, 100)
		if (nextAddress) {
			form.value.address = nextAddress
			autoFilledValues.address = nextAddress
		}
	}
}

// #ifdef MP-WEIXIN
// 已授权定位时按当前位置预填地区；不弹授权框，任何一步失败都保留手动选择。
const autoFillRegionFromLocation = async () => {
	if (!userStore.isLoggedIn) return
	const token = ++regionFillToken
	const identity = getReadIdentity()
	const canApply = () => token === regionFillToken
		&& !form.value.location
		&& !form.value.regionText
		&& userStore.userId === identity.userId
		&& userStore.authGeneration === identity.authGeneration
	const location = await getLocationIfAuthorized({ uniApi: uni })
	if (!location || !canApply()) return
	const res = await getVenueRegionByLocation(location, { silent: true }).catch(() => null)
	if (!res?.success || !canApply()) return
	const indexes = await resolveRegionIndexesByNames(res, fetchAreaOptions)
	if (!indexes || !canApply()) return
	await hydrateAreaColumns(indexes)
	if (areaColumnIndexes.value.join(',') !== indexes.join(',') || !canApply()) return
	const selection = buildVenueRegionSelection(getCurrentAreaPath())
	if (!selection.city) return
	applyAreaSelection(selection)
	regionAutoFillSource.value = 'current-location'
}

const applyPickedDetailAddress = (picked, extraPrefixes = []) => {
	if (!picked) return
	const regionNames = form.value.regionText.split(' ').filter(Boolean)
	const nextAddress = resolvePickedDetailAddress(picked, regionNames, extraPrefixes).slice(0, 100)
	if (nextAddress && shouldAutoFillValue(form.value.address, autoFilledValues.address)) {
		form.value.address = nextAddress
		autoFilledValues.address = nextAddress
	}
}

const handleChooseLocation = () => {
	if (submitting.value) return

	const options = {
		success: async (res) => {
			const picked = normalizePickedLocation(res)
			if (!picked) {
				uni.showToast({ title: '没有获取到位置，请重新选点', icon: 'none' })
				return
			}

			const token = ++regionFillToken
			const identity = getReadIdentity()
			const isPickCurrent = () => (
				token === regionFillToken
				&& userStore.userId === identity.userId
				&& userStore.authGeneration === identity.authGeneration
			)

			form.value.location = picked

			const nextName = picked.name.slice(0, 50)
			if (nextName && shouldAutoFillValue(form.value.name, autoFilledValues.name)) {
				form.value.name = nextName
				autoFilledValues.name = nextName
			}

			resolvingLocationRegion.value = true
			let matchedPrefixes = []
			try {
				const resolved = await resolveLocationRegion(picked, {
					loadOptions: fetchAreaOptions,
					reverseGeocode: userStore.isLoggedIn
						? (coords) => getVenueRegionByLocation(coords, { silent: true }).catch(() => null)
						: null
				})
				if (!isPickCurrent()) return

				if (resolved?.indexes) {
					matchedPrefixes = resolved.matchedPrefixes || []
					await hydrateAreaColumns(resolved.indexes)
					if (!isPickCurrent()) return
					if (areaColumnIndexes.value.join(',') === resolved.indexes.join(',')) {
						const selection = buildVenueRegionSelection(getCurrentAreaPath())
						if (selection.city) {
							applyAreaSelection(selection)
							regionAutoFillSource.value = 'picked-location'
						}
					}
				}

				if (isPickCurrent()) {
					applyPickedDetailAddress(picked, matchedPrefixes)
				}
			} finally {
				if (token === regionFillToken) {
					resolvingLocationRegion.value = false
				}
			}
		},
		fail: (err) => {
			const errMsg = err?.errMsg || ''
			if (errMsg.includes('cancel')) return
			uni.showToast({ title: '选点失败，请稍后重试', icon: 'none' })
		}
	}

	const current = form.value.location
	if (current) {
		options.latitude = current.latitude
		options.longitude = current.longitude
	}

	uni.chooseLocation(options)
}

const handleClearLocation = () => {
	if (submitting.value) return
	++regionFillToken
	resolvingLocationRegion.value = false
	form.value.location = null
	if (regionAutoFillSource.value === 'picked-location') {
		regionAutoFillSource.value = ''
	}
}
// #endif

const handleSubmit = async () => {
	if (submitting.value) return
	if (resolvingLocationRegion.value) {
		return uni.showToast({ title: '正在识别位置地区，请稍候', icon: 'none' })
	}
	const errorMessage = validate()
	if (errorMessage) return uni.showToast({ title: errorMessage, icon: 'none' })

	submitting.value = true
	try {
		const data = buildVenueSubmitPayload(form.value)
		const res = await createVenue(data)
		if (res.success) {
			userOverviewStore.markDirty()
			uni.showToast({ title: res.message || '已提交，审核通过后会展示给附近球友', icon: 'success' })
			setTimeout(() => {
				uni.navigateBack()
			}, 1500)
		} else {
			uni.showToast({ title: res.message || res.msg || '提交失败', icon: 'none' })
		}
	} catch (e) {
		uni.showToast({ title: '提交失败', icon: 'none' })
	} finally {
		submitting.value = false
	}
}

onMounted(() => {
	hydrateAreaColumns().catch(() => {})
	userOverviewStore.fetch(getReadIdentity(), { silent: true }).catch(() => {})
	// #ifdef MP-WEIXIN
	autoFillRegionFromLocation().catch(() => {})
	// #endif
})
</script>

<style lang="scss" scoped>
@import './submit.scss';
</style>
