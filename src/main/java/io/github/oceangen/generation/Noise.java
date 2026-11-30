package io.github.oceangen.generation;

final class Noise {
    private Noise() {}

    static long hash(long seed, int x, int z) {
        long bits = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        bits = (bits ^ (bits >>> 30)) * 0xBF58476D1CE4E5B9L;
        bits = (bits ^ (bits >>> 27)) * 0x94D049BB133111EBL;
        return bits ^ (bits >>> 31);
    }

    static double unit(long bits) {
        return (bits >>> 11) * 0x1.0p-53;
    }

    static double sample(long seed, double x, double z) {
        int cellX = (int) Math.floor(x);
        int cellZ = (int) Math.floor(z);
        double mixX = fade(x - cellX);
        double mixZ = fade(z - cellZ);
        double north = lerp(mixX, unit(hash(seed, cellX, cellZ)), unit(hash(seed, cellX + 1, cellZ)));
        double south = lerp(mixX, unit(hash(seed, cellX, cellZ + 1)), unit(hash(seed, cellX + 1, cellZ + 1)));
        return lerp(mixZ, north, south) * 2 - 1;
    }

    static double smoothstep(double value) {
        double clamped = Math.clamp(value, 0, 1);
        return clamped * clamped * (3 - 2 * clamped);
    }

    static double volume(long seed, double x, double y, double z) {
        int layer = (int) Math.floor(y);
        return lerp(fade(y - layer), sample(hash(seed, layer, 0), x, z), sample(hash(seed, layer + 1, 0), x, z));
    }

    static double outline(long seed, double dx, double dz, double distance, double radius, double scale, double amplitude) {
        if (distance == 0 || amplitude == 0) {
            return radius;
        }
        double frequency = Math.max(0.85, radius / scale);
        double x = dx * frequency / distance;
        double z = dz * frequency / distance;
        double deformation = 0.75 * sample(seed, x, z) + 0.25 * sample(seed ^ 0x17B9A6L, x * 2.7, z * 2.7);
        return radius * (1 + amplitude * deformation);
    }

    private static double fade(double t) {
        return t * t * t * (t * (6 * t - 15) + 10);
    }

    private static double lerp(double t, double a, double b) {
        return a + t * (b - a);
    }
}
