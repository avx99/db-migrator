package com.avx.migration.utils;

import java.util.Comparator;

/**
 * Semantic-ish version comparison: {@code 1.2.0 < 1.10.0 < 2.0.0}. A leading {@code v} is ignored and
 * non numeric segments (e.g. {@code 1.0.0-rc1}) fall back to string comparison for that segment.
 */
public final class VersionsUtils {

    public static final Comparator<String> COMPARATOR = VersionsUtils::compareVersions;

    private VersionsUtils() {
    }

    public static boolean isVersionInRange(String version, String minVersion, String maxVersion) {
        return compareVersions(version, minVersion) >= 0 && compareVersions(version, maxVersion) <= 0;
    }

    public static int compareVersions(String v1, String v2) {
        String[] parts1 = normalize(v1).split("[.\\-]");
        String[] parts2 = normalize(v2).split("[.\\-]");
        int length = Math.max(parts1.length, parts2.length);
        for (int i = 0; i < length; i++) {
            String p1 = i < parts1.length ? parts1[i] : "0";
            String p2 = i < parts2.length ? parts2[i] : "0";
            int cmp = compareSegment(p1, p2);
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    private static int compareSegment(String a, String b) {
        boolean na = a.chars().allMatch(Character::isDigit) && !a.isEmpty();
        boolean nb = b.chars().allMatch(Character::isDigit) && !b.isEmpty();
        if (na && nb) {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        }
        return a.compareTo(b);
    }

    private static String normalize(String v) {
        if (v == null) {
            return "0";
        }
        v = v.trim();
        return v.startsWith("v") || v.startsWith("V") ? v.substring(1) : v;
    }
}
