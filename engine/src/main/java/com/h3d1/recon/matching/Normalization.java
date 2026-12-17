package com.h3d1.recon.matching;

public final class Normalization {
    private Normalization() {}

    public static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase().replaceAll("\\s+", " ").replace(" ", "");
    }

    public static double jaroWinkler(String a, String b) {
        if (a.isEmpty() && b.isEmpty()) return 1.0;
        if (a.isEmpty() || b.isEmpty()) return 0.0;
        int matchDistance = Math.max(1, Math.max(a.length(), b.length()) / 2 - 1);
        boolean[] aa = new boolean[a.length()];
        boolean[] bb = new boolean[b.length()];
        int matches = 0;
        for (int i = 0; i < a.length(); i++) {
            int start = Math.max(0, i - matchDistance);
            int end = Math.min(i + matchDistance + 1, b.length());
            for (int j = start; j < end; j++) {
                if (!bb[j] && a.charAt(i) == b.charAt(j)) { aa[i] = true; bb[j] = true; matches++; break; }
            }
        }
        if (matches == 0) return 0.0;
        int transpositions = 0, k = 0;
        for (int i = 0; i < a.length(); i++) if (aa[i]) {
            while (!bb[k]) k++;
            if (a.charAt(i) != b.charAt(k)) transpositions++;
            k++;
        }
        double m = matches;
        double jaro = (m / a.length() + m / b.length() + (m - transpositions / 2.0) / m) / 3.0;
        int prefix = 0;
        while (prefix < Math.min(4, Math.min(a.length(), b.length())) && a.charAt(prefix) == b.charAt(prefix)) prefix++;
        return jaro + prefix * 0.1 * (1.0 - jaro);
    }
}
