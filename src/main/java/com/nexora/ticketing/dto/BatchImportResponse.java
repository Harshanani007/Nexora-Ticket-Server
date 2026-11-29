package com.nexora.ticketing.dto;

public record BatchImportResponse(String batchId, int inserted, int alreadyImported, int totalInFile,
                                  String message) {}
