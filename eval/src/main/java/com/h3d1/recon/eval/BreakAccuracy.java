package com.h3d1.recon.eval;

public record BreakAccuracy(int correct, int total, int predicted) {
    public double percentage() {
        return total == 0 ? 0.0 : correct * 100.0 / total;
    }

    public double precisionPercentage() {
        return predicted == 0 ? 0.0 : correct * 100.0 / predicted;
    }
}
