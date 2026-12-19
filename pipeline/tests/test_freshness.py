import pytest

from fasonav_pipeline.freshness import (
    FreshnessPolicy,
    FreshnessState,
    TrustedAge,
    freshness_state,
    promises_traffic_avoidance,
)

H = 3600


def test_fresh_within_ttl():
    assert freshness_state(0) is FreshnessState.PROFILE_ASSISTED
    assert freshness_state(8 * H) is FreshnessState.PROFILE_ASSISTED


def test_topology_only_after_ttl():
    assert freshness_state(8 * H + 1) is FreshnessState.TOPOLOGY_ONLY
    assert freshness_state(7 * 24 * H) is FreshnessState.TOPOLOGY_ONLY


def test_stale_warning_after_long_delay():
    assert freshness_state(7 * 24 * H + 1) is FreshnessState.STALE_WARNING


def test_negative_age_rejected():
    with pytest.raises(ValueError):
        freshness_state(-1)


def test_invalid_policy_rejected():
    with pytest.raises(ValueError):
        FreshnessPolicy(profile_ttl_s=100, stale_after_s=50)


def test_only_profile_assisted_promises_avoidance():
    assert promises_traffic_avoidance(FreshnessState.PROFILE_ASSISTED)
    assert not promises_traffic_avoidance(FreshnessState.TOPOLOGY_ONLY)
    assert not promises_traffic_avoidance(FreshnessState.STALE_WARNING)


class FakeClock:
    def __init__(self, t=1000.0):
        self.t = t

    def __call__(self):
        return self.t


def test_trusted_age_progresses_with_monotonic_clock():
    clock = FakeClock()
    age = TrustedAge(anchor_age_s=0, monotonic=clock)
    assert age.state() is FreshnessState.PROFILE_ASSISTED
    clock.t += 9 * H
    assert age.state() is FreshnessState.TOPOLOGY_ONLY
    clock.t += 7 * 24 * H
    assert age.state() is FreshnessState.STALE_WARNING


def test_anchor_age_is_counted():
    clock = FakeClock()
    age = TrustedAge(anchor_age_s=7 * H, monotonic=clock)
    assert age.state() is FreshnessState.PROFILE_ASSISTED
    clock.t += 2 * H
    assert age.state() is FreshnessState.TOPOLOGY_ONLY


def test_reboot_is_treated_conservatively():
    clock = FakeClock(t=5000.0)
    age = TrustedAge(anchor_age_s=0, monotonic=clock)
    clock.t = 10.0  # monotonic clock restarted: elapsed time unknown
    assert age.age_seconds() is None
    assert age.state() is FreshnessState.TOPOLOGY_ONLY


def test_system_wall_clock_change_has_no_effect(monkeypatch):
    import time

    clock = FakeClock()
    age = TrustedAge(anchor_age_s=0, monotonic=clock)
    monkeypatch.setattr(time, "time", lambda: 0.0)  # user rewinds the system date
    assert age.state() is FreshnessState.PROFILE_ASSISTED
    clock.t += 10 * H
    monkeypatch.setattr(time, "time", lambda: 0.0)
    assert age.state() is FreshnessState.TOPOLOGY_ONLY
