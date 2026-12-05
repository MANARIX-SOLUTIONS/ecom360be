package com.ecom360.identity.application.dto;

import java.util.UUID;

public record DemoApproveResponse(
    UUID requestId, UUID businessId, UUID userId, String email, String businessName) {}
