package com.nexora.ticketing.dto;

import java.util.List;

public record DeleteTicketsRequest(List<String> ticketNumbers) {}
