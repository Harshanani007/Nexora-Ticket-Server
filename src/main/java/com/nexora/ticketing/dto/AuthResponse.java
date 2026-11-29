package com.nexora.ticketing.dto;

import java.util.List;

public record AuthResponse(String username, List<String> roles) {}
