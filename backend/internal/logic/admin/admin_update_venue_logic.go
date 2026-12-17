package admin

import (
	"context"
	"encoding/json"
	"errors"
	"math"
	"strings"
	"time"
	"unicode/utf8"

	venuelogic "chasing_points/internal/logic/venue"
	"chasing_points/internal/model"
	"chasing_points/internal/svc"
	"chasing_points/internal/types"

	"github.com/zeromicro/go-zero/core/logx"
)

type AdminUpdateVenueLogic struct {
	logx.Logger
	ctx    context.Context
	svcCtx *svc.ServiceContext
}

// 更新球馆资料（管理员）
func NewAdminUpdateVenueLogic(ctx context.Context, svcCtx *svc.ServiceContext) *AdminUpdateVenueLogic {
	return &AdminUpdateVenueLogic{
		Logger: logx.WithContext(ctx),
		ctx:    ctx,
		svcCtx: svcCtx.WithContext(ctx),
	}
}

func (l *AdminUpdateVenueLogic) AdminUpdateVenue(req *types.AdminVenueUpdateReq) (resp *types.AdminWriteResp, err error) {
	if req == nil || req.VenueId <= 0 {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: "球馆ID无效"}, nil
	}

	cleaned, imagesJSON, valErr := validateAndNormalizeAdminVenueUpdate(req)
	if valErr != nil {
		return &types.AdminWriteResp{Code: 400, Success: false, Message: valErr.Error()}, nil
	}

	venue, err := l.svcCtx.VenueModel.FindById(req.VenueId)
	if err != nil {
		l.Logger.Errorf("查询球馆失败: venueId=%d err=%v", req.VenueId, err)
		return &types.AdminWriteResp{Code: 500, Success: false, Message: "系统错误"}, nil
	}
	if venue == nil {
		return &types.AdminWriteResp{Code: 404, Success: false, Message: "球馆不存在"}, nil
	}

	nextStatus := venue.Status
	if req.Status != -1 {
		if req.Status != model.VenueStatusHidden &&
			req.Status != model.VenueStatusPublished &&
			req.Status != model.VenueStatusPending &&
			req.Status != model.VenueStatusRejected {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "无效的球馆状态"}, nil
		}
		if venue.Status == model.VenueStatusPending && req.Status != model.VenueStatusPending {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "待审核球馆请通过审核操作变更状态"}, nil
		}
		if venue.Status == model.VenueStatusRejected && req.Status != model.VenueStatusRejected {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "已拒绝的球馆不可修改状态"}, nil
		}
		if (venue.Status == model.VenueStatusPublished || venue.Status == model.VenueStatusHidden) &&
			req.Status != model.VenueStatusPublished && req.Status != model.VenueStatusHidden {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "仅支持在已发布与隐藏之间切换状态"}, nil
		}
		nextStatus = req.Status
	}

	fullAddress := model.BuildVenueFullAddress(cleaned.City, cleaned.District, cleaned.Address)
	if nextStatus != model.VenueStatusRejected && fullAddress != venue.FullAddress {
		existing, findErr := l.svcCtx.VenueModel.FindByFullAddress(fullAddress)
		if findErr != nil {
			l.Logger.Errorf("检查球馆地址唯一性失败: venueId=%d fullAddress=%s err=%v", venue.Id, fullAddress, findErr)
			return &types.AdminWriteResp{Code: 500, Success: false, Message: "系统错误"}, nil
		}
		if existing != nil && existing.Id != venue.Id {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "该地址已存在其他球馆"}, nil
		}
	}

	updates := map[string]interface{}{
		"name":           cleaned.Name,
		"city":           cleaned.City,
		"district":       cleaned.District,
		"address":        cleaned.Address,
		"full_address":   fullAddress,
		"latitude":       cleaned.Latitude,
		"longitude":      cleaned.Longitude,
		"phone":          cleaned.Phone,
		"images":         imagesJSON,
		"business_hours": cleaned.BusinessHours,
		"table_count":    cleaned.TableCount,
		"price_range":    cleaned.PriceRange,
		"description":    cleaned.Description,
		"status":         nextStatus,
	}

	if cleaned.Latitude != 0 && cleaned.Longitude != 0 &&
		(cleaned.Latitude != venue.Latitude || cleaned.Longitude != venue.Longitude || venue.GeoStatus != model.VenueGeoStatusSuccess) {
		now := time.Now()
		updates["geo_status"] = model.VenueGeoStatusSuccess
		updates["geo_source"] = "admin_manual"
		updates["geo_error"] = ""
		updates["geo_updated_at"] = &now
	}

	if err := l.svcCtx.VenueModel.UpdateAdminFields(venue.Id, updates); err != nil {
		if model.IsDuplicateVenueFullAddressError(err) {
			return &types.AdminWriteResp{Code: 400, Success: false, Message: "该地址已存在其他球馆"}, nil
		}
		l.Logger.Errorf("更新球馆资料失败: venueId=%d err=%v", venue.Id, err)
		return &types.AdminWriteResp{Code: 500, Success: false, Message: "保存失败"}, nil
	}

	if cacheErr := venuelogic.BumpVenueCacheVersion(l.ctx, l.svcCtx); cacheErr != nil {
		l.Logger.Errorf("失效球馆缓存失败: venueId=%d err=%v", venue.Id, cacheErr)
	}

	return &types.AdminWriteResp{
		Code:    0,
		Success: true,
		Message: "球馆资料已更新",
	}, nil
}

