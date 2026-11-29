package com.nexora.ticketing.dto;

import java.util.List;

public record DashboardResponse(long eventCapacity, long total, long unissued, long active, long redeemed, long cancelled,
                                long duplicateScans, List<RecentScanView> recentScans) {}
