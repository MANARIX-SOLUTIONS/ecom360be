package com.ecom360.admin.application.dto;

/** Effective entitlement for one business. {@code override} is null when the plan value applies. */
public record AdminBusinessFeatureResponse(
    String key, String label, boolean planEnabled, Boolean override, boolean effective) {}
