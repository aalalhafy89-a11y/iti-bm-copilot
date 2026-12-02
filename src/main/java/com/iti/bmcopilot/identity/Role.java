package com.iti.bmcopilot.identity;

public enum Role {
    EMPLOYEE,
    SUPERVISOR;

    public String authority() {
        return "ROLE_" + name();
    }
}
