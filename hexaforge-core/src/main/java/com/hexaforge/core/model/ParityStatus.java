package com.hexaforge.core.model;

/**
 * Golden-master verification outcome between baseline and candidate behavior.
 */
public enum ParityStatus {
    PASS,
    DIFF_DETECTED,
    ERROR
}
