"""Offline reserve experiments; the live bridge is never modified by this module."""
import math


def adjusted_seconds(remaining, overhead, setup=0, reserve_fraction=None):
    if any(not math.isfinite(x) or x < 0 for x in (remaining, overhead, setup)):
        raise ValueError('Clock, reserve and setup must be finite and nonnegative')
    if reserve_fraction is not None:
        if not math.isfinite(reserve_fraction) or not 0 < reserve_fraction <= 1:
            raise ValueError('Reserve fraction must be in (0, 1]')
        overhead = min(overhead, max(.1, remaining * reserve_fraction))
    return max(.001, remaining - overhead - setup)
