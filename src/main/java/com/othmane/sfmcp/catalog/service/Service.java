package com.othmane.sfmcp.catalog.service;

import java.util.List;

public record Service(
        String id,
        String name,
        String owner,
        String team,
        List<Technology> stack,
        String version,
        String status
) {}
