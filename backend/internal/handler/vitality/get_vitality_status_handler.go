package vitality

import (
	"net/http"

	"chasing_points/internal/logic/vitality"
	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/rest/httpx"
)

// 获取活力值、复活卡和签到状态
func GetVitalityStatusHandler(svcCtx *svc.ServiceContext) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		l := vitality.NewGetVitalityStatusLogic(r.Context(), svcCtx)
		resp, err := l.GetVitalityStatus()
		if err != nil {
			httpx.ErrorCtx(r.Context(), w, err)
		} else {
			httpx.OkJsonCtx(r.Context(), w, resp)
		}
	}
}
