// RecoverSecretGson.java
// Java 8+ (tested with Java 17). Uses Gson for JSON parsing.
//
// Compile:
//   (Windows) javac -cp gson-2.10.1.jar RecoverSecretGson.java
//   (Linux/Mac) javac -cp gson-2.10.1.jar RecoverSecretGson.java
//
// Run:
//   (Windows) java -cp .;gson-2.10.1.jar RecoverSecretGson input.json
//   (Linux/Mac) java -cp .:gson-2.10.1.jar RecoverSecretGson input.json
// Or read from stdin:
//   type input.json | java -cp .;gson-2.10.1.jar RecoverSecretGson
//
// Make sure you downloaded gson jar (e.g. gson-2.10.1.jar) and placed it in the same folder.

import com.google.gson.*;
import java.io.*;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class RecoverSecretGson {

    // Simple container for a point
    static final class Point {
        final int x;
        final BigInteger y;
        final String keyStr;
        final String baseStr;
        final String rawValue;
        Point(int x, BigInteger y, String keyStr, String baseStr, String rawValue) {
            this.x = x; this.y = y; this.keyStr = keyStr; this.baseStr = baseStr; this.rawValue = rawValue;
        }
    }

    // Rational implemented using BigInteger
    static final class Rational {
        final BigInteger num;
        final BigInteger den; // always > 0

        Rational(BigInteger n, BigInteger d) {
            if (d.equals(BigInteger.ZERO)) throw new ArithmeticException("Zero denominator");
            // normalize sign and gcd
            if (d.signum() < 0) { n = n.negate(); d = d.negate(); }
            BigInteger g = n.gcd(d);
            if (!g.equals(BigInteger.ONE)) {
                n = n.divide(g);
                d = d.divide(g);
            }
            this.num = n;
            this.den = d;
        }
        Rational(BigInteger n) { this(n, BigInteger.ONE); }
        Rational(long n) { this(BigInteger.valueOf(n), BigInteger.ONE); }
        Rational() { this(BigInteger.ZERO, BigInteger.ONE); }

        Rational add(Rational o) {
            BigInteger n = this.num.multiply(o.den).add(o.num.multiply(this.den));
            BigInteger d = this.den.multiply(o.den);
            return new Rational(n, d);
        }
        Rational sub(Rational o) {
            BigInteger n = this.num.multiply(o.den).subtract(o.num.multiply(this.den));
            BigInteger d = this.den.multiply(o.den);
            return new Rational(n, d);
        }
        Rational mul(Rational o) {
            BigInteger n = this.num.multiply(o.num);
            BigInteger d = this.den.multiply(o.den);
            return new Rational(n, d);
        }
        Rational div(Rational o) {
            if (o.num.equals(BigInteger.ZERO)) throw new ArithmeticException("Divide by zero rational");
            BigInteger n = this.num.multiply(o.den);
            BigInteger d = this.den.multiply(o.num);
            return new Rational(n, d);
        }
        @Override public boolean equals(Object o) {
            if (!(o instanceof Rational)) return false;
            Rational r = (Rational)o;
            return this.num.equals(r.num) && this.den.equals(r.den);
        }
        @Override public int hashCode() {
            return Objects.hash(num, den);
        }
        @Override public String toString() {
            if (den.equals(BigInteger.ONE)) return num.toString();
            return num.toString() + "/" + den.toString();
        }
    }

    // Lagrange interpolation: evaluate polynomial defined by pointsSubset at x_eval
    static Rational lagrangeEvalAt(int x_eval, List<Point> pointsSubset) {
        Rational res = new Rational();
        int k = pointsSubset.size();
        for (int i = 0; i < k; ++i) {
            BigInteger xi = BigInteger.valueOf(pointsSubset.get(i).x);
            Rational yi = new Rational(pointsSubset.get(i).y);
            Rational Li = new Rational(BigInteger.ONE);
            for (int j = 0; j < k; ++j) {
                if (i == j) continue;
                BigInteger xj = BigInteger.valueOf(pointsSubset.get(j).x);
                Rational num = new Rational(BigInteger.valueOf(x_eval).subtract(xj)); // (x_eval - xj)
                Rational den = new Rational(xi.subtract(xj)); // (xi - xj)
                Li = Li.mul(num.div(den));
            }
            res = res.add(yi.mul(Li));
        }
        return res;
    }

    // Evaluate at zero (specialized)
    static Rational lagrangeEvalAtZero(List<Point> pointsSubset) {
        Rational res = new Rational();
        int k = pointsSubset.size();
        for (int i = 0; i < k; ++i) {
            BigInteger xi = BigInteger.valueOf(pointsSubset.get(i).x);
            Rational yi = new Rational(pointsSubset.get(i).y);
            Rational Li = new Rational(BigInteger.ONE);
            for (int j = 0; j < k; ++j) {
                if (i == j) continue;
                BigInteger xj = BigInteger.valueOf(pointsSubset.get(j).x);
                Rational num = new Rational(xj.negate()); // (0 - xj)
                Rational den = new Rational(xi.subtract(xj));
                Li = Li.mul(num.div(den));
            }
            res = res.add(yi.mul(Li));
        }
        return res;
    }

    // Generate combinations of indices
    static void genCombsRec(int start, int depth, int n, int k, int[] cur, List<int[]> out) {
        if (depth == k) {
            out.add(Arrays.copyOf(cur, k));
            return;
        }
        for (int i = start; i <= n - (k - depth); ++i) {
            cur[depth] = i;
            genCombsRec(i + 1, depth + 1, n, k, cur, out);
        }
    }
    static List<int[]> combinations(int n, int k) {
        List<int[]> out = new ArrayList<>();
        if (k <= n) genCombsRec(0, 0, n, k, new int[k], out);
        return out;
    }

    // Parse JSON using Gson; return list of Points sorted by x
    static List<Point> parseInput(JsonObject root) throws Exception {
        // keys object
        if (!root.has("keys")) throw new Exception("Missing 'keys' object");
        JsonObject keys = root.getAsJsonObject("keys");
        int n = keys.get("n").getAsInt(); // we will not strictly rely on this for entries count
        // iterate entries
        List<Point> points = new ArrayList<>();
        for (Map.Entry<String, JsonElement> ent : root.entrySet()) {
            String kstr = ent.getKey();
            if (kstr.equals("keys")) continue;
            JsonElement je = ent.getValue();
            if (!je.isJsonObject()) continue;
            JsonObject jo = je.getAsJsonObject();
            if (!jo.has("base") || !jo.has("value")) continue;
            String baseStr = jo.get("base").getAsString();
            String valueStr = jo.get("value").getAsString();
            int xCoord;
            try { xCoord = Integer.parseInt(kstr); }
            catch (NumberFormatException ex) { continue; }
            int base = Integer.parseInt(baseStr);
            // BigInteger supports radix up to 36
            BigInteger y = new BigInteger(valueStr.trim().toLowerCase(Locale.ROOT), base);
            points.add(new Point(xCoord, y, kstr, baseStr, valueStr));
        }
        // sort by x for stable behavior
        points.sort(Comparator.comparingInt(p -> p.x));
        return points;
    }

    // Main CLI
    public static void main(String[] args) throws Exception {
        Reader reader;
        if (args.length >= 1) {
            reader = new InputStreamReader(new FileInputStream(args[0]), StandardCharsets.UTF_8);
        } else {
            reader = new InputStreamReader(System.in, StandardCharsets.UTF_8);
        }
        JsonElement rootEl = JsonParser.parseReader(reader);
        if (!rootEl.isJsonObject()) throw new Exception("Root JSON must be an object");
        JsonObject root = rootEl.getAsJsonObject();

        // keys
        if (!root.has("keys")) throw new Exception("JSON must contain 'keys' object");
        JsonObject keys = root.getAsJsonObject("keys");
        int n = keys.get("n").getAsInt();
        int k = keys.get("k").getAsInt();

        List<Point> points = parseInput(root);
        if (points.size() < n) {
            System.err.printf("Warning: declared n=%d but found %d entries; proceeding with found entries.%n", n, points.size());
            n = points.size();
        }

        if (k < 1 || k > points.size()) {
            throw new Exception("Invalid k relative to number of points");
        }

        // Try all k-combinations, compute P(0) using Lagrange, count majority
        List<int[]> combs = combinations(points.size(), k);
        Map<String, Integer> counts = new HashMap<>();
        Map<String, int[]> exampleComb = new HashMap<>();
        for (int[] comb : combs) {
            List<Point> subset = new ArrayList<>(k);
            for (int id : comb) subset.add(points.get(id));
            try {
                Rational sec = lagrangeEvalAtZero(subset);
                String key = sec.toString();
                counts.put(key, counts.getOrDefault(key, 0) + 1);
                exampleComb.put(key, comb);
            } catch (ArithmeticException ex) {
                // skip (duplicate x etc.)
            }
        }
        if (counts.isEmpty()) throw new Exception("No valid k-combination produced interpolation");

        // select best secret (majority)
        String bestKey = null;
        int bestCount = -1;
        for (Map.Entry<String,Integer> e : counts.entrySet()) {
            if (e.getValue() > bestCount) { bestCount = e.getValue(); bestKey = e.getKey(); }
        }

        // reconstruct support combination
        int[] supportIdx = exampleComb.get(bestKey);
        List<Point> supportPts = new ArrayList<>();
        for (int id : supportIdx) supportPts.add(points.get(id));

        // detect corrupted shares by evaluating polynomial at each x
        List<Integer> corrupted = new ArrayList<>();
        for (int i = 0; i < points.size(); ++i) {
            Point p = points.get(i);
            Rational val = lagrangeEvalAt(p.x, supportPts);
            Rational target = new Rational(p.y);
            if (!val.equals(target)) corrupted.add(i);
        }

        // Print results
        System.out.println("------ Result ------");
        System.out.printf("n = %d, k = %d%n", n, k);
        System.out.printf("Combinations tried: %d; best secret frequency: %d%n", combs.size(), bestCount);
        System.out.printf("Recovered secret (constant term): %s%n", bestKey);
        if (corrupted.isEmpty()) {
            System.out.println("No corrupted shares detected.");
        } else {
            System.out.printf("Detected %d corrupted shares:%n", corrupted.size());
            for (int idx : corrupted) {
                Point p = points.get(idx);
                System.out.printf("  index %d (original key '%s'): x=%d base=%s value=\"%s\"%n",
                    idx, p.keyStr, p.x, p.baseStr, p.rawValue);
            }
        }

        // JSON summary
        System.out.println("\nJSON-SUMMARY:");
        JsonObject out = new JsonObject();
        out.addProperty("secret", bestKey);
        JsonArray arrIdx = new JsonArray();
        JsonArray arrKeys = new JsonArray();
        for (int idx : corrupted) { arrIdx.add(idx); arrKeys.add(points.get(idx).keyStr); }
        out.add("corrupted_indices", arrIdx);
        out.add("corrupted_keys", arrKeys);
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        System.out.println(gson.toJson(out));
    }
}
