package logic

import (
	"context"
	"time"

	"chasing_points/internal/svc"
	"github.com/zeromicro/go-zero/core/logx"
	"gorm.io/gorm"
)

const (
	chasePointMaintenanceInterval = 5 * time.Minute
	chasePointMaintenanceBatch    = 100
)

type ChasePointMaintenanceWorker struct {
	svcCtx *svc.ServiceContext
	now    func() time.Time
}

func NewChasePointMaintenanceWorker(svcCtx *svc.ServiceContext) *ChasePointMaintenanceWorker {
	return &ChasePointMaintenanceWorker{
		svcCtx: svcCtx,
		now:    time.Now,
	}
}

func (w *ChasePointMaintenanceWorker) Start(ctx context.Context) {
	if w == nil || w.svcCtx == nil || w.svcCtx.DB == nil || w.svcCtx.ChasePointModel == nil {
		return
	}
	w.runOnce(ctx)
	ticker := time.NewTicker(chasePointMaintenanceInterval)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			w.runOnce(ctx)
		}
	}
}

func (w *ChasePointMaintenanceWorker) runOnce(ctx context.Context) {
	if err := w.RunOnceAt(ctx, w.now()); err != nil {
		logx.WithContext(ctx).Errorf("追分值定时维护任务失败: %v", err)
	}
}

func (w *ChasePointMaintenanceWorker) RunOnceAt(ctx context.Context, now time.Time) error {
	if w == nil || w.svcCtx == nil || w.svcCtx.DB == nil || w.svcCtx.ChasePointModel == nil {
		return nil
	}
	if now.IsZero() {
		now = time.Now()
	}

	expiredGrants, err := w.svcCtx.ChasePointModel.ListExpiredPendingGrants(now, chasePointMaintenanceBatch)
	if err != nil {
		return err
	}
	for _, g := range expiredGrants {
		if err := w.svcCtx.DB.WithContext(ctx).Transaction(func(tx *gorm.DB) error {
			locked, err := w.svcCtx.ChasePointModel.FindMatchGrantByUserAndMatchWithTx(tx, g.UserId, g.MatchId, true)
			if err != nil || locked == nil {
				return err
			}
			return expireGrantInTx(tx, w.svcCtx, locked, now)
		}); err != nil {
			return err
		}
	}

	_, cfg, err := NewVitalityChaseConfigService(w.svcCtx).GetConfig()
	if err != nil {
		return err
	}
	retentionDays := max(cfg.VoucherRetentionDays, 1)
	purgeCutoff := now.AddDate(0, 0, -retentionDays)
	vouchers, err := w.svcCtx.ChasePointModel.ListVouchersToPurgeImages(purgeCutoff, chasePointMaintenanceBatch)
	if err != nil {
		return err
	}
	for _, v := range vouchers {
		if err := w.svcCtx.ChasePointModel.PurgeVoucherImagesWithTx(nil, v.Id, now); err != nil {
			return err
		}
	}
	return nil
}
