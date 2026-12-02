package com.iti.bmcopilot.ai;

/** Why a model is being called; lets the offline gateway reproduce each step deterministically. */
public enum LlmPurpose {
    ANSWER,
    POLICY_REVIEW,
    REQUEST_EXTRACTION
}
