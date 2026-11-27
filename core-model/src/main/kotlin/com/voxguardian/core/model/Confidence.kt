package com.voxguardian.core.model

/**
 * Classifies the strength of evidence supporting a detection or inference.
 *
 * Used to indicate how well-supported an observation's interpretation is, helping
 * downstream detectors prioritize and filter events appropriately. Note: evidence
 * class describes the *observation*, not malicious intent.
 */
enum class EvidenceClass {
    /** Verified through multiple independent means or from a trusted source. */
    VERIFIED,

    /** Strong likelihood based on current data, but not fully confirmed. */
    PROBABLE,

    /** Possible match or weak signal; requires further validation. */
    POSSIBLE,

    /** No clear indication of relevance or validity. */
    UNKNOWN
}

/**
 * Indicates the level of confidence in a detection decision.
 *
 * Categorizes how reliable a given finding is, enabling prioritization and
 * threshold-based filtering.
 */
enum class ConfidenceLevel {
    /** Very likely to be accurate or relevant. */
    HIGH,

    /** Plausible but may require additional checks. */
    MEDIUM,

    /** Speculative or uncertain; should not trigger alerts by itself. */
    LOW
}
