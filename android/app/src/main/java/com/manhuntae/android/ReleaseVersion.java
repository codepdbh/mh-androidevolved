package com.manhuntae.android;

/**
 * Compares release tags numerically, never by text or publication date: 0.10.0 > 0.5.4, and an
 * alpha comes before its release (0.1.0-alpha.1 < 0.1.0-alpha.2 < 0.1.0). Variant suffixes of the
 * installed name (-arm32-experimental, -diagnostics) are ignored.
 */
final class ReleaseVersion {
    private ReleaseVersion() {}
    private static final java.util.regex.Pattern TAG =
            java.util.regex.Pattern.compile("v?([0-9]{1,9})\\.([0-9]{1,9})\\.([0-9]{1,9})(?:-alpha\\.([0-9]{1,9}))?(?:-[a-z0-9-]+)?");
    /** {major, minor, patch, alpha (MAX_VALUE for a release)}, or null. */
    static long[] parse(String version) {
        java.util.regex.Matcher m = version == null ? null : TAG.matcher(version);
        if (m == null || !m.matches()) return null;
        return new long[] {Long.parseLong(m.group(1)), Long.parseLong(m.group(2)), Long.parseLong(m.group(3)),
                m.group(4) == null ? Long.MAX_VALUE : Long.parseLong(m.group(4))};
    }
    static boolean newer(String remote, String installed) {
        long[] a = parse(remote), b = parse(installed);
        if (a == null || b == null) return false;
        for (int i = 0; i < 4; i++) if (a[i] != b[i]) return a[i] > b[i];
        return false;
    }
}
