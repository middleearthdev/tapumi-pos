// Package redisx opens the Redis client; Redis only holds data that may be lost.
package redisx

import (
	"context"
	"fmt"

	"github.com/redis/go-redis/v9"
)

// Open parses url, connects and pings.
func Open(ctx context.Context, url string) (*redis.Client, error) {
	opts, err := redis.ParseURL(url)
	if err != nil {
		return nil, fmt.Errorf("redis: parse url: %w", err)
	}
	rdb := redis.NewClient(opts)
	if err := rdb.Ping(ctx).Err(); err != nil {
		_ = rdb.Close()
		return nil, fmt.Errorf("redis: ping: %w", err)
	}
	return rdb, nil
}

// Pinger adapts a client to httpapi.Pinger.
type Pinger struct{ Client *redis.Client }

// Ping implements httpapi.Pinger.
func (p Pinger) Ping(ctx context.Context) error { return p.Client.Ping(ctx).Err() }
