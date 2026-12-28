package platform

import (
	"context"
	"sort"
	"time"

	"github.com/google/uuid"

	"github.com/middleearthdev/tapumi-pos/internal/core/db"
	"github.com/middleearthdev/tapumi-pos/internal/core/dbq"
)

const (
	// StuckAfter is how long an outlet may take to finish its setup.
	StuckAfter = 7 * 24 * time.Hour
	// QuietAfter flags an outlet that used to sell.
	QuietAfter = 7 * 24 * time.Hour
	// heartbeatWindow allows one missed hourly worker heartbeat run to be late.
	heartbeatWindow = 90 * time.Minute
	jobWaitLimit    = 5 * time.Minute
	activityRows    = 6
)

// Attention kinds, most urgent first.
const (
	DeviceRejected  = "device_rejected"
	DeviceStale     = "device_stale"
	OnboardingStuck = "onboarding_stuck"
	NoSales         = "no_sales"
)

var urgency = map[string]int{DeviceRejected: 0, DeviceStale: 1, OnboardingStuck: 2, NoSales: 3}

// Attention is one thing an admin should follow up.
type Attention struct {
	Kind         string
	MerchantID   uuid.UUID
	MerchantName string
	OutletName   string
	DeviceName   string
	Count        int
	LastSyncAt   *time.Time
	LastSaleDate *time.Time
}

// Dashboard covers active merchants only and holds no sales figures.
type Dashboard struct {
	Merchants, Outlets, Devices, Onboarding int

	Attention []Attention
	WorkerOK  bool
	Activity  []dbq.ListAdminAuditRow
}

// Onboarding tells whether an outlet finished its setup, and whether it is taking too long.
func (s *Service) Onboarding(o dbq.AdminListOutletsRow) (complete, stuck bool) {
	complete = o.OwnerSignedIn && o.MenuFilled && o.DevicePaired && o.PinReady && o.LastSaleDate.Valid
	return complete, !complete && s.Clock.Now().Sub(o.CreatedAt) > StuckAfter
}

// ActiveOutlets lists the outlets of active merchants.
func (s *Service) ActiveOutlets(ctx context.Context) ([]dbq.AdminListOutletsRow, error) {
	return activeOutlets(ctx, dbq.New(s.Pool))
}

func activeOutlets(ctx context.Context, q *dbq.Queries) ([]dbq.AdminListOutletsRow, error) {
	rows, err := q.AdminListOutlets(ctx, uuid.NullUUID{})
	out := make([]dbq.AdminListOutletsRow, 0, len(rows))
	for _, o := range rows {
		if o.MerchantActive {
			out = append(out, o)
		}
	}
	return out, err
}

// Dashboard collects what needs attention.
func (s *Service) Dashboard(ctx context.Context) (Dashboard, error) {
	var d Dashboard
	now := s.Clock.Now()
	err := db.InTx(ctx, s.Pool, func(q *dbq.Queries) error {
		merchants, err := q.AdminListMerchants(ctx, s.staleBefore())
		if err != nil {
			return err
		}
		active := map[uuid.UUID]bool{}
		for _, m := range merchants {
			if m.DisabledAt == nil {
				active[m.ID] = true
			}
		}
		d.Merchants = len(active)
		outlets, err := activeOutlets(ctx, q)
		if err != nil {
			return err
		}
		d.Outlets = len(outlets)
		for _, o := range outlets {
			complete, stuck := s.Onboarding(o)
			if !complete {
				d.Onboarding++
			}
			a := Attention{MerchantID: o.MerchantID, MerchantName: o.MerchantName, OutletName: o.Name}
			switch {
			case stuck:
				a.Kind = OnboardingStuck
			case o.LastSaleDate.Valid && now.Sub(o.LastSaleDate.Time) > QuietAfter+24*time.Hour:
				// one extra day because a business date has no time of day
				a.Kind, a.LastSaleDate = NoSales, &o.LastSaleDate.Time
			default:
				continue
			}
			d.Attention = append(d.Attention, a)
		}
		devices, err := q.AdminListDevices(ctx, dbq.AdminListDevicesParams{StaleBefore: s.staleBefore()})
		if err != nil {
			return err
		}
		for _, v := range devices {
			if !active[v.MerchantID] {
				continue
			}
			if v.RevokedAt == nil {
				d.Devices++
			}
			a := Attention{MerchantID: v.MerchantID, MerchantName: v.MerchantName, OutletName: v.OutletName, DeviceName: v.Name, LastSyncAt: v.LastSyncAt}
			switch {
			case v.Rejected > 0:
				a.Kind, a.Count = DeviceRejected, int(v.Rejected)
			case v.Stale:
				a.Kind = DeviceStale
			default:
				continue
			}
			d.Attention = append(d.Attention, a)
		}
		sort.SliceStable(d.Attention, func(i, j int) bool { return urgency[d.Attention[i].Kind] < urgency[d.Attention[j].Kind] })
		if d.WorkerOK, err = q.WorkerHealthy(ctx, dbq.WorkerHealthyParams{HeartbeatAfter: now.Add(-heartbeatWindow), WaitingBefore: now.Add(-jobWaitLimit)}); err != nil {
			return err
		}
		d.Activity, err = q.ListAdminAudit(ctx, dbq.ListAdminAuditParams{Lim: activityRows})
		return err
	})
	return d, err
}
