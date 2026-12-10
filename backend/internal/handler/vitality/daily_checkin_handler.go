package vitality

import (
	"net/http"

	"chasing_points/internal/logic/vitality"
	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/rest/httpx"
)

// 每日签到
func DailyCheckinHandler(svcCtx *svc.ServiceContext) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		l := vitality.NewDailyCheckinLogic(r.Context(), svcCtx)
		resp, err := l.DailyCheckin()
		if err != nil {
			httpx.ErrorCtx(r.Context(), w, err)
		} else {
			httpx.OkJsonCtx(r.Context(), w, resp)
		}
	}
}