func validateAndNormalizeAdminVenueUpdate(req *types.AdminVenueUpdateReq) (*types.AdminVenueUpdateReq, string, error) {
	cleaned := &types.AdminVenueUpdateReq{
		VenueId:       req.VenueId,
		Name:          strings.TrimSpace(req.Name),
		City:          strings.TrimSpace(req.City),
		District:      strings.TrimSpace(req.District),
		Address:       strings.TrimSpace(req.Address),
		Latitude:      req.Latitude,
		Longitude:     req.Longitude,
		Phone:         strings.TrimSpace(req.Phone),
		BusinessHours: strings.TrimSpace(req.BusinessHours),
		TableCount:    req.TableCount,
		PriceRange:    strings.TrimSpace(req.PriceRange),
		Description:   strings.TrimSpace(req.Description),
		Status:        req.Status,
	}

	if cleaned.Name == "" || utf8.RuneCountInString(cleaned.Name) > 128 {
		return nil, "", errors.New("球馆名称需在 1-128 个字符以内")
	}
	if cleaned.City == "" || utf8.RuneCountInString(cleaned.City) > 64 {
		return nil, "", errors.New("城市需在 1-64 个字符以内")
	}
	if utf8.RuneCountInString(cleaned.District) > 64 {
		return nil, "", errors.New("区域不能超过 64 个字符")
	}
	if cleaned.Address == "" || utf8.RuneCountInString(cleaned.Address) > 256 {
		return nil, "", errors.New("详细地址需在 1-256 个字符以内")
	}
	if utf8.RuneCountInString(cleaned.Phone) > 32 {
		return nil, "", errors.New("联系电话不能超过 32 个字符")
	}
	if utf8.RuneCountInString(cleaned.BusinessHours) > 128 {
		return nil, "", errors.New("营业时间不能超过 128 个字符")
	}
	if cleaned.TableCount < 0 || cleaned.TableCount > 1000 {
		return nil, "", errors.New("球桌数量需在 0-1000 之间")
	}
	if utf8.RuneCountInString(cleaned.PriceRange) > 64 {
		return nil, "", errors.New("价格区间不能超过 64 个字符")
	}
	if utf8.RuneCountInString(cleaned.Description) > 2000 {
		return nil, "", errors.New("球馆简介不能超过 2000 个字符")
	}

	if err := validateAdminVenueCoordinate(cleaned.Latitude, cleaned.Longitude); err != nil {
		return nil, "", err
	}

	seen := make(map[string]struct{}, len(req.Images))
	images := make([]string, 0, len(req.Images))
	for _, raw := range req.Images {
		img := strings.TrimSpace(raw)
		if img == "" {
			continue
		}
		if len(img) > 512 || (!strings.HasPrefix(img, "https://") && !strings.HasPrefix(img, "http://") && !strings.HasPrefix(img, "/")) {
			return nil, "", errors.New("图片地址须为 http(s):// 或 / 开头的路径，且不超过 512 字符")
		}
		if _, exists := seen[img]; exists {
			continue
		}
		seen[img] = struct{}{}
		images = append(images, img)
		if len(images) > 9 {
			return nil, "", errors.New("球馆图片最多支持 9 张")
		}
	}
	encoded, err := json.Marshal(images)
	if err != nil {
		return nil, "", errors.New("图片数据格式错误")
	}
	return cleaned, string(encoded), nil
}

func validateAdminVenueCoordinate(latitude, longitude float64) error {
	if math.IsNaN(latitude) || math.IsNaN(longitude) || math.IsInf(latitude, 0) || math.IsInf(longitude, 0) {
		return errors.New("经纬度格式无效")
	}
	if latitude == 0 && longitude == 0 {
		return nil
	}
	if latitude == 0 || longitude == 0 {
		return errors.New("经纬度必须同时填写或同时留空")
	}
	if latitude < 3.8 || latitude > 53.6 || longitude < 73.4 || longitude > 135.1 {
		return errors.New("经纬度不在有效服务范围内")
	}
	return nil
}
