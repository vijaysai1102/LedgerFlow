package com.ledgerflow.banking.common;

public final class Names {

    private Names() {
    }

    /** "Bob Martinez" becomes "Bob M." */
    public static String abbreviate(String fullName) {
        String[] parts = fullName.strip().split("\\s+");
        return parts.length == 1 ? parts[0] : parts[0] + " " + parts[parts.length - 1].charAt(0) + ".";
    }
}
