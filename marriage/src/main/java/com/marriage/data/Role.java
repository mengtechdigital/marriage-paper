package com.marriage.data;

/**
 * The two role buckets a marriage assigns. PRIMARY/SECONDARY are intentionally
 * abstract — the user-facing labels (Husband / Wife / Spouse / whatever) come
 * from config.yml. The internal enum stays stable so existing rows in the DB
 * keep working when an admin renames the labels.
 */
public enum Role {
    PRIMARY,
    SECONDARY
}
