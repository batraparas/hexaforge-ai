package com.hexaforge.core.model;

/**
 * Classification categories for audit findings.
 */
public enum FindingCategory {
    HEXAGONAL_LEAKAGE,
    LONG_METHOD,
    SEQUENTIAL_IO,
    N_PLUS_ONE_QUERY,
    MISSING_CACHE_BOUNDARY,
    JAVA_ANTIPATTERN
}
