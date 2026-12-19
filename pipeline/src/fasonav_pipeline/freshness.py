"""Data-freshness state machine (see docs/adr/0001).

A package gets older over time. Offline, the client cannot revalidate it, so it
must decide what it may still promise to the user. Offline "traffic" is made of
historical profiles, not live traffic: the first state is therefore named
PROFILE_ASSISTED, not "fresh traffic".

Age is computed from a monotonic clock anchored at install/validation time, so a
changed system date cannot make an old package look new.
"""

from __future__ import annotations

import time
from collections.abc import Callable
from dataclasses import dataclass
from enum import Enum


class FreshnessState(str, Enum):
    PROFILE_ASSISTED = "PROFILE_ASSISTED"
    TOPOLOGY_ONLY = "TOPOLOGY_ONLY"
    STALE_WARNING = "STALE_WARNING"


@dataclass(frozen=True)
class FreshnessPolicy:
    """Thresholds in seconds. Initial values are hypotheses (ADR 0001)."""

    profile_ttl_s: int = 8 * 3600
    stale_after_s: int = 7 * 24 * 3600

    def __post_init__(self) -> None:
        if self.profile_ttl_s <= 0 or self.stale_after_s <= self.profile_ttl_s:
            raise ValueError("require 0 < profile_ttl_s < stale_after_s")


DEFAULT_POLICY = FreshnessPolicy()


def freshness_state(age_seconds: float, policy: FreshnessPolicy = DEFAULT_POLICY) -> FreshnessState:
    """Map a package age (seconds) to a freshness state."""
    if age_seconds < 0:
        raise ValueError("age_seconds must be >= 0")
    if age_seconds <= policy.profile_ttl_s:
        return FreshnessState.PROFILE_ASSISTED
    if age_seconds <= policy.stale_after_s:
        return FreshnessState.TOPOLOGY_ONLY
    return FreshnessState.STALE_WARNING


def promises_traffic_avoidance(state: FreshnessState) -> bool:
    """Only PROFILE_ASSISTED may claim profile-based congestion avoidance.

    Even then, it is never real-time traffic.
    """
    return state is FreshnessState.PROFILE_ASSISTED


BANNERS = {
    FreshnessState.PROFILE_ASSISTED: None,
    FreshnessState.TOPOLOGY_ONLY: "Trafic non vérifié - géométrie seule",
    FreshnessState.STALE_WARNING: "Données anciennes - mettez à jour le paquet dès que possible",
}


class TrustedAge:
    """Package age based on a monotonic clock.

    `anchor_age_s` is the package age at the last trusted moment (for example, the
    server-computed age at download or at the last online revalidation).
    If the monotonic clock goes backwards (device reboot), the elapsed time is unknown
    and the age is treated conservatively as unknown.
    """

    def __init__(
        self,
        anchor_age_s: float,
        monotonic: Callable[[], float] = time.monotonic,
    ) -> None:
        if anchor_age_s < 0:
            raise ValueError("anchor_age_s must be >= 0")
        self._monotonic = monotonic
        self._anchor_age_s = anchor_age_s
        self._anchor_mono = monotonic()

    def age_seconds(self) -> float | None:
        """Current age in seconds, or None if it cannot be trusted."""
        elapsed = self._monotonic() - self._anchor_mono
        if elapsed < 0:
            return None
        return self._anchor_age_s + elapsed

    def state(self, policy: FreshnessPolicy = DEFAULT_POLICY) -> FreshnessState:
        age = self.age_seconds()
        if age is None:
            # Unknown elapsed time: never over-promise.
            return FreshnessState.TOPOLOGY_ONLY
        return freshness_state(age, policy)
