package jobs

import (
	"context"
	"log/slog"
	"time"

	"github.com/riverqueue/river"
)

// HeartbeatArgs is a periodic no-op that proves the worker is running until real jobs exist.
type HeartbeatArgs struct{}

// Kind implements river.JobArgs.
func (HeartbeatArgs) Kind() string { return "system.heartbeat" }

// HeartbeatWorker logs one line per run.
type HeartbeatWorker struct {
	river.WorkerDefaults[HeartbeatArgs]
	Log *slog.Logger
}

// Work implements river.Worker.
func (w *HeartbeatWorker) Work(ctx context.Context, _ *river.Job[HeartbeatArgs]) error {
	w.Log.InfoContext(ctx, "worker heartbeat")
	return nil
}

// RegisterSystem adds the heartbeat worker and its hourly schedule.
func RegisterSystem(workers *river.Workers, log *slog.Logger) []*river.PeriodicJob {
	river.AddWorker(workers, &HeartbeatWorker{Log: log})
	return []*river.PeriodicJob{
		river.NewPeriodicJob(river.PeriodicInterval(time.Hour), func() (river.JobArgs, *river.InsertOpts) {
			return HeartbeatArgs{}, nil
		}, &river.PeriodicJobOpts{RunOnStart: true}),
	}
}
