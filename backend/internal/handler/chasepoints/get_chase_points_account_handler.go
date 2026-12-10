package chasepoints

import (
	"net/http"

	"chasing_points/internal/logic/chasepoints"
	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/rest/httpx"
)

// 获取追分值账户及当前赛季追分线
func GetChasePointsAccountHandler(svcCtx *svc.ServiceContext) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		l := chasepoints.NewGetChasePointsAccountLogic(r.Context(), svcCtx)
		resp, err := l.GetChasePointsAccount()
		if err != nil {
			httpx.ErrorCtx(r.Context(), w, err)
		} else {
			httpx.OkJsonCtx(r.Context(), w, resp)
		}
	}
}
